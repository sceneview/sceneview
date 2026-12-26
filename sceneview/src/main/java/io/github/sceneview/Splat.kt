// Compose entry point for 3D Gaussian Splatting (#2646). Lives in its own file — not
// SceneView.kt, which is at detekt's TooManyFunctions file cap — same package, so imports are
// unaffected (the SurfaceMirroring.kt precedent, #2626).
package io.github.sceneview

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParseException
import io.github.sceneview.core.splat.SplatParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL

/**
 * Creates and remembers a [SplatCloud] — the in-memory 3D Gaussian Splatting data model consumed
 * by [SceneScope.SplatNode] (#2646).
 *
 * [creator] runs once (and again whenever any of [keys] changes) — build or decode the cloud
 * there. Construction is pure CPU (no Filament calls), so a cheap synthetic cloud can be built
 * inline; keep heavy decoding out of composition by hoisting it behind your own state.
 *
 * ```kotlin
 * val cloud = rememberSplatCloud {
 *     SplatCloud(count = n, positions = ..., scales = ..., rotations = ..., colors = ..., opacities = ...)
 * }
 * SceneView { SplatNode(splatCloud = cloud) }
 * ```
 *
 * To load a `.spz`, `.ply` or `.splat` file, use the `rememberSplatCloud(fileLocation)` overload instead.
 *
 * @param keys    When any key changes, [creator] runs again and produces a new cloud.
 * @param creator Builds the [SplatCloud].
 */
@Composable
fun rememberSplatCloud(vararg keys: Any?, creator: () -> SplatCloud): SplatCloud =
    remember(keys = keys) { creator() }

/**
 * Loads a `.spz` (versions 2 to 4), `.ply` or `.splat` 3D Gaussian Splatting file and remembers the
 * decoded [SplatCloud] — `null` while it loads, and `null` if it cannot be read or parsed (the
 * error is logged under the `SceneView` tag). A file too large for the app's Java heap is one of
 * those cases: it is refused before it is decoded, and the app keeps running.
 *
 * The file is read on [Dispatchers.IO] and decoded on [Dispatchers.Default]; decoding is pure
 * CPU, so nothing here touches Filament or blocks the main thread. PLY and SPZ have signatures.
 * Headerless SPLAT requires a `.splat` path or a content provider's display name ending in `.splat`.
 *
 * ```kotlin
 * val cloud = rememberSplatCloud("splats/scan.splat")
 * SceneView {
 *     cloud?.let { SplatNode(splatCloud = it) }
 * }
 * ```
 *
 * @param fileLocation An asset path (`"splats/scan.spz"`, relative to `src/main/assets`), an
 *                     absolute file path, or a `file://`, `content://` or `http(s)://` URI.
 *                     A new location loads a new cloud.
 */
@Composable
fun rememberSplatCloud(fileLocation: String): SplatCloud? {
    val context = LocalContext.current.applicationContext
    val cloud by produceState<SplatCloud?>(initialValue = null, context, fileLocation) {
        value = null
        value = loadSplatCloudOrNull(fileLocation, load = { loadSplatCloud(context, fileLocation) })
    }
    return cloud
}

/**
 * Load the same locations as [rememberSplatCloud] from a coroutine. Use this when the caller
 * needs to report an error. File access and parsing run off the main thread.
 *
 * @throws SplatParseException for an invalid capture or a cloud that exceeds the memory budget.
 * @throws java.io.IOException if the file cannot be read.
 */
suspend fun loadSplatCloud(context: Context, fileLocation: String): SplatCloud {
    val maxMemory = Runtime.getRuntime().maxMemory()
    val (name, bytes) = withContext(Dispatchers.IO) {
        val uri = Uri.parse(fileLocation)
        val name = splatFileName(context, uri)
        val stream = when (splatSourceKind(uri.scheme, fileLocation)) {
            SplatSourceKind.Asset -> context.assets.open(fileLocation)
            SplatSourceKind.File -> File(fileLocation).inputStream()
            SplatSourceKind.Http -> URL(fileLocation).openStream()
            SplatSourceKind.ContentResolver -> context.contentResolver.openInputStream(uri)
                ?: throw IOException("No content at $fileLocation")
        }
        name to stream.use {
            if (name?.endsWith(".splat", ignoreCase = true) == true) {
                it.readRawSplatBytes(maxMemory)
            } else {
                it.readBytes()
            }
        }
    }
    return withContext(Dispatchers.Default) {
        val budget = splatDecodeBudget(maxMemory, bytes.size.toLong())
        val cloud = SplatParser.parse(bytes, name, budget)
        if (cloud.count == 0) throw SplatParseException("Empty splat cloud")
        if (cloud.count > maxRenderPoints(maxMemory)) {
            throw SplatParseException("Rendering ${cloud.count} splats would exceed the memory budget")
        }
        cloud
    }
}

/**
 * The load behind [rememberSplatCloud] reports failures as null through [onError].
 *
 * [OutOfMemoryError] is caught by name: it is an [Error], not an [Exception], so the general
 * handler lets it through, and an uncaught one in `produceState` ends the process. A splat file
 * is the case where it happens: megabytes on disk, several times that once decoded. As in
 * `ModelLoader`, a cancelled load unwinds instead of reporting.
 */
internal suspend fun loadSplatCloudOrNull(
    fileLocation: String,
    load: suspend () -> SplatCloud,
    onError: (message: String, cause: Throwable) -> Unit = { message, cause -> Log.e("SceneView", message, cause) },
): SplatCloud? =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError("rememberSplatCloud: cannot load $fileLocation", e)
        null
    } catch (outOfMemory: OutOfMemoryError) {
        currentCoroutineContext().ensureActive()
        onError(
            "rememberSplatCloud: not enough Java heap to load $fileLocation (limit " +
                "${Runtime.getRuntime().maxMemory() shr 20} MiB)",
            outOfMemory,
        )
        null
    }

/**
 * How many bytes decoding a splat file may allocate, on a heap limited to [maxMemory] bytes
 * (`Runtime.maxMemory()`) that already holds the [fileBytes] of the file: three quarters of what
 * is left. The last quarter is the margin for the rest of the app, and for the buffers `SplatNode`
 * builds from the cloud.
 */
internal fun splatDecodeBudget(maxMemory: Long, fileBytes: Long): Long =
    ((maxMemory - fileBytes) / 4 * 3).coerceAtLeast(0L)

// Adaptive detail reduces draw cost, but the node still allocates the whole cloud (56 bytes
// per point), sort keys and order (12), identity order (4) and four upload buffers (52).
// Round up to 128 and leave the same quarter of the heap free as the decoder.
private fun maxRenderPoints(maxMemory: Long): Long = splatDecodeBudget(maxMemory, 0) / 128

/**
 * Most files and assets report the complete size through available(). Use it only as a hint:
 * a pipe or a chunked HTTP response can report zero, and a short read is not EOF. Read straight
 * into the result in the common case, and cap growth even when there is no Content-Length.
 */
internal fun InputStream.readRawSplatBytes(maxMemory: Long): ByteArray {
    val limit = minOf(maxRenderPoints(maxMemory) * 32, Int.MAX_VALUE.toLong()).toInt()
    val hint = available().takeIf { it in 1..limit } ?: minOf(DEFAULT_BUFFER_SIZE, limit)
    var bytes = ByteArray(hint)
    var size = 0
    while (true) {
        if (size == bytes.size) {
            val next = read()
            if (next < 0) return bytes
            if (size == limit) {
                throw SplatParseException("SPLAT: file exceeds the $limit-byte memory budget for this device")
            }
            bytes = bytes.copyOf(minOf(size * 2L, limit.toLong()).toInt())
            bytes[size++] = next.toByte()
        } else {
            val read = read(bytes, size, bytes.size - size)
            if (read < 0) return bytes.copyOf(size)
            size += read
        }
    }
}

/** A document provider often exposes only a numeric ID in the URI. */
internal fun splatFileName(context: Context, uri: Uri): String? {
    val pathName = uri.lastPathSegment
    if (uri.scheme != "content" || pathName?.endsWith(".splat", ignoreCase = true) == true) return pathName
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            } ?: pathName
    } catch (_: RuntimeException) {
        // Some providers allow opening the stream but do not support metadata queries.
        pathName
    }
}

internal enum class SplatSourceKind { Asset, File, Http, ContentResolver }

/** Where [rememberSplatCloud] reads a location from, decided from its URI scheme alone. */
internal fun splatSourceKind(scheme: String?, fileLocation: String): SplatSourceKind = when {
    scheme == null -> if (fileLocation.startsWith("/")) SplatSourceKind.File else SplatSourceKind.Asset
    scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true) -> SplatSourceKind.Http
    else -> SplatSourceKind.ContentResolver // file://, content://, android.resource://
}

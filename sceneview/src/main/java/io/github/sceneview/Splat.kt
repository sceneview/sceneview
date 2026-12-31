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
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.utils.redactUrlSuffixes
import io.github.sceneview.utils.withoutQueryOrFragment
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
 * error is logged under the `SceneView` tag). Android limits raw SPLAT input while reading it
 * and checks the decompressed size of SPZ against the app's heap limit before decoding.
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

/** A path node keeps its previous scan. The nullable public helper still clears it on a switch. */
@Composable
internal fun rememberSplatForNode(fileLocation: String, onState: ((AssetLoadState) -> Unit)?): SplatCloud? {
    val context = LocalContext.current.applicationContext
    // The cloud is managed memory. The node owns and releases its Filament resources.
    return rememberRetainedResource(context, fileLocation, release = {}, onState = onState) { onFailure ->
        loadSplatCloudOrNull(fileLocation, load = { loadSplatCloud(context, fileLocation) }) { message, cause ->
            logSplatFailure(message, cause)
            onFailure(cause)
        }
    }
}

/**
 * Load the same locations as [rememberSplatCloud] from a coroutine. Use this when the caller
 * needs to report an error. File access and parsing run off the main thread.
 *
 * @throws SplatParseException for an invalid capture or a cloud that exceeds the memory budget.
 * @throws java.io.IOException if the file cannot be read.
 */
suspend fun loadSplatCloud(context: Context, fileLocation: String): SplatCloud = try {
    val (name, bytes) = withContext(Dispatchers.IO) {
        val uri = Uri.parse(fileLocation)
        // Parsing a bare path as a URI would drop everything after a literal '#' or '?'.
        val name = if (uri.scheme == null) fileLocation.substringAfterLast('/') else splatFileName(context, uri)
        val raw = name?.endsWith(".splat", ignoreCase = true) == true
        val stream = when (splatSourceKind(uri.scheme, fileLocation)) {
            SplatSourceKind.Asset -> context.assets.open(fileLocation)
            SplatSourceKind.File -> {
                val file = File(fileLocation)
                // File.readBytes() allocates the result directly. A stream would copy the whole scan.
                if (!raw) return@withContext name to file.readBytes()
                file.inputStream()
            }
            SplatSourceKind.Http -> URL(fileLocation).openStream()
            SplatSourceKind.ContentResolver -> context.contentResolver.openInputStream(uri)
                ?: throw IOException("No content at $fileLocation")
        }
        name to stream.use {
            if (raw) {
                val heap = Runtime.getRuntime()
                it.readRawSplatBytes(splatHeapHeadroom(heap.maxMemory(), heap.totalMemory(), heap.freeMemory()))
            } else {
                it.readBytes()
            }
        }
    }
    withContext(Dispatchers.Default) {
        decodeSplatCloud(bytes, name, Runtime.getRuntime().maxMemory())
    }
} catch (error: OutOfMemoryError) {
    // The heap snapshot cannot account for concurrent allocations or fragmentation.
    currentCoroutineContext().ensureActive()
    throw SplatParseException("Cannot load this scan within the available Java heap budget", error)
}

// Keep the SPZ decode budget independent of garbage awaiting collection or a previous scan.
// PLY ignores this budget. Raw SPLAT already reserved room for rendering at read time.
internal fun decodeSplatCloud(bytes: ByteArray, name: String?, maxMemory: Long): SplatCloud {
    val cloud = SplatParser.parse(bytes, name, splatDecodeBudget(maxMemory, bytes.size.toLong()))
    if (cloud.count == 0) throw SplatParseException("Empty splat cloud")
    return cloud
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
    onError: (message: String, cause: Throwable) -> Unit = ::logSplatFailure,
): SplatCloud? =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError("rememberSplatCloud: cannot load ${fileLocation.withoutQueryOrFragment()}", e)
        null
    } catch (outOfMemory: OutOfMemoryError) {
        currentCoroutineContext().ensureActive()
        onError(
            "rememberSplatCloud: not enough Java heap to load ${fileLocation.withoutQueryOrFragment()} (limit " +
                "${Runtime.getRuntime().maxMemory() shr 20} MiB)",
            outOfMemory,
        )
        null
    }

private fun logSplatFailure(message: String, cause: Throwable) {
    val reason = if (cause is SplatParseException) cause.message?.redactUrlSuffixes() else cause.javaClass.simpleName
    Log.e("SceneView", "$message: $reason")
}

/** Free space within the current heap plus the space by which it can still grow. */
internal fun splatHeapHeadroom(maxMemory: Long, totalMemory: Long, freeMemory: Long): Long =
    (maxMemory - (totalMemory - freeMemory).coerceAtLeast(0L)).coerceAtLeast(0L)

/** Leave a quarter of the available heap after the input for the rest of the app. */
internal fun splatDecodeBudget(availableHeap: Long, fileBytes: Long): Long =
    ((availableHeap - fileBytes) / 4 * 3).coerceAtLeast(0L)

// Adaptive detail reduces draw cost, but the node still allocates the whole cloud (56 bytes
// per point), sort keys and order (12), identity order (4) and four upload buffers (52).
private const val RENDER_BYTES_PER_POINT = 128L
private const val RAW_BYTES_PER_POINT = 32L

/**
 * Most files and assets report the complete size through available(). Use it only as a hint:
 * a pipe or a chunked HTTP response can report zero, and a short read is not EOF. Read straight
 * into the result in the common case, and cap growth even when there is no Content-Length.
 */
internal fun InputStream.readRawSplatBytes(availableHeap: Long): ByteArray {
    // The source may still be live when the node starts uploading its textures.
    val points = splatDecodeBudget(availableHeap, 0) / (RAW_BYTES_PER_POINT + RENDER_BYTES_PER_POINT)
    val limit = minOf(points * RAW_BYTES_PER_POINT, Int.MAX_VALUE.toLong()).toInt()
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

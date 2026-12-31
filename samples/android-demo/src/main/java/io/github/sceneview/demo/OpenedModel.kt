package io.github.sceneview.demo

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.obj.ObjLoader
import io.github.sceneview.core.ply.PlyLoader
import io.github.sceneview.core.stl.StlLoader
import io.github.sceneview.core.threemf.ThreeMfLoader
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.demo.feedback.UserChosenNames
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * A model file another app handed to this one — "Open with SceneView" (#3482).
 *
 * @property location A `file://` URI inside the app's own cache. The incoming `content://`
 *   URI is deliberately **not** carried around: its read grant is scoped to the launching
 *   intent, so it would expire under the demo's navigation, and it is not a path the AR
 *   handoff could pass on.
 * @property displayName The file's own name, shown as the viewer's title — the user opened
 *   *their* file and the screen should say so.
 * @property format The detected format. A shared file can have a misleading display name.
 */
@Immutable
data class OpenedModel(val location: String, val displayName: String, val format: ModelFormat? = null) {
    val isSplat: Boolean
        get() = format == ModelFormat.PLY_SPLAT || format == ModelFormat.SPZ || format == ModelFormat.SPLAT
    val demoId: String get() = if (isSplat) "splat-preview" else "model-viewer"

    /** The staged copy on disk, for cache housekeeping. */
    fun file(): File? = Uri.parse(location).path?.let(::File)

    /**
     * The real-world size "View in AR" may claim for this file: the longest side the viewer
     * measured, [longestSideMeters], but only when the instance it measured was loaded from this
     * [location] ([presentedLocation]). AR places a measured file at its authored size, so a
     * measurement taken on a different file — the staged original read in millimetres while the
     * screen shows its re-conversion in metres — would put the wrong file in the room at the
     * wrong size. `null` then, and AR falls back to a labelled preview size.
     */
    fun arMeasuredSizeMeters(presentedLocation: String?, longestSideMeters: Float?): Float? =
        longestSideMeters?.takeIf { presentedLocation == location && it.isFinite() && it > 0f }
}

/**
 * Reads a model file out of an incoming `ACTION_VIEW` / `ACTION_SEND` intent, copies it into the
 * app's cache and returns where it landed — or `null` when the intent carries no model.
 *
 * **Why a copy.** A `content://` URI arrives with a read grant tied to that one intent. The demo
 * navigates (viewer → AR placement), survives configuration changes and may be resumed from the
 * recents list, all of which outlive the grant; and `ARPlacementDemo` places a model by *location*
 * string, which a revoked content URI cannot be. A cache copy is a stable `file://` path for as
 * long as the app cares about it, and it is the same shape the Sketchfab resolver already stages.
 */
object OpenedModelIntent {

    /** File extensions this app advertises in its manifest and accepts here. */
    val SupportedExtensions: Set<String> = setOf("3mf", "glb", "gltf", "stl", "obj", "ply", "spz", "splat")

    /**
     * MIME types that name a model on their own. `application/octet-stream` is deliberately NOT
     * here — a share sheet labels a `.3mf` that way on most Android versions, but so is every
     * other binary file, so accepting it by MIME alone would claim files this app cannot open.
     * The extension carries that case instead; see [looksLikeModel].
     */
    val SupportedMimeTypes: Set<String> = setOf(
        "model/3mf",
        "application/vnd.ms-package.3dmanufacturing-3dmodel+xml",
        "model/gltf-binary",
        "model/gltf+json",
        "model/stl",
        "model/x.stl-ascii",
        "model/x.stl-binary",
        "application/sla",
        "application/vnd.ms-pki.stl",
        "model/obj",
        "application/x-ply",
        "application/x-splat",
        "application/x-spz",
    )

    /** The URI an `ACTION_VIEW` or `ACTION_SEND` intent carries a model in, if any. */
    fun modelUri(intent: Intent?): Uri? {
        val action = intent?.action ?: return null
        val uri = when (action) {
            Intent.ACTION_VIEW -> intent.data
            // `EXTRA_STREAM` first, then the clip. A sender's read grant only ever covers
            // `getData()` and the ClipData — never a bare extra — so a share that arrives with
            // both must be read from the clip, or opening it is a SecurityException.
            Intent.ACTION_SEND -> intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: IntentCompat.getStream(intent)
            else -> null
        } ?: return null
        // A `sceneview://demo/<id>` or `https://sceneview.dev/open?...` VIEW intent is a
        // deep link, not a file — DeepLinkRouter owns those.
        if (uri.scheme == DeepLinkRouter.SCHEME_CUSTOM) return null
        if (DeepLinkRouter.isAppLinkHost(uri.host)) return null
        return uri
    }

    /**
     * `true` when a name/MIME pair names a model this app opens.
     *
     * Both signals are consulted because in practice neither is reliable on its own: a share sheet
     * routinely labels a `.3mf` `application/octet-stream`, and a `content://` URI routinely has no
     * usable file name. Either one saying "model" is enough.
     */
    fun looksLikeModel(displayName: String?, mimeType: String?): Boolean {
        val extension = displayName?.substringAfterLast('.', "")?.lowercase()
        if (extension in SupportedExtensions) return true
        return mimeType?.lowercase()?.substringBefore(';')?.trim() in SupportedMimeTypes
    }

    /**
     * Copy the model at [uri] into the cache and describe it, or return `null` if it cannot be read
     * or is not a model this app opens. The copy has a file of its own until [publish] makes it the
     * opened one: a slow copy cannot write into a file opened after it.
     *
     * **The file's own bytes are the deciding signal, not what Android says about it.** Measured on
     * `emulator-5554` with a real share: a `.3mf` sent through the share sheet arrives as
     * `application/octet-stream` **and** with no queryable display name at all (the MediaStore row
     * is not readable without a media permission the demo has no reason to hold), so both metadata
     * signals were empty and a metadata-only check refused a file it could open perfectly. Content
     * sniffing is what makes "Open with SceneView" work in the case it exists for.
     *
     * Blocking I/O — call it off the main thread.
     */
    fun stage(context: Context, uri: Uri, mimeType: String?): OpenedModel? {
        val declaredName = displayName(context, uri) ?: uri.lastPathSegment?.substringAfterLast('/')
            ?.takeIf { it.endsWith(".splat", ignoreCase = true) || it.endsWith(".spz", ignoreCase = true) }
        // The user's own file name: masked in any bug report this process files (#4526).
        UserChosenNames.remember(declaredName)
        val declaredType = mimeType ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val target = File(openedModelsDir(context), "$STAGED_FILE_NAME-${UUID.randomUUID()}.part")
        copying += target
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }.isSuccess
        copying -= target
        // Preserve the name hint through staging. An explicit format MIME can supply a missing
        // extension, but a generic octet stream alone is never evidence for raw SPLAT.
        val type = declaredType?.substringBefore(';')?.trim()?.lowercase()
        val hint = when {
            declaredName?.substringAfterLast('.', "")?.lowercase() in SupportedExtensions -> declaredName
            type == "application/x-splat" || type == "application/x-spz" -> "model.${extensionFor(type)}"
            else -> null
        }
        if (!copied || (target.length() == 0L && hint?.endsWith(".splat", ignoreCase = true) != true)) {
            target.delete()
            return null
        }
        val detected = detectFormat(target, hint)
        val format = when (detected) {
            ModelFormat.PLY_MESH, ModelFormat.PLY_SPLAT -> "ply"
            ModelFormat.THREE_MF -> "3mf"
            else -> detected?.name?.lowercase()
        }
        if (format == null && !looksLikeModel(declaredName, declaredType)) {
            target.delete()
            return null
        }
        val name = when {
            declaredName == null -> "model.${format ?: extensionFor(declaredType)}"
            // A name without a model extension ("shared file", "download") gets the one the bytes
            // proved: the viewer reads the format off this name to know an STL, OBJ or PLY carries
            // no unit and offer the real-size question (#3543, #3490).
            format != null && declaredName.substringAfterLast('.', "").lowercase() !in SupportedExtensions ->
                "$declaredName.$format"
            else -> declaredName
        }
        return OpenedModel(
            location = Uri.fromFile(target).toString(),
            displayName = name,
            format = detected,
        )
    }

    /**
     * Route the staged file using its header. A raw SPLAT needs the original name. Its loader
     * validates every record, so even a truncated file goes to the scan screen for an error.
     *
     * 3MF is confirmed with the SDK's own reader rather than by ZIP magic alone: a plain ZIP, a
     * `.docx` and a `.jar` all start with `PK`, and only [ThreeMfLoader.isThreeMf] knows whether
     * there is a `3D/3dmodel.model` part inside. That check needs the whole archive in memory, so
     * it is capped — past the cap the declared name and MIME decide, which is the right trade for a
     * file far larger than any print.
     *
     * STL, OBJ and PLY are sniffed with the SDK's own detectors too (#3490) — the ones
     * `ModelLoader` uses to route them — because they are exactly the files a share sheet hands
     * over as nameless `application/octet-stream`. PLY and OBJ are decided on the header. A binary
     * STL is only recognisable by its length (`84 + 50 × facets`), so [StlLoader.isStl] gets the
     * whole file, up to the size its loader accepts at all; an ASCII one is decided on the header.
     * STL is tried before OBJ, whose sniff is the most conservative of the three.
     *
     * Internal rather than private so `OpenedModelIntentTest` can point it at real bytes.
     */
    internal fun detectFormat(file: File, name: String? = file.name): ModelFormat? {
        val header = runCatching { readHeader(file) }.getOrNull() ?: return null
        // Keep the extension hint for the two capture formats only. Mesh handling below
        // retains the existing complete-file checks for 3MF and binary STL.
        val captureHint = name?.takeIf { it.endsWith(".splat", true) || it.endsWith(".spz", true) }
        val prefix = runCatching { ModelFormat.sniff(captureHint, header) }.getOrNull()
        when (prefix) {
            ModelFormat.SPZ, ModelFormat.SPLAT, ModelFormat.PLY_SPLAT,
            ModelFormat.GLB, ModelFormat.GLTF, ModelFormat.PLY_MESH -> return prefix
            else -> Unit
        }
        return when {
            header.startsWith(ZipMagic) -> ModelFormat.THREE_MF.takeIf { isThreeMfFile(file) }
            isStlFile(file, header) -> ModelFormat.STL
            // The extra header byte past 4096 lets the sniff tell a line cut by the prefix from
            // a real end of file, as ModelLoader's own OBJ routing does.
            ObjLoader.isObj(header) -> ModelFormat.OBJ
            else -> null
        }
    }

    // PLY comments can push the vertex properties past the normal sniff prefix. Only
    // grow for PLY, and bound the read even if the terminator is missing.
    private fun readHeader(file: File): ByteArray = file.inputStream().use { input ->
        var header = ByteArray(HEADER_BYTES)
        var size = 0
        while (size < header.size) {
            val read = input.read(header, size, header.size - size)
            if (read < 0) break
            size += read
            if (size == header.size && size < MAX_PLY_HEADER_BYTES && PlyLoader.isPly(header) &&
                header.decodeToString().lineSequence().none { it.trim() == "end_header" }
            ) {
                header = header.copyOf(minOf(size * 2, MAX_PLY_HEADER_BYTES))
            }
        }
        if (size == header.size) header else header.copyOf(size)
    }

    private fun isThreeMfFile(file: File): Boolean {
        if (file.length() > MaxSniffBytes) return false
        return runCatching { ThreeMfLoader.isThreeMf(file.readBytes()) }.getOrDefault(false)
    }

    private fun isStlFile(file: File, header: ByteArray): Boolean {
        if (StlLoader.isStl(header)) return true
        // Nothing more to read, or more than the loader would take anyway.
        if (header.size >= file.length() || file.length() > StlLoader.DEFAULT_MAX_BYTES) return false
        return runCatching { StlLoader.isStl(file.readBytes()) }.getOrDefault(false)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    /**
     * Make [staged] the opened file, in place of the previous one, and return where it is now — or
     * `null` if the cache refused. A rename: the viewer reads the whole old file or the whole new one.
     */
    fun publish(context: Context, staged: OpenedModel): OpenedModel? {
        // Preserve the one extension the parser needs, without using user text as a cache path.
        val raw = staged.format == ModelFormat.SPLAT
        val target = File(openedModelsDir(context), if (raw) "$STAGED_FILE_NAME.splat" else STAGED_FILE_NAME)
        if (staged.file()?.renameTo(target) != true) return null
        return staged.copy(location = Uri.fromFile(target).toString())
    }

    /**
     * Delete previously-opened files, keeping only [keep] and the copies still being written. Called
     * on every open so the cache holds the file the user is looking at and nothing else — an opened
     * model can be tens of megabytes and there is no session in which yesterday's file is wanted.
     */
    fun sweep(context: Context, keep: File?) {
        openedModelsDir(context).listFiles()?.forEach { file ->
            if (file.absolutePath != keep?.absolutePath && file !in copying) file.delete()
        }
    }

    /** The copies [stage] is writing now; empty in a new process, whose leftovers [sweep] deletes. */
    private val copying: MutableSet<File> = ConcurrentHashMap.newKeySet()

    private fun openedModelsDir(context: Context): File =
        File(context.cacheDir, "opened-models").apply { mkdirs() }

    internal fun displayName(context: Context, uri: Uri): String? = when (uri.scheme) {
        ContentResolver.SCHEME_CONTENT -> runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()

        else -> uri.lastPathSegment
    }?.takeIf { it.isNotBlank() }

    private fun extensionFor(mimeType: String?): String = when {
        mimeType?.contains("3mf", ignoreCase = true) == true -> "3mf"
        mimeType?.contains("3dmanufacturing", ignoreCase = true) == true -> "3mf"
        mimeType?.contains("gltf+json", ignoreCase = true) == true -> "gltf"
        mimeType?.contains("stl", ignoreCase = true) == true -> "stl"
        mimeType?.contains("sla", ignoreCase = true) == true -> "stl"
        mimeType?.contains("obj", ignoreCase = true) == true -> "obj"
        mimeType?.contains("ply", ignoreCase = true) == true -> "ply"
        mimeType?.contains("splat", ignoreCase = true) == true -> "splat"
        mimeType?.contains("spz", ignoreCase = true) == true -> "spz"
        else -> "glb"
    }

    /**
     * Re-convert the staged STL / OBJ / PLY at [unit] and return where the result landed, or `null`
     * when the file is not one of those formats or cannot be read (#3543).
     *
     * None of the three formats records a length unit, so [ModelUnitGuess] can only *offer* a
     * reading and the user picks. Taking the offer re-runs the same loader over the same staged
     * bytes with a different scale and writes a plain GLB beside them; the original is left in
     * place so the choice can be taken back. The staged file itself is never rewritten — a second
     * "open at real size" must not compound.
     *
     * Blocking I/O and a full parse — call it off the main thread.
     */
    fun reopenAt(context: Context, displayName: String, unit: ThreeMfUnit): OpenedModel? {
        val source = File(openedModelsDir(context), STAGED_FILE_NAME).takeIf { it.isFile } ?: return null
        val bytes = runCatching { source.readBytes() }.getOrNull() ?: return null
        val glb = runCatching {
            when (unitLessFormat(displayName)) {
                "stl" -> StlLoader.toGlb(bytes, unit)
                "obj" -> ObjLoader.toGlb(bytes, unit)
                "ply" -> PlyLoader.toGlb(bytes, unit)
                else -> return null
            }
        }.getOrNull() ?: return null
        val target = File(openedModelsDir(context), "$STAGED_FILE_NAME-${unit.id}.glb")
        return runCatching {
            target.writeBytes(glb)
            OpenedModel(location = Uri.fromFile(target).toString(), displayName = displayName)
        }.getOrNull()
    }

    /**
     * The unit-less mesh format [displayName] names (`stl` / `obj` / `ply`), or `null`. These are
     * the three formats that carry no unit and therefore the three the scale question applies to —
     * a glTF and a 3MF both state their size, so neither is ever asked about.
     */
    fun unitLessFormat(displayName: String): String? =
        displayName.substringAfterLast('.', "").lowercase().takeIf { it in UnitLessExtensions }

    /** Extensions of [SupportedExtensions] whose files record no length unit. */
    val UnitLessExtensions: Set<String> = setOf("stl", "obj", "ply")

    /**
     * The opened file, always under the same name. The user's own file name is kept in
     * [OpenedModel.displayName] for the title; using it on disk would mean sanitising untrusted
     * text into a path, and there is never more than one opened model to hold.
     */
    private const val STAGED_FILE_NAME = "opened-model"

    private const val HEADER_BYTES = 4096 + 1
    private const val MAX_PLY_HEADER_BYTES = 1024 * 1024
    private const val MaxSniffBytes = 64L * 1024 * 1024
    private val ZipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
}

/**
 * Reads `EXTRA_STREAM` out of a share-sheet intent.
 *
 * The typed `getParcelableExtra(name, Uri::class.java)` is the non-deprecated API and is tried
 * first — but it returns `null` for a `Uri` on Android 13/14: the framework matches the parcel's
 * declared class against the requested one, and a real `Uri` is always a hidden subclass
 * (`Uri$HierarchicalUri`). Verified on `emulator-5554` (API 36): a `.3mf` shared through the typed
 * reader alone silently opened nothing. The deprecated untyped reader is the fallback, not the
 * default, so the day the platform fixes it this code is already on the good path.
 */
private object IntentCompat {
    @Suppress("DEPRECATION")
    fun getStream(intent: Intent): Uri? =
        androidx.core.content.IntentCompat
            .getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?: intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
}

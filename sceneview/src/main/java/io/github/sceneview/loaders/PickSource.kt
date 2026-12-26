package io.github.sceneview.loaders

import io.github.sceneview.core.model.ModelUnit
import java.io.IOException
import java.nio.ByteBuffer

/** Why the parts of a model cannot be read, in words the log can show, and what the app can do about it. */
internal class UnreadablePartsException(reason: String, cause: Exception? = null) :
    IOException("$reason. Set ModelLoader.keepPartTriangles to true before loading this model", cause)

/** Where the parts of a loaded model are read from, on any thread. Throws when they cannot be. */
internal fun interface PickSource {
    fun read(): GltfPickGeometry?
}

/**
 * The file a model was loaded from, read again once one of its parts is asked for: all that a loaded
 * model keeps for it.
 *
 * @param byteCount its size when it was loaded.
 * @param resources where each of its external resources is, by its URI: `null` when only the app knows.
 * @param open reads a location the loader was given, or throws: `null` for a URL no longer in `FileCache`.
 */
internal class PickFile(
    private val location: String,
    private val unit: ModelUnit?,
    private val byteCount: Int,
    private val resources: Map<String, String?>,
    private val open: (location: String) -> ByteBuffer?,
) : PickSource {

    override fun read(): GltfPickGeometry? {
        val file = readAgain(location)
        if (file.remaining() != byteCount) throw UnreadablePartsException("${nameOf(location)} has changed since it was loaded")
        val buffers = HashMap<String, ByteBuffer>()
        return GltfLimits.parse(file.toModelGlb(location, unit)).pickGeometry { uri ->
            if (uri !in resources) return@pickGeometry null
            buffers.getOrPut(uri) {
                val resource = resources[uri]
                    ?: throw UnreadablePartsException("only the resourceResolver of the app knows where ${nameOf(uri)} is")
                readAgain(resource)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught") // A content provider throws what it wants.
    private fun readAgain(location: String): ByteBuffer = try {
        open(location)
    } catch (known: UnreadablePartsException) {
        throw known
    } catch (failure: Exception) {
        // Not its message, which can quote the location.
        throw UnreadablePartsException("${nameOf(location)} cannot be read again (${failure.javaClass.simpleName})", failure)
    } ?: throw UnreadablePartsException("${nameOf(location)} is no longer in FileCache, and is not downloaded twice")

    /** What the log can say of a location: the rest of a signed URL is a key. */
    private fun nameOf(location: String) = location.substringBefore('?').substringBefore('#').substringAfterLast('/')
}

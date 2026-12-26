package io.github.sceneview.utils

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.net.Uri
import androidx.annotation.RawRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Signed URLs can carry credentials in their query or fragment. Keep both out of logs. */
internal fun String.withoutQueryOrFragment(): String = substringBefore('?').substringBefore('#')

/** Mesh and splat parsers can quote a token from the input, including a URL. */
internal fun String.redactUrlSuffixes(): String = replace(Regex("""[?#]\S*"""), "")

/** Only the built-in downloader controls these messages. A custom fetcher may echo a signed URL. */
private class DownloadException(val reason: String) : IOException(reason)

internal fun Throwable.readFailureReason(): String =
    if (this is DownloadException) reason else javaClass.simpleName

object FileLoader {

    private const val ASSET_FILE_PATH_ROOT = "android_asset"
    private const val MAX_HTTP_REDIRECTS = 5
    // A server can advertise an arbitrary Content-Length before sending a single byte.
    private const val MAX_HTTP_PREALLOCATION = 16 * 1024 * 1024

    fun interface HttpFetcher {
        /** Return the response bytes or throw on failure. Report progress from 0 to 1 when known. */
        suspend fun fetch(url: String, onProgress: ((Float) -> Unit)?): ByteArray
    }

    /** Called on [Dispatchers.IO] for HTTP(S) cache misses. Save the original to restore it later. */
    @Volatile
    var httpFetcher: HttpFetcher = HttpFetcher { url, onProgress ->
        withContext(Dispatchers.IO) {
            var current = URL(url)
            for (redirects in 0..MAX_HTTP_REDIRECTS) {
                ensureActive()
                val connection = current.openConnection() as HttpURLConnection
                try {
                    // Android may not follow HTTP to HTTPS automatically.
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 30_000
                    when (val status = connection.responseCode) {
                        301, 302, 303, 307, 308 -> {
                            if (redirects == MAX_HTTP_REDIRECTS) break
                            current = resolveRedirect(current, connection.getHeaderField("Location"))
                            continue
                        }
                        in 200..299 -> Unit
                        else -> throw DownloadException("HTTP $status downloading from ${current.host}")
                    }
                    ensureActive()
                    val length = connection.contentLengthLong
                    if (length > MAX_ARRAY_SIZE) throw DownloadException("HTTP response too large: $length bytes")
                    return@withContext connection.inputStream.use { stream ->
                        val bytes = stream.readFully(
                            sizeHint = length.toInt(),
                            maxInitialCapacity = MAX_HTTP_PREALLOCATION,
                            onProgress = onProgress,
                            checkCancelled = { ensureActive() }
                        )
                        if (length >= 0 && bytes.size.toLong() != length) {
                            throw DownloadException("Expected $length bytes but received ${bytes.size}")
                        }
                        bytes
                    }
                } finally {
                    connection.disconnect()
                }
            }
            throw DownloadException("Too many redirects downloading from ${current.host}")
        }
    }

    internal fun resolveRedirect(current: URL, location: String?): URL {
        if (location.isNullOrBlank()) throw DownloadException("Missing redirect Location")
        val target = URL(current, location)
        if (target.protocol != "http" && target.protocol != "https") {
            throw DownloadException("Unsupported redirect protocol: ${target.protocol}")
        }
        if (current.protocol == "https" && target.protocol == "http") {
            throw DownloadException("Refusing HTTPS to HTTP redirect")
        }
        return target
    }

    /**
     * Load a file content buffer from different sources.
     *
     * The file location can be:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A file path, bare or as a URI: *myModelFile.absolutePath* or *Uri.fromFile(myModelFile).toString()*
     * - An http or https url *https://mydomain.com/mymodel.glb*
     */
    suspend fun loadFileBuffer(context: Context, fileLocation: String): ByteBuffer? =
        loadFileBuffer(context, fileLocation, onProgress = null)

    /**
     * [loadFileBuffer], reporting the fraction read so far to [onProgress] when the size is known
     * (a file, an asset, a raw resource, a download with a `Content-Length`). Called from the
     * reading thread; a file already in [FileCache] reports nothing.
     */
    internal suspend fun loadFileBuffer(
        context: Context,
        fileLocation: String,
        onProgress: ((Float) -> Unit)?,
    ): ByteBuffer? {
        val uri = Uri.parse(fileLocation)
        return withContext(Dispatchers.IO) {
            when (uri.scheme) {
                "http", "https" -> FileCache.getOrPut(context.fileCacheDir, fileLocation) {
                    httpFetcher.fetch(fileLocation, onProgress).also { ensureActive() }
                }

                // Checked between chunks: a load abandoned mid-read (its screen rotated away)
                // stops reading and frees the array instead of finishing a file nobody will use.
                else -> {
                    readFileBuffer(context, fileLocation, onProgress, checkCancelled = { ensureActive() })
                }
            }
        }
    }

    /**
     * Load a file content buffer from a local source.
     *
     * The file location can be:
     * - A relative asset file location *models/mymodel.glb*
     * - An android resource from the res folder *context.getResourceUri(R.raw.mymodel)*
     * - A file path, bare or as a URI: *myModelFile.absolutePath* or *Uri.fromFile(myModelFile).toString()*
     */
    fun readFileBuffer(context: Context, fileLocation: String): ByteBuffer? =
        readFileBuffer(context, fileLocation, onProgress = null)

    // Each stream is read into one array of its size (see `readFully`), not grown then copied.
    internal fun readFileBuffer(
        context: Context,
        fileLocation: String,
        onProgress: ((Float) -> Unit)?,
        checkCancelled: (() -> Unit)? = null,
    ): ByteBuffer? {
        val uri = Uri.parse(fileLocation)
        val stream = when (uri.scheme) {
            ContentResolver.SCHEME_FILE -> localFileStream(context, uri)

            ContentResolver.SCHEME_CONTENT -> {
                context.contentResolver.openInputStream(uri)
            }

            ContentResolver.SCHEME_ANDROID_RESOURCE -> {
                // Expected format: android.resource://example.package.name/12345678
                context.resources.openRawResource(uri.pathSegments.lastOrNull()?.toIntOrNull() ?: throw IllegalArgumentException("Invalid resource URI: $uri"))
            }

            // A bare absolute path is a file (`File.absolutePath`), as `SplatNode` already reads it;
            // anything else without a scheme is a path inside the APK's assets.
            null -> if (fileLocation.startsWith("/")) localFileStream(context, uri) else context.assets.open(fileLocation)

            else -> context.assets.open(fileLocation)
        }
        return stream?.use { ByteBuffer.wrap(it.readFully(onProgress = onProgress, checkCancelled = checkCancelled)) }
    }

    /** Reads again what [loadFileBuffer] read, or throws. `null` for a URL no longer in `FileCache`: never downloaded twice. */
    internal fun readAgain(context: Context, fileLocation: String): ByteBuffer? =
        when (Uri.parse(fileLocation).scheme) {
            "http", "https" -> FileCache.get(context.fileCacheDir, fileLocation)
            else -> readFileBuffer(context, fileLocation) ?: throw FileNotFoundException(fileLocation)
        }

    /** Prefer a literal disk path, then accept the escaped paths and URI suffixes older apps use. */
    @JvmSynthetic
    internal fun localFileStream(context: Context, uri: Uri): InputStream {
        if (uri.pathSegments.firstOrNull() == ASSET_FILE_PATH_ROOT) {
            return context.assets.open(uri.pathSegments.drop(1).joinToString("/"))
        }
        val path = uri.path ?: throw IllegalArgumentException("Invalid file URI: $uri")
        if (uri.scheme == null && uri.toString() != path) {
            val literal = File(uri.toString())
            if (literal.exists()) return literal.inputStream()
        }
        return File(path).inputStream()
    }
}


/**
 * @see FileLoader.loadFileBuffer
 */
suspend fun Context.loadFileBuffer(fileLocation: String): ByteBuffer? =
    FileLoader.loadFileBuffer(this, fileLocation)

fun AssetManager.readBuffer(fileLocation: String): ByteBuffer = open(fileLocation).readBuffer()
fun Resources.readBuffer(@RawRes rawResId: Int): ByteBuffer = openRawResource(rawResId).readBuffer()
fun File.readBuffer(): ByteBuffer = inputStream().readBuffer()

fun InputStream.readBuffer(): ByteBuffer = ByteBuffer.wrap(toByteArray())

/**
 * Retrieve a android resource uri from a res id.
 */
fun Context.getResourceUri(resId: Int): String {
    return "${ContentResolver.SCHEME_ANDROID_RESOURCE}://$packageName/$resId"
}

/**
 * Directory backing the [FileCache] for remote files downloaded over http(s).
 *
 * Lives under the app cache directory, so the OS may reclaim it under storage pressure.
 */
val Context.fileCacheDir: File
    get() = File(cacheDir, FileCache.DIRECTORY_NAME)

/**
 * Deletes every remote file cached by [FileCache] for this app.
 *
 * @return the number of cached files removed.
 */
fun Context.clearFileCache(): Int = FileCache.clear(fileCacheDir)

/** Reads the whole stream, then closes it. See [readFully]: a file or an asset is held once. */
fun InputStream.toByteArray(): ByteArray = use { it.readFully() }

private const val READ_CHUNK = 64 * 1024

/**
 * Reads the rest of the stream into one array sized from [sizeHint] — by default `available()`,
 * which is the exact remaining length for a file, an asset or a raw resource — filled in place and
 * returned as is. `readBytes()` grows a buffer and then copies it out, so a 50 MB model briefly
 * held 100 MB of Java heap. A wrong hint still reads everything, at the cost of one copy.
 *
 * [onProgress] gets the fraction read so far, after each chunk, when [sizeHint] is known (> 0).
 * [maxInitialCapacity] limits the initial allocation for untrusted hints without changing progress.
 * [checkCancelled] runs after each chunk and stops the read by throwing.
 * Does not close the stream.
 */
internal fun InputStream.readFully(
    sizeHint: Int = available(),
    onProgress: ((Float) -> Unit)? = null,
    maxInitialCapacity: Int = MAX_ARRAY_SIZE,
    checkCancelled: (() -> Unit)? = null,
): ByteArray {
    val expected = sizeHint.coerceAtLeast(0)
    var buffer = ByteArray(if (expected > 0) minOf(expected, maxInitialCapacity) else DEFAULT_BUFFER_SIZE)
    var size = 0
    while (true) {
        if (size == buffer.size) {
            // Probe for EOF before growing a full buffer.
            val next = read()
            if (next < 0) break
            val capacity = grownCapacity(size)
            buffer = buffer.copyOf(if (expected > size) minOf(expected, capacity) else capacity)
            buffer[size++] = next.toByte()
        } else {
            val n = read(buffer, size, minOf(buffer.size - size, READ_CHUNK))
            if (n < 0) break
            size += n
        }
        if (onProgress != null && expected > 0) onProgress(minOf(1f, size.toFloat() / expected))
        checkCancelled?.invoke()
    }
    return if (size == buffer.size) buffer else buffer.copyOf(size)
}

/**
 * The next capacity of a [readFully] buffer that holds [size] bytes and is full: twice as much, but
 * never past the largest array the VM allocates, where doubling would overflow `Int`.
 *
 * @throws OutOfMemoryError when [size] already is that largest array: the stream does not fit in one.
 */
internal fun grownCapacity(size: Int): Int {
    if (size >= MAX_ARRAY_SIZE) throw OutOfMemoryError("A stream longer than $MAX_ARRAY_SIZE bytes does not fit in one array")
    return if (size > MAX_ARRAY_SIZE / 2) MAX_ARRAY_SIZE else maxOf(size * 2, DEFAULT_BUFFER_SIZE)
}

// What `ArrayList` and `ByteArrayOutputStream` use: some VMs reserve header words in an array.
private const val MAX_ARRAY_SIZE = Int.MAX_VALUE - 8

fun ByteBuffer.clone() = ByteBuffer.allocate(this@clone.capacity()).apply {
    order(ByteOrder.nativeOrder())
    // Copy from the beginning
    this@clone.rewind()
    put(this@clone)
    this@clone.rewind()
    flip()
}

fun FloatBuffer.clone() = FloatBuffer.allocate(this@clone.capacity()).apply {
    // Copy from the beginning
    this@clone.rewind()
    put(this@clone)
    this@clone.rewind()
    flip()
}

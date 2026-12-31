package io.github.sceneview

import android.net.Uri
import android.provider.OpenableColumns
import io.github.sceneview.core.splat.SplatParseException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.fakes.RoboCursor
import org.robolectric.shadows.ShadowLog
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class SplatFileLoadTest {
    @get:Rule val folder = TemporaryFolder()

    private val point = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
        putFloat(1f).putFloat(-2f).putFloat(3f)
        putFloat(0.25f).putFloat(0.5f).putFloat(1f)
        putInt(0xff0000ff.toInt()).putInt(0x808080ff.toInt())
    }.array()

    @Test
    fun failureLogsOnlyThePathAndExceptionType() = runBlocking {
        val path = "https://example.invalid/scan.splat"
        val url = "$path#DEMO"
        assertNull(loadSplatCloudOrNull(url, load = { throw IOException("offline at $url") }))
        val log = ShadowLog.getLogsForTag("SceneView").single()
        assertEquals("rememberSplatCloud: cannot load $path: IOException", log.msg)
        assertNull(log.throwable)
    }

    @Test
    fun aTruncatedScanLogsTheParseReasonWithoutTheSignature() = runBlocking {
        val path = "https://example.invalid/scan.splat"
        assertNull(loadSplatCloudOrNull("$path?signature=DEMO#scan", load = {
            decodeSplatCloud(ByteArray(3), "scan.splat", Long.MAX_VALUE)
        }))
        val log = ShadowLog.getLogsForTag("SceneView").single()
        assertTrue(log.msg, log.msg.startsWith("rememberSplatCloud: cannot load $path: SPLAT: truncated record"))
        assertNull(log.throwable)
    }

    @Test
    fun fullPathAndFileUriBothKeepTheExtension() = runBlocking {
        val file = folder.newFile("my scan.SPLAT").apply { writeBytes(point) }
        for (path in listOf(file.absolutePath, Uri.fromFile(file).toString())) {
            val cloud = loadSplatCloud(RuntimeEnvironment.getApplication(), path)
            assertArrayEquals(floatArrayOf(1f, -2f, 3f), cloud.positions, 0f)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f), cloud.rotations, 0f)
        }
    }

    @Test
    fun hashesAreLiteralInLocalPathsAndDecodedDocumentNames() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = folder.newFile("scan #1.splat").apply { writeBytes(point) }
        for (path in listOf(file.absolutePath, Uri.fromFile(file).toString())) {
            assertEquals(1, loadSplatCloud(context, path).count)
        }
    }

    @Test
    fun allocationFailureInThePublicLoaderIsAParseError() {
        val context = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("content://documents.test/document/large.splat")
        val failure = OutOfMemoryError("simulated input allocation")
        shadowOf(context.contentResolver).registerInputStream(uri, object : java.io.InputStream() {
            override fun read(): Int = throw failure
        })
        val error = assertThrows(SplatParseException::class.java) {
            runBlocking { loadSplatCloud(context, uri.toString()) }
        }
        // runBlocking may hand over a copy of the exception, with the caller's stack trace.
        assertTrue("${error.cause}", error.cause is OutOfMemoryError)
        assertEquals(failure.message, error.cause?.message)
    }

    @Test
    fun aDocumentIdUsesTheDisplayNameFromTheProvider() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("content://documents.test/document/42")
        val resolver = shadowOf(context.contentResolver)
        resolver.setCursor(uri, RoboCursor().apply {
            setColumnNames(listOf(OpenableColumns.DISPLAY_NAME))
            setResults(arrayOf(arrayOf<Any>("shared #1.SpLaT")))
        })
        resolver.registerInputStream(uri, point.inputStream())
        assertEquals(1, loadSplatCloud(context, uri.toString()).count)
    }

    @Test
    fun aProviderWithoutANameCannotTurnArbitraryBytesIntoAScan() {
        val context = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("content://documents.test/document/43")
        shadowOf(context.contentResolver).registerInputStream(uri, point.inputStream())
        assertThrows(SplatParseException::class.java) {
            runBlocking { loadSplatCloud(context, uri.toString()) }
        }
    }
}

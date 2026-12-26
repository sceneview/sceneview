package io.github.sceneview.utils

import android.net.Uri
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Which source [FileLoader.readFileBuffer] reads a location from (Discussion #2571). */
@RunWith(RobolectricTestRunner::class)
class FileLoaderPathTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val bytes = byteArrayOf(1, 2, 3, 4, 5)

    private fun modelFile(): File = tempFolder.newFile("model.glb").apply { writeBytes(bytes) }

    @Test
    fun `a bare path with an encoded space still opens the file with a space`() {
        val file = tempFolder.newFile("My Model.glb").apply { writeBytes(bytes) }
        val encoded = file.absolutePath.replace("My Model", "My%20Model")
        assertArrayEquals(bytes, read(encoded))
        val literal = tempFolder.newFile("My%20Model.glb").apply { writeBytes(byteArrayOf(6)) }
        assertArrayEquals(literal.readBytes(), read(encoded))
    }

    @Test
    fun `a bare path with a query falls back to the file without it`() {
        val path = modelFile().absolutePath + "?v=2"
        assertArrayEquals(bytes, read(path))
        val literal = tempFolder.newFile("model.glb?v=2").apply { writeBytes(byteArrayOf(7)) }
        assertArrayEquals(literal.readBytes(), read(path))
    }

    @Test
    fun `URI delimiters in a bare file name are literal`() {
        for (name in listOf("room#1.glb", "room?.glb", "room%20.glb")) {
            val file = tempFolder.newFile(name).apply { writeBytes(bytes) }
            assertArrayEquals(bytes, read(file.absolutePath))
            assertArrayEquals(bytes, read(Uri.fromFile(file).toString()))
        }
    }

    private fun read(location: String): ByteArray {
        val buffer = FileLoader.readFileBuffer(context, location)!!
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    @Test
    fun `the android asset prefix works with or without a file scheme`() {
        val asset = "models/webp-texture.gltf"
        assertArrayEquals(read(asset), read("/android_asset/$asset"))
        assertArrayEquals(read(asset), read("file:///android_asset/$asset"))
    }

    @Test
    fun `a bare absolute path reads the file`() {
        assertArrayEquals(bytes, read(modelFile().absolutePath))
    }

    @Test
    fun `a file uri reads the file`() {
        assertArrayEquals(bytes, read(Uri.fromFile(modelFile()).toString()))
    }
}

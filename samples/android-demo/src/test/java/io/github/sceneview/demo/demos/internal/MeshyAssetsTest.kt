package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.internal.MeshyAssets.Downloading
import io.github.sceneview.demo.demos.internal.MeshyAssets.Failed
import io.github.sceneview.demo.demos.internal.MeshyAssets.Ready
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class MeshyAssetsTest {
    @get:Rule val cache = TemporaryFolder()

    @Test
    fun `first launch reports three downloads and a warm cache opens offline`() = runBlocking {
        val states = MeshyAssets.load({ cache.root }) { _, file -> writeGlb(file) }.toList()
        val ready = states.last() as Ready
        assertEquals(MeshyAssets.names, ready.files.map { it.name })
        assertEquals(listOf(Downloading(1, 3), Downloading(2, 3), Downloading(3, 3), ready), states)

        val offline = MeshyAssets.load({ cache.root }) { _, _ -> error("Unexpected download") }
        assertEquals(listOf(ready), offline.toList())
    }

    @Test
    fun `an interrupted download offers retry and resumes at the first missing model`() = runBlocking {
        val interrupted = MeshyAssets.load({ cache.root }) { _, file ->
            if (file.name == MeshyAssets.names[1]) throw IOException("Offline")
            writeGlb(file)
        }.toList()
        assertEquals(listOf(Downloading(1, 3), Downloading(2, 3), Failed), interrupted)

        val retry = MeshyAssets.load({ cache.root }) { _, file -> writeGlb(file) }.toList()
        val ready = retry.last() as Ready
        assertEquals(listOf(Downloading(2, 3), Downloading(3, 3), ready), retry)
    }

    @Test(expected = CancellationException::class)
    fun `leaving the demo cancels loading without offering retry`() {
        runBlocking {
            MeshyAssets.load({ cache.root }) { _, _ -> throw CancellationException() }.toList()
        }
    }

    private fun writeGlb(file: File) {
        // The cache checks the magic, version and little-endian file length.
        file.writeBytes(byteArrayOf(0x67, 0x6c, 0x54, 0x46, 2, 0, 0, 0, 20, 0, 0, 0) + ByteArray(8))
    }
}

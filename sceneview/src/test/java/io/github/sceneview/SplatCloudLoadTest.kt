package io.github.sceneview

import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * The boundary of `rememberSplatCloud(fileLocation)`: whatever reading or decoding the file
 * throws, the composition gets `null`, as the API documents. No heap is exhausted here: the
 * parser under test throws the error itself.
 */
class SplatCloudLoadTest {

    private val errors = mutableListOf<Throwable>()

    private fun load(
        read: suspend () -> ByteArray = { ByteArray(4) },
        parse: suspend (ByteArray) -> SplatCloud,
    ): SplatCloud? = runBlocking {
        loadSplatCloudOrNull("splats/scan.spz", { parse(read()) }) { _, cause -> errors += cause }
    }

    private fun oneSplat() = SplatCloud(
        count = 1,
        positions = FloatArray(3),
        scales = FloatArray(3) { 1f },
        rotations = floatArrayOf(0f, 0f, 0f, 1f),
        colors = FloatArray(3),
        opacities = FloatArray(1) { 1f },
    )

    @Test
    fun aParsedCloudIsReturned() {
        val cloud = oneSplat()
        assertSame(cloud, load { cloud })
        assertTrue(errors.isEmpty())
    }

    @Test
    fun outOfMemoryWhileParsingGivesNullInsteadOfThrowing() {
        val outOfMemory = OutOfMemoryError("Failed to allocate a 268435472 byte allocation")
        assertNull(load { throw outOfMemory })
        assertEquals(listOf<Throwable>(outOfMemory), errors)
    }

    @Test
    fun outOfMemoryWhileReadingGivesNullInsteadOfThrowing() {
        val outOfMemory = OutOfMemoryError()
        assertNull(load(read = { throw outOfMemory }) { oneSplat() })
        assertEquals(listOf<Throwable>(outOfMemory), errors)
    }

    @Test
    fun aParseFailureStillGivesNull() {
        assertNull(load { throw SplatParseException("SPZ: over the memory budget") })
        assertEquals(1, errors.size)
    }

    @Test
    fun cancellationIsNotSwallowed() {
        try {
            load { throw CancellationException("left the composition") }
            fail("the cancellation must propagate")
        } catch (expected: CancellationException) {
            assertTrue(errors.isEmpty())
        }
    }

    @Test
    fun spzOnlyNeedsRoomForDecodingInTheParserBudget() {
        // SPZ v2 with one point. Its 35 inflated bytes and 56 decoded bytes fit in 96 bytes,
        // even though the renderer's estimate of 128 bytes per point would reject it.
        val payload = "NGSP".encodeToByteArray() + byteArrayOf(2, 0, 0, 0, 1, 0, 0, 0) + ByteArray(4 + 19)
        val bytes = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(payload) }
        }.toByteArray()
        assertEquals(1, decodeSplatCloud(bytes, "scan.spz", maxMemory = bytes.size + 128L).count)
        assertThrows(SplatParseException::class.java) {
            decodeSplatCloud(bytes, "scan.spz", maxMemory = bytes.size + 120L)
        }
    }

    @Test
    fun uncompressedPlyIsNotSubjectToTheRawSplatRenderBudget() {
        val properties = "x y z f_dc_0 f_dc_1 f_dc_2 opacity scale_0 scale_1 scale_2 rot_0 rot_1 rot_2 rot_3"
        val header = "ply\nformat binary_little_endian 1.0\nelement vertex 1\n" +
            properties.split(' ').joinToString("") { "property float $it\n" } + "end_header\n"
        val bytes = header.encodeToByteArray() + ByteArray(56)
        assertEquals(1, decodeSplatCloud(bytes, "scan.ply", maxMemory = bytes.size + 128L).count)
    }

    @Test
    fun boundedRawInputLeavesRoomForTexturesAndSortEvenWithoutAContentLength() {
        // Keep the 32-byte input as well as the decoded cloud and renderer within 3/4 of 512.
        val bytes = ByteArray(2 * 32) { it.toByte() }
        assertTrue(bytes.contentEquals(bytes.inputStream().readRawSplatBytes(512)))
        val error = assertThrows(SplatParseException::class.java) {
            ByteArray(3 * 32).inputStream().readRawSplatBytes(512)
        }
        assertTrue("budget" in error.message.orEmpty())
    }

    @Test
    fun shortReadsAndAnInexactLengthHintPreserveEveryByte() {
        val bytes = ByteArray(32 * 1000) { it.toByte() }
        for (hint in listOf(0, 1, bytes.size, bytes.size + 1)) {
            val stream = object : ByteArrayInputStream(bytes) {
                override fun available() = hint
                override fun read(dst: ByteArray, offset: Int, length: Int): Int =
                    super.read(dst, offset, minOf(length, 17))
            }
            assertTrue(bytes.contentEquals(stream.readRawSplatBytes(1024L * 1024)))
        }
    }

    @Test
    fun occupiedHeapReducesTheRawSplatReadLimit() {
        val mib = 1L shl 20
        // 65 MiB used. 15 MiB free in the current heap plus 48 MiB of possible growth.
        val available = splatHeapHeadroom(maxMemory = 128 * mib, totalMemory = 80 * mib, freeMemory = 15 * mib)
        assertEquals(63 * mib, available)
        // The old limit admitted 786,432 points, requiring 24 MiB of input and 42 MiB of arrays.
        assertTrue(splatDecodeBudget(available, fileBytes = 24 * mib) < 42 * mib)
        assertEquals(0L, splatHeapHeadroom(128 * mib, 128 * mib, 0))
    }

    @Test
    fun theDecodeBudgetIsThreeQuartersOfTheHeapLeftAfterTheFile() {
        val mib = 1L shl 20
        assertEquals(180 * mib, splatDecodeBudget(availableHeap = 256 * mib, fileBytes = 16 * mib))
        assertEquals(12 * mib, splatDecodeBudget(availableHeap = 16 * mib, fileBytes = 0))
        // A file larger than the heap limit cannot leave a negative budget.
        assertEquals(0L, splatDecodeBudget(availableHeap = 16 * mib, fileBytes = 32 * mib))
    }
}

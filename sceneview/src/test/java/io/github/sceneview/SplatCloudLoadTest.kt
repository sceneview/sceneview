package io.github.sceneview

import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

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
        loadSplatCloudOrNull("splats/scan.spz", read, parse) { _, cause -> errors += cause }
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
    fun theDecodeBudgetIsThreeQuartersOfTheHeapLeftAfterTheFile() {
        val mib = 1L shl 20
        assertEquals(180 * mib, splatDecodeBudget(maxMemory = 256 * mib, fileBytes = 16 * mib))
        assertEquals(12 * mib, splatDecodeBudget(maxMemory = 16 * mib, fileBytes = 0))
        // A file larger than the heap limit cannot leave a negative budget.
        assertEquals(0L, splatDecodeBudget(maxMemory = 16 * mib, fileBytes = 32 * mib))
    }
}

package io.github.sceneview.demo.demos
import io.github.sceneview.demo.demos.internal.englishScanCopy


import io.github.sceneview.demo.demos.internal.ScanCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The photo limit changes nothing of a scan's geometry: once the coaching line has said so
 * ("still scanning"), the HUD keeps no lasting reminder of it that reads as a
 * fault for the rest of the scan. Every word the capture screen shows comes from [ScanCopy], so
 * the one notice is the only copy that names it, and it never says "limit".
 */
class ScanHudPhotoLimitTest {

    @Test
    fun `the one-time notice is the only copy that names the photos running out`() {
        val copy = englishScanCopy
        val naming = copy::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == String::class.java }
            .map { it.isAccessible = true; it.invoke(copy) as String }
            .filter { it.contains(LIMIT_WORDS, ignoreCase = true) }
        assertEquals(listOf(englishScanCopy.FULL), naming)
        assertFalse(englishScanCopy.FULL.contains("limit", ignoreCase = true))
    }

    private companion object {
        const val LIMIT_WORDS = "photos taken"
    }
}

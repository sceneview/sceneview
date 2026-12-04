package io.github.sceneview.demo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QaCleanHomeFrameTest {
    @Test fun `release ignores the extra regardless of its value`() {
        assertFalse(resolveQaCleanHomeFrame(requested = true, debugBuild = false))
        assertFalse(resolveQaCleanHomeFrame(requested = false, debugBuild = false))
    }

    @Test fun `debug requires an explicit true on the latest intent`() {
        assertTrue(resolveQaCleanHomeFrame(requested = true, debugBuild = true))
        assertFalse(resolveQaCleanHomeFrame(requested = false, debugBuild = true))
    }
}

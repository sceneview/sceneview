package io.github.sceneview.demo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailOnceAfterUpdatedFramesTest {

    @Test
    fun `fails once after the requested number of updated frames`() {
        val countdown = FailOnceAfterUpdatedFrames(targetFrames = 3)

        repeat(3) {
            assertFalse(countdown.shouldFailNow())
            countdown.onFrameUpdated()
        }
        assertTrue(countdown.shouldFailNow())

        repeat(3) {
            assertFalse(countdown.shouldFailNow())
            countdown.onFrameUpdated()
        }
    }

    @Test
    fun `zero frames fails before the first update and is still consumed once`() {
        val countdown = FailOnceAfterUpdatedFrames(targetFrames = 0)

        assertTrue(countdown.shouldFailNow())
        assertFalse(countdown.shouldFailNow())
    }
}

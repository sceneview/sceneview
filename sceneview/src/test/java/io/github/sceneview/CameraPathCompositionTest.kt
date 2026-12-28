@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraPoseKeyframe
import io.github.sceneview.camera.CameraPosePath
import io.github.sceneview.math.Position
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CameraPathCompositionTest {
    private fun path(z: Float = 2f) =
        CameraPosePath.travelling(CameraPose(Position(z = z)), distance = 4f, durationSeconds = 2f)

    @Test
    fun aSeekOrANewPoseWakesTheParkedSceneWithoutAnyReaderInTheUi() = runTest {
        val gate = FrameRateGate(settleDurationNanos = 0)
        val player = CameraPathPlayer(path())
        var attached by mutableStateOf<CameraPathPlayer?>(player)
        val composition = HeadlessComposition(this) { CameraPathEffect(gate, attached) }

        fun settle() {
            assertTrue(gate.isDirty)
            repeat(SETTLE_MIN_PRESENTED_FRAMES) {
                val now = it.toLong()
                assertTrue(gate.shouldRender(false, now))
                gate.didRender(now)
            }
            composition.frame()
            assertTrue(gate.isSettled)
        }

        try {
            settle()
            player.seekTo(1f)
            composition.frame()
            settle()
            assertEquals(2f, player.sceneFrame(0).position.x, 1e-4f)
            player.timeline = path(3f)
            composition.frame()
            settle()
            assertEquals(3f, player.sceneFrame(1).position.z, 1e-4f)
            player.timeline = path(3f)
            composition.frame()
            assertTrue("identical pose does not redraw", gate.isSettled)
            attached = null
            composition.frame()
            settle()
            player.seekTo(0f)
            composition.frame()
            assertTrue("detached player no longer wakes this scene", gate.isSettled)
        } finally {
            composition.dispose()
        }
    }

    @Test
    fun theClockSkipsTimeAwayAndParksAtZeroSpeedAndAtTheEnd() = runTest {
        val player = CameraPathPlayer(path())
        var attached by mutableStateOf<CameraPathPlayer?>(player)
        val gate = FrameRateGate()
        val composition = HeadlessComposition(this) { CameraPathEffect(gate, attached) }
        try {
            assertFalse(player.needsFrames)
            player.play()
            assertTrue(player.needsFrames)
            player.sceneFrame(0)
            player.sceneFrame(500_000_000L)
            assertEquals(0.5f, player.seconds, 0f)
            player.speed = 0f
            assertFalse(player.needsFrames)
            player.sceneFrame(1_000_000_000L)
            player.speed = 1f
            player.sceneFrame(9_000_000_000L)
            assertEquals(0.5f, player.seconds, 0f)
            attached = null
            composition.frame()
            attached = player
            composition.frame()
            player.sceneFrame(19_000_000_000L)
            assertEquals(0.5f, player.seconds, 0f)
            assertEquals(player.timeline.poseAt(2f), player.sceneFrame(21_000_000_000L))
            assertFalse(player.needsFrames)
            player.play()
            player.sceneFrame(22_000_000_000L)
            assertTrue(player.needsFrames)
            assertEquals(0f, player.seconds, 0f)
        } finally {
            composition.dispose()
        }
    }

    @Test
    fun aSinglePoseCanNeitherPinTheLoopNorLeaveAOneShotPlaying() {
        val still = CameraPosePath(listOf(CameraPoseKeyframe(CameraPose(), 0f)))
        val player = CameraPathPlayer(still, loop = true)
        player.play()
        assertFalse(player.needsFrames)
        player.loop = false
        player.sceneFrame(0L)
        player.sceneFrame(1L)
        assertFalse(player.isPlaying)
        assertFalse(player.needsFrames)
    }
}

@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.render

import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.romainguy.kotlin.math.length
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraPosePath
import io.github.sceneview.gesture.cameraAnimationsEnabled
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraPathRenderTest {
    private data class Frame(val eye: Position, val secondCamera: Boolean)
    private val frames = LinkedBlockingQueue<Frame>()

    @Test
    fun aPausedSeekWakesTheViewAndDetachingGivesTheOrbitBack() {
        val path = CameraPosePath.travelling(CameraPose(Position(z = 3f)), 1f, 1f)
        val player = CameraPathPlayer(path)
        var attached by mutableStateOf<CameraPathPlayer?>(player)
        var replace by mutableStateOf(false)
        StageScreen(dark = false).use { screen ->
            screen.show {
                val engine = rememberEngine()
                val original = rememberCameraNode(engine)
                val replacement = rememberCameraNode(engine)
                val second = replace
                val camera = if (second) replacement else original
                SceneView(
                    Modifier.fillMaxSize(),
                    engine = engine,
                    cameraNode = camera,
                    cameraPath = attached,
                    stage = SceneStage.Studio,
                    autoFitContent = true,
                    onFrame = { frames.add(Frame(camera.worldPosition, second)) },
                ) {
                    SphereNode(radius = 0.3f)
                }
            }

            val start = path.poseAt(0f).position
            expectStill { !it.secondCamera && it.eye == start }
            change { player.seekTo(0.5f) }
            val middle = path.poseAt(0.5f).position
            expectStill { it.eye == middle }
            change { replace = true }
            expectStill { it.secondCamera && it.eye == middle }
            screen.swipe()
            expectStill { it.eye == middle }

            change { player.play() }
            val end = path.poseAt(1f).position
            expectStill { it.eye == end }
            change { attached = null }
            val returning = mutableListOf<Position>()
            val orbit = expectStill(returning) { length(it.eye - end) > 0.1f }
            if (cameraAnimationsEnabled()) {
                assertTrue("the first framing cut directly from the path", returning.any {
                    length(it - end) > 0.01f && length(it - orbit.eye) > 0.01f
                })
            }
            screen.swipe()
            expectStill { length(it.eye - orbit.eye) > 0.05f }
        }
    }

    @Test
    fun anIntroHandsTheSameOrbitBackAtTheEnd() {
        val path = CameraPosePath.travelling(CameraPose(Position(z = 3f)), 1f, 0.5f)
        val player = CameraPathPlayer(path)
        var intro by mutableStateOf(false)
        StageScreen(dark = false).use { screen ->
            screen.show {
                val engine = rememberEngine()
                val camera = rememberCameraNode(engine)
                SceneView(
                    Modifier.fillMaxSize(), engine = engine, cameraNode = camera,
                    stage = SceneStage.Studio,
                    cameraPath = if (intro) player.takeUnless { it.isFinished } else null,
                    onFrame = { frames.add(Frame(camera.worldPosition, false)) },
                ) { SphereNode(radius = 0.3f) }
            }
            val home = expectStill { true }.eye
            screen.swipe()
            val away = expectStill { length(it.eye - home) > 0.05f }.eye
            change { intro = true }
            expectStill { it.eye == path.poseAt(0f).position }
            change { player.play() }
            expectStill { player.isFinished && length(it.eye - away) < 0.001f }
        }
    }

    private fun change(action: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            frames.clear()
            action()
        }
    }

    /** At least one new presentation followed by silence, even with an onFrame observer. */
    private fun expectStill(trace: MutableList<Position>? = null, matches: (Frame) -> Boolean): Frame {
        val until = SystemClock.uptimeMillis() + 30_000L
        var last: Frame? = null
        while (SystemClock.uptimeMillis() < until) {
            val next = frames.poll(1, TimeUnit.SECONDS)
            if (next != null) {
                trace?.add(next.eye)
                last = next
            } else if (last != null && matches(last)) return last
        }
        error("The scene never parked at the expected pose. Last frame: $last")
    }
}

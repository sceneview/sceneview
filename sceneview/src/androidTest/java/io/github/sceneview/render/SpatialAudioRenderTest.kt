package io.github.sceneview.render

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.LocalAudioEngine
import io.github.sceneview.SceneView
import io.github.sceneview.audio.AudioListenerTarget
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.CameraNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpatialAudioRenderTest {
    @Test
    fun theListenerTurnsWithTheCameraAndMovesToItsReplacementWithoutAnAppFrameCallback() {
        val poses = LinkedBlockingQueue<Pair<Position, Position>>()
        val ears = object : AudioListenerTarget {
            override fun updateFromListener(listenerPosition: Position, listenerRight: Position) {
                poses.add(listenerPosition to listenerRight)
            }
        }
        var replace by mutableStateOf(false)
        lateinit var first: CameraNode
        StageScreen(dark = false).use { screen ->
            screen.show {
                val engine = rememberEngine()
                first = rememberCameraNode(engine) { position = Position(z = 2f) }
                val second = rememberCameraNode(engine) { position = Position(x = 3f) }
                SceneView(
                    Modifier.fillMaxSize(), engine = engine, cameraManipulator = null,
                    cameraNode = if (replace) second else first,
                ) {
                    Node {
                        val audio = checkNotNull(LocalAudioEngine.current)
                        DisposableEffect(audio) {
                            audio.register(ears)
                            onDispose { audio.unregister(ears) }
                        }
                    }
                }
            }
            fun next() = checkNotNull(poses.poll(30, TimeUnit.SECONDS)) { "No listener update" }
            assertEquals(Position(z = 2f), next().first)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                poses.clear()
                first.rotation = Rotation(y = 180f)
            }
            assertTrue(next().second.x < -0.99f)
            replace = true
            assertEquals(Position(x = 3f), next().first)
        }
    }
}

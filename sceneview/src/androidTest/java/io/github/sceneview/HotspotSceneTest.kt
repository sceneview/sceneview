package io.github.sceneview

import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Real glTF, projection, surface and input. Only the front of the cube has a button. */
@RunWith(AndroidJUnit4::class)
class HotspotSceneTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aButtonAddedAtRestFollowsTheMeshAndLeavesWithItsFace() {
        val frames = AtomicInteger()
        val lastFrame = AtomicLong()
        val taps = AtomicInteger()
        val notes = mutableListOf<Boolean>()
        var annotate by mutableStateOf(false)
        var yaw by mutableStateOf(0f)
        val cube = AtomicReference<ModelNode>()
        val assets = InstrumentationRegistry.getInstrumentation().context
        compose.setContent {
            val engine = rememberEngine()
            val loader = rememberModelLoader(engine, assets)
            SceneView(
                Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = loader,
                autoCenterContent = false,
                cameraManipulator = null,
                cameraNode = rememberCameraNode(engine) { position = Position(z = 3f) },
                onFrame = {
                    frames.incrementAndGet()
                    lastFrame.set(SystemClock.uptimeMillis())
                },
            ) {
                rememberModelInstance(modelLoader, "unit_cube_1m.glb")?.let { model ->
                    ModelNode(
                        modelInstance = model,
                        centerOrigin = Position(),
                        rotation = Rotation(y = yaw),
                        apply = { cube.set(this) },
                        onPartTap = { taps.incrementAndGet() },
                    ) {
                        // Typed by hand, 2 mm under the face.
                        if (annotate) Hotspot(
                            Position(0f, 0.5f, 0.498f), "Front", number = 1, part = "unit_cube_1m",
                        ) { notes += it }
                    }
                }
            }
        }
        // Let the surface, model uploads and the on-demand gate's settling frames finish.
        compose.waitUntil(30_000) {
            frames.get() > 0 && cube.get() != null && SystemClock.uptimeMillis() - lastFrame.get() > 250
        }
        compose.waitForIdle()
        val parked = frames.get()
        compose.runOnIdle { annotate = true }
        val front = compose.onNodeWithContentDescription("1. Front")
        fun hasButton() = compose.onAllNodesWithContentDescription("1. Front").fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(10_000) { hasButton() }
        val before = front.fetchSemanticsNode().boundsInRoot
        front.performTouchInput { click() }
        compose.onNodeWithText("Front").assertExists()
        assertEquals(parked, frames.get())
        assertEquals("The button consumed the tap", 0, taps.get())

        // Move only the animated sub-node, just as a glTF channel would.
        compose.runOnIdle { cube.get().renderableNodes.single().position = Position(x = 0.15f, z = 0.3f) }
        compose.waitUntil(10_000) { frames.get() > parked }
        assertTrue(front.fetchSemanticsNode().boundsInRoot.center.x > before.center.x)
        front.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        compose.runOnIdle { yaw = 180f }
        compose.waitUntil(10_000) { !hasButton() }
        compose.onNodeWithText("Front").assertDoesNotExist()
        compose.onRoot().performTouchInput { click() }
        compose.waitUntil(10_000) { taps.get() == 1 }
        // The note was out of sight, not closed.
        compose.runOnIdle { yaw = 0f }
        compose.waitUntil(10_000) { hasButton() }
        compose.onNodeWithText("Front").assertExists()
        compose.runOnIdle { assertEquals(listOf(true), notes) }
        compose.runOnIdle { annotate = false }
        compose.onNodeWithText("Front").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(true, false), notes) }
        assertEquals("Only the tap on the back reached onPartTap", 1, taps.get())
    }
}

package io.github.sceneview

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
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
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Real glTF, projection, surface and input. Only the front of the cube has a button. */
@RunWith(AndroidJUnit4::class)
class HotspotSceneTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aButtonAddedAtRestFollowsTheMeshAndLeavesWithItsFace() = checkButton(SurfaceType.Surface)

    @Test
    fun aTextureButtonWaitsForTheBufferEvenAfterRenderingStops() = checkButton(SurfaceType.TextureSurface)

    private fun checkButton(surface: SurfaceType) {
        val frames = AtomicInteger()
        val gate = AtomicReference<FrameRateGate>()
        val root = AtomicReference<ViewGroup>()
        val taps = AtomicInteger()
        val notes = mutableListOf<Boolean>()
        var annotate by mutableStateOf(false)
        var yaw by mutableStateOf(0f)
        val cube = AtomicReference<ModelNode>()
        val assets = InstrumentationRegistry.getInstrumentation().context
        compose.setContent {
            root.set(LocalView.current.rootView as ViewGroup)
            val engine = rememberEngine()
            val loader = rememberModelLoader(engine, assets)
            SceneView(
                Modifier.fillMaxSize(),
                surfaceType = surface,
                engine = engine,
                modelLoader = loader,
                autoCenterContent = false,
                cameraManipulator = null,
                cameraNode = rememberCameraNode(engine) { position = Position(z = 3f) },
                onFrame = { frames.incrementAndGet() },
            ) {
                gate.set(checkNotNull(LocalFrameRateGate.current))
                ModelNode(
                    "unit_cube_1m.glb",
                    centerOrigin = Position(),
                    rotation = Rotation(y = yaw),
                    onPartTap = { hit ->
                        assertEquals(cube.get(), hit.part.node)
                        taps.incrementAndGet()
                    },
                    apply = { cube.set(this) },
                ) {
                    // Typed by hand, 2 mm under the face.
                    if (annotate) Hotspot(
                        Position(0f, 0.5f, 0.498f), "Front", number = 1, part = "unit_cube_1m",
                        onOpenChange = { notes += it },
                    )
                }
            }
        }
        // A slow frame can look just like a parked scene. Ask the gate directly.
        compose.waitUntil(30_000) {
            frames.get() > 0 && cube.get() != null && compose.runOnUiThread { gate.get().isSettled }
        }
        compose.waitForIdle()
        compose.runOnIdle { annotate = true }
        val front = compose.onNodeWithContentDescription("1. Front")
        fun hasButton() = compose.onAllNodesWithContentDescription("1. Front").fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(30_000) { hasButton() && compose.runOnUiThread { gate.get().isSettled } }
        val parked = frames.get()
        val before = front.fetchSemanticsNode().boundsInRoot
        front.performTouchInput { click() }
        compose.onNodeWithText("Front").assertExists()
        assertEquals(parked, frames.get())
        assertEquals("The button consumed the tap", 0, taps.get())

        // Hold only the notification, not the render thread. No timing assumption about the GPU.
        val updates = AtomicInteger()
        val texture = compose.runOnIdle {
            if (surface == SurfaceType.TextureSurface) root.get().descendants.filterIsInstance<TextureView>().single()
            else null
        }
        val listener = compose.runOnIdle { texture?.surfaceTextureListener }
        try {
            compose.runOnIdle {
                if (texture != null) {
                    texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener by checkNotNull(listener) {
                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) { updates.incrementAndGet() }
                    }
                }
                // Move only the animated sub-node, just as a glTF channel would.
                cube.get().renderableNodes.single().position = Position(x = 0.15f, z = 0.3f)
            }
            if (texture != null) {
                compose.waitUntil(30_000) {
                    frames.get() > parked && updates.get() > 0 && compose.runOnUiThread { gate.get().isSettled }
                }
                assertEquals(before.center, front.fetchSemanticsNode().boundsInRoot.center)
            }
        } finally {
            if (texture != null) compose.runOnIdle {
                texture.surfaceTextureListener = listener
                listener?.onSurfaceTextureUpdated(checkNotNull(texture.surfaceTexture))
            }
        }
        compose.waitUntil(10_000) { front.fetchSemanticsNode().boundsInRoot.center.x > before.center.x }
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

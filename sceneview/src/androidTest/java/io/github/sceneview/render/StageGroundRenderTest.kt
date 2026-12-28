package io.github.sceneview.render

import android.graphics.Color
import android.os.Looper
import androidx.compose.runtime.BroadcastFrameClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import io.github.sceneview.StageGround
import io.github.sceneview.StageShadowLook
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.TorusNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The marker from the model-parts recipe. Only the ground quads go into the visible scene,
 * so the camera directly above can measure even the shadow under the ring itself.
 */
@RunWith(AndroidJUnit4::class)
class StageGroundRenderTest {
    @Test
    fun aRestingRingHasAnOpenCentreFromTheFirstFrame() = withMarker(dark = false) {
        ring.position = Position(y = 0.006f)
        val frames = listOf(frame()) + settle()
        assertTrue("no contact under the rim $frames", bare.rim - frames.last().rim > 40)
        assertTrue("spot inside the ring $frames", frames.all { bare.middle - it.middle < 20 })
        assertTrue("wrong shape during fade $frames", frames.all { it.middle >= it.rim - 2 })
    }

    @Test
    fun aRaisedMarkerNeverClaimsContactOnLight() = landing(dark = false)

    @Test
    fun aRaisedMarkerNeverClaimsContactOnDark() = landing(dark = true)

    private fun landing(dark: Boolean) = withMarker(dark) {
        ring.position = Position(y = 0.406f)
        // No suspension since launch. Even a slow software GPU returns the first frame.
        val first = frame()
        assertTrue("bare $bare, first $first", abs(first.middle - bare.middle) <= 2 &&
            abs(first.rim - bare.rim) <= 2)
        val raised = settle()
        assertTrue("spot under the raised marker $raised", raised.all { abs(it.middle - bare.middle) <= 8 })
        if (!dark) assertTrue("missing veil $raised", bare.rim - raised.last().rim in 3..35)

        ring.position = Position(y = 0.006f)
        val landing = listOf(frame()) + settle(turning = true)
        val rest = landing.last()
        assertTrue("no ring on the floor $landing", rest.middle - rest.rim > 8)
        assertTrue("no intermediate frame $landing", landing.any {
            it.rim in (rest.rim + 2)..(landing.first().rim - 2)
        })
        assertTrue("brightness reversed $landing", landing.zipWithNext().all { (a, b) ->
            b.rim <= a.rim + 2
        })

        // Lift the captured silhouette before any new bake can run.
        ring.position = Position(y = 0.406f)
        val lifted = frame()
        assertTrue("stale contact $rest -> $lifted", bare.rim - lifted.rim <= 9)
    }

    @Test
    fun anOpaqueRingReplacesTheEllipseOfAFailedTransparentCapture() = withMarker(dark = false) {
        ring.materialInstance = materials.createColorInstance(colorOf(rgb = 1f, a = 0.3f))
        ring.position = Position(y = 0.006f)
        frame()
        val ellipse = settle().last()
        assertTrue("no fallback $ellipse", bare.middle - ellipse.middle > 40)
        ring.position = Position(y = 0.406f)
        assertTrue("dark ellipse in the air", bare.middle - frame().middle <= 8)

        ring.position = Position(y = 0.006f)
        ring.materialInstance = materials.createColorInstance(colorOf(rgb = 1f))
        val retry = listOf(frame()) + settle()
        assertTrue("ellipse did not give way to a ring $retry", retry.last().middle - retry.last().rim > 40)
        assertTrue("flash during crossfade $retry", retry.zipWithNext().all { (a, b) ->
            b.middle >= a.middle - 2 && b.rim <= a.rim + 2
        })
    }

    private data class Floor(val middle: Int, val rim: Int)

    private fun withMarker(dark: Boolean, verify: suspend Marker.() -> Unit) {
        check(Looper.myLooper() != Looper.getMainLooper())
        val clock = BroadcastFrameClock()
        runBlocking(Dispatchers.Main + clock) {
            val marker = Marker(dark, clock)
            val job = launch { marker.ground.keepSilhouettes() }
            try {
                marker.verify()
            } finally {
                job.cancelAndJoin()
                marker.destroy()
            }
        }
    }

    private class Marker(dark: Boolean, private val clock: BroadcastFrameClock) {
        private val engine = harness.engine
        val materials = MaterialLoader(engine, InstrumentationRegistry.getInstrumentation().targetContext)
        private val camera = engine.entityManager.create()
        val bare: Floor

        init {
            harness.view.camera = engine.createCamera(camera).apply {
                setProjection(Camera.Projection.ORTHO, -0.128, 0.128, -0.128, 0.128, 0.1, 10.0)
                lookAt(0.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0)
            }
            val grey = if (dark) 0.12 else 1.0
            harness.view.isPostProcessingEnabled = false
            harness.renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = doubleArrayOf(grey, grey, grey, 1.0)
            }
            bare = read()
        }

        val ring = TorusNode(
            engine, majorRadius = 0.045f, minorRadius = 0.006f,
            materialInstance = materials.createColorInstance(colorOf(rgb = 1f)),
        )
        // Off camera. Its bottom defines the floor at zero, even when the ring moves.
        private val foot = CubeNode(engine, size = Size(0.02f)).apply {
            position = Position(0.3f, 0.01f, 0f)
        }
        private val content = listOf(ring, foot)
        private var requested = false
        private var nanos = 0L
        val ground = StageGround(
            engine, materials, textureProgress = { 1f }, dark = dark,
            addNode = { harness.scene.addEntity(it.entity) },
            removeNode = { harness.scene.remove(it.entity) },
            requestRender = { requested = true },
        )

        private fun read(): Floor {
            val image = harness.capturePixels()
            // 2 mm per pixel. The tube runs through x = 86.5.
            fun green(x: Int) = Color.green(image.getPixel(x, 64))
            return Floor(green(64), green(86))
        }

        fun frame(): Floor {
            requested = false
            ground.follow(content)
            return read()
        }

        suspend fun settle(turning: Boolean = false): List<Floor> = withTimeout(60_000) {
            val frames = mutableListOf<Floor>()
            do {
                delay(25)
                // Control fade time independently of shader compilation and GPU speed.
                nanos += StageShadowLook.fadeNanos / 4
                clock.sendFrame(nanos)
                yield()
                if (turning) ring.rotation = Rotation(y = frames.size * 3f)
                if (requested || turning) frames += frame() else engine.flushAndWait()
            } while (!ground.settled)
            frames += frame()
            frames
        }

        fun destroy() {
            ground.destroy()
            ring.destroy()
            foot.destroy()
            materials.destroy()
            engine.destroyCameraComponent(camera)
            engine.entityManager.destroy(camera)
        }
    }

    companion object {
        private lateinit var harness: RenderTestHarness

        @JvmStatic
        @BeforeClass
        fun setup() {
            RenderTestCapabilities.assumeGpuReadbackAvailable()
            harness = RenderTestHarness(128, 128)
        }

        @JvmStatic
        @AfterClass
        fun teardown() {
            if (::harness.isInitialized) harness.destroy()
        }
    }
}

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
    fun aRestingRingCastsAShadowFromTheFirstFrameOnLight() = resting(dark = false)

    @Test
    fun aRestingRingCastsAShadowFromTheFirstFrameOnDark() = resting(dark = true)

    private fun resting(dark: Boolean) = withMarker(dark) {
        ring.position = Position(y = 0.006f)
        // No suspension before readback, even if the first draw takes longer than the wait.
        val first = frame()
        assertTrue("no first shadow $bare -> $first", bare.middle - first.middle > if (dark) 8 else 40)
        assertTrue("no shade under the rim $bare -> $first", bare.rim - first.rim > if (dark) 3 else 15)
        val frames = listOf(first) + settle()
        val rest = frames.last()
        assertTrue("no contact under the rim $frames", bare.rim - rest.rim > if (dark) 8 else 40)
        assertTrue("spot left inside the ring $frames", bare.middle - rest.middle < 20 && rest.middle > rest.rim + 8)
        assertTrue("no intermediate frame $frames", frames.any { it.middle in (first.middle + 2)..(rest.middle - 2) })
        assertNoFlash(frames)
    }

    @Test
    fun aRaisedMarkerNeverClaimsContactOnLight() = landing(dark = false)

    @Test
    fun aRaisedMarkerNeverClaimsContactOnDark() = landing(dark = true)

    private fun landing(dark: Boolean) = withMarker(dark) {
        ring.position = Position(y = 0.406f)
        val first = frame()
        assertTrue("bare $bare, first $first", abs(first.middle - bare.middle) <= 8 &&
            abs(first.rim - bare.rim) <= 8)
        val raised = listOf(first) + settle()
        assertTrue("spot under the raised marker $raised", raised.all { abs(it.middle - bare.middle) <= 8 })
        if (!dark) assertTrue("missing veil $raised", bare.rim - raised.last().rim in 3..35)
        assertNoFlash(raised)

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
        assertNoFlash(landing)

        // Lift the captured silhouette before any new bake can run.
        ring.position = Position(y = 0.406f)
        val lifted = frame()
        assertTrue("stale contact $rest -> $lifted", bare.rim - lifted.rim <= 9)
    }

    @Test
    fun changingTheColorKeepsTheSameShadowOnEveryFrame() = withMarker(dark = false) {
        ring.position = Position(y = 0.006f)
        frame()
        settle()
        // The ring has stopped at a new angle. Its world box is wider than at capture.
        ring.rotation = Rotation(y = 45f)
        val before = frame()
        assertTrue("no ring before the swap $before", before.middle - before.rim > 40)

        ring.materialInstance = materials.createColorInstance(colorOf(rgb = 0.2f))
        val first = frame()
        assertTrue("no new capture pending", !ground.settled)
        val frames = listOf(first) + settle()
        assertTrue("shadow changed with the color $before -> $frames", frames.all {
            abs(it.middle - before.middle) <= 2 && abs(it.rim - before.rim) <= 2
        })
    }

    @Test
    fun replacingTheMaterialAfterFailureOrSuccessUpdatesTheShadow() = withMarker(dark = false) {
        val transparent = materials.createColorInstance(colorOf(rgb = 1f, a = 0.3f))
        ring.materialInstance = transparent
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

        ring.materialInstance = transparent
        assertTrue("lost the ring before capture", abs(frame().middle - retry.last().middle) <= 2)
        assertTrue("stale capture after replacement", abs(settle().last().middle - ellipse.middle) <= 2)
    }

    @Test
    fun changingTheThemeKeepsTheRingOpen() = withMarker(dark = false) {
        ring.position = Position(y = 0.006f)
        frame()
        val before = settle().last()
        // Keep the clear color fixed to isolate the change in shading.
        ground.dark = true
        val frames = listOf(frame()) + settle()
        assertTrue("lost the silhouette $frames", frames.all { it.middle - it.rim > 40 })
        assertTrue("still using light shading $frames", before.rim - frames.last().rim > 20)
        assertNoFlash(frames)
    }

    private data class Floor(val middle: Int, val rim: Int, val glow: Int)

    private fun assertNoFlash(frames: List<Floor>) {
        for (sample in listOf(Floor::middle, Floor::rim, Floor::glow)) {
            val a = sample(frames.first())
            val b = sample(frames.last())
            val range = (minOf(a, b) - 2)..(maxOf(a, b) + 2)
            assertTrue("brightness overshoot $frames", frames.all { sample(it) in range })
        }
    }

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
            val gray = if (dark) 0.12 else 1.0
            harness.view.isPostProcessingEnabled = false
            harness.renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = doubleArrayOf(gray, gray, gray, 1.0)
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
            // 2 mm per pixel. The tube runs through x = 86.5. Sample the glow beyond it too.
            fun green(x: Int) = Color.green(image.getPixel(x, 64))
            return Floor(green(64), green(86), green(103))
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

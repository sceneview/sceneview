package io.github.sceneview

import com.google.android.filament.View.AmbientOcclusionOptions
import io.github.sceneview.utils.GlRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalSceneViewApi::class)
class AdaptiveQualityTest {
    private val full = AdaptiveSavings()
    private val reduced = AdaptiveSavings(0.67f)
    private val minimum = AdaptiveSavings(0.5f)

    /** Use the real gate, cap and settle debt. The clock stands in for Choreographer. */
    private inner class Scene(
        hz: Int = 90,
        val policy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
        held: AdaptiveSavings? = null,
    ) {
        val gate = FrameRateGate()
        val dispatch = SceneFrameDispatch()
        val period = vsyncPeriodNanos(hz.toFloat())
        val changes = mutableListOf<AdaptiveSavings>()
        val adaptive = AdaptiveQuality(policy.maxFps, changes::add, held)
        var shown = full
        var now = 0L
        var last = 0L

        init {
            repeat(hz * 2) { tick() }
        }

        fun tick(
            down: Boolean = false,
            loading: Boolean = false,
            accepted: Boolean = true,
            otherActivity: Boolean = false,
            elapsed: Long = period,
        ): Boolean {
            now += elapsed
            if (!shouldPresentFrame(policy, now, last, period) {
                gate.shouldRender(down || loading || otherActivity, now)
            }) return false
            adaptive.beforeFrame(down, loading, gate.hasPresented, period, dispatch)
            if (!accepted) return false
            shown = changes.lastOrNull() ?: full
            last = now
            gate.didRender(now)
            adaptive.presented(now)
            return true
        }

        /** Each frame takes [vsyncs] ticks. The next one may be the first after release. */
        fun swipe(vsyncs: Int, frames: Int): AdaptiveSavings {
            gate.requestRender()
            check(tick(down = true, elapsed = 1_000_000_000))
            val first = shown
            repeat(frames) { i ->
                val down = i < frames - 1
                if (!down) gate.requestRender() // UP or CANCEL
                repeat(vsyncs - 1) { tick(down, accepted = false) }
                check(tick(down))
                if (down) assertEquals("Changed under the finger", first, shown)
            }
            if (first.resolutionScale < 1f) {
                assertTrue(shown.resolutionScale > first.resolutionScale && shown.resolutionScale < 1f)
            }
            check(tick(elapsed = maxOf(600_000_000L, 1_000_000_000L / (policy.maxFps ?: 30))))
            assertEquals(full, shown)
            if (policy is FrameRatePolicy.OnDemand) assertTrue(gate.isSettled)
            return first
        }
    }

    @Test
    fun `three short drags start at the learned quality and settle sharp`() = with(Scene()) {
        // Synthetic 90 Hz display. No assumption that these savings will occur on hardware.
        assertEquals(full, swipe(18, 2)) // 400 ms for two frames, 5 fps.
        assertEquals(reduced, swipe(6, 4))
        assertEquals(minimum, swipe(3, 6))
        assertEquals(minimum, swipe(3, 6))
    }

    @Test
    fun `a single frame in each of two swipes can lighten the third`() = with(Scene()) {
        assertEquals(full, swipe(18, 1))
        assertEquals(full, swipe(18, 1))
        assertEquals(reduced, swipe(3, 1))
    }

    @Test
    fun `a useful reduction stays in place even if it makes the drag fast`() = with(Scene(60)) {
        assertEquals(full, swipe(4, 3))
        repeat(8) { assertEquals(reduced, swipe(1, 4)) }
    }

    @Test
    fun `two slow frames count even after a fast first interval`() = with(Scene(60)) {
        tick(down = true)
        tick(down = true)
        tick(down = true, elapsed = 90_000_000)
        tick(elapsed = 90_000_000)
        assertEquals(reduced, swipe(2, 4))
    }

    @Test
    fun `rejected frames do not spend the two steps back to sharp`() = with(Scene(held = minimum)) {
        tick(down = true)
        gate.requestRender()
        repeat(5) { tick(accepted = false, elapsed = 200_000_000) }
        assertFalse(gate.isSettled)
        assertEquals(minimum, shown)
        tick()
        assertEquals(0.75f, shown.resolutionScale, 0f)
        tick(accepted = false)
        assertFalse(gate.isSettled)
        tick()
        assertEquals(full, shown)
        assertTrue(gate.isSettled)
    }

    @Test
    fun `a slow first frame and a long pause cannot make a fast scene blurry`() = with(Scene()) {
        swipe(18, 1)
        repeat(5) { assertEquals(full, swipe(3, 6)) }
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `a cap between display modes is not evidence that the scene is slow`() {
        for (policy in listOf(FrameRatePolicy.OnDemand(24), FrameRatePolicy.Continuous(24))) {
            with(Scene(60, policy)) {
                repeat(5) { assertEquals(full, swipe(3, 5)) } // 24 fps rounds to 20 on this panel.
                assertTrue(changes.isEmpty())
            }
        }
        for (hz in listOf(60, 90, 120)) with(Scene(hz)) {
            repeat(3) { assertEquals(full, swipe(hz / 30, 8)) }
        }
    }

    @Test
    fun `neither a running path nor a stage requesting shadow frames trains or lowers quality`() {
        for (policy in listOf(FrameRatePolicy.OnDemand(), FrameRatePolicy.Continuous())) with(Scene(policy = policy)) {
            repeat(30) {
                gate.requestRender()
                tick(otherActivity = it % 2 == 0, elapsed = 180_000_000)
            }
            assertEquals(full, swipe(18, 2))
            tick(down = true)
            assertEquals(reduced, shown)
            gate.requestRender()
            repeat(15) { tick(otherActivity = true, elapsed = 180_000_000) }
            assertEquals(full, shown)
            assertEquals(3, changes.size)
            assertEquals(reduced, changes.first())
            assertEquals(0.835f, changes[1].resolutionScale, 0.0001f)
            assertEquals(full, changes.last())
        }
    }

    @Test
    fun `a trial with no gain rolls back once and a load starts over`() = with(Scene()) {
        val starts = List(8) { swipe(9, 3) }
        assertEquals(listOf(full, reduced, minimum) + List(5) { full }, starts)
        repeat(8) { tick(down = true, loading = true, elapsed = 200_000_000) }
        assertEquals(full, swipe(9, 3))
        assertEquals(reduced, swipe(3, 3))
        tick(loading = true)
        assertEquals(full, swipe(3, 5))
    }

    @Test
    fun `keep the last useful step if the next one saves too little`() = with(Scene()) {
        assertEquals(full, swipe(18, 2))
        assertEquals(reduced, swipe(8, 3))
        assertEquals(minimum, swipe(7, 3))
        repeat(4) { assertEquals(reduced, swipe(8, 3)) }
        repeat(4) { swipe(1, 4) }
        assertEquals(full, swipe(1, 4))
    }

    @Test
    fun `scenes slower than half a second per frame still adapt`() = with(Scene(60)) {
        // 36 vsyncs at 60 Hz = 600 ms per frame (< 2 fps).
        assertEquals(full, swipe(36, 2))
        assertEquals(reduced, swipe(18, 2))
        assertEquals(minimum, swipe(10, 2))
    }

    @Test
    fun `a cap at one frame per second only steps down when frames miss one second`() {
        with(Scene(60, FrameRatePolicy.OnDemand(maxFps = 1))) {
            repeat(3) { assertEquals(full, swipe(60, 3)) }
            assertTrue(changes.isEmpty())
            assertEquals(full, swipe(90, 2)) // 1.5 s per frame > 1.2 s late threshold
            assertEquals(reduced, swipe(90, 2))
        }
    }

    @Test
    fun `held comparisons work from the first touch and never learn`() {
        for (held in listOf(
            reduced, minimum, AdaptiveSavings(hardShadows = true),
            AdaptiveSavings(noAmbientOcclusion = true), AdaptiveSavings(noAntiAliasing = true)
        )) with(Scene(held = held)) {
            repeat(4) { assertEquals(held, swipe(18, 2)) }
        }
    }

    @Test
    fun `invalid scales cannot reach Filament`() {
        for (scale in listOf(Float.NaN, 0f, 0.24f, 1.01f)) {
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { AdaptiveSavings(scale) }
        }
    }

    @Test
    fun onlyDefaultOcclusionIsEligible() {
        val options = AmbientOcclusionOptions().apply {
            enabled = true
            quality = CREATION_SSAO_QUALITY
            upsampling = CREATION_SSAO_QUALITY
        }
        assertTrue(options.isSceneViewDefault())
        assertFalse(options.apply { radius = 0.1f }.isSceneViewDefault())
    }

    @Test
    fun cpuRasterizersIncludeEmulatorAndAngleWrappers() {
        for (name in listOf("SwiftShader", "ANGLE (SwiftShader Device)", "virgl (LLVMPIPE)", "softpipe")) {
            assertTrue(GlRenderer("Google", name, "").isCpuRasterizer())
        }
        assertTrue(GlRenderer("Google", "Translator", "ES 3.0 SwiftShader").isCpuRasterizer())
        assertFalse(GlRenderer("Qualcomm", "Adreno (TM) 610", "").isCpuRasterizer())
    }
}

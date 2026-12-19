package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.mutableStateOf
import io.github.sceneview.demo.FirstFrameState
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.CosmosClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.nextDown
import kotlin.math.nextUp

class CosmosCaptionTest {
    private val burst = CosmosStop(CosmosScene.Burst)
    private val star = CosmosStop(CosmosScene.Star)
    private val flow = CosmosStop(CosmosScene.Flow)
    private val gravity = star.copy(spacetime = true)
    private var nanos = 0L

    @Test
    fun `picking Star during autoplay drops the collision text before the first Star frame`() {
        val voyage = VoyageState(autoplayEnabled = true)
        val collision = CosmosChrome.caption(burst, burst, null, CosmosFocus.System)
        assertEquals(R.string.ui_a_particle_collision_traced, collision)
        voyage.pick(CosmosFlight(CosmosRig()))
        val frames = star.frames()
        fun pill() = CosmosChrome.pillText(star.caption(frames), collision, voyage.playing)

        assertNull(pill())
        frames.frame(star)
        assertNull(pill())
        frames.frame(star)
        assertEquals(R.string.demo_cosmos_tap_planet, pill())
    }

    @Test
    fun `the voyage keeps the outgoing caption during the fade from Burst to Flow`() {
        val collision = R.string.ui_a_particle_collision_traced
        val shot = CosmosVoyage.openingCaption(flow.scene)
        val frames = flow.frames()
        fun pill() = CosmosChrome.pillText(flow.caption(frames, shot), collision, voyagePlaying = true)

        assertEquals(collision, pill())
        repeat(2) { frames.frame(flow) }
        assertEquals(shot, pill())
    }

    @Test
    fun `Burst to Star waits for two presentations of the ringed world at half reveal`() {
        val frames = star.frames()
        frames.frame(burst)
        frames.frame(star, meshesReady = false)
        frames.frame(star, worldReady = false)
        frames.frame(star, reveal = 0f)
        frames.frame(star, reveal = 0.001f)
        frames.frame(star, reveal = 0.5f.nextDown())
        assertNull(star.caption(frames))
        assertNull(star.caption(frames, R.string.ui_skimming_its_rings))

        frames.frame(star, reveal = 0.5f)
        assertNull(star.caption(frames))
        frames.frame(star, reveal = 0.5f.nextUp())
        assertEquals(R.string.demo_cosmos_tap_planet, star.caption(frames))
    }

    @Test
    fun `Burst to Star to Flow ignores a late Star presentation`() {
        val a = burst.frames()
        repeat(2) { a.frame(burst) }
        assertEquals(R.string.ui_a_particle_collision_traced, burst.caption(a))

        val b = star.frames()
        b.frame(star)
        assertNull(star.caption(b))
        val c = flow.frames()
        b.frame(star)
        assertEquals(star, b.presented)
        assertNull(flow.caption(b))

        c.frame(star)
        c.frame(flow)
        assertNull(flow.caption(c))
        c.frame(flow)
        assertEquals(R.string.ui_currents_swirling_into_whirlpools, flow.caption(c))
    }

    @Test
    fun `with Animate off the first two Star frames count without advancing scene time`() {
        val clock = CosmosClock()
        clock.advance(1L, burst.scene, running = false)
        clock.advance(2L, star.scene, running = false)
        assertEquals(1f, clock.reveal, 0f)
        val frames = star.frames()
        frames.frame(star, reveal = clock.reveal)
        assertNull(star.caption(frames))
        frames.frame(star, reveal = clock.reveal)
        assertEquals(R.string.demo_cosmos_tap_planet, star.caption(frames))
    }

    @Test
    fun `Gravity waits for the sheet and the Star tap hint waits until the return flight ends`() {
        val sheet = gravity.frames()
        sheet.frame(gravity, sequence = CosmosSpacetime.SHEET_IN_START)
        sheet.frame(gravity, sequence = CosmosSpacetime.ENTRY_SECONDS)
        assertNull(gravity.caption(sheet))
        sheet.frame(gravity, sequence = CosmosSpacetime.ENTRY_SECONDS)
        assertEquals(R.string.demo_cosmos_spacetime_legend, gravity.caption(sheet))
        assertNull(star.caption(sheet))

        val system = star.frames()
        system.frame(star, sequence = CosmosSpacetime.SHEET_IN_START)
        system.frame(star)
        assertNull(star.caption(system))
        system.frame(star)
        assertEquals(R.string.demo_cosmos_tap_planet, star.caption(system))
    }

    @Test
    fun `Galaxy needs its first layer while Burst and Flow need their own meshes`() {
        val galaxy = CosmosStop(CosmosScene.Galaxy)
        val layers = galaxy.frames()
        layers.frame(galaxy, galaxyReady = false)
        layers.frame(galaxy, meshesReady = false)
        assertNull(galaxy.caption(layers))
        layers.frame(galaxy, meshesReady = false)
        assertEquals(R.string.ui_a_spiral_galaxy_of_60_000_stars, galaxy.caption(layers))
        for (stop in listOf(burst, flow)) {
            val frames = stop.frames()
            frames.frame(stop, meshesReady = false)
            frames.frame(stop, galaxyReady = false, worldReady = false)
            assertNull(stop.caption(frames))
            frames.frame(stop, galaxyReady = false, worldReady = false)
            assertEquals(stop, frames.presented)
        }
    }

    private fun CosmosStop.frames() = CosmosCaptionFrames(this, FirstFrameState(mutableStateOf(false)))

    private fun CosmosStop.caption(frames: CosmosCaptionFrames, shot: Int? = null) =
        CosmosChrome.caption(this, frames.presented, shot, CosmosFocus.System)

    private fun CosmosCaptionFrames.frame(
        current: CosmosStop,
        reveal: Float = 1f,
        galaxyReady: Boolean = true,
        meshesReady: Boolean = true,
        worldReady: Boolean = true,
        sequence: Float = 0f,
    ) = onFrame(++nanos, current.scene, reveal, galaxyReady, meshesReady, worldReady, sequence)
}

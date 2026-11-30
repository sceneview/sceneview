package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.demo.BandLens
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.math.Position
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.verticalFovDegreesForFocalLength
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * The "Shadow" and "No shadow" labels stand clear above their pair of sneakers on screen.
 *
 * Seen from above, a pair turned three-quarters is deeper on screen than it is tall: the sneaker
 * set back rises above the collar of the one in front. A label placed a gap above the pair's height
 * sat on that far collar ("Shadow") or grazed it ("No shadow"), in the #5378 captures. Each test
 * projects the label's lower edge and the four top corners of the turned pair through the home
 * shot, upright and sideways, over the whole hop and the whole hover.
 */
class ContactShadowLabelClearanceTest {

    /** A home shot and the free area it is drawn in. */
    private class Framed(val shot: ContactShadowShot, aspect: Float) {
        val lens = BandLens(shot.eye, shot.target, shot.focalLengthMm, aspect)
        private val forward = normalize(shot.target - shot.eye)
        private val tanY = tan(Math.toRadians(verticalFovDegreesForFocalLength(shot.focalLengthMm)) / 2.0)

        /** Screen height of [meters] square to the line of sight at [point], in `-1..1` units. */
        fun span(point: Position, meters: Float): Double =
            meters / (dot(point - shot.eye, forward).toDouble() * tanY)
    }

    // The free area upright on a 1080 x 2400 phone: 1080 x 1447 px between the two bands.
    private val upright = Framed(contactShadowHomeShot(strip = false), 1080f / 1447f)

    // The band above the controls on a Pixel 7a held sideways: 866 x 119 dp.
    private val strip = Framed(contactShadowHomeShot(strip = true), 866f / 119f)

    /** The four top corners of the pair's box, turned like the pair, standing on [baseY]. */
    private fun topCorners(centerX: Float, baseY: Float): List<Position> {
        val turn = STOOL_FACING_DEGREES * PI.toFloat() / 180f
        val halfWidth = STOOL_FOOTPRINT_METERS / 2f
        val halfDepth = STOOL_DEPTH_METERS / 2f
        return listOf(-1f, 1f).flatMap { sx ->
            listOf(-1f, 1f).map { sz ->
                val x = sx * halfWidth
                val z = sz * halfDepth
                Position(
                    x = centerX + x * cos(turn) + z * sin(turn),
                    y = baseY + STOOL_HEIGHT_METERS,
                    z = STOOLS_Z - x * sin(turn) + z * cos(turn),
                )
            }
        }
    }

    /**
     * How far the label's lower edge is drawn above the highest top corner of its pair, as a share
     * of the free area's height. The label faces the camera, so its half-height is square to the
     * line of sight: the lowest it can reach on screen.
     */
    private fun clearance(framed: Framed, centerX: Float, baseY: Float, lift: Float): Double {
        val pairTop = topCorners(centerX, baseY).maxOf { framed.lens.project(it).second }
        val label = Position(centerX, baseY + lift, STOOLS_Z)
        val labelBottom = framed.lens.project(label).second - framed.span(label, CONTACT_LABEL_HEIGHT_METERS / 2f)
        return (labelBottom - pairTop) / 2.0
    }

    private val hopBases = (0..20).map { DemoMath.CONTACT_BOUNCE_MAX_HEIGHT_METERS * it / 20f }

    private val hoverBases = (0..20).map {
        DemoMath.CONTACT_FLOAT_CENTER_Y_METERS - STOOL_HEIGHT_METERS / 2f +
            DemoMath.CONTACT_FLOAT_BOB_METERS * sin(2f * PI.toFloat() * it / 20f)
    }

    @Test
    fun `the Shadow label clears the grounded pair at every height of the hop`() {
        listOf(upright, strip).forEach { framed ->
            hopBases.forEach { base ->
                val share = clearance(framed, -STOOL_HALF_SPACING, base, CONTACT_GROUNDED_LABEL_LIFT_METERS)
                assertTrue("Shadow label $share of the frame above its pair at base $base", share >= MIN_CLEARANCE)
            }
        }
    }

    @Test
    fun `the No shadow label clears the floating pair at every height of the hover`() {
        listOf(upright, strip).forEach { framed ->
            hoverBases.forEach { base ->
                val share = clearance(framed, STOOL_HALF_SPACING, base, CONTACT_FLOATING_LABEL_LIFT_METERS)
                assertTrue("No shadow label $share of the frame above its pair at base $base", share >= MIN_CLEARANCE)
            }
        }
    }

    @Test
    fun `the old placement, a gap over the pair's height, put the Shadow label on the far sneaker`() {
        // 15 cm tall + 7 cm to the label's centre: what the #5378 captures showed.
        assertTrue(clearance(upright, -STOOL_HALF_SPACING, 0f, STOOL_HEIGHT_METERS + 0.07f) < 0.0)
    }

    @Test
    fun `upright the No shadow label stays under the shadow the clock casts below itself`() {
        val wall = ContactShadowContext.Wall
        val shadowBottom = FRAME_CENTER_Y_METERS + (wall.centerV - wall.radiusV) * FRAME_SHADOW_HEIGHT_METERS
        val highestBase = hoverBases.max()
        val labelTop = Position(
            STOOL_HALF_SPACING,
            highestBase + CONTACT_FLOATING_LABEL_LIFT_METERS + CONTACT_LABEL_HEIGHT_METERS / 2f,
            STOOLS_Z,
        )
        val onScreen = upright.lens.project(labelTop).second
        val shadow = upright.lens.project(Position(0f, shadowBottom, WALL_Z)).second
        assertTrue("label top at $onScreen, shadow down to $shadow", onScreen < shadow)
    }

    private companion object {
        /** Two hundredths of the free area: about 30 px upright on a 1080 x 2400 phone. */
        const val MIN_CLEARANCE = 0.02
    }
}

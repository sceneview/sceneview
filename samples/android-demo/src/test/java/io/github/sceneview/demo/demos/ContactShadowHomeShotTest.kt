package io.github.sceneview.demo.demos

import io.github.sceneview.demo.BandLens
import io.github.sceneview.demo.demos.internal.OrbitPose
import io.github.sceneview.math.Position
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real pinhole-camera projection tests for [contactShadowHomePose] and [contactShadowPlacement]
 * across portrait phones (9:20, 9:16), foldables/tablets (0.75–1.60), landscape (Pixel 7a sideways),
 * and lifted states (#3498, #4326).
 */
class ContactShadowHomeShotTest {

    private val vesselHalfRadius = 0.125f
    private val vesselHeight = 0.44f
    private val vesselFootRadius = 0.072f
    private val clockRadius = CONTACT_CLOCK_SIZE_METERS * 0.5f

    /** Screen fractions `(sx, sy)` where `0..1` runs left→right and top→bottom. */
    private fun projectScreen(pose: OrbitPose, aspect: Float, point: Position): Pair<Double, Double> {
        val az = Math.toRadians(pose.azimuthDegrees.toDouble())
        val el = Math.toRadians(pose.elevationDegrees.toDouble())
        val horiz = pose.distance * cos(el)
        val eye = Position(
            x = (pose.target.x + horiz * sin(az)).toFloat(),
            y = (pose.target.y + pose.distance * sin(el)).toFloat(),
            z = (pose.target.z + horiz * cos(az)).toFloat(),
        )
        val lens = BandLens(eye, pose.target, focalLengthMm = 28.0, aspect = aspect)
        val (nx, ny) = lens.project(point)
        return (nx + 1.0) * 0.5 to (1.0 - ny) * 0.5
    }

    @Test
    fun portraitFloorKeepsVesselsAndLiftedShadowInsideOpenFrame() {
        for (aspect in listOf(0.45f, 9f / 16f)) {
            val pose = contactShadowHomePose(ContactShadowSurfaceMode.Floor, viewportAspect = aspect)
            for (gap in listOf(0f, 0.12f, CONTACT_MAX_MANUAL_GAP_METERS)) {
                val placement = contactShadowPlacement(ContactShadowSurfaceMode.Floor, gap)
                val (leftX, _) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS - vesselHalfRadius, gap + 0.22f, 0f))
                val (rightX, _) = projectScreen(pose, aspect, Position(CONTACT_PAIR_HALF_X_METERS + vesselHalfRadius, gap + 0.22f, 0f))
                val (_, topY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS + gap + vesselHeight, 0f))
                val (shCenterX, shCenterY) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY, placement.centerZ))
                val (_, shFrontY) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY, placement.centerZ + placement.worldFadeRadius))

                assertTrue("Floor aspect=$aspect gap=$gap leftX=$leftX", leftX in 0.03..0.18)
                assertTrue("Floor aspect=$aspect gap=$gap rightX=$rightX", rightX in 0.82..0.97)
                assertTrue("Floor aspect=$aspect gap=$gap topY=$topY must clear top chrome", topY >= 0.10)
                assertTrue("Floor aspect=$aspect gap=$gap shadow center inside screen: $shCenterX", shCenterX >= 0.15)
                assertTrue("Floor aspect=$aspect gap=$gap shadow center sy=$shCenterY", shCenterY in 0.45..0.68)
                assertTrue("Floor aspect=$aspect gap=$gap shadow front sy=$shFrontY must clear Lift bar", shFrontY <= 0.74)
            }
        }
    }

    @Test
    fun tabletAndFoldableAspectsKeepLiftedVesselsAndShadowInsideFrame() {
        for (aspect in listOf(0.75f, 0.80f, 1.0f, 1.33f, 1.60f)) {
            for (mode in listOf(ContactShadowSurfaceMode.Floor, ContactShadowSurfaceMode.Table)) {
                val pose = contactShadowHomePose(mode, viewportAspect = aspect)
                val placement = contactShadowPlacement(mode, CONTACT_MAX_MANUAL_GAP_METERS)
                val (_, topLiftY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS + CONTACT_MAX_MANUAL_GAP_METERS + vesselHeight, 0f))
                val (_, shFrontY) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY, placement.centerZ + placement.worldFadeRadius))

                assertTrue("Tablet $mode aspect=$aspect topLiftY=$topLiftY must stay below top bar", topLiftY >= 0.09)
                assertTrue("Tablet $mode aspect=$aspect shFrontY=$shFrontY must clear Lift bar", shFrontY <= 0.72)
            }
        }
    }

    @Test
    fun portraitTableKeepsShadowStrictlyOnTabletopAtEveryLiftHeight() {
        for (aspect in listOf(0.45f, 9f / 16f)) {
            val pose = contactShadowHomePose(ContactShadowSurfaceMode.Table, viewportAspect = aspect)
            for (gap in listOf(0f, 0.06f, 0.10f, CONTACT_MAX_MANUAL_GAP_METERS)) {
                val placement = contactShadowPlacement(ContactShadowSurfaceMode.Table, gap)
                val backReachZ = placement.centerZ - placement.worldFadeRadius
                val frontReachZ = placement.centerZ + placement.worldFadeRadius
                assertTrue(
                    "Table shadow back reach ($backReachZ) must stay inside tabletop (-$CONTACT_TABLE_HALF_DEPTH_METERS) at gap=$gap",
                    backReachZ >= -CONTACT_TABLE_HALF_DEPTH_METERS + 0.005f,
                )
                assertTrue(
                    "Table shadow front reach ($frontReachZ) must stay inside tabletop (+$CONTACT_TABLE_HALF_DEPTH_METERS) at gap=$gap",
                    frontReachZ <= CONTACT_TABLE_HALF_DEPTH_METERS - 0.005f,
                )

                val (shCenterX, _) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY, placement.centerZ))
                val (_, topY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS + gap + vesselHeight, 0f))
                assertTrue("Table aspect=$aspect gap=$gap shadow center inside frame: $shCenterX", shCenterX >= 0.14)
                assertTrue("Table aspect=$aspect gap=$gap rim clears top chrome: $topY", topY >= 0.09)
            }
        }
    }

    @Test
    fun portraitWallKeepsBothClocksInFrameAndRoundShadowInsideQuadAndClearOfRightClock() {
        // Round Wall footprint must finish fading strictly inside its quad so the border never clips it.
        val unscaledQuadHalf = CONTACT_WALL_OUTER_QUAD_METERS * 0.5f
        val unscaledShadowRadius = CONTACT_WALL_OUTER_RADIUS_METERS + CONTACT_WALL_OUTER_FADE_METERS
        assertTrue(
            "Wall round shadow ($unscaledShadowRadius) must fade to 0 before quad edge ($unscaledQuadHalf)",
            unscaledShadowRadius <= unscaledQuadHalf - 0.02f,
        )

        for (aspect in listOf(0.45f, 9f / 16f)) {
            val pose = contactShadowHomePose(ContactShadowSurfaceMode.Wall, viewportAspect = aspect)
            for (gap in listOf(0f, CONTACT_MAX_MANUAL_GAP_METERS)) {
                val placement = contactShadowPlacement(ContactShadowSurfaceMode.Wall, gap)
                val clockZ = CONTACT_SURFACE_REST_CLEARANCE_METERS + gap * 0.65f + 0.02f
                val (leftX, _) = projectScreen(pose, aspect, Position(-CONTACT_CLOCK_PAIR_HALF_X_METERS - clockRadius, CONTACT_CLOCK_Y_METERS, clockZ))
                val (rightX, _) = projectScreen(pose, aspect, Position(CONTACT_CLOCK_PAIR_HALF_X_METERS + clockRadius, CONTACT_CLOCK_Y_METERS, clockZ))
                val (_, shadowBotY) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY - placement.worldFadeRadius, placement.centerZ))

                assertTrue("Wall aspect=$aspect gap=$gap left clock inside: $leftX", leftX >= 0.03)
                assertTrue("Wall aspect=$aspect gap=$gap right clock inside: $rightX", rightX <= 0.96)
                assertTrue("Wall aspect=$aspect gap=$gap shadow bottom clears controls: $shadowBotY", shadowBotY <= 0.72)

                val shadowRightX = placement.centerX + placement.worldFadeRadius
                val rightClockLeftX = CONTACT_CLOCK_PAIR_HALF_X_METERS - clockRadius
                assertTrue(
                    "Wall shadow right edge ($shadowRightX) must stay clear of right clock ($rightClockLeftX) at gap=$gap",
                    shadowRightX < rightClockLeftX,
                )
            }
        }
    }

    @Test
    fun narrowSplitWindowKeepsFeetAndShadowsAboveTheSingleRow() {
        val aspect = 412f / 430f
        for (mode in ContactShadowSurfaceMode.entries) {
            val pose = contactShadowSplitPose(mode)
            val shadow = contactShadowPlacement(mode, 0f)
            val wall = mode == ContactShadowSurfaceMode.Wall
            val bottom = if (wall) {
                Position(shadow.centerX, shadow.centerY - shadow.worldFadeRadius, shadow.centerZ)
            } else {
                Position(shadow.centerX, shadow.centerY, shadow.centerZ + shadow.worldFadeRadius)
            }
            val (_, y) = projectScreen(pose, aspect, bottom)
            assertTrue("$mode shadow at $y must clear the controls", y <= 0.60)
            if (!wall) {
                val foot = Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS, vesselFootRadius)
                assertTrue(projectScreen(pose, aspect, foot).second <= 0.54)
            }
        }
    }

    @Test
    fun besideTheControlsTheLiftAndShadowFitTheFrame() {
        for (aspect in listOf(592f / 378f, 440f / 312f, 0.75f)) {
            for (mode in listOf(ContactShadowSurfaceMode.Floor, ContactShadowSurfaceMode.Table)) {
                val pose = contactShadowHomePose(mode, viewportAspect = aspect, framed = true)
                val placement = contactShadowPlacement(mode, 0f)
                val (_, topRestY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS + vesselHeight, 0f))
                val (_, topLiftY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS + CONTACT_MAX_MANUAL_GAP_METERS + vesselHeight, 0f))
                val (_, footY) = projectScreen(pose, aspect, Position(-CONTACT_PAIR_HALF_X_METERS, CONTACT_SURFACE_REST_CLEARANCE_METERS, vesselFootRadius))
                val (_, shadowFrontY) = projectScreen(pose, aspect, Position(placement.centerX, placement.centerY, placement.centerZ + placement.worldFadeRadius))

                if (aspect >= 1f) assertTrue("The vessel fills the available height", footY - topRestY > 0.48)
                assertTrue("Landscape $mode aspect=$aspect topRestY=$topRestY below top bar", topRestY >= 0.14)
                assertTrue("Landscape $mode aspect=$aspect topLiftY=$topLiftY stays on screen", topLiftY >= 0.03)
                assertTrue("Landscape $mode aspect=$aspect footY=$footY", footY < 1.0)
                assertTrue("Landscape $mode shadowFrontY=$shadowFrontY", shadowFrontY < 1.0)
            }

            val wallPose = contactShadowHomePose(ContactShadowSurfaceMode.Wall, viewportAspect = aspect, framed = true)
            val wallPlacement = contactShadowPlacement(ContactShadowSurfaceMode.Wall, 0f)
            val (_, clockTopY) = projectScreen(wallPose, aspect, Position(-CONTACT_CLOCK_PAIR_HALF_X_METERS, CONTACT_CLOCK_Y_METERS + clockRadius, 0.02f))
            val (_, shadowBotY) = projectScreen(wallPose, aspect, Position(wallPlacement.centerX, wallPlacement.centerY - wallPlacement.worldFadeRadius, wallPlacement.centerZ))
            assertTrue("Landscape Wall top=$clockTopY clears top bar", clockTopY >= 0.14)
            assertTrue("Landscape Wall shadowBot=$shadowBotY", shadowBotY < 1.0)
        }
    }
}

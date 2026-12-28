package io.github.sceneview.gesture

import io.github.sceneview.math.Position
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

class CameraOrbitRuleTest {
    private val home = CameraOrbitPose(4f, Position(1f, 0f, -2f), 0.3f, 0.4f)
    private val min = CameraGestureDetector.DefaultCameraManipulator.DEFAULT_MIN_ZOOM_DISTANCE_FACTOR
    private val max = CameraGestureDetector.DefaultCameraManipulator.DEFAULT_MAX_ZOOM_DISTANCE_FACTOR
    private fun target(
        pose: CameraOrbitPose = home,
        radius: Float? = null,
        hit: Position? = null,
        policy: DoubleTapPolicy = DoubleTapPolicy.CloseUpAndHome,
        zoomIn: Boolean = true,
        state: CameraDoubleTapState = CameraDoubleTapState(),
    ) = state.target(pose, home, radius, policy, zoomIn, 2f, min, max) { hit }

    @Test fun orbitFollowsTheFractionOfTheViewportAtAnyEventRate() {
        for (width in listOf(360, 1080, 1440, 2160)) for (steps in listOf(1, 30, 120)) {
            var pose = home
            val scale = orbitPixelScale(width, width * 16 / 9)
            var previous = 0
            repeat(steps) { i ->
                val x = width * (i + 1) / steps
                val dx = (x - previous) * scale
                pose = orbitByDrag(pose, dx, -dx / 10f, OrbitPitchLimit.FreeOrbit, home.pitch)
                previous = x
            }
            assertEquals(home.yaw - 3.24f, pose.yaw, 1e-5f)
            assertEquals(home.pitch + 0.324f, pose.pitch, 1e-5f)
            assertEquals(home.pivot, pose.pivot)
            assertEquals(home.distance, pose.distance, 0f)
        }
        assertEquals(1f, orbitPixelScale(0, 0), 0f)
        assertEquals(1f, orbitPixelScale(1080, 2400), 0f)
        assertEquals("a phone on its side", 1f, orbitPixelScale(2400, 1080), 0f)
        assertEquals("a card", 3f, orbitPixelScale(1080, 360), 0f)
    }

    @Test fun nearHomeRequiresBothDistanceAndPivot() {
        assertTrue(isNearCameraHome(home.copy(distance = 4.3f,
            pivot = home.pivot + Position(0.1f, 0f, 0f)), home, 2f))
        assertFalse(isNearCameraHome(home.copy(distance = 4.5f), home, 2f))
        assertFalse(isNearCameraHome(home.copy(pivot = home.pivot + Position(0.21f, 0f, 0f)), home, 2f))
    }

    @Test fun nearHomeUsesInclusiveTenPercentThresholdsAndEuclideanOffset() {
        val origin = home.copy(distance = 10f, pivot = Position(0f))
        assertTrue(isNearCameraHome(origin.copy(distance = 11f, pivot = Position(1f, 0f, 0f)), origin, 10f))
        assertTrue(isNearCameraHome(origin.copy(distance = 9f), origin, 10f))
        assertFalse(isNearCameraHome(origin.copy(pivot = Position(0.8f, 0.8f, 0f)), origin, 10f))
    }

    @Test fun unknownRadiusUsesHomeDistanceForNearHome() {
        val pose = home.copy(pivot = home.pivot + Position(0.3f, 0f, 0f))
        assertTrue(isNearCameraHome(pose, home, null))
        assertFalse(isNearCameraHome(pose, home, 1f))
        assertTrue(isNearCameraHome(pose, home, Float.NaN))
    }

    @Test fun noHitKeepsPivotAndUsesHalfHomeOrRadius() {
        assertEquals(2f, target().distance, 0f)
        assertEquals(3f, target(radius = 3f).distance, 0f)
        assertEquals(home.pivot, target(radius = 3f).pivot)
        assertEquals(2f, target(home.copy(distance = 4.3f)).distance, 0f)
    }

    @Test fun hitMovesPivotAndUsesHalfCurrentOrPointFourFiveRadius() {
        val hit = Position(2f, 1f, 3f)
        assertEquals(hit, target(hit = hit).pivot)
        assertEquals(2.15f, target(home.copy(distance = 4.3f), hit = hit).distance, 1e-5f)
        assertEquals(4.5f, target(radius = 10f, hit = hit).distance, 1e-5f)
    }

    @Test fun zoomPanOrOrbitAwayReturnsTheEntireHomePose() {
        listOf(
            home.copy(distance = 2f),
            home.copy(pivot = Position(8f, 1f, 0f)),
            home.copy(yaw = 1.5f),
            home.copy(pitch = 0.8f),
        ).forEach { assertEquals(home, target(it, hit = Position(9f))) }
        assertEquals(home, target(target()))
    }

    @Test fun closeUpInsideNearHomeToleranceStillTogglesBack() {
        val state = CameraDoubleTapState()
        val radius = 3.8f
        val closeUp = target(radius = radius, state = state)
        assertEquals(3.8f, closeUp.distance, 0f)
        assertTrue(isNearCameraHome(closeUp, home, radius))
        assertEquals(home, target(closeUp, radius, state = state))
        assertEquals(closeUp, target(home, radius, state = state))
    }

    @Test fun closeUpWithHitInsideToleranceStillReturnsHomeEvenIfHitChanges() {
        val state = CameraDoubleTapState()
        val radius = 8.5f
        val hit = home.pivot + Position(0.1f, 0f, 0f)
        val closeUp = target(radius = radius, hit = hit, state = state)
        assertTrue(isNearCameraHome(closeUp, home, radius))
        assertEquals(home, state.target(closeUp, home, radius, DoubleTapPolicy.CloseUpAndHome,
            true, 2f, min, max) { error("Returning home must not hit test") })
    }

    @Test fun aSlippedFingerIsStillHomeAnOrbitIsNot() {
        fun degrees(value: Float) = Math.toRadians(value.toDouble()).toFloat()
        val slipped = home.copy(yaw = home.yaw + degrees(2.9f), pitch = home.pitch - degrees(2.9f))
        assertEquals(2f, target(slipped).distance, 0f)
        assertEquals(home, target(home.copy(yaw = home.yaw + degrees(3.1f))))
        assertEquals(home, target(home.copy(pitch = home.pitch + degrees(3.1f))))
    }

    @Test fun aTapOnTheCloseUpItselfReturnsHome() {
        // The close-up lies within the home tolerance, and a slip has cleared the selection.
        val radius = 3.8f
        val closeUp = target(radius = radius)
        val slipped = closeUp.copy(yaw = home.yaw + 0.02f)
        assertEquals(home, target(slipped, radius))
    }

    @Test fun manualPoseChangeClearsCloseUpSelection() {
        val state = CameraDoubleTapState()
        val radius = 3.8f
        val closeUp = target(radius = radius, state = state)
        state.reset()
        assertEquals(closeUp, target(home.copy(distance = 4.1f), radius, state = state))
    }

    @Test fun twoFingerTapIsIgnoredByTogglePolicy() {
        val away = home.copy(distance = 2f, yaw = 1f)
        assertEquals(away, target(away, zoomIn = false))
    }

    @Test fun targetsUsePointTwoToSixTimesHomeBounds() {
        assertEquals(0.20f, min, 0f)
        assertEquals(6f, max, 0f)
        assertEquals(24f, target(radius = 100f).distance, 0f)
        assertEquals(24f, target(radius = 100f, hit = Position(0f)).distance, 0f)
        assertEquals(0.8f, target(home.copy(distance = 1f), policy = DoubleTapPolicy.ZoomByFactor).distance, 1e-5f)
        assertEquals(24f, target(home.copy(distance = 20f), policy = DoubleTapPolicy.ZoomByFactor, zoomIn = false).distance, 0f)
    }

    @Test fun legacyPolicyStillUsesExistingFactorMath() {
        for (d in listOf(0.8f, 1f, 2f, 4f, 12f, 24f)) {
            for (zoomIn in listOf(true, false)) {
                assertEquals(doubleTapZoomedDistance(d, 4f, zoomIn, 2f, min, max),
                    target(home.copy(distance = d), policy = DoubleTapPolicy.ZoomByFactor,
                        zoomIn = zoomIn).distance, 0f)
            }
        }
    }

    @Test fun pitchPoliciesClampBothEnds() {
        val radians = (PI / 180).toFloat()
        assertEquals(5f * radians, clampOrbitPitch(-2f, OrbitPitchLimit.AboveHorizon), 1e-6f)
        assertEquals(85f * radians, clampOrbitPitch(2f, OrbitPitchLimit.AboveHorizon), 1e-6f)
        assertEquals(-85f * radians, clampOrbitPitch(-2f, OrbitPitchLimit.FreeOrbit), 1e-6f)
        assertEquals(85f * radians, clampOrbitPitch(2f, OrbitPitchLimit.FreeOrbit), 1e-6f)
        assertEquals(0.5f, clampOrbitPitch(0.5f, OrbitPitchLimit.AboveHorizon), 0f)
        assertEquals(-0.5f, clampOrbitPitch(-0.5f, OrbitPitchLimit.FreeOrbit), 0f)
    }

    @Test fun bezierHasExactEndpointsIsMonotoneAndFrontLoaded() {
        assertEquals(0f, cameraToggleEasing(0f), 0f)
        assertEquals(1f, cameraToggleEasing(1f), 0f)
        assertTrue(cameraToggleEasing(0.5f) > 0.5f)
        var previous = 0f
        for (i in 0..1000) {
            val next = cameraToggleEasing(i / 1000f)
            assertTrue(next >= previous)
            previous = next
        }
        // At parameter t=0.5, x=0.3425 and y=0.875 for the specified control points.
        assertEquals(0.875f, cameraToggleEasing(0.3425f), 1e-5f)
    }

    @Test fun animationRestoresDistancePivotAndAngles() {
        val away = home.copy(distance = 1f, pivot = Position(4f), yaw = 1.5f, pitch = 1f)
        assertEquals(away, interpolateCameraPose(away, home, 0f))
        assertEquals(home, interpolateCameraPose(away, home, 1f))
        val mid = interpolateCameraPose(away, home, 0.5f)
        assertTrue(mid.distance in 1f..4f)
        assertTrue(mid.pitch in home.pitch..away.pitch)
        assertTrue(mid.pivot.x in home.pivot.x..away.pivot.x)
    }

    @Test fun animationCrossesYawSeamByTheShortRoute() {
        val start = home.copy(yaw = (PI - 0.1).toFloat())
        val end = home.copy(yaw = (-PI + 0.1).toFloat())
        val mid = interpolateCameraPose(start, end, 0.5f)
        assertTrue(mid.yaw > start.yaw)
        assertTrue(mid.yaw < start.yaw + 0.2f)
        assertEquals(end, interpolateCameraPose(start, end, 1f))
    }

    @Test fun inputOrbitUsesVisiblePoseAndClampsAfterAnAnimation() {
        val moved = home.copy(yaw = home.yaw + 0.1f, pitch = home.pitch - 0.2f)
        val visible = home.copy(yaw = 2f, pitch = 0.1f)
        val result = applyOrbitInput(visible, home, moved, false, OrbitPitchLimit.AboveHorizon)
        assertEquals(2.1f, result.yaw, 1e-5f)
        assertEquals(clampOrbitPitch(-0.1f, OrbitPitchLimit.AboveHorizon), result.pitch, 1e-5f)
        assertEquals(visible.pivot, result.pivot)
    }

    @Test fun panUsesVisibleCameraBasisAndZoomScale() {
        val reference = home.copy(pivot = Position(0f), yaw = 0f, pitch = 0f)
        val moved = reference.copy(pivot = Position(1f, 0f, 0f))
        val visible = reference.copy(distance = 2f, yaw = (PI / 2).toFloat())
        val result = applyOrbitInput(visible, reference, moved, true, OrbitPitchLimit.AboveHorizon)
        assertEquals(0f, result.pivot.x, 1e-5f)
        assertEquals(-0.5f, result.pivot.z, 1e-5f)
        assertEquals(visible.distance, result.distance, 0f)
    }

    @Test fun panKeepsFilamentsScaleAtTheElevationOnScreen() {
        // Filament pans along vectors as long as the cosine of the elevation it measures at.
        fun pannedFrom(pitch: Float): Float {
            val reference = home.copy(pivot = Position(0f), yaw = 0f, pitch = pitch)
            val moved = reference.copy(pivot = Position(cos(pitch), 0f, 0f))
            val visible = reference.copy(pitch = 0.4f)
            return applyOrbitInput(visible, reference, moved, true, OrbitPitchLimit.FreeOrbit, pitch).pivot.x
        }
        for (pitch in listOf(0f, 0.4f, 1f, 1.4f)) assertEquals(cos(0.4f), pannedFrom(pitch), 1e-5f)
    }

    @Test fun aStartStraightAboveKeepsItsSideOfTheVertical() {
        // A camera cannot look exactly down, so apps add a small offset. It decides which way is up.
        for ((height, offset) in listOf(5f to 0.001f, 5f to 0.0001f, 10f to 0.001f, 2f to 0.0001f, -5f to 0.001f)) {
            for (side in listOf(1f, -1f)) {
                val along = orbitPoseFromLookAt(Position(0f, height, side * offset), Position(0f), abs(height))
                assertEquals(side * offset, orbitPoseEye(along).z, 0.01f * offset)
                val across = orbitPoseFromLookAt(Position(side * offset, height, 0f), Position(0f), abs(height))
                assertEquals(side * offset, orbitPoseEye(across).x, 0.01f * offset)
            }
        }
        val vertical = orbitPoseFromLookAt(Position(0f, 5f, 0f), Position(0f), 5f)
        assertTrue(orbitPoseEye(vertical).z > 0f)
    }

    @Test fun nativeUnitTargetReconstructsTheRealOrbitPivot() {
        val eye = orbitPoseEye(home)
        val unitTarget = eye + (home.pivot - eye) / home.distance
        val result = orbitPoseFromLookAt(eye, unitTarget, home.distance)
        assertEquals(home.pivot.x, result.pivot.x, 1e-5f)
        assertEquals(home.pivot.y, result.pivot.y, 1e-5f)
        assertEquals(home.pivot.z, result.pivot.z, 1e-5f)
        assertEquals(home.yaw, result.yaw, 1e-5f)
        assertEquals(home.pitch, result.pitch, 1e-5f)
    }

    @Test fun externalNativePanPreservesRadiusAndTranslatesPivot() {
        val previous = home.copy(pivot = Position(0f), yaw = 0f, pitch = 0f)
        val eye = Position(3f, 2f, 4f)
        val target = Position(3f, 2f, 3f) // Filament's unit look-at target after pan.
        val radius = nativeOrbitRadius(eye, target, previous)
        assertEquals(4f, radius, 1e-5f)
        val recovered = orbitPoseFromLookAt(eye, target, radius)
        assertEquals(Position(3f, 2f, 0f), recovered.pivot)
        assertEquals(eye, orbitPoseEye(recovered))
        assertEquals(Position(3f, 2f, 2f), orbitPoseEye(recovered.copy(distance = 2f)))
        val rotated = orbitPoseEye(recovered.copy(yaw = (PI / 2).toFloat()))
        assertEquals(7f, rotated.x, 1e-5f)
        assertEquals(2f, rotated.y, 1e-5f)
        assertEquals(0f, rotated.z, 1e-5f)
    }

    @Test fun nativeScrollAndOrbitStillRecoverRadiusFromUnitTarget() {
        val previous = home.copy(pivot = Position(0f), yaw = 0f, pitch = 0f)
        assertEquals(2f, nativeOrbitRadius(Position(0f, 0f, 2f), Position(0f, 0f, 1f), previous), 1e-5f)
        assertEquals(4f, nativeOrbitRadius(Position(4f, 0f, 0f), Position(3f, 0f, 0f), previous), 1e-5f)
        assertEquals(6f, nativeOrbitRadius(Position(0f, 0f, 6f), Position(0f), previous), 1e-5f)
    }

    @Test fun nativeLookAtCacheDetectsOnlyChangedSamplesAndDoesNotAliasScratch() {
        val cache = NativeLookAtCache()
        val eye = floatArrayOf(0f, 0f, 4f)
        val target = floatArrayOf(0f, 0f, 3f)
        val up = floatArrayOf(0f, 1f, 0f)
        assertFalse(cache.hasSample)
        assertTrue(cache.update(eye, target, up))
        assertTrue(cache.hasSample)
        assertFalse(cache.update(eye, target, up))
        eye[0] = 1e-7f
        assertTrue(cache.update(eye, target, up))
        assertFalse(cache.update(eye, target, up))
        target[1] = 1f
        assertTrue(cache.update(eye, target, up))
        up[2] = 1f
        assertTrue(cache.update(eye, target, up))
        assertFalse(cache.update(eye, target, up))
    }

    @Test fun onlyDefaultPinchInertiaChanges() {
        assertEquals(0.25f, pinchInertia(Inertia.Default).timeConstantSeconds, 0f)
        assertEquals(0.35f, Inertia.Default.timeConstantSeconds, 0f)
        assertSame(Inertia.None, pinchInertia(Inertia.None))
        val custom = Inertia(timeConstantSeconds = 0.35f)
        assertSame(custom, pinchInertia(custom))
    }
    @Test fun secondTapDownKeepsItsOwnAnimationButNextDownStopsIt() {
        val state = CameraTapDownState()
        assertTrue(state.onDown(100L))
        state.onDoubleTap(200L) // The camera hook receives the triggering second DOWN.
        assertFalse(state.onDown(200L))
        assertTrue(state.onDown(300L))
    }

    @Test fun cameraDetectorCanReceiveDownBeforeDoubleTapCallback() {
        val state = CameraTapDownState()
        assertTrue(state.onDown(100L))
        assertTrue(state.onDown(200L))
        state.onDoubleTap(200L)
        assertTrue(state.onDown(300L))
    }

    @Test fun levelHomeIsVerbatimAndOnlyUpwardDragCanChangePitch() {
        val level = orbitPoseFromLookAt(Position(0f, 0f, 4f), Position(0f), 4f)
        assertEquals(0f, level.pitch, 0f)
        val up = applyOrbitInput(level, level, level.copy(pitch = 0.2f), false,
            OrbitPitchLimit.AboveHorizon, level.pitch)
        assertEquals(0.2f, up.pitch, 1e-6f)
        val down = applyOrbitInput(level, level, level.copy(pitch = -0.2f), false,
            OrbitPitchLimit.AboveHorizon, level.pitch)
        assertEquals(0f, down.pitch, 0f)
    }

    @Test fun belowHorizonHomeAndAboveCeilingHomeRemainReachable() {
        val pitch = (-PI / 6).toFloat()
        val below = home.copy(pitch = pitch)
        val seeded = orbitPoseFromLookAt(orbitPoseEye(below), below.pivot, below.distance)
        assertEquals(pitch, seeded.pitch, 1e-6f)
        assertEquals(pitch, clampOrbitPitch(pitch - 0.1f, OrbitPitchLimit.AboveHorizon, pitch), 0f)
        assertEquals(1.55f, clampOrbitPitch(1.6f, OrbitPitchLimit.AboveHorizon, 1.55f), 0f)
        assertEquals(below, interpolateCameraPose(home, below, 1f))
    }

    @Test fun missingFirstDownDoesNotCancelSecondTapAnimation() {
        val state = CameraTapDownState()
        state.onDoubleTap(200L)
        assertFalse(state.onDown(200L))
        assertTrue(state.onDown(300L))
    }

    @Test fun identicalNativeSamplesHaveNoOrbitOrPanDrift() {
        val native = orbitPoseFromLookAt(orbitPoseEye(home), home.pivot, home.distance)
        assertEquals(home, applyOrbitInput(home, native, native, false, OrbitPitchLimit.AboveHorizon))
        assertEquals(home, applyOrbitInput(home, native, native, true, OrbitPitchLimit.AboveHorizon))
    }
}

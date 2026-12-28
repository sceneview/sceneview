package io.github.sceneview

import com.google.android.filament.Box
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import io.github.sceneview.math.times
import io.github.sceneview.model.AnimationEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * [fitCameraToBounds] — an arbitrary box framed under a given angle.
 *
 * The oracle is independent of the production code: it rebuilds a look-at camera from the returned
 * eye and target alone, projects the eight corners, and measures the picture. A fit is right when
 * the picture touches the requested fill on the axis that binds, stays inside it on the other,
 * and is centred on both.
 */
class CameraFitToBoundsTest {

    /** Projected extent of a box, in half-view units: `±1` are the edges of the view. */
    private class Picture(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double) {
        val halfWidth get() = (maxX - minX) / 2.0
        val halfHeight get() = (maxY - minY) / 2.0
        val centreX get() = (maxX + minX) / 2.0
        val centreY get() = (maxY + minY) / 2.0
    }

    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]
    )

    private fun normalized(a: DoubleArray): DoubleArray {
        val length = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
        return doubleArrayOf(a[0] / length, a[1] / length, a[2] / length)
    }

    /** Projects [bounds] through a look-at camera standing at [fit]. */
    private fun picture(bounds: Aabb, fit: CameraFit, fovDegrees: Double, aspect: Double): Picture =
        picture(List(8) { i ->
            Position(
                if (i and 1 == 0) bounds.min.x else bounds.max.x,
                if (i and 2 == 0) bounds.min.y else bounds.max.y,
                if (i and 4 == 0) bounds.min.z else bounds.max.z
            )
        }, fit, fovDegrees, aspect)

    private fun picture(points: List<Position>, fit: CameraFit, fovDegrees: Double, aspect: Double): Picture {
        val forward = normalized(
            doubleArrayOf(
                (fit.target.x - fit.eye.x).toDouble(),
                (fit.target.y - fit.eye.y).toDouble(),
                (fit.target.z - fit.eye.z).toDouble()
            )
        )
        var right = cross(forward, doubleArrayOf(0.0, 1.0, 0.0))
        right = if (abs(right[0]) + abs(right[2]) < 1e-6) doubleArrayOf(1.0, 0.0, 0.0) else normalized(right)
        val up = cross(right, forward)
        val tanY = tan(Math.toRadians(fovDegrees) / 2.0)
        val tanX = tanY * aspect
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (point in points) {
            val v = doubleArrayOf(
                point.x.toDouble() - fit.eye.x,
                point.y.toDouble() - fit.eye.y,
                point.z.toDouble() - fit.eye.z
            )
            val depth = v[0] * forward[0] + v[1] * forward[1] + v[2] * forward[2]
            assertTrue("a probe is behind the camera", depth > 0.0)
            val x = (v[0] * right[0] + v[1] * right[1] + v[2] * right[2]) / (depth * tanX)
            val y = (v[0] * up[0] + v[1] * up[1] + v[2] * up[2]) / (depth * tanY)
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
        }
        return Picture(minX, maxX, minY, maxY)
    }

    /** Look direction (camera → subject) for an orbit at [azimuth] / [elevation] degrees. */
    private fun direction(azimuth: Double, elevation: Double): Position {
        val az = Math.toRadians(azimuth)
        val el = Math.toRadians(elevation)
        return Position(
            (-sin(az) * cos(el)).toFloat(), (-sin(el)).toFloat(), (-cos(az) * cos(el)).toFloat()
        )
    }

    private val model = Aabb(center = Position(2f, 1f, -3f), halfExtent = Position(1f, 0.75f, 0.25f))

    @Test
    fun aRoundModelFillsTheShortSideAtEveryStartingYaw() {
        val ball = Aabb(halfExtent = Position(1f))
        val vertices = (0..60).flatMap { latitude ->
            (0 until 120).map { direction(it * 3.0, latitude * 3.0 - 90.0) }
        }
        val shape = FramingShape(ball)
        vertices.forEach { shape.add(it.x, it.y, it.z) }
        val fov = verticalFovDegreesForFocalLength(37.0)
        val look = stageViewDirection(28f, 18f)
        for (aspect in listOf(9.0 / 20, 1.0, 16.0 / 9)) {
            val widths = (0..90 step 15).map { yaw ->
                val world = Transform(rotation = Rotation(y = yaw.toFloat()))
                val probes = mutableListOf<Position>()
                shape.appendTo(probes, world)
                val fit = fitFramingPoints(ball.transformed(world), probes, look, fov, aspect, shapePadding(400f))!!
                val image = picture(vertices, fit, fov, aspect)
                assertTrue("centre at $yaw° on $aspect: ${image.centreX}, ${image.centreY}",
                    abs(image.centreX) < 0.01 && abs(image.centreY) < 0.02)
                max(image.halfWidth, image.halfHeight)
            }
            assertTrue("fills $widths at $aspect", widths.all { it in 0.80..0.88 })
            assertTrue("same ball at 45 degrees: $widths", widths.max() - widths.min() < 0.025)
        }
    }

    @Test
    fun aTurntableFitsEvenOneLongTipUnderANonuniformParent() {
        val box = Aabb(halfExtent = Position(3f, 2f, 1f))
        val shape = FramingShape(box)
        val vertices = listOf(
            Position(3f, 2f, 1f), Position(-3f, -2f, -1f), Position(0f, 0f, 1f),
            Position(-0.02f, 0.1f, -0.5f),
        )
        vertices.forEach { shape.add(it.x, it.y, it.z) }
        val world = Transform(Position(8f, -4f, 2f), Rotation(15f, 29f, 8f), Position(2f, 3f, 1f))
        val probes = mutableListOf<Position>()
        shape.appendTo(probes, world)
        for (aspect in listOf(0.45, 1.8)) {
            val fit = fitFramingPoints(box.transformed(world), probes, direction(32.0, 18.0), 42.0, aspect, 0.15f)!!
            for (yaw in 0 until 360 step 5) {
                val eye = fit.target - direction(yaw.toDouble(), 18.0) * fit.distance
                val image = picture(vertices.map { world * it }, CameraFit(eye, fit.target), 42.0, aspect)
                assertTrue("yaw $yaw clips", abs(image.centreX) + image.halfWidth <= 1.00001)
                assertTrue("yaw $yaw clips", abs(image.centreY) + image.halfHeight <= 1.00001)
            }
        }
    }

    @Test
    fun aLongRodTurnsAboutItsMiddleEvenWhenOneEndLooksLarger() {
        val rod = Aabb(halfExtent = Position(z = 3f))
        val fit = fitFramingPoints(
            rod, rod.framingProbes(FitMode.Corners), direction(30.0, 0.0), 60.0, 1.0, 0.15f,
        )!!
        // At a 30° half-angle the tangent distance to the 3 m sweep is 3 / sin(30°).
        assertTrue("distance ${fit.distance}", fit.distance in 6f..6.13f)
        assertEquals(0f, fit.target.x, 1e-5f)
        assertEquals(0f, fit.target.z, 1e-5f)
    }

    @Test
    fun aHorizontalTurnFitsTheSameLongSubjectWithOrWithoutAnAnimation() {
        val poses = listOf(
            Aabb(halfExtent = Position(0.20f, 0.15f, 1f)),
            Aabb(Position(y = 0.03f), Position(0.20f, 0.12f, 1f)),
        )
        val corners = poses.flatMap { it.framingProbes(FitMode.Corners) }
        val silhouette = poses.flatMap { it.framingProbes(FitMode.Silhouette) }
        val fov = verticalFovDegreesForFocalLength(28.0)
        val aspect = 0.55
        val elevation = Math.toDegrees(atan2(0.4, 2.75))
        val look = direction(0.0, elevation)
        fun fit(points: List<Position>, orbit: Boolean = true, padding: Float = 0.15f) =
            fitFramingPoints(
                poses.union(), points, look, fov, aspect, padding, orbit,
                keepInside = if (points === silhouette) corners else emptyList(),
            )!!
        val static = fit(poses.first().framingProbes(FitMode.Corners))
        for (framed in listOf(static, fit(corners), fit(silhouette))) {
            assertEquals(static.distance, framed.distance, 0.01f)
            for (yaw in 0 until 360 step 5) {
                val eye = framed.target - direction(yaw.toDouble(), elevation) * framed.distance
                val image = picture(corners, CameraFit(eye, framed.target), fov, aspect)
                assertTrue("yaw $yaw clips", abs(image.centreX) + image.halfWidth <= 1.00001)
                assertTrue("yaw $yaw clips", abs(image.centreY) + image.halfHeight <= 1.00001)
            }
        }
        val fixed = fit(corners, orbit = false)
        val tangent = fit(corners, padding = 0f)
        assertTrue(static.distance > fixed.distance * 2)
        assertEquals(1.0 / 1.15, picture(corners, fixed, fov, aspect).halfWidth, 1e-5)
        assertEquals(1.0, picture(corners, tangent, fov, aspect).halfWidth, 1e-5)
    }

    @Test
    fun anAutomaticSilhouetteKeepsEverySampledPoseCornerInside() {
        val poses = listOf(
            Aabb(Position(x = -0.5f), Position(1f, 0.3f, 1f)),
            Aabb(Position(y = 1f), Position(0.7f, 1.8f, 1.2f)),
        )
        val corners = poses.flatMap { it.framingProbes(FitMode.Corners) }
        val probes = poses.flatMap { it.framingProbes(FitMode.Silhouette) }
        val fit = fitCameraToPoints(
            poses.union(), probes, direction(30.0, 25.0), 52.0, 1.6,
            0.92f, 0.92f, keepInside = corners,
        )!!
        val image = picture(corners, fit, 52.0, 1.6)
        assertTrue(abs(image.centreX) + image.halfWidth <= 1.00001)
        assertTrue(abs(image.centreY) + image.halfHeight <= 1.00001)
    }

    @Test
    fun aCloseUpCanCrossTheTangentAndStopsAtDoubleSize() {
        val face = Aabb(halfExtent = Position(1f, 1f, 0f))
        fun width(padding: Float): Double {
            val fit = fitFramingPoints(face, face.framingProbes(FitMode.Corners),
                Position(z = -1f), 40.0, 1.0, padding)!!
            return picture(face, fit, 40.0, 1.0).halfWidth
        }
        assertEquals(1.0, width(0f), 1e-5)
        assertEquals(1.25, width(-0.2f), 1e-5)
        assertEquals(2.0, width(-1f), 1e-5)
        // A square can turn one metre towards the lens. Its top edge then sets the
        // distance, even though we are looking at it straight on in the opening view.
        val turned = 1.0 / (1.02 + tan(Math.toRadians(20.0)))
        assertEquals(turned, width(DEFAULT_FRAMING_PADDING), 1e-5)
        assertEquals(turned, width(Float.NaN), 1e-5)
    }

    @Test
    fun filament28mmLensFramesTheModelInPortraitAndLandscape() {
        assertFramedWith28mmLens(model, expectedWorld = model)
    }

    @Test
    fun autoCentredRootFramesTheTranslatedModelInPortraitAndLandscape() {
        val root = Transform(position = -model.center)
        // Project the known final geometry independently of the bounds used to aim the camera.
        val bounds = BoundsAccumulator().apply { add(model, root) }.bounds
        assertFramedWith28mmLens(bounds, expectedWorld = model.copy(center = Position()))
    }

    @Test
    fun rotatedRootDoesNotInflateWideSiblingInEitherOrder() {
        val small = Aabb(halfExtent = Position(0.25f))
        val rolled = Transform(position = Position(5f, 0f, 0f), rotation = Rotation(z = 45f))
        val wide = Aabb(halfExtent = Position(4f, 0.5f, 0.5f))
        val roots = listOf(small to rolled, wide to Transform(position = Position()))
        fun measure(order: List<Pair<Aabb, Transform>>) = BoundsAccumulator().apply {
            for ((box, world) in order) add(box, world)
        }.bounds

        val bounds = measure(roots)
        assertEquals(-4f, bounds.min.x, 1e-5f)
        assertEquals(5f + 0.25f * sqrt(2f), bounds.max.x, 1e-5f)
        assertEquals(1f, bounds.extents.y, 1e-5f)
        assertEquals(bounds, measure(roots.reversed()))
    }

    private fun assertFramedWith28mmLens(bounds: Aabb, expectedWorld: Aabb) {
        val cameraFov = framingVerticalFovDegrees(focalLengthMeters = 0.028)
        val lensFov = verticalFovDegreesForFocalLength(28.0)
        for (aspect in listOf(1080.0 / 2340.0, 2340.0 / 1080.0)) {
            val distance = fitDistanceForBounds(bounds, cameraFov, aspect)
            val autoFit = CameraFit(bounds.center + Position(0f, 0f, distance), bounds.center)
            val directFit = fitCameraToBounds(bounds, verticalFovDegrees = cameraFov, aspect = aspect)!!
            for (fit in listOf(autoFit, directFit)) {
                val p = picture(expectedWorld, fit, lensFov, aspect)
                assertEquals(0.0, p.centreX, 1e-5)
                assertEquals(0.0, p.centreY, 1e-5)
                val fill = max(p.halfWidth, p.halfHeight)
                assertTrue(
                    "Unexpected NDC extent $fill at aspect $aspect for $fit",
                    fill > 0.5 && fill < 1.0
                )
            }
        }
    }

    private val fov = 46.4
    private val aspects = listOf(0.4455, 0.81, 1.0, 2.17)
    private val subjects = listOf(
        // The rolling-balls tray: wide, flat, below the origin.
        Aabb(center = Position(0f, -0.493f, 0f), halfExtent = Position(0.885f, 0.097f, 0.885f)),
        // A tall, off-centre figure.
        Aabb(center = Position(1.5f, 0.9f, -2f), halfExtent = Position(0.3f, 0.9f, 0.2f)),
        // A long vehicle.
        Aabb(center = Position(0f, 0.7f, 0f), halfExtent = Position(0.9f, 0.7f, 2.3f)),
    )

    @Test
    fun cornersRetainHistoricalFloatBits() {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (bounds in subjects) for (aspect in aspects)
            for (azimuth in listOf(0.0, 30.0, 135.0, -70.0))
                for (elevation in listOf(0.0, 25.0, 40.0, 75.0)) {
                    val fit = fitCameraToBounds(
                        bounds, direction(azimuth, elevation), fov, aspect, 0.92f, 0.84f
                    )!!
                    val explicit = fitCameraToBounds(
                        bounds, direction(azimuth, elevation), fov, aspect, 0.92f, 0.84f,
                        fitMode = FitMode.Corners
                    )!!
                    assertEquals(fit, explicit)
                    for (value in listOf(fit.eye.x, fit.eye.y, fit.eye.z,
                        fit.target.x, fit.target.y, fit.target.z, fit.distance)) {
                        val bits = value.toRawBits()
                        for (shift in listOf(24, 16, 8, 0)) digest.update((bits ushr shift).toByte())
                    }
                }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        // Captured from the unmodified pre-FitMode solver: 192 poses, seven raw Floats each.
        assertEquals("0e15542bd6f56a279b5a162c869b4aca5c6e59b364f855b5c66d8e1fa50415b6", actual)
    }

    @Test
    fun theBoxTouchesTheFillOnTheBindingAxisAndIsCentredOnBoth() {
        for (bounds in subjects) for (aspect in aspects)
            for (azimuth in listOf(0.0, 30.0, 135.0, -70.0)) for (elevation in listOf(0.0, 25.0, 40.0, 75.0)) {
                val fit = fitCameraToBounds(
                    bounds, direction(azimuth, elevation), fov, aspect, widthFill = 0.92f, heightFill = 0.84f
                )
                val case = "bounds=$bounds aspect=$aspect az=$azimuth el=$elevation"
                assertNotNull(case, fit)
                val p = picture(bounds, fit!!, fov, aspect)
                assertEquals("centred in x — $case", 0.0, p.centreX, 2e-3)
                assertEquals("centred in y — $case", 0.0, p.centreY, 2e-3)
                assertTrue("width ${p.halfWidth} — $case", p.halfWidth <= 0.92 + 2e-3)
                assertTrue("height ${p.halfHeight} — $case", p.halfHeight <= 0.84 + 2e-3)
                val slack = min(0.92 - p.halfWidth, 0.84 - p.halfHeight)
                assertEquals("one axis binds — $case", 0.0, slack, 2e-3)
            }
    }

    /** Independent statement of the six silhouette probes, not the production helper. */
    private fun silhouetteProbes(bounds: Aabb): List<Position> = listOf(
        Position(bounds.min.x, bounds.center.y, bounds.min.z),
        Position(bounds.max.x, bounds.center.y, bounds.min.z),
        Position(bounds.max.x, bounds.center.y, bounds.max.z),
        Position(bounds.min.x, bounds.center.y, bounds.max.z),
        Position(bounds.center.x, bounds.min.y, bounds.center.z),
        Position(bounds.center.x, bounds.max.y, bounds.center.z)
    )

    @Test
    fun silhouetteBringsATallSubjectCloserAndIncreasesItsOccupancy() {
        val bounds = subjects[1]
        val aspect = 0.81
        val look = direction(35.0, 40.0)
        val corners = fitCameraToBounds(bounds, look, fov, aspect)!!
        val silhouette = fitCameraToBounds(bounds, look, fov, aspect, fitMode = FitMode.Silhouette)!!
        val probes = silhouetteProbes(bounds)
        val before = picture(probes, corners, fov, aspect)
        val after = picture(probes, silhouette, fov, aspect)
        assertTrue(silhouette.distance < corners.distance)
        assertTrue(after.halfHeight > before.halfHeight)
        assertEquals(DEFAULT_FRAMING_FILL.toDouble(), after.halfHeight, 2e-3)
        // Geometry at the excluded corners really can be cropped: demonstrate the documented risk
        // with a tangent fit, where the probes consume the full viewport.
        val tangent = fitCameraToBounds(bounds, look, fov, aspect, 1f, 1f, FitMode.Silhouette)!!
        val box = picture(bounds, tangent, fov, aspect)
        assertTrue(box.minY < -1.0 || box.maxY > 1.0 || box.minX < -1.0 || box.maxX > 1.0)
        println("Tall box: halfExtent=${bounds.halfExtent}, azimuth=35, elevation=40, fov=$fov, aspect=$aspect")
        println("Corners: distance=${corners.distance}, probe width=${before.halfWidth}, probe height=${before.halfHeight}")
        println("Silhouette: distance=${silhouette.distance}, probe width=${after.halfWidth}, probe height=${after.halfHeight}")
    }

    @Test
    fun everySilhouetteProbeProjectsInsideTheRequestedFill() {
        for (bounds in subjects) for (aspect in aspects)
            for (azimuth in listOf(0.0, 35.0, 135.0, -70.0))
                for (elevation in listOf(-90.0, -25.0, 0.0, 25.0, 40.0, 75.0, 90.0)) {
                    val fit = fitCameraToBounds(
                        bounds, direction(azimuth, elevation), fov, aspect, 0.92f, 0.84f,
                        fitMode = FitMode.Silhouette
                    )!!
                    val p = picture(silhouetteProbes(bounds), fit, fov, aspect)
                    val case = "bounds=$bounds aspect=$aspect az=$azimuth el=$elevation"
                    assertTrue("left — $case", p.minX >= -0.92 - 2e-3)
                    assertTrue("right — $case", p.maxX <= 0.92 + 2e-3)
                    assertTrue("bottom — $case", p.minY >= -0.84 - 2e-3)
                    assertTrue("top — $case", p.maxY <= 0.84 + 2e-3)
                    assertEquals("centred in x — $case", 0.0, p.centreX, 2e-3)
                    assertEquals("centred in y — $case", 0.0, p.centreY, 2e-3)
                    // Along Y the face centre can constrain depth before either screen axis
                    // fills: the eye must stay outside the probes even when the picture is small.
                    if (abs(elevation) < 90.0) {
                        assertEquals("one axis binds — $case", 0.0,
                            min(0.92 - p.halfWidth, 0.84 - p.halfHeight), 2e-3)
                    }
                }
    }

    @Test
    fun everySeparateAnimationPoseFitsForBothProbeModes() {
        // Extremes occur at different heights/depths. The union's six probes cannot describe them.
        val envelope = AnimationEnvelope(listOf(
            Box(-2f, 3f, -1f, 0.5f, 1f, 0.5f),
            Box(2f, -3f, 1f, 0.75f, 0.5f, 1f),
            Box(0f, 0f, 0f, 0.5f, 1.5f, 0.5f),
        ))
        for (mode in FitMode.entries) for (aspect in aspects)
            for (azimuth in listOf(0.0, 35.0, 135.0))
                for (elevation in listOf(-90.0, 0.0, 40.0, 90.0)) {
                    val fit = fitCameraToBounds(
                        envelope.bounds.toAabb(), direction(azimuth, elevation), fov, aspect,
                        0.92f, 0.84f, mode, animationEnvelope = envelope
                    )!!
                    envelope.poses.forEach { pose ->
                        val points = if (mode == FitMode.Silhouette) silhouetteProbes(pose.toAabb())
                            else pose.toAabb().framingProbes(FitMode.Corners)
                        val p = picture(points, fit, fov, aspect)
                        assertTrue("$mode left $p", p.minX >= -0.922)
                        assertTrue("$mode right $p", p.maxX <= 0.922)
                        assertTrue("$mode bottom $p", p.minY >= -0.842)
                        assertTrue("$mode top $p", p.maxY <= 0.842)
                    }
                }
        val look = direction(35.0, 40.0)
        val fromPoses = fitCameraToBounds(envelope.bounds.toAabb(), look, fov, 0.8,
            fitMode = FitMode.Silhouette, animationEnvelope = envelope)!!
        val fromUnion = fitCameraToBounds(envelope.bounds.toAabb(), look, fov, 0.8,
            fitMode = FitMode.Silhouette)!!
        assertTrue("The envelope must not silently use the union probes",
            abs(fromPoses.distance - fromUnion.distance) > 0.01f)
    }

    @Test
    fun theCameraLooksAlongTheRequestedDirection() {
        val bounds = subjects[0]
        val fit = fitCameraToBounds(bounds, direction(0.0, 40.0), fov, 0.81)!!
        val d = fit.eye - fit.target
        assertEquals(40.0, Math.toDegrees(atan2(d.y.toDouble(), d.z.toDouble())), 0.01)
        assertEquals(0f, fit.eye.x, 1e-4f)
    }

    @Test
    fun theTargetSitsAtTheDepthOfTheBoxCentre() {
        // The orbit pivot: on the optical axis, level with the subject — not in front of or
        // behind it, so an orbit turns around the box.
        for (bounds in subjects) {
            val look = direction(30.0, 25.0)
            val fit = fitCameraToBounds(bounds, look, fov, 1.0)!!
            val toCentre = bounds.center - fit.target
            val alongView = toCentre.x * look.x + toCentre.y * look.y + toCentre.z * look.z
            assertEquals(0f, alongView, 1e-3f)
        }
    }

    @Test
    fun straightDownIsFramedToo() {
        val bounds = subjects[0]
        val fit = fitCameraToBounds(bounds, Position(0f, -1f, 0f), fov, 0.81, 0.9f, 0.9f)
        assertNotNull(fit)
        assertTrue(fit!!.eye.y > bounds.max.y)
        assertEquals(bounds.center.x, fit.eye.x, 1e-4f)
        assertEquals(bounds.center.z, fit.eye.z, 1e-4f)
    }

    @Test
    fun aRelativelyWiderVisibleAreaBringsAWidthBoundSubjectCloser() {
        // What `contentPadding` changes for the fit: only the aspect ratio. A portrait surface
        // whose bottom half is covered is a relatively wider area, so a tray that was bound by
        // the width can be framed from closer — this is the size the pose refit wins back.
        val bounds = subjects[0]
        val look = direction(0.0, 40.0)
        val full = fitCameraToBounds(bounds, look, fov, 1080.0 / 2400.0)!!
        val halfCovered = fitCameraToBounds(bounds, look, fov, 1080.0 / 1200.0)!!
        assertTrue(halfCovered.distance < full.distance)
    }

    @Test
    fun theDefaultFillLeavesATenthOnEachSide() {
        val bounds = subjects[2]
        val fit = fitCameraToBounds(bounds, verticalFovDegrees = fov, aspect = 1.0)!!
        val p = picture(bounds, fit, fov, 1.0)
        assertEquals(DEFAULT_FRAMING_FILL.toDouble(), max(p.halfWidth, p.halfHeight), 2e-3)
    }

    @Test
    fun aFlatBoxIsFramedOnItsOnlyExtent() {
        val card = Aabb(halfExtent = Position(0.5f, 0.25f, 0f))
        val fit = fitCameraToBounds(card, verticalFovDegrees = fov, aspect = 1.0, widthFill = 1f, heightFill = 1f)!!
        val p = picture(card, fit, fov, 1.0)
        assertEquals(1.0, p.halfWidth, 2e-3)
        assertEquals(0.5, p.halfHeight, 2e-3)
    }

    @Test
    fun nothingToFrameIsNull() {
        for (mode in FitMode.entries) {
            assertNull(fitCameraToBounds(Aabb(), verticalFovDegrees = fov, aspect = 1.0, fitMode = mode))
            val broken = Aabb(halfExtent = Position(Float.POSITIVE_INFINITY, 1f, 1f))
            assertNull(fitCameraToBounds(broken, verticalFovDegrees = fov, aspect = 1.0, fitMode = mode))
        }
    }
}

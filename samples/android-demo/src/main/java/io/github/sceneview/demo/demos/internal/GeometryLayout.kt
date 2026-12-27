package io.github.sceneview.demo.demos.internal

import io.github.sceneview.Aabb
import io.github.sceneview.CameraFit
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlin.math.cos
import kotlin.math.sin

/**
 * The primitives [io.github.sceneview.demo.demos.GeometryDemo] shows, in display order — one per
 * built-in geometry composable of `SceneScope` (`CubeNode`, `SphereNode`, `CylinderNode`,
 * `ConeNode`, `TorusNode`, `CapsuleNode`, `PlaneNode`).
 */
internal enum class GeometryShape { Cube, Sphere, Cylinder, Cone, Torus, Capsule, Plane }

/**
 * Layout + framing arithmetic for [io.github.sceneview.demo.demos.GeometryDemo]. Its notes on the
 * frustum and the orbit distance hold for the other procedural demos too (`TorusKnot`,
 * `LinesPathsScene`).
 *
 * ### Layout: a place on the stand per shape, whatever is hidden
 *
 * The seven shapes rest on a round stand, the sphere in the middle and the others around it.
 * Hiding a shape leaves its place empty and nothing else moves. The camera frames the stand, not
 * the shapes, so a chip tap can never reframe the scene. That is also why the demo runs with
 * `autoCenterContent = false`: the library would otherwise re-centre the survivors on every
 * toggle. A round stand looks the same from every side, so one layout suits every window and
 * every angle of the turn.
 *
 * ### Frustum model
 *
 * `SceneView`'s camera is configured through [io.github.sceneview.node.CameraNode.focalLength]
 * (28 mm by default), which Filament's `setLensProjection` resolves against a full-frame
 * **24 mm sensor height** — see [io.github.sceneview.verticalFovDegreesForFocalLength]. The
 * visible half-height at distance `d` is therefore `d · 12 / focalLength`, and the half-width is
 * that times the viewport aspect. The vertical field of view is the fixed one: a landscape
 * window sees the same height and more width.
 *
 * ### Orbit distance
 *
 * The camera is built with `createDefaultCameraManipulator(eyePosition, targetPosition)` from
 * [framing] and `autoCenterContent` is off, so the orbit distance is exactly `|eye − target|`.
 * With `autoCenterContent = true` the library moves the content onto the origin and the distance
 * becomes the *length* of the eye vector whatever the target says (#2873, #2930) — the trap the
 * demos citing this note have to account for.
 */
internal object GeometryLayout {

    // ── Shapes ───────────────────────────────────────────────────────────────────────────────────

    /** Cube edge, in metres. */
    const val CUBE_EDGE = 0.22f

    const val SPHERE_RADIUS = 0.14f

    const val CYLINDER_RADIUS = 0.10f
    const val CYLINDER_HEIGHT = 0.26f

    const val CONE_RADIUS = 0.13f
    const val CONE_HEIGHT = 0.26f

    /** Ring radius (centre of the tube) and tube radius. */
    const val TORUS_MAJOR_RADIUS = 0.105f
    const val TORUS_MINOR_RADIUS = 0.042f

    /** Capsule radius and the height of its cylindrical section (the caps add `2 · radius`). */
    const val CAPSULE_RADIUS = 0.08f
    const val CAPSULE_HEIGHT = 0.13f

    /** Edge of the square plane. */
    const val PLANE_EDGE = 0.24f

    /** The plane has no thickness: raised a little, its shadow shows that it is a sheet. */
    const val PLANE_LIFT = 0.02f

    // ── Stand ────────────────────────────────────────────────────────────────────────────────────

    /** The stand's top is the ground of the scene, `y = 0`. */
    const val STAND_RADIUS = 0.62f
    const val STAND_THICKNESS = 0.03f

    /** Centre of the stand to the centre of the six shapes around it, which stand as far apart. */
    const val RING_RADIUS = 0.42f

    /** The six shapes around the sphere, counterclockwise from the right of the opening shot. */
    val RING = listOf(
        GeometryShape.Capsule,
        GeometryShape.Cone,
        GeometryShape.Cylinder,
        GeometryShape.Cube,
        GeometryShape.Torus,
        GeometryShape.Plane,
    )

    /** Where [shape] rests on the stand: the tall ones at the back, the flat ones in front. */
    fun position(shape: GeometryShape): Position {
        val y = restHeight(shape)
        val slot = RING.indexOf(shape)
        if (slot < 0) return Position(y = y)
        val angle = Math.toRadians(slot * 360.0 / RING.size)
        return Position(RING_RADIUS * cos(angle).toFloat(), y, -RING_RADIUS * sin(angle).toFloat())
    }

    /** Height of the shape's centre once it rests on the stand. */
    private fun restHeight(shape: GeometryShape): Float = when (shape) {
        GeometryShape.Cube -> CUBE_EDGE / 2f
        GeometryShape.Sphere -> SPHERE_RADIUS
        GeometryShape.Cylinder -> CYLINDER_HEIGHT / 2f
        GeometryShape.Cone -> CONE_HEIGHT / 2f
        GeometryShape.Torus -> TORUS_MINOR_RADIUS
        GeometryShape.Capsule -> CAPSULE_RADIUS
        GeometryShape.Plane -> PLANE_LIFT
    }

    /** How [shape] is turned: two faces of the cube in view, the capsule lying on its side. */
    fun rotation(shape: GeometryShape): Rotation = when (shape) {
        GeometryShape.Cube -> Rotation(y = 30f)
        GeometryShape.Capsule -> Rotation(x = 90f, y = 50f)
        GeometryShape.Plane -> Rotation(y = 20f)
        else -> Rotation()
    }

    // ── Camera ───────────────────────────────────────────────────────────────────────────────────

    /** A little longer than `CameraNode`'s 28 mm, which stretches the shapes near the edges. */
    const val FOCAL_LENGTH_MM = 37.0

    /** How far above the horizon the camera sits, in degrees: enough to see between the shapes. */
    const val CAMERA_PITCH_DEGREES = 30f

    /** Share of the free band's height [BOUNDS] may span. */
    const val VERTICAL_FILL = 0.80f

    /**
     * What the camera frames: the stand and the space its shapes take above it, the same at every
     * angle it turns to. [fitCameraToBounds] fits the corners of a box and a round stand has none,
     * so the box is a tenth narrower than the stand: the rim then lands where the corners would.
     */
    val BOUNDS = Aabb(
        center = Position(y = (2f * SPHERE_RADIUS - STAND_THICKNESS) / 2f),
        halfExtent = Position(
            x = 0.9f * STAND_RADIUS,
            y = (2f * SPHERE_RADIUS + STAND_THICKNESS) / 2f,
            z = 0.9f * STAND_RADIUS,
        ),
    )

    /**
     * The opening shot: the stand seen from [CAMERA_PITCH_DEGREES] above the horizon in a free band
     * of [aspect] (width / height).
     *
     * The band itself is handed to `SceneView(contentPadding = …)`: the camera projects into it, and
     * this only has to fill it.
     *
     * @param distance Overrides the fitted distance, keeping the direction and the target — the
     *                 `?cameraDistance=` deep-link parameter QA flows use.
     */
    fun framing(aspect: Float, distance: Float? = null): CameraFit {
        val pitch = Math.toRadians(CAMERA_PITCH_DEGREES.toDouble())
        val towardsStand = Position(0f, -sin(pitch).toFloat(), -cos(pitch).toFloat())
        val fit = checkNotNull(
            fitCameraToBounds(
                bounds = BOUNDS,
                direction = towardsStand,
                verticalFovDegrees = verticalFovDegreesForFocalLength(FOCAL_LENGTH_MM),
                // A square band while the layout has not measured one yet.
                aspect = if (aspect.isFinite() && aspect > 0f) aspect.toDouble() else 1.0,
                widthFill = 1f,
                heightFill = VERTICAL_FILL,
            )
        ) { "the stand has a volume to frame" }
        return if (distance == null) fit else fit.copy(eye = fit.target - towardsStand * distance)
    }
}

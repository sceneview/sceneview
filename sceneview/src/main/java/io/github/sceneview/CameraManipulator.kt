package io.github.sceneview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.Inertia
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import java.util.WeakHashMap

/**
 * Creates and remembers a [CameraGestureDetector.CameraManipulator] whose camera starts
 * [orbitRadius] metres from [targetPosition], along
 * [io.github.sceneview.gesture.DEFAULT_ORBIT_DIRECTION] — the same gentle 3/4 angle as the
 * default [CameraNode], so `orbitRadius = 2.78f` reproduces the stock framing.
 *
 * This is the distance-first spelling of `rememberCameraManipulator` (it mirrors the iOS
 * `CameraControls.orbitRadius`). Under the default `autoCenterContent = true` the subject sits on
 * the origin, so with the default target [orbitRadius] is exactly the camera-to-subject distance
 * — no vector length to compute. See [io.github.sceneview.gesture.orbitEyePosition] for the
 * derivation.
 *
 * ```kotlin
 * SceneView(
 *     cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
 * ) { ModelNode(modelInstance) }
 * ```
 *
 * A one-finger drag as long as the shorter side of the view turns the camera about half a turn.
 * Vertical drags have the same gain, within the pitch limits.
 *
 * ### Changing the radius or the target
 *
 * The manipulator is keyed on [orbitRadius], [targetPosition] and [key]: pass a new value (a
 * radius derived from a model's measured size, a target that moves once the model has loaded)
 * and a fresh manipulator frames it. `SceneView` glides the camera from the pose on screen to the
 * new framing over ~0.6 s instead of cutting. A rebuild starts a new orbit, so the user's current
 * orbit angle is replaced by the default 3/4 view: derive the radius once from what it depends
 * on, don't animate it frame by frame.
 *
 * [creator] is not a key (a lambda that captures a value re-created on recomposition is a new
 * instance every time): a different [creator] is used at the next rebuild — change [key] to make
 * that happen now.
 *
 * ### Going back to the start
 *
 * Use [SceneCameraState.recenter] to restore the orbit without rebuilding it.
 *
 * ```kotlin
 * val camera = rememberSceneCameraState()
 * SceneView(
 *     cameraState = camera,
 *     cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
 *     onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> camera.recenter() }),
 * )
 * ```
 *
 * ### Inertia
 *
 * A flick keeps the camera turning (or panning, or zooming) after the finger lifts, then slows
 * down to a stop — [Inertia.Default]. Pass `inertia = Inertia.None` for a camera that stops
 * dead on release. Changing it does not rebuild the manipulator.
 *
 * @param orbitRadius    Camera-to-target distance in metres. Must be `> 0`.
 * @param targetPosition Point in world space the camera orbits around and initially looks at
 *                       (optional; defaults to the origin).
 * @param inertia        How orbit, pan and pinch coast after release. Applied to the manipulator
 *                       [creator] returns when it is a
 *                       [CameraGestureDetector.DefaultCameraManipulator]. Never rebuilds it.
 * @param key            Any value, like the key of `remember(key) { }`: when it changes, the
 *                       manipulator is rebuilt by [creator] at its starting framing and the
 *                       camera glides back there. `null` (the default) never triggers a rebuild
 *                       on its own.
 * @param creator        Factory for the manipulator. Override to set a custom orbit speed, etc.
 *                       Called again whenever [orbitRadius], [targetPosition] or [key] changes —
 *                       not when only the lambda instance changes.
 */
@Composable
fun rememberCameraManipulator(
    orbitRadius: Float,
    targetPosition: Position? = null,
    inertia: Inertia = Inertia.Default,
    key: Any? = null,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitRadius = orbitRadius, targetPosition = targetPosition)
    }
): CameraGestureDetector.CameraManipulator =
    // Keyed on the framing inputs. The keyless `remember(creator)` this replaces built the
    // manipulator once and silently ignored every later radius, which pushed callers into
    // rebuilding it themselves — and every such rebuild used to be a visible camera cut.
    remember(orbitRadius, targetPosition, key) { creator() }.also { it.applyInertia(inertia) }

/**
 * The `orbitRadius` [rememberCameraManipulator] without a `key`: same manipulator, same keys on
 * [orbitRadius] and [targetPosition], never rebuilt on demand.
 *
 * Kept visible on purpose: `key` sits before the trailing [creator] lambda, so without this
 * overload `rememberCameraManipulator(3f, target, Inertia.None, factory)` would still compile and
 * silently pass `factory` as the key. Kotlin resolves every call that does not name `key` here.
 */
@Composable
fun rememberCameraManipulator(
    orbitRadius: Float,
    targetPosition: Position? = null,
    inertia: Inertia = Inertia.Default,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitRadius = orbitRadius, targetPosition = targetPosition)
    }
): CameraGestureDetector.CameraManipulator = rememberCameraManipulator(
    orbitRadius = orbitRadius,
    targetPosition = targetPosition,
    inertia = inertia,
    key = null,
    creator = creator,
)

/**
 * Binary-compatibility shim for the pre-`inertia` descriptor of the `orbitRadius`
 * [rememberCameraManipulator]: keeps a library compiled against the old signature linking, with
 * the default [Inertia].
 */
@Deprecated(
    "Binary-compatibility overload. Use the rememberCameraManipulator overload that takes `inertia`.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun rememberCameraManipulator(
    orbitRadius: Float,
    targetPosition: Position? = null,
    creator: () -> CameraGestureDetector.CameraManipulator = {
        createDefaultCameraManipulator(orbitRadius = orbitRadius, targetPosition = targetPosition)
    }
): CameraGestureDetector.CameraManipulator = rememberCameraManipulator(
    orbitRadius = orbitRadius,
    targetPosition = targetPosition,
    inertia = Inertia.Default,
    creator = creator,
)

/**
 * `SceneView`'s own default manipulator: an orbit that starts where [cameraNode] stands. Keyed on
 * the camera and deliberately **not** on its position, which is read once: the camera follows the
 * manipulator, so its position changes on every orbit. Keying on it, as the public overloads key on
 * what callers pass (#4838), would rebuild the manipulator and re-home the camera on every
 * recomposition after the user moved it.
 *
 * A camera that comes back finds the orbit it was left on, with its target and its home, unless
 * something else, the app or a stage, has moved it since.
 *
 * @param creator Builds the manipulator from the eye position; injectable for tests, which cannot
 *                load Filament's native `Manipulator`.
 */
@Composable
internal fun rememberDefaultCameraManipulator(
    cameraNode: CameraNode,
    creator: (eyePosition: Position) -> CameraGestureDetector.CameraManipulator = { eyePosition ->
        createDefaultCameraManipulator(eyePosition = eyePosition)
    },
): CameraGestureDetector.CameraManipulator {
    val orbits = remember { WeakHashMap<CameraNode, CameraGestureDetector.CameraManipulator>() }
    return remember(cameraNode) {
        orbits[cameraNode]?.takeIf(cameraNode::isWhereLeftBy)
            ?: creator(cameraNode.worldPosition).also { orbits[cameraNode] = it }
    }
}

/** Sets [inertia] on the manipulator when it is the stock one (a plain property write). */
internal fun CameraGestureDetector.CameraManipulator.applyInertia(inertia: Inertia) {
    val stock = this as? CameraGestureDetector.DefaultCameraManipulator ?: return
    if (stock.inertia != inertia) stock.inertia = inertia
}

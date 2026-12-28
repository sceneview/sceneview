package io.github.sceneview

import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import io.github.sceneview.gesture.CameraGestureDetector

/**
 * Control the camera of one [SceneView] from a button or gesture. Create it with
 * [rememberSceneCameraState] and pass it as `cameraState`. This keeps [SceneStage.Studio] active.
 * Use a separate state for each view. If two views share one, the last attached view receives
 * requests until it leaves composition, then the remaining view takes over.
 *
 * ```kotlin
 * val camera = rememberSceneCameraState()
 * SceneView(stage = SceneStage.Studio, cameraState = camera) { ModelNode(instance) }
 * Button(onClick = camera::recenter) { Text("Recenter") }
 * ```
 */
@Stable
class SceneCameraState internal constructor() {
    private val bindings = mutableListOf<() -> Unit>()
    private var warnedShared = false
    private var warnedUnavailable = false

    internal fun attach(recenter: () -> Unit): () -> Unit {
        if (bindings.isNotEmpty() && !warnedShared) {
            warnedShared = true
            Log.w(
                "SceneView",
                "Multiple SceneViews share a SceneCameraState. Only the last attached view " +
                    "receives recenter(). Call rememberSceneCameraState() once per SceneView.",
            )
        }
        bindings.add(recenter)
        return { bindings.remove(recenter) }
    }

    /**
     * Glide back to the starting view after an orbit, pan or zoom. A framing [SceneStage] or the
     * default orbit on a single unscaled model measures the current content and viewport again.
     * Replacing the subject keeps your angle until this call returns to the opening angle.
     * With `cameraManipulator = null`, nothing
     * moves the camera there: it cuts to the framed view, and takes back a camera that your code
     * moved. Without stage framing, the default orbit (including [rememberCameraManipulator])
     * returns to its configured home.
     *
     * Call on the main thread. Repeated calls to the same destination keep the glide in
     * progress. Dragging or pinching interrupts it, even if the gesture had already begun.
     * Custom cameras opt in through [CameraGestureDetector.CameraManipulator.recenter].
     * A camera path owns its pose even while paused. Remove it before calling [recenter].
     * An attached path, an unbound state or a camera that cannot recenter logs a warning once.
     */
    @MainThread
    fun recenter() {
        bindings.lastOrNull()?.invoke() ?: warnUnavailable(
            "SceneCameraState.recenter() has no attached view. Pass cameraState to " +
                "SceneView and call recenter() while it is in composition."
        )
    }

    internal fun warnUnavailable(message: String) {
        if (warnedUnavailable) return
        warnedUnavailable = true
        Log.w("SceneView", message)
    }
}

/** Remember a [SceneCameraState] for the `cameraState` parameter of [SceneView]. */
@Composable
fun rememberSceneCameraState(): SceneCameraState = remember { SceneCameraState() }

@Composable
internal fun BindSceneCameraState(
    state: SceneCameraState?,
    stage: StageState,
    manipulator: CameraGestureDetector.CameraManipulator?,
    gate: FrameRateGate,
    pathAttached: Boolean = false,
) {
    if (state == null) return
    // Replacing an orbit in one of two views must not change their attachment order.
    val current = rememberUpdatedState(manipulator)
    val onPath = rememberUpdatedState(pathAttached)
    DisposableEffect(state, stage, gate) {
        val detach = state.attach {
            when {
                onPath.value -> state.warnUnavailable(
                    "A camera path controls this view. Set cameraPath = null before calling " +
                        "SceneCameraState.recenter()."
                )
                stage.plan.framing -> {
                    stage.requestRecenter()
                    gate.requestRender()
                }
                current.value?.recenter() == true -> gate.requestRender()
                else -> state.warnUnavailable(
                    "No camera handled SceneCameraState.recenter(). Omit cameraManipulator to " +
                        "use the default orbit, or override CameraManipulator.recenter() and return true."
                )
            }
        }
        onDispose(detach)
    }
}

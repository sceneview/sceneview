package io.github.sceneview

import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import io.github.sceneview.gesture.CameraGestureDetector

/**
 * Control the camera of one [SceneView] from a button or gesture. Create it with
 * [rememberSceneCameraState] and pass it as `cameraState`. This keeps [SceneStage.Studio] active.
 *
 * ```kotlin
 * val camera = rememberSceneCameraState()
 * SceneView(stage = SceneStage.Studio, cameraState = camera) { ModelNode(instance) }
 * Button(onClick = camera::recenter) { Text("Recenter") }
 * ```
 */
@Stable
class SceneCameraState internal constructor() {
    internal var onRecenter: (() -> Unit)? = null

    /**
     * Glide back to the starting view after an orbit, pan or zoom. A framing [SceneStage]
     * measures the current content and viewport again. Without stage framing, the default orbit
     * (including [rememberCameraManipulator]) returns to its configured home.
     *
     * Call on the main thread. A new gesture stops the glide. Does nothing while detached,
     * with `cameraManipulator = null`, or for manipulators without an orbit home.
     */
    @MainThread
    fun recenter() {
        onRecenter?.invoke()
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
) {
    if (state == null) return
    DisposableEffect(state, stage, manipulator, gate) {
        val recenter: () -> Unit = {
            if (stage.plan.framing) {
                stage.requestRecenter()
                gate.requestRender()
            } else if (manipulator is CameraGestureDetector.DefaultCameraManipulator) {
                manipulator.recenter()
                gate.requestRender()
            }
        }
        state.onRecenter = recenter
        onDispose {
            if (state.onRecenter === recenter) state.onRecenter = null
        }
    }
}

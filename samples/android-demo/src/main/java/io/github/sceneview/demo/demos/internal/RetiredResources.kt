package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key

/**
 * Releases the resources retired by [current] once the composition that hands [current] to the
 * scene has applied. Call it in the same composition as `SceneView`, right after it, never in a
 * parent composition: `SceneView` unbinds the old value in its own `DisposableEffect`, and only a
 * `SideEffect` of that same composition is guaranteed to run after it (#4330, #4436).
 *
 * Moved out of the retired `StudioBackdrop.kt` when the Materials demo was removed (#5764).
 */
@Composable
internal fun <T> ReleaseRetiredStudioResources(
    current: T?,
    retired: MutableList<T>,
    release: (T) -> Unit,
) {
    key(current) {
        // Capture only the resources retired by the value this composition hands to SceneView.
        // SideEffect runs after its DisposableEffect has synchronously unbound the old pair;
        // frame-clock callbacks alone do not prove that the replacement was applied (#4436).
        val replaced = retired.toList()
        SideEffect {
            replaced.forEach {
                release(it)
                retired.remove(it)
            }
        }
    }
}

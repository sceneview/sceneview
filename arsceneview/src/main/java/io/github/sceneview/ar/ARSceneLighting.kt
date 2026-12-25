package io.github.sceneview.ar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.node.LightNode

/**
 * Keeps [light] in the scene for as long as this view uses it.
 *
 * The scene may be shared with another view and the light may belong to the caller, so both
 * outlive this view: the light leaves the scene when it is replaced and when the view leaves
 * the composition. [onRemoved] then runs, unless the light was destroyed first.
 */
@Composable
internal fun ARSceneLight(
    nodeManager: SceneNodeManager,
    light: LightNode?,
    onRemoved: (LightNode) -> Unit = {},
) {
    DisposableEffect(nodeManager, light) {
        light?.let { nodeManager.addNode(it) }
        onDispose {
            light?.let {
                nodeManager.removeNode(it)
                if (!it.isDestroyed) onRemoved(it)
            }
        }
    }
}

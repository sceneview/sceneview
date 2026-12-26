package io.github.sceneview.ar

import androidx.compose.runtime.staticCompositionLocalOf
import com.google.ar.core.Plane
import io.github.sceneview.ar.node.AnchorNode

/**
 * The [result] of an [AutoPlacementScene] that the app draws with an [AnchorNode] of its own.
 *
 * A drag gives that node a new anchor. The scene follows it there: on the detached one, it would
 * ask the user to point the camera back at an object that is under their finger.
 */
internal class OwnNodePlacement(val result: AutoPlacementResult, private val state: AutoPlacementState) {

    private var isAdjusting = false

    fun onMoveBegin(node: AnchorNode) {
        endAdjustment()
        result.ownNode = node
        isAdjusting = state.beginAdjustment()
    }

    /** The node has its new anchor, on [plane] if the drag led it to one. */
    fun onMoveEnd(node: AnchorNode, hasMoved: Boolean, plane: Plane?) {
        result.followOwnNode(node, hasMoved, plane, state)
        endAdjustment()
    }

    /** The node leaves. Returns `true` when [result] keeps its anchor, for the node that comes next. */
    fun onDestroy(node: AnchorNode): Boolean {
        if (result.ownNode !== node) return false
        endAdjustment()
        return result.keepAnchorOfOwnNode()
    }

    private fun endAdjustment() {
        if (isAdjusting) state.endAdjustment()
        isAdjusting = false
    }
}

internal val LocalOwnNodePlacement = staticCompositionLocalOf<OwnNodePlacement?> { null }

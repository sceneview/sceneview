package io.github.sceneview.ar

import androidx.compose.runtime.staticCompositionLocalOf
import com.google.ar.core.Anchor
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Pose
import io.github.sceneview.ar.node.InstantPlacementPose

/** A tap waiting for depth, or an automatic placement already easing onto its final anchor. */
internal class InstantPlacement private constructor(
    val anchor: Anchor,
    val point: InstantPlacementPoint?,
    val refinement: InstantPlacementPose,
) {
    constructor(anchor: Anchor, point: InstantPlacementPoint, heldAnchor: Anchor) :
        this(anchor, point, InstantPlacementPose(heldAnchor::getPose, heldAnchor::detach))

    companion object {
        /**
         * The old node anchor detaches on replacement. Keep the start relative to the new
         * anchor so world-origin corrections during the blend move both ends together.
         */
        fun resolved(anchor: Anchor, heldPose: Pose): InstantPlacement {
            val offset = anchor.pose.inverse().compose(heldPose)
            return InstantPlacement(anchor, null, InstantPlacementPose({ anchor.pose.compose(offset) }, {}))
        }
    }
}

internal val LocalInstantPlacement = staticCompositionLocalOf<InstantPlacement?> { null }

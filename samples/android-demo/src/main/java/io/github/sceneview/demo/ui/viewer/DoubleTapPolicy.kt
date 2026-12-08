package io.github.sceneview.demo.ui.viewer

import kotlin.math.abs

/** Manual or automatic orbit angle is irrelevant: compare the radius (10%) and pivot (1%) only. */
internal fun shouldCloseUp(distance: Float, homeDistance: Float, targetDisplacement: Float, closeUp: Boolean): Boolean =
    !closeUp && homeDistance.isFinite() && homeDistance > 0f && distance.isFinite() &&
        targetDisplacement.isFinite() && targetDisplacement >= 0f &&
        abs(distance - homeDistance) <= homeDistance * 0.1f &&
        targetDisplacement <= homeDistance * 0.01f

package io.github.sceneview.demo.ui.viewer

/** A double tap closes in only while the eye is within 10% of its starting view. */
internal fun shouldCloseUp(eyeDisplacement: Float, homeDistance: Float, closeUp: Boolean): Boolean =
    !closeUp && homeDistance.isFinite() && homeDistance > 0f &&
        eyeDisplacement.isFinite() && eyeDisplacement <= homeDistance * 0.1f


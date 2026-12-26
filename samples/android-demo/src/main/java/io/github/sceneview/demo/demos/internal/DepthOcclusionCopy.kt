package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings

/**
 * What Depth Occlusion's state pill says: the state, then its **consequence**, what the user
 * should therefore *see*. Occlusion is only legible as a contrast between two frames, and a still
 * one, on the screen or in a bug report's screenshot, can only carry it in words (#3340).
 */
internal class DepthOcclusionCopy(private val strings: DemoStrings) {

    /** Title line of the state pill. Short enough to read without stopping. */
    fun stateTitle(occlusionOn: Boolean): String =
        if (occlusionOn) strings.get(R.string.ui_occlusion_on) else strings.get(R.string.ui_occlusion_off)

    /**
     * Second line of the pill: an observable outcome, never a mechanism — "real objects hide the
     * model", not "the camera quad writes gl_FragDepth".
     */
    fun stateConsequence(occlusionOn: Boolean): String =
        if (occlusionOn) {
            strings.get(R.string.ui_real_objects_in_front_of_the_model_hide_it)
        } else {
            strings.get(R.string.ui_the_model_draws_over_everything_however_close)
        }
}

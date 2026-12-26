@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.demo

import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.RenderQuality

/**
 * What the scenes of the app are drawn with, unless a demo chooses for itself.
 *
 * @property savings holds [RenderQuality.Adaptive] at these savings while a scene moves, instead of
 * letting it measure.
 */
internal data class DemoQuality(val renderQuality: RenderQuality, val savings: AdaptiveSavings? = null) {

    companion object {
        /** A scene stays fluid on a weak phone. */
        val Adaptive = DemoQuality(RenderQuality.Adaptive)

        /** The same picture on every run: captures and tests. */
        val Default = DemoQuality(RenderQuality.Default)

        /**
         * Reads `--es quality <spec>`, to compare on a phone what each saving brings:
         *
         * - `default` or `adaptive`;
         * - or the savings to hold, joined by `+`: a percentage of the width and height, `shadows`
         *   and `ssao`. `67`, `shadows` and `67+shadows+ssao` are three examples.
         *
         * `null` for anything else.
         */
        fun parse(spec: String?): DemoQuality? = when (spec) {
            null -> null
            "default" -> Default
            "adaptive" -> Adaptive
            else -> spec.split("+")
                .fold<_, AdaptiveSavings?>(AdaptiveSavings()) { savings, part -> savings?.plus(part) }
                ?.let { DemoQuality(RenderQuality.Adaptive, it) }
        }

        private fun AdaptiveSavings.plus(part: String): AdaptiveSavings? = when (part) {
            "shadows" -> copy(hardShadows = true)
            "ssao" -> copy(noAmbientOcclusion = true)
            else -> part.toIntOrNull()?.takeIf { it in 25..100 }?.let { copy(resolutionScale = it / 100f) }
        }
    }
}

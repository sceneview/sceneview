@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.demo

import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.RenderQuality

internal data class DemoQuality(val renderQuality: RenderQuality, val savings: AdaptiveSavings? = null) {
    companion object {
        val Adaptive = DemoQuality(RenderQuality.Adaptive)
        val Default = DemoQuality(RenderQuality.Default)

        /** Debug extra `--es quality default|adaptive|67+shadows+ssao+aa`. */
        fun parse(spec: String?): DemoQuality? {
            when (spec) {
                null -> return null
                "default" -> return Default
                "adaptive" -> return Adaptive
            }
            var savings = AdaptiveSavings()
            for (part in spec.split('+')) {
                savings = when (part) {
                    "shadows" -> savings.copy(hardShadows = true)
                    "ssao" -> savings.copy(noAmbientOcclusion = true)
                    "aa" -> savings.copy(noAntiAliasing = true)
                    else -> {
                        val percent = part.toIntOrNull()?.takeIf { it in 25..100 } ?: return null
                        savings.copy(resolutionScale = percent / 100f)
                    }
                }
            }
            return DemoQuality(RenderQuality.Adaptive, savings)
        }
    }
}

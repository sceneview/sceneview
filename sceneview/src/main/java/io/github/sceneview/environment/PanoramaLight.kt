package io.github.sceneview.environment

import io.github.sceneview.math.Color
import io.github.sceneview.math.Direction

/** Estimated directional light from an LDR panorama, in world space, linear RGB and lux. */
@io.github.sceneview.ExperimentalSceneViewApi
data class PanoramaLight(val direction: Direction, val color: Color, val intensity: Float)

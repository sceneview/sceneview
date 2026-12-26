package io.github.sceneview.demo.demos.internal

/** GLSL's `smoothstep` between 0 and 1: clamps [t], then eases both ends. */
internal fun smoothstep(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** GLSL's `smoothstep`: 0 up to [edge0], 1 from [edge1] on, eased in between. */
internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float = smoothstep((x - edge0) / (edge1 - edge0))

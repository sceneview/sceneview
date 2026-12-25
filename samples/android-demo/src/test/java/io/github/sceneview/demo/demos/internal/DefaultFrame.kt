package io.github.sceneview.demo.demos.internal

/** Width / height of the Play Store phone capture viewport (1440 × 2706, top bar excluded). */
internal const val PHONE_PORTRAIT_ASPECT = 0.532f

/** The narrowest viewport a procedural demo is expected to meet — a tall phone, chrome on. */
internal const val NARROWEST_EXPECTED_ASPECT = 0.45f

/** Half-width a viewport of [aspect] shows at [distance] through the default 28 mm lens, in metres. */
internal fun frameHalfWidth(distance: Float, aspect: Float): Float = distance * 12f / 28f * aspect

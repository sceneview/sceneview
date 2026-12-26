package io.github.sceneview.demo.demos.internal

/** The bundled Phoenix at 0.001 metres per unit, relative to its rest-box centre. */
internal object PhoenixFlight {
    const val ASSET = "models/phoenix_bird.glb"

    // Skin every vertex of Take 001 at 120 Hz, including transparent feather edges. In the
    // (radius, y) plane, intersect the outer support lines of ±y + slope * radius for slopes
    // 0, 0.5, 1.5, 4 and the maximum radius. Round outwards. Spinning this outline covers
    // every pairing of the 3.33 s clip and 24 s turn, including independently paused poses.
    val profile = listOf(
        DemoMath.SpinRing(y = 0.342f, radius = 0.310f),
        DemoMath.SpinRing(y = 0.251f, radius = 0.492f),
        DemoMath.SpinRing(y = 0.079f, radius = 0.606f),
        DemoMath.SpinRing(y = -0.065f, radius = 0.642f),
        DemoMath.SpinRing(y = -0.180f, radius = 0.642f),
        DemoMath.SpinRing(y = -0.315f, radius = 0.609f),
        DemoMath.SpinRing(y = -0.538f, radius = 0.460f),
        DemoMath.SpinRing(y = -0.630f, radius = 0.278f),
    )

    private val lowestY = profile.minOf { it.y }

    fun floorY(centerY: Float): Float = centerY + lowestY
}

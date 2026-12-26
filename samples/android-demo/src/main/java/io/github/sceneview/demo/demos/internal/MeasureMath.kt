package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import kotlin.math.sqrt

/*
 * Pure measurement maths for the `ar-measure` demo.
 *
 * Deliberately free of ARCore and Filament types: everything here takes plain world-space
 * [Position]s so it runs in a JVM unit test with no device, no emulator and no GL context.
 * The demo composable owns the AR plumbing (hit tests, anchors, node rendering); this file
 * owns the arithmetic that produces the numbers shown to the user — which is the part that
 * can be *wrong* in a way no screenshot would reveal.
 *
 * See `samples/android-demo/AR_MEASURE.md` for what these numbers are actually worth: the
 * arithmetic below is exact, the world-space points it is fed are not.
 */

/** Straight-line distance between two world-space points, in metres. */
fun measureDistanceMeters(a: Position, b: Position): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val dz = b.z - a.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}

/** Midpoint of the segment `a`–`b` — where the demo anchors a segment's label. */
fun measureMidpoint(a: Position, b: Position): Position =
    Position(x = (a.x + b.x) / 2f, y = (a.y + b.y) / 2f, z = (a.z + b.z) / 2f)

/**
 * True when any point of [current] has moved more than [epsilonMeters] from [previous],
 * or when the two lists have different sizes.
 *
 * The demo re-reads every anchor pose on every ARCore frame, because anchors drift as
 * tracking refines. Pushing those poses into Compose state unconditionally would
 * recompose the whole scene subtree at frame rate for sub-millimetre jitter that no user
 * can see. Gating the state write on this predicate keeps the labels stable and the
 * recompositions rare, while still following a real anchor correction when one lands.
 *
 * 1 mm is well below the demo's own accuracy floor (centimetres at best — `AR_MEASURE.md`),
 * so nothing observable is discarded.
 */
fun measurePointsMoved(
    previous: List<Position>,
    current: List<Position>,
    epsilonMeters: Float = 0.001f,
): Boolean {
    if (previous.size != current.size) return true
    for (i in previous.indices) {
        if (measureDistanceMeters(previous[i], current[i]) > epsilonMeters) return true
    }
    return false
}

package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.RevealWire
import kotlin.math.pow

/**
 * The reveal a reconstructed model opens with: its own wireframe sweeps up from the floor in the
 * accent colour, the solid model then rises into it, and the wire fades once the model has filled
 * it — played alongside the camera's `CameraPath.reveal`, about as long. Real geometry only: the
 * wire is the model's own triangle edges ([RevealWire]), the rise a scale about the floor; no
 * material is edited, so any vertex-coloured or textured `.glb` reveals the same way.
 */
internal object ModelReveal {
    /** The wire's sweep from the floor to the top. */
    const val WIRE_SWEEP_MS = 1200f

    /** The solid starts rising once the wire stands about half way. */
    const val SOLID_START_MS = 700f
    const val SOLID_RISE_MS = 1600f

    /** The wire fades once the solid is nearly whole: the whole reveal is [TOTAL_MS]. */
    const val WIRE_FADE_START_MS = 2100f
    const val WIRE_FADE_MS = 700f
    const val TOTAL_MS = WIRE_FADE_START_MS + WIRE_FADE_MS

    /** Peak opacity of the wire: bright enough to read as light, under the solid's colours. */
    const val WIRE_ALPHA = 0.85f

    /**
     * Above this many triangles no wire is built: its edges would cost tens of megabytes more.
     * Raw surfaces never get one ([buildsWire]), so this only bounds a finished model.
     */
    const val MAX_TRIANGLES = 1_200_000

    /**
     * Whether a model gets a wire: only a [final] model the result [opensOn], revealed in motion
     * ([animate]). Never a big scan's raw surface or a retry: their finish runs on the same heap
     * with a few megabytes to spare, and the wire's build would take them. Never under reduced
     * motion either: the wire is never drawn there, so building it only delays the first frame.
     */
    fun buildsWire(final: Boolean, opensOn: Boolean, animate: Boolean): Boolean = final && opensOn && animate

    /** Share of the height the wire stands at [elapsedMs] after the start, 0 to 1. */
    fun wireSweep(elapsedMs: Float): Float = easeOutCubic(elapsedMs / WIRE_SWEEP_MS)

    /** The solid's vertical scale about the floor at [elapsedMs], 0 (flat) to 1 (whole). */
    fun solidRise(elapsedMs: Float): Float = easeInOutCubic((elapsedMs - SOLID_START_MS) / SOLID_RISE_MS)

    /** The wire's opacity at [elapsedMs], [WIRE_ALPHA] until it fades, 0 once the reveal is over. */
    fun wireAlpha(elapsedMs: Float): Float =
        WIRE_ALPHA * (1f - easeInOutCubic((elapsedMs - WIRE_FADE_START_MS) / WIRE_FADE_MS))

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }
}

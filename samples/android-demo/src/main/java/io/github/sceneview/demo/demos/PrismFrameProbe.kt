package io.github.sceneview.demo.demos

import android.util.Log
import com.google.android.filament.View

/**
 * Debug only. SceneView calls onAnimationFrame before the cap and beginFrame, and onFrame
 * after endFrame. Compare both with TextureView updates and the window's SurfaceFlinger count.
 * Sample the previous render's scale once per window without scheduling extra frames.
 */
internal class PrismFrameProbe(
    private val dark: Boolean,
    private val view: View,
    private val capture: HomeSceneCapture,
) {
    private var startNanos = 0L
    private var ticks = 0
    private var startSubmissions = 0
    private var startUpdates = 0

    fun tick(nanos: Long) {
        val elapsed = nanos - startNanos
        if (ticks == 0 || elapsed >= 2_000_000_000L) {
            if (ticks > 0) {
                val bloom = view.bloomOptions
                val scale = view.getLastDynamicResolutionScale(null)
                Log.d(
                    "PrismFrames",
                    "dark=$dark bloom=${bloom.enabled}/${bloom.strength} scale=${scale[0]} " +
                        "ms=${elapsed / 1_000_000L} ticks=$ticks " +
                        "submits=${capture.submissions - startSubmissions} " +
                        "updates=${capture.textureUpdates - startUpdates}",
                )
            }
            startNanos = nanos
            startSubmissions = capture.submissions
            startUpdates = capture.textureUpdates
            ticks = 0
        }
        ticks++
    }
}

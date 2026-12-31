package io.github.sceneview

import androidx.annotation.VisibleForTesting
import com.google.android.filament.Renderer
import com.google.android.filament.View
import java.util.WeakHashMap

/**
 * What became of the frames of a view, for a node that depends on it: its loop ticks at the pace of
 * the display, and Filament refuses a frame for as long as the GPU is two behind. Main thread only.
 */
internal class RenderedFrames(private val renderer: Renderer) {

    /** How many frames were handed to the GPU. */
    var submitted = 0L

    /** How many times a frame was refused. */
    var refused = 0L

    /** Whether the GPU is still busy with the frame before the last one: the next would be refused. */
    val isGpuBehind: Boolean get() = renderer.hasGpuFallenBehind()

    companion object {
        /** By view, which the values do not hold: a view nobody destroys drops out. */
        private val byView = WeakHashMap<View, RenderedFrames>()

        /** `null` for a view that no [SceneRenderer] draws. */
        fun of(view: View): RenderedFrames? = byView[view]

        /** Whether one of the views being drawn has its GPU behind: a screenshot can miss a frame. */
        @VisibleForTesting
        fun isAnyGpuBehind(): Boolean = byView.values.any { it.isGpuBehind }

        fun register(view: View, frames: RenderedFrames) {
            byView[view] = frames
        }

        /** Leaves the frames of a renderer that took over the view meanwhile. */
        fun unregister(view: View, frames: RenderedFrames) {
            if (byView[view] === frames) byView.remove(view)
        }
    }
}

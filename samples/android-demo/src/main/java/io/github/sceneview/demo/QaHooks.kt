package io.github.sceneview.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import com.google.android.filament.Renderer
import com.google.android.filament.View
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.SplatNode

/** Debug-only hook driving the PR #6265 walkthrough inside the real [SplatPreviewDemo]. */
internal interface SplatWalkQaHook {
    fun onSceneBounds(bounds: Rect)
    fun onSettingsButtonBounds(bounds: Rect)
    fun onSliderBounds(bounds: Rect)
    fun onScanLoaded(totalPoints: Int, decodeMillis: Long)
    fun onSliderValues(askedPoints: Int, totalPoints: Int)
    fun onFrame(
        frameTimeNanos: Long,
        node: SplatNode?,
        camera: CameraNode,
        renderer: Renderer,
        firstFrame: FirstFrameState,
        drawnPoints: Int,
    )

    @Composable
    fun Overlay()
}

internal val LocalSplatWalkQa = staticCompositionLocalOf<SplatWalkQaHook?> { null }

/** Debug-only observer recording PR #6323 startup, cadence, photos and memory inside [CameraPathDemo]. */
internal interface CanyonQaObserver {
    fun onPlayerAttached(player: CameraPathPlayer)
    fun onMilestones(
        hasCanyon: Boolean,
        hasSky: Boolean,
        hasDrone: Boolean,
        skyDark: Boolean,
        rendered: Boolean,
        sceneReady: Boolean,
    )

    fun onFrame(frameTimeNanos: Long, view: View, renderer: Renderer, skyDark: Boolean)
}

internal val LocalCanyonQaObserver = staticCompositionLocalOf<CanyonQaObserver?> { null }

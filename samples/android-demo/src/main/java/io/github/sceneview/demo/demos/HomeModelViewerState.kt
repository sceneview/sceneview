package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import io.github.sceneview.demo.ui.viewer.ViewerEnvironment
import io.github.sceneview.math.Position

internal val HOME_PRISM_MODEL = BundledViewerModel(
    assetPath = DemoSubjects.homeHero.assetPath,
    displayName = DemoSubjects.homeHero.displayName,
)

/** Activity-owned values only: native resources are released on another tab or demo destination. */
class HomeModelViewerState {
    var selectedModel: BundledViewerModel = HOME_PRISM_MODEL
    var environment: ViewerEnvironment? = null
    var intensity = 1f
    var showEnvironment = false
    var distance: Float? = null
    internal var entranceProgress: Float? = null
    internal var fitProgress: Float? = null
    internal var cameraSnapshot: io.github.sceneview.demo.ui.viewer.ViewerDoubleTapCamera.Snapshot? = null
    internal var cameraSnapshotModelKey: Any? = null
    var eye: Position? = null
    var pivot: Position? = null
    var spin = false
    var yaw = 0f
    var animationSelection: Any? = null
    var animationPlaying = true
    var selectedAnimation = 0
    var animationProgress = 0f
    internal var prismSeconds = 0.0
    var streamedFileUrl: String? = null
    var gestureSeen = false
    var arSupported: Boolean? = null
    var animationNames: List<String> = emptyList()
    internal var lastFrame by mutableStateOf<HomeSceneFrame?>(null)

    internal fun posterKey(dark: Boolean) = HomeScenePosterKey(
        selectedModel, streamedFileUrl, environment, intensity, showEnvironment, dark,
    )
}

/** A cover belongs to the content and lighting that actually produced its pixels. */
internal data class HomeScenePosterKey(
    val model: BundledViewerModel,
    val streamedFileUrl: String?,
    val environment: ViewerEnvironment?,
    val intensity: Float,
    val showEnvironment: Boolean,
    val dark: Boolean,
)

internal data class HomeSceneFrame(val key: HomeScenePosterKey, val bitmap: Bitmap)

internal fun HomeModelViewerState.posterFrame(dark: Boolean): Bitmap? =
    lastFrame?.takeIf { it.key == posterKey(dark) }?.bitmap

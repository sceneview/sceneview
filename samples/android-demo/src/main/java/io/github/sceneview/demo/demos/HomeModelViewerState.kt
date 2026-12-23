package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.ui.home.HomeStudioTheme
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import io.github.sceneview.demo.ui.viewer.ViewerEnvironment
import io.github.sceneview.math.Position

/** Home's hero subject: vibrant PBR plumage with built-in wingbeat animation, bundled offline. */
internal val HOME_DEFAULT_MODEL: BundledViewerModel =
    BUNDLED_VIEWER_MODELS.first { it.assetPath == "models/phoenix_bird.glb" }

/** Activity-owned values only: native resources are released on another tab or demo destination. */
class HomeModelViewerState {
    var selectedModel: BundledViewerModel = HOME_DEFAULT_MODEL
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
    var spin = true
    /** The user's own choice: a drag pauses [spin] and leaves this one alone. */
    var spinWanted = true
    var yaw = 0f
    var animationSelection: Any? = null
    var animationPlaying = true
    var selectedAnimation = 0
    var animationProgress = 0f
    var streamedFileUrl: String? = null
    var gestureSeen = false
    var arSupported: Boolean? = null
    var animationNames: List<String> = emptyList()
    internal val studioTheme = HomeStudioTheme()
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

package io.github.sceneview.demo.demos

import io.github.sceneview.demo.sketchfab.SketchfabSlug
import io.github.sceneview.demo.ui.viewer.BundledViewerModel
import io.github.sceneview.demo.ui.viewer.ViewerEnvironment
import io.github.sceneview.math.Position

/** Activity-owned values only: native resources are released on another tab or demo destination. */
class HomeModelViewerState {
    var selectedModel: BundledViewerModel = BUNDLED_VIEWER_MODELS.first()
    var environment: ViewerEnvironment? = null
    var intensity = 1f
    var showEnvironment = false
    var distance: Float? = null
    var eye: Position? = null
    var spin = false
    var yaw = 0f
    var animationSelection: Any? = null
    var animationPlaying = true
    var selectedAnimation = 0
    var animationProgress = 0f
    var streamedFileUrl: String? = null
    var surprisePick: Pair<SketchfabSlug, String>? = null
    var gestureSeen = false
}

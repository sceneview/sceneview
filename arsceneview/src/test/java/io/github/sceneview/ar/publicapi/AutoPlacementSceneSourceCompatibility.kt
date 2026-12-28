@file:Suppress("unused")

package io.github.sceneview.ar.publicapi

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.AssetLoadState
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ModelScope
import io.github.sceneview.NodeScope
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARCameraPermissionState
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.model.ModelInstance

// Compile-only consumer fixtures: executing these would require Filament and an ARCore session.
// testDebugUnitTest compiles this file, so an API change that rebinds a callback fails the build.

@Composable
private fun NodeScope.LegacyChildren() {
    Node()
    ViewNode { }
}

@OptIn(ExperimentalSceneViewApi::class)
@Composable
private fun ModelScope.Annotations() {
    LegacyChildren()
    ShadowGround()
    Hotspot(Position(), "Seat")
    Hotspot(Position(), "Seat", onOpenChange = { open -> check(open) })
    Hotspot(Position(), "Seat", onClick = null)
    // The trailing block is the tap, not the note that opens and closes.
    Hotspot(Position(), "Seat") { println("Seat") }
}

@Composable
private fun modelChildren(model: ModelInstance, children: @Composable NodeScope.() -> Unit) {
    SceneView {
        ModelNode(model, content = children)
        ModelNode("chair.glb", content = children)
        ModelNode(model) { Annotations() }
        ModelNode("chair.glb") { Annotations() }
    }
    AutoPlacementScene("chair.glb", content = children)
    AutoPlacementScene("chair.glb") { Annotations() }
}

@Composable
private fun filesAndInstances(model: ModelInstance, scan: SplatCloud, observe: (AssetLoadState) -> Unit) {
    SceneView { ModelNode("https://example.com/chair.glb") }
    SceneView(autoFitContent = true) {
        ModelNode(model, false, null, true, 1f, null, null) { Node() }
        ModelNode(modelInstance = model, apply = { isEditable = true }) { Node() }
        ModelNode("chair.glb", false, null, true, 1f, null, null, onState = observe) { Node() }
        SplatNode(scan, null, scan.count, null) { Node() }
        SplatNode("chair.spz", 1f, null, onState = observe) { Node() }
    }
    ARSceneView { Node { ModelNode(fileLocation = "chair.glb") { Node() } } }
    AutoPlacementScene("chair.glb")
    AutoPlacementScene("chair.glb") { Hotspot(Position(y = 0.45f), "Seat") }
    AutoPlacementScene("chair.glb", Modifier, size = PlacementSize.FitInto(1f), onState = observe) {
        Node(position = Position(y = 1f))
    }
    AutoPlacementScene(true) { ModelNode("chair.glb") }
}

@Composable
private fun legacyTypedTrackingCallback(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    state: AutoPlacementState,
    tracking: (TrackingFailureReason?) -> Unit,
) {
    AutoPlacementScene(
        true, Modifier, state, PlacementSurface.SURFACE, engine, models, materials,
        true, true, PaddingValues(0.dp), null, null, tracking,
    ) { _ -> }
}

@Composable
private fun legacyInferredTrackingCallback(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    state: AutoPlacementState,
    tracking: (TrackingFailureReason?) -> Unit,
) {
    AutoPlacementScene(
        true, Modifier, state, PlacementSurface.SURFACE, engine, models, materials,
        true, true, PaddingValues(0.dp), null, null,
        { reason ->
            // Pin inferred lambda typing: it must never become a camera-permission observer.
            val trackingReason: TrackingFailureReason? = reason
            tracking(trackingReason)
        },
    ) { _ -> }
}

@Composable
private fun legacyAllPositionalCallbacksAndContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    state: AutoPlacementState,
    tracking: (TrackingFailureReason?) -> Unit,
    failed: (Exception) -> Unit,
    placed: (AutoPlacementResult) -> Unit,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
) {
    AutoPlacementScene(
        true, Modifier, state, PlacementSurface.SURFACE, engine, models, materials,
        true, true, PaddingValues(0.dp), null, null, tracking, failed, placed, content,
    )
}

@Composable
private fun permissionObserverWithTrailingContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    permission: (ARCameraPermissionState?) -> Unit,
    tracking: (TrackingFailureReason?) -> Unit,
) {
    AutoPlacementScene(
        assetReady = true,
        engine = engine,
        modelLoader = models,
        materialLoader = materials,
        onTrackingFailureChanged = tracking,
        onCameraPermissionStateChanged = permission,
    ) { _ -> }
}

@Composable
private fun permissionObserverAfterLegacyPositionalCallbacks(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    state: AutoPlacementState,
    tracking: (TrackingFailureReason?) -> Unit,
    failed: (Exception) -> Unit,
    placed: (AutoPlacementResult) -> Unit,
    permission: (ARCameraPermissionState?) -> Unit,
) {
    AutoPlacementScene(
        true, Modifier, state, PlacementSurface.SURFACE, engine, models, materials,
        true, true, PaddingValues(0.dp), null, null, tracking, failed, placed, permission,
    ) { _ -> }
}

@Composable
private fun permissionObserverWithAllPositionalCallbacksAndContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    state: AutoPlacementState,
    tracking: (TrackingFailureReason?) -> Unit,
    failed: (Exception) -> Unit,
    placed: (AutoPlacementResult) -> Unit,
    permission: (ARCameraPermissionState?) -> Unit,
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,
) {
    AutoPlacementScene(
        true, Modifier, state, PlacementSurface.SURFACE, engine, models, materials,
        true, true, PaddingValues(0.dp), null, null, tracking, failed, placed, permission, content,
    )
}

@Composable
private fun sessionHooksWithTrailingContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    tracking: (TrackingFailureReason?) -> Unit,
) {
    // A session hook selects the main overload; everything else stays named and optional.
    AutoPlacementScene(
        assetReady = true,
        engine = engine,
        modelLoader = models,
        materialLoader = materials,
        onTrackingFailureChanged = tracking,
        sessionConfiguration = { _, config ->
            config.cloudAnchorMode = com.google.ar.core.Config.CloudAnchorMode.ENABLED
        },
        onSessionUpdated = { _, _ -> },
    ) { _ -> }
}

@Composable
private fun sessionHooksWithPermissionObserver(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    permission: (ARCameraPermissionState?) -> Unit,
) {
    AutoPlacementScene(
        assetReady = true,
        engine = engine,
        modelLoader = models,
        materialLoader = materials,
        onCameraPermissionStateChanged = permission,
        onSessionCreated = { _ -> },
    ) { _ -> }
}

@Composable
private fun hostLifecycleAndPlacementFreeContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
) {
    // A NavHost destination keeps the camera live through its exit transition, and a resolved
    // cloud anchor renders before (or without) the automatic placement.
    AutoPlacementScene(
        assetReady = true,
        engine = engine,
        modelLoader = models,
        materialLoader = materials,
        lifecycle = io.github.sceneview.ar.rememberHostLifecycle(),
        sceneContent = { },
    ) { _ -> }
}

@Composable
private fun translucentTextureSurface(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
) {
    AutoPlacementScene(
        assetReady = true,
        engine = engine,
        modelLoader = models,
        materialLoader = materials,
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
    ) { _ -> }
}

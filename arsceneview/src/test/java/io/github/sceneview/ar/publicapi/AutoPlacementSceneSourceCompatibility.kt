@file:Suppress("unused")

package io.github.sceneview.ar.publicapi

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.ar.core.TrackingFailureReason
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARCameraPermissionState
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader

// Compile-only consumer fixtures: executing these would require Filament and an ARCore session.
// testDebugUnitTest compiles this file, so an API change that rebinds a callback fails the build.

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
private fun legacyPositionalCallbacksWithNamedContent(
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
        true, true, PaddingValues(0.dp), null, null, tracking, failed, placed, content = content,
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
private fun permissionObserverWithPositionalCallbacksAndNamedContent(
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
        true, true, PaddingValues(0.dp), null, null, tracking, failed, placed, permission, content = content,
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

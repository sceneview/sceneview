@file:Suppress("DEPRECATION", "unused")

package io.github.sceneview.ar.publicapi

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.ar.core.Config
import com.google.ar.core.Session
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.ARCameraNode
import io.github.sceneview.ar.scene.PlaneRendererBase
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader

/** Compile both entry points, including a trailing node block and a plane-only opt-out. */
@Composable
private fun planeDepthOcclusionCalls() {
    ARSceneView()
    ARScene()
    ARSceneView(content = { })
    ARScene(content = null)
    ARScene { }
    ARSceneView(depthMode = Config.DepthMode.AUTOMATIC) { }
    ARSceneView(depthMode = Config.DepthMode.RAW_DEPTH_ONLY, planeDepthOcclusion = false) { }
    ARScene(planeDepthOcclusion = false, sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    }) { }
}

// Compile-only 4.80 callers. Keep the final argument inside the parentheses in both forms.
@Composable
private fun positionalContent(
    engine: Engine,
    models: ModelLoader,
    materials: MaterialLoader,
    environments: EnvironmentLoader,
    view: View,
    renderer: Renderer,
    scene: Scene,
    environment: Environment,
    camera: ARCameraNode,
    collisions: CollisionSystem,
    lifecycle: Lifecycle,
) {
    val features = emptySet<Session.Feature>()
    ARSceneView(
        Modifier, SurfaceType.Surface, engine, models, materials, environments, features,
        null, null, null, Config.FlashMode.OFF, Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
        null, Config.InstantPlacementMode.DISABLED, Config.GeospatialMode.DISABLED,
        Config.StreetscapeGeometryMode.DISABLED, Config.CloudAnchorMode.DISABLED,
        Config.AugmentedFaceMode.DISABLED, Config.ImageStabilizationMode.OFF,
        Config.SemanticMode.DISABLED, Config.UpdateMode.LATEST_CAMERA_IMAGE, Config.FocusMode.AUTO,
        null, true, PlaneRendererBase.Version.V2, null, null, view, null, true, renderer, scene,
        environment, null, null, camera, null, true, collisions, null,
        null, null, null, null, null, null, null, null, null, null, null, null, null,
        lifecycle, null, null, null, null, { },
    )
    ARSceneView(
        Modifier, SurfaceType.Surface, engine, models, materials, environments, features,
        null, null, null, Config.FlashMode.OFF, Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
        null, Config.InstantPlacementMode.DISABLED, Config.GeospatialMode.DISABLED,
        Config.StreetscapeGeometryMode.DISABLED, Config.CloudAnchorMode.DISABLED,
        Config.AugmentedFaceMode.DISABLED, Config.ImageStabilizationMode.OFF,
        Config.SemanticMode.DISABLED, Config.UpdateMode.LATEST_CAMERA_IMAGE, Config.FocusMode.AUTO,
        null, true, PlaneRendererBase.Version.V2, null, null, view, null, true, renderer, scene,
        environment, null, null, camera, null, true, collisions, null,
        null, null, null, null, null, null, null, null, null, null, null, null, null,
        lifecycle, null, null, null, null, null,
    )
    ARScene(
        Modifier, SurfaceType.Surface, engine, models, materials, environments, features,
        null, null, Config.FlashMode.OFF, null, true, PlaneRendererBase.Version.V2, null,
        view, true, renderer, scene, environment, null, null, camera, null, collisions, null,
        null, null, null, null, null, null, null, null, null, null, lifecycle, { },
    )
    ARScene(
        Modifier, SurfaceType.Surface, engine, models, materials, environments, features,
        null, null, Config.FlashMode.OFF, null, true, PlaneRendererBase.Version.V2, null,
        view, true, renderer, scene, environment, null, null, camera, null, collisions, null,
        null, null, null, null, null, null, null, null, null, null, lifecycle, null,
    )
}

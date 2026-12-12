@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.common.placement

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.MODEL_DEMO_HDR
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.theme.motionFade
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val SHOWROOM_MODEL_SIZE = 1f

@Composable
internal fun PlacementShowroom(
    model: PlacementModel,
    wallMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val backdrop = Brush.radialGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainer))
    BoxWithConstraints(
        modifier = modifier.clip(RoundedCornerShape(26.dp)).background(backdrop),
        contentAlignment = Alignment.Center,
    ) {
        if (LocalInspectionMode.current) {
            ShowroomThumbnail(model, Modifier.fillMaxSize(0.82f))
        } else {
            LivePlacementShowroom(model, wallMode, maxWidth / maxHeight) { cover ->
                Box(
                    modifier = cover.background(backdrop),
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(
                        targetState = model,
                        animationSpec = motionFade(),
                        label = "showroom selection",
                    ) { photographedModel ->
                        ShowroomThumbnail(photographedModel, Modifier.fillMaxSize(0.82f))
                    }
                }
            }
        }
    }
}

/** A single texture-backed SceneView stays mounted across selections. Orbiting is user-driven. */
@Composable
private fun LivePlacementShowroom(
    model: PlacementModel,
    wallMode: Boolean,
    aspect: Float,
    placeholder: @Composable (Modifier) -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val studio = rememberHDREnvironment(environmentLoader, MODEL_DEMO_HDR, createSkybox = false)
    val fallback = rememberEnvironment(environmentLoader, isOpaque = false)

    // A pending download carries another object's fallback path. Keep its own thumbnail up
    // until the real file arrives, then key the model helper to clear the old instance promptly.
    val instance = if (model.pending) null else key(model.id, model.assetLocation) {
        (rememberModelLoadState(modelLoader, model.assetLocation) as? ModelLoadState.Ready)?.instance
    }
    val extent = remember(instance) { instance?.extentScaledTo(SHOWROOM_MODEL_SIZE) }
    val ringRadius = extent?.let { hypot(it.x, it.z) / 2f + 0.06f } ?: 0.56f
    val elevation = if (wallMode) 8f else 20f
    val wallWidth = (extent?.x ?: 1f) + 0.18f
    val wallHeight = (extent?.y ?: 1f) + 0.18f
    val distance = if (extent == null) 3f else fitOrbitRadius(
        extentX = if (wallMode) wallWidth else 2f * ringRadius,
        extentY = if (wallMode) wallHeight else extent.y,
        extentZ = if (wallMode) extent.z else 2f * ringRadius,
        aspect = aspect,
        elevationDegrees = elevation,
        fill = 0.90f,
    )
    val pitch = Math.toRadians(elevation.toDouble())
    val yaw = Math.toRadians(if (wallMode) 12.0 else 24.0)
    val horizontalDistance = distance * cos(pitch).toFloat()
    val eye = Position(
        x = horizontalDistance * sin(yaw).toFloat(),
        y = distance * sin(pitch).toFloat(),
        z = horizontalDistance * cos(yaw).toFloat(),
    )
    val camera = rememberCameraManipulator(orbitHomePosition = eye, targetPosition = Position(0f))

    // Reveal the live render once the textured model has reached the surface.
    var hasFrame by remember(model.id, instance) { mutableStateOf(false) }
    SceneView(
        modifier = Modifier.fillMaxSize(),
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = studio ?: fallback,
        autoCenterContent = false,
        cameraManipulator = camera,
        onFrame = if (instance != null && !hasFrame) {
            { hasFrame = true }
        } else {
            null
        },
    ) {
        if (instance != null && extent != null) {
            if (wallMode) {
                ShowroomWall(wallWidth, wallHeight, extent.z)
            } else {
                ShowroomFloor(extent, ringRadius)
            }
            // Rotate around the centred bounds, even if the GLB was authored off-centre.
            Node(rotation = DemoMath.placementRotationFor(model.assetLocation)) {
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = SHOWROOM_MODEL_SIZE,
                    centerOrigin = Position(0f),
                    autoAnimate = false,
                )
            }
        }
    }

    val coverAlpha by key(model.id, instance) {
        animateFloatAsState(
            targetValue = if (hasFrame) 0f else 1f,
            animationSpec = motionFade(),
            label = "showroom thumbnail",
        )
    }
    // Keep the cover composed at zero alpha so the next selection can dissolve from its
    // previous thumbnail to the new one while the single renderer changes models.
    placeholder(Modifier.fillMaxSize().graphicsLayer { alpha = coverAlpha })
}

@Composable
private fun SceneScope.ShowroomFloor(extent: Size, radius: Float) {
    val color = MaterialTheme.colorScheme.primary
    val ring = remember(materialLoader, color) { materialLoader.createUnlitColorInstance(color) }
    val ground = Position(y = -extent.y / 2f)
    ContactShadow(
        size = Size(maxOf(0.30f, extent.x * 1.65f), 0f, maxOf(0.30f, extent.z * 1.65f)),
        context = ContactShadowContext.Floor,
        position = ground,
    )
    TorusNode(
        majorRadius = radius,
        minorRadius = 0.003f,
        majorSegments = 96,
        minorSegments = 6,
        materialInstance = ring,
        position = ground,
    )
}

@Composable
private fun SceneScope.ShowroomWall(width: Float, height: Float, depth: Float) {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val wall = remember(materialLoader, color) { materialLoader.createUnlitColorInstance(color) }
    CubeNode(
        size = Size(width, height, 0.02f),
        position = Position(z = -depth / 2f - 0.012f),
        materialInstance = wall,
    )
}

@Composable
internal fun ShowroomThumbnail(model: PlacementModel, modifier: Modifier = Modifier) {
    val resource = placementThumbnailResFor(model)
    if (resource != null) {
        Image(
            painter = painterResource(resource),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            AsyncNetworkImage(
                url = model.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                fallback = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ViewInAr,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
    }
}

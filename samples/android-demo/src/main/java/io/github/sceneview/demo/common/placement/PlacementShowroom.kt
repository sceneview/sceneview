@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.common.ModelRetry
import io.github.sceneview.demo.common.rememberModelSelection
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.theme.demoAccent
import io.github.sceneview.demo.theme.demoDarkTheme
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

private const val HOME_DISTANCE = 3f
private const val SHOWROOM_MODEL_SIZE = 1f
private const val SHOWROOM_FOCAL_LENGTH = 42.0
private const val RING_STROKE_RADIUS = 0.003f

@Composable
internal fun PlacementShowroom(
    model: PlacementModel,
    wallMode: Boolean,
    onLoadingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.demoDarkTheme
    val center = if (dark) Color(0xFF645C51) else Color(0xFFF5F0E9)
    val edge = if (dark) Color(0xFF2C2823) else Color(0xFFE3DCD2)
    val backdrop = if (wallMode) {
        Brush.verticalGradient(
            0f to edge,
            0.41f to center,
            0.79f to lerp(edge, center, 0.54f),
            0.80f to lerp(edge, center, 0.34f),
            0.805f to lerp(edge, center, 0.53f),
            1f to edge,
        )
    } else {
        Brush.radialGradient(listOf(center, edge))
    }
    BoxWithConstraints(
        modifier = modifier.clip(RoundedCornerShape(26.dp)).background(backdrop),
        contentAlignment = Alignment.Center,
    ) {
        if (LocalInspectionMode.current) {
            ShowroomThumbnail(model, Modifier.fillMaxSize(0.82f))
        } else {
            LivePlacementShowroom(model, wallMode, maxWidth / maxHeight, dark, onLoadingChange) { cover ->
                Box(
                    modifier = cover.background(backdrop),
                    contentAlignment = Alignment.Center,
                ) {
                    ShowroomThumbnail(model, Modifier.fillMaxSize(0.82f))
                }
            }
        }
    }
}

/** A single texture-backed SceneView stays mounted across selections. Orbiting is user-driven. */
@Composable
private fun BoxScope.LivePlacementShowroom(
    model: PlacementModel,
    wallMode: Boolean,
    aspect: Float,
    dark: Boolean,
    onLoadingChange: (Boolean) -> Unit,
    placeholder: @Composable (Modifier) -> Unit,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val hdrPath = ShowroomMath.hdrPath(dark)
    val studio = rememberHDREnvironment(environmentLoader, hdrPath, createSkybox = false)
    val litHdrPath = remember(studio) { hdrPath }
    LaunchedEffect(studio) {
        studio?.indirectLight?.intensity = ShowroomMath.baseIntensity(litHdrPath)
        renderInvalidator.requestRender()
    }
    val fallback = rememberEnvironment(environmentLoader, isOpaque = false)

    var retry by remember { mutableIntStateOf(0) }
    // A thumbnail can arrive independently of the model and must not restart its load.
    val request = if (model.pending) null else model.copy(thumbnailUrl = null) to wallMode
    val selection = rememberModelSelection(modelLoader, request, model.assetLocation, retry) {
        it.applyPlacementVariant(model)
    }
    SideEffect { onLoadingChange(selection.loading) }
    val instance = selection.shown?.instance
    LaunchedEffect(instance) { renderInvalidator.requestRender() }
    val extent = remember(instance) { instance?.extentScaledTo(SHOWROOM_MODEL_SIZE) }
    val (displayed, stagedWall) = selection.shown?.key ?: (model to wallMode)
    val modelRotation = DemoMath.placementRotationFor(displayed.assetLocation)
    val ringRadius = extent?.takeUnless { stagedWall }?.let { maxOf(it.x, it.z) * 0.55f + 0.045f }
    val pitch = Math.toRadians(if (stagedWall) 8.0 else 20.0).toFloat()
    val yaw = Math.toRadians(8.0).toFloat()
    val distance = remember(extent, ringRadius, aspect, pitch, yaw, modelRotation) {
        if (extent == null) HOME_DISTANCE else showroomCameraDistance(
            extent = extent,
            ringRadius = ringRadius,
            aspect = aspect,
            pitch = pitch,
            relativeYaw = yaw - Math.toRadians(modelRotation.y.toDouble()).toFloat(),
        )
    }
    val horizontalDistance = HOME_DISTANCE * cos(pitch)
    val eye = Position(
        x = horizontalDistance * sin(yaw),
        y = HOME_DISTANCE * sin(pitch),
        z = horizontalDistance * cos(yaw),
    )
    val camera = rememberCameraManipulator(orbitHomePosition = eye, targetPosition = Position(0f))
    val cameraNode = rememberCameraNode(engine) { focalLength = SHOWROOM_FOCAL_LENGTH }

    // Reveal the live render once the textured model has reached the surface.
    var hasFrame by remember { mutableStateOf(false) }
    SceneView(
        modifier = Modifier.fillMaxSize(),
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = studio ?: fallback,
        mainLightNode = null,
        fillLightNode = null,
        cameraNode = cameraNode,
        autoCenterContent = false,
        cameraManipulator = camera,
        renderInvalidator = renderInvalidator,
        onFrame = if (instance != null && !hasFrame) {
            { hasFrame = true }
        } else {
            null
        },
    ) {
        if (instance != null && extent != null) {
            // Fit the whole display to a fixed orbit. A pick must not move a camera the user turned.
            Node(scale = Scale(HOME_DISTANCE / distance)) {
                if (ringRadius != null) ShowroomFloor(extent, ringRadius, modelRotation)
                Node(rotation = modelRotation) {
                    ModelNode(
                        modelInstance = instance,
                        scaleToUnits = SHOWROOM_MODEL_SIZE,
                        centerOrigin = Position(0f),
                        autoAnimate = false,
                    )
                }
            }
        }
    }

    selection.Applied()
    if (!hasFrame) placeholder(Modifier.fillMaxSize())
    if (selection.failed) ModelRetry(Modifier.align(Alignment.TopCenter)) { retry++ }
}

@Composable
private fun SceneScope.ShowroomFloor(extent: Size, radius: Float, modelRotation: Rotation) {
    val accent = MaterialTheme.demoAccent
    val ring = remember(materialLoader, accent) { materialLoader.createUnlitColorInstance(accent) }
    val ground = Position(y = -extent.y / 2f)
    ContactShadow(
        size = Size(maxOf(0.12f, extent.x * 1.08f), 0f, maxOf(0.12f, extent.z * 1.08f)),
        context = ContactShadowContext.Floor,
        intensity = 0.25f,
        position = ground,
        rotation = modelRotation,
    )
    TorusNode(
        majorRadius = radius,
        minorRadius = RING_STROKE_RADIUS,
        majorSegments = 96,
        minorSegments = 6,
        materialInstance = ring,
        position = ground,
    )
}

private fun showroomCameraDistance(
    extent: Size,
    ringRadius: Float?,
    aspect: Float,
    pitch: Float,
    relativeYaw: Float,
): Float {
    val verticalFov = verticalFovDegreesForFocalLength(SHOWROOM_FOCAL_LENGTH)
    val tanY = tan(Math.toRadians(verticalFov) / 2.0).toFloat()
    val tanX = tanY * aspect.coerceAtLeast(0.01f)
    val s = sin(pitch)
    val c = cos(pitch)
    val sinYaw = sin(relativeYaw)
    val cosYaw = cos(relativeYaw)

    // Measure the farthest point along each frustum plane normal. In model space the
    // bounds are an axis-aligned box and the floor ring is a circle at the model's base.
    fun fit(
        horizontalFill: Float,
        verticalFill: Float,
        support: (right: Float, y: Float, depth: Float) -> Float,
    ): Float {
        val x = 1f / (tanX * horizontalFill)
        val y = 1f / (tanY * verticalFill)
        return maxOf(
            support(x, s, c),
            support(-x, s, c),
            support(0f, s + c * y, c - s * y),
            support(0f, s - c * y, c + s * y),
        )
    }
    // Deeper objects leave more empty space in the projected corners of their box.
    val depthRatio = (extent.z / maxOf(extent.x, extent.y, 0.01f)).coerceIn(0f, 1f)
    val modelDistance = fit(horizontalFill = 0.75f + 0.19f * depthRatio, verticalFill = 0.80f) { right, y, depth ->
        val x = right * cosYaw + depth * sinYaw
        val z = depth * cosYaw - right * sinYaw
        (extent.x * abs(x) + extent.y * abs(y) + extent.z * abs(z)) / 2f
    }
    val ringDistance = if (ringRadius == null) 0f else fit(0.94f, 0.94f) { right, y, depth ->
        val horizontal = hypot(right, depth)
        ringRadius * horizontal - extent.y / 2f * y + RING_STROKE_RADIUS * hypot(horizontal, y)
    }
    return maxOf(0.2f, modelDistance, ringDistance)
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

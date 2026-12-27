@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScatterPlot
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demoStudioBackdrop
import io.github.sceneview.demo.demos.internal.CurveKind
import io.github.sceneview.demo.demos.internal.LinesPathsScene
import io.github.sceneview.demo.demos.internal.METERS_PER_FOOT
import io.github.sceneview.demo.demos.internal.MeasureUnitSystem
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.isDemoShortAndNarrow
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.DemoChoiceChip
import io.github.sceneview.demo.ui.GlassChip
import io.github.sceneview.demo.ui.GlassChipBar
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.rememberUnlitMaterialInstance
import io.github.sceneview.sample.ui.LabeledSlider
import java.text.NumberFormat
import kotlin.math.roundToInt

/** One full lap of the marker around the route, in seconds. */
private const val LAP_SECONDS = 9f
private const val LAP_DURATION_NANOS = LAP_SECONDS * 1_000_000_000.0

/** How far behind the camera the labels look, in meters. Keep it large next to the scene. */
private const val LABEL_FACING_DISTANCE = 100f

/**
 * **Lines, curves and 3D labels** — the reference for strokes, dimensions and text in 3D.
 *
 * ### Why `TubeNode` for strokes and `TextNode` / `BillboardNode` for words
 *
 * Raw GL lines rasterize at 1 px on every mobile GPU (#3397). A stroke you can actually see and
 * dimension has to be geometry (`TubeNode` sweeps a round cross-section along a polyline). Every
 * stroke here is labeled directly in 3D so the figure and its callouts read as one diagram:
 *
 * - **Curve & elevation pills** — `TextNode` with a `cameraPositionProvider`, so floating tags turn
 *   toward the viewer. `{ cameraNode.worldPosition }` is enough for a label near the middle of the
 *   view; these sit off to the sides, so they face a point far behind the camera instead, which
 *   keeps them parallel to the screen rather than leaning.
 * - **Waypoint callout** — `BillboardNode` carrying a custom rounded `Bitmap` pin that follows
 *   the marker along the arc without rebuilding its texture on animation frames.
 * - **Ground track caption** — `TextNode` laid flat in the floor plane with **no**
 *   `cameraPositionProvider`, so it foreshortens and turns with the geometry when you orbit.
 *
 * ```kotlin
 * SceneView(engine = engine, materialLoader = materialLoader) {
 *     TubeNode(
 *         points = catmullRomSpline(controlPoints, segments = 24),
 *         radius = 0.011f,
 *         closed = true,
 *         materialInstance = rememberMaterialInstance(materialLoader, color),
 *     )
 *     TextNode(
 *         text = "Spline · 4.23 m",
 *         cameraPositionProvider = { cameraNode.worldPosition },
 *         apply = { isShadowCaster = false; isShadowReceiver = false },
 *     )
 * }
 * ```
 */
@Composable
fun LinesPathsDemo(onBack: () -> Unit) {
    // Inspection mode (Android Studio @Preview pane, Robolectric tests): bypass the
    // Filament-backed body BEFORE rememberEngine(), which needs .so files LayoutLib lacks.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_lines_paths_title), onBack = onBack)
        return
    }

    var curve by rememberSaveable { mutableStateOf(CurveKind.Smooth) }
    var strokeMillimetres by rememberSaveable { mutableFloatStateOf(LinesPathsScene.DEFAULT_STROKE_MM) }
    var showPoints by rememberSaveable { mutableStateOf(true) }
    var showLabels by rememberSaveable { mutableStateOf(true) }
    var faceCamera by rememberSaveable { mutableStateOf(true) }
    var animating by rememberSaveable { mutableStateOf(true) }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val firstFrame = rememberFirstFrameState(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()

    // Lap progress in [0, 1). Driven off the Choreographer rather than an InfiniteTransition so
    // it pauses with the lifecycle (#936) and freezes at a fixed phase in QA mode. Read it inside
    // the scene only: it changes every frame, and whoever reads it recomposes every frame.
    var progress by remember { mutableFloatStateOf(LinesPathsScene.STATIC_PROGRESS) }
    LifecycleAwareLaunchedEffect(animating, DemoSettings.qaMode) {
        // Paused, the marker stays where it is; only a QA capture needs the same phase every time.
        if (DemoSettings.qaMode) progress = LinesPathsScene.STATIC_PROGRESS
        if (!animating || DemoSettings.qaMode) return@LifecycleAwareLaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    progress = ((progress + (nanos - lastNanos) / LAP_DURATION_NANOS) % 1.0).toFloat()
                }
                lastNanos = nanos
            }
        }
    }

    val route = remember(curve) { LinesPathsScene.route(curve) }
    val routeLength = remember(route) { LinesPathsScene.totalLength(route, closed = true) }
    val locale = LocalLocale.current.platformLocale
    val unitSystem = MeasureUnitSystem.forLocale(locale)
    val strokeRadius = LinesPathsScene.strokeRadius(strokeMillimetres)

    val curveBadgeText = stringResource(
        R.string.demo_lines_paths_curve_badge,
        stringResource(curve.label),
        formatMeasureLength(routeLength, unitSystem, locale),
    )
    val elevationBadgeText = formatMeasureLength(LinesPathsScene.ELEVATION_METERS, unitSystem, locale)
    val groundBadgeText = stringResource(
        R.string.demo_lines_paths_ground_badge,
        formatMeasureLength(LinesPathsScene.groundTrackLength, unitSystem, locale),
    )
    val speedMetersPerSecond = routeLength / LAP_SECONDS
    val speedFormatter = remember(locale, unitSystem) {
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            val decimals = if (unitSystem == MeasureUnitSystem.Metric) 2 else 1
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }
    }
    val speedBadgeText = when (unitSystem) {
        MeasureUnitSystem.Metric -> stringResource(
            R.string.demo_lines_paths_speed_metric,
            speedFormatter.format(speedMetersPerSecond),
        )
        MeasureUnitSystem.Imperial -> stringResource(
            R.string.demo_lines_paths_speed_imperial,
            speedFormatter.format(speedMetersPerSecond / METERS_PER_FOOT),
        )
    }

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val compactHeight = isDemoCompactHeight()
    val routeColor = if (isDark) ROUTE_DARK else ROUTE_LIGHT

    DemoScaffold(
        title = stringResource(R.string.demo_lines_paths_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        loadingLabel = stringResource(R.string.demo_lines_paths_loading),
        peekHeader = if (compactHeight) null else stringResource(R.string.demo_lines_paths_peek),
        onResetSettings = {
            curve = CurveKind.Smooth
            strokeMillimetres = LinesPathsScene.DEFAULT_STROKE_MM
            showPoints = true
            showLabels = true
            faceCamera = true
            animating = true
            recenter.recenter()
        },
        bottomOverlay = if (isDemoShortAndNarrow()) null else {
            {
                CurveModeBar(curve = curve, onSelect = { curve = it })
            }
        },
        dock = listOf(
            DockItem(
                icon = Icons.Filled.ScatterPlot,
                label = stringResource(R.string.ui_points),
                onClick = { showPoints = !showPoints },
                selected = showPoints,
                toggle = true,
            ),
            DockItem(
                icon = Icons.Filled.Label,
                label = stringResource(R.string.demo_lines_paths_labels),
                onClick = { showLabels = !showLabels },
                selected = showLabels,
                toggle = true,
            ),
            DockItem(
                icon = if (animating) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(R.string.demo_geometry_animate),
                onClick = { animating = !animating },
                selected = animating,
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            Text(stringResource(R.string.ui_curve), style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                CurveKind.entries.forEach { kind ->
                    DemoChoiceChip(
                        label = stringResource(kind.label),
                        selected = curve == kind,
                        onClick = { curve = kind },
                    )
                }
            }

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            LabeledSlider(
                label = stringResource(R.string.ui_stroke),
                value = strokeMillimetres,
                onValueChange = { strokeMillimetres = it },
                valueRange = LinesPathsScene.MIN_STROKE_MM..LinesPathsScene.MAX_STROKE_MM,
                valueText = when (unitSystem) {
                    MeasureUnitSystem.Metric -> "${strokeMillimetres.roundToInt()} mm"
                    MeasureUnitSystem.Imperial -> formatMeasureLength(
                        strokeMillimetres / 1000f, MeasureUnitSystem.Imperial, locale, millimeterPrecision = true,
                    )
                },
            )

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            SwitchRow(stringResource(R.string.ui_control_points), showPoints) { showPoints = it }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            SwitchRow(stringResource(R.string.demo_lines_paths_labels), showLabels) { showLabels = it }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            SwitchRow(
                stringResource(R.string.demo_lines_paths_face_camera),
                faceCamera,
                enabled = showLabels,
            ) { faceCamera = it }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            SwitchRow(stringResource(R.string.demo_geometry_animate), animating) { animating = it }
        },
    ) {
        val studioEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
        val cameraNode = rememberCameraNode(engine) { focalLength = LinesPathsScene.FOCAL_LENGTH_MM }

        val routeMaterial = rememberMaterialInstance(
            materialLoader,
            routeColor,
            metallic = if (isDark) 0.05f else 0.14f,
            roughness = 0.20f,
            reflectance = 0.68f,
        )
        val markerMaterial = rememberMaterialInstance(
            materialLoader,
            if (isDark) MARKER_DARK else MARKER_LIGHT,
            metallic = 0.04f,
            roughness = 0.18f,
            reflectance = 0.65f,
        )
        val pointMaterial = rememberMaterialInstance(
            materialLoader,
            if (isDark) VERTEX_GOLD_DARK else VERTEX_GOLD_LIGHT,
            metallic = 0.28f,
            roughness = 0.22f,
            reflectance = 0.65f,
        )
        val groundMaterial = rememberMaterialInstance(
            materialLoader, if (isDark) GROUND_DARK else GROUND_LIGHT, metallic = 0.06f, roughness = 0.40f,
        )
        val stemMaterial = rememberUnlitMaterialInstance(
            materialLoader, if (isDark) STEM_DARK else STEM_LIGHT,
        )
        val curveFontSize = remember(curveBadgeText) { fittedTextNodeFontSize(curveBadgeText) }
        val elevationFontSize = remember(elevationBadgeText) {
            fittedTextNodeFontSize(elevationBadgeText, maxWidthPx = 420f)
        }
        val groundFontSize = remember(groundBadgeText) {
            fittedTextNodeFontSize(groundBadgeText, maxSizePx = 64f)
        }
        // A far point straight behind the camera: every label gets the same direction, so none leans.
        val labelFacing: (() -> Position)? = if (faceCamera) {
            { cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = LABEL_FACING_DISTANCE) }
        } else {
            null
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val frame = demoSceneFrame()
            val orbitHome = remember(frame.restingAspect) {
                LinesPathsScene.cameraHome(LinesPathsScene.cameraDistance(frame.restingAspect))
            }
            val cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = orbitHome,
                targetPosition = Position(0f, 0f, 0f),
                key = recenter.generation,
            )

            SceneView(
                modifier = Modifier.fillMaxSize().demoStudioBackdrop(frame.contentPadding),
                contentPadding = frame.contentPadding,
                onFrame = firstFrame.onFrame,
                engine = engine,
                view = view,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = studioEnvironment,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                // The dashes move every frame: a bounding box that changes 60 times a second would
                // have the library re-center the scene continuously. LinesPathsScene.SCENE_LIFT
                // centers it instead, once.
                autoCenterContent = false,
                renderInvalidator = renderInvalidator,
            ) {
                // Subtle cool studio rim light in dark mode lifts the far arc of the spline.
                if (isDark) {
                    LightNode(
                        type = LightManager.Type.DIRECTIONAL,
                        apply = {
                            color(0.75f, 0.88f, 1.0f)
                            intensity(14_000f)
                            direction(-0.4f, -0.5f, 0.75f)
                            castShadows(false)
                        },
                    )
                }
                // Just under the ground track. Only the 3D strokes and vertices cast shadows; labels
                // stay unshadowed so crisp typography never puts dark rectangles onto the floor.
                ShadowGround(
                    size = Size(6f, 0f, 6f),
                    position = Position(y = LinesPathsScene.GROUND_Y + LinesPathsScene.SCENE_LIFT - 0.014f),
                    shadowIntensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                )
                Node(position = Position(y = LinesPathsScene.SCENE_LIFT)) {
                    // Marker position and the trail behind it, both by arc length so the speed is
                    // constant.
                    val markerDistance = progress * routeLength
                    val markerPosition = LinesPathsScene.sampleAt(route, closed = true, distance = markerDistance)
                    val trailLength = routeLength * LinesPathsScene.TRAIL_FRACTION
                    val trail = LinesPathsScene.span(
                        points = route,
                        closed = true,
                        startDistance = markerDistance - trailLength,
                        length = trailLength,
                        samples = LinesPathsScene.TRAIL_SAMPLES,
                    )
                    val dashes = LinesPathsScene.dashes(
                        points = LinesPathsScene.groundTrack,
                        closed = true,
                        count = LinesPathsScene.DASH_COUNT,
                        dutyCycle = LinesPathsScene.DASH_DUTY_CYCLE,
                        phase = progress,
                        samples = LinesPathsScene.DASH_SAMPLES,
                    )

                    // Dashed ground projection loop resting below the elevated 3D spline.
                    dashes.forEachIndexed { index, dash ->
                        key(index) {
                            TubeNode(
                                points = dash,
                                radius = strokeRadius * LinesPathsScene.GROUND_STROKE_RATIO,
                                radialSegments = LinesPathsScene.TUBE_SEGMENTS,
                                materialInstance = groundMaterial,
                                apply = {
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                },
                            )
                        }
                    }

                    // Primary curve loop: Polyline, Rounded or Catmull-Rom Spline.
                    TubeNode(
                        points = route,
                        radius = strokeRadius,
                        radialSegments = LinesPathsScene.TUBE_SEGMENTS,
                        closed = true,
                        materialInstance = routeMaterial,
                        apply = { isShadowCaster = true },
                    )

                    // Coral highlight trail & marker travelling by arc length.
                    TubeNode(
                        points = trail,
                        radius = strokeRadius * 1.35f,
                        radialSegments = LinesPathsScene.TUBE_SEGMENTS,
                        materialInstance = markerMaterial,
                        apply = { isShadowCaster = true },
                    )
                    SphereNode(
                        radius = LinesPathsScene.MARKER_RADIUS,
                        materialInstance = markerMaterial,
                        position = markerPosition,
                        apply = { isShadowCaster = true },
                    )

                    // Control vertices + slim architectural drop stems linking altitude to floor.
                    if (showPoints) {
                        LinesPathsScene.controlPoints.forEachIndexed { index, point ->
                            key(index) {
                                TubeNode(
                                    points = listOf(point, LinesPathsScene.groundTrack[index]),
                                    radius = DROP_STEM_RADIUS,
                                    radialSegments = 6,
                                    materialInstance = stemMaterial,
                                    apply = {
                                        isShadowCaster = false
                                        isShadowReceiver = false
                                    },
                                )
                                SphereNode(
                                    radius = LinesPathsScene.POINT_RADIUS,
                                    materialInstance = pointMaterial,
                                    position = point,
                                    apply = { isShadowCaster = true },
                                )
                            }
                        }
                    }

                    if (showLabels) {
                        // Curve stem and right-side architectural elevation bracket stay anchored in 3D.
                        TubeNode(
                            points = LinesPathsScene.curveLabelTick,
                            radius = DIMENSION_STROKE_RADIUS,
                            radialSegments = 6,
                            materialInstance = stemMaterial,
                            apply = {
                                isShadowCaster = false
                                isShadowReceiver = false
                            },
                        )
                        LinesPathsScene.elevationBracketSegments.forEachIndexed { index, segment ->
                            key(index) {
                                TubeNode(
                                    points = segment,
                                    radius = DIMENSION_STROKE_RADIUS,
                                    radialSegments = 6,
                                    materialInstance = stemMaterial,
                                    apply = {
                                        isShadowCaster = false
                                        isShadowReceiver = false
                                    },
                                )
                            }
                        }

                        // Scene-placed ground caption: laid flat in XZ with no cameraPositionProvider
                        // so perspective foreshortening and world anchoring contrast with the badges.
                        Node(
                            position = LinesPathsScene.groundLabelPosition,
                            rotation = Rotation(y = LinesPathsScene.GROUND_LABEL_YAW_DEGREES),
                        ) {
                            Node(rotation = Rotation(x = -90f)) {
                                TextNode(
                                    text = groundBadgeText,
                                    fontSize = groundFontSize,
                                    textColor = if (isDark) GROUND_TEXT_DARK else GROUND_TEXT_LIGHT,
                                    backgroundColor = android.graphics.Color.TRANSPARENT,
                                    typeface = Typeface.DEFAULT_BOLD,
                                    widthMeters = LinesPathsScene.GROUND_LABEL_WIDTH,
                                    heightMeters = LinesPathsScene.GROUND_LABEL_HEIGHT,
                                    apply = {
                                        isShadowCaster = false
                                        isShadowReceiver = false
                                        isHittable = false
                                    },
                                )
                            }
                        }

                        // Key on `faceCamera` so turning camera-facing off resets world orientation.
                        key(faceCamera) {
                            TextNode(
                                text = curveBadgeText,
                                fontSize = curveFontSize,
                                textColor = if (isDark) CURVE_TEXT_DARK else CURVE_TEXT_LIGHT,
                                backgroundColor = if (isDark) CURVE_BG_DARK else CURVE_BG_LIGHT,
                                typeface = Typeface.DEFAULT_BOLD,
                                widthMeters = LinesPathsScene.CURVE_LABEL_WIDTH,
                                heightMeters = LinesPathsScene.CURVE_LABEL_HEIGHT,
                                position = LinesPathsScene.curveLabelPosition,
                                cameraPositionProvider = labelFacing,
                                apply = {
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                    isHittable = false
                                },
                            )
                            TextNode(
                                text = elevationBadgeText,
                                fontSize = elevationFontSize,
                                textColor = if (isDark) ELEVATION_TEXT_DARK else ELEVATION_TEXT_LIGHT,
                                backgroundColor = if (isDark) ELEVATION_BG_DARK else ELEVATION_BG_LIGHT,
                                typeface = Typeface.DEFAULT_BOLD,
                                widthMeters = LinesPathsScene.ELEVATION_LABEL_WIDTH,
                                heightMeters = LinesPathsScene.ELEVATION_LABEL_HEIGHT,
                                position = LinesPathsScene.elevationLabelPosition,
                                cameraPositionProvider = labelFacing,
                                apply = {
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                    isHittable = false
                                },
                            )
                            BillboardNode(
                                // Memoized by badge text + theme so 60 fps motion never recreates textures.
                                bitmap = remember(
                                    if (animating) speedBadgeText else formatMeasureLength(markerDistance, unitSystem, locale),
                                    isDark,
                                ) {
                                    val label = if (animating) {
                                        speedBadgeText
                                    } else {
                                        formatMeasureLength(markerDistance, unitSystem, locale)
                                    }
                                    createWaypointPinBitmap(text = label, isDark = isDark)
                                },
                                widthMeters = LinesPathsScene.MARKER_PIN_WIDTH,
                                heightMeters = LinesPathsScene.MARKER_PIN_HEIGHT,
                                position = markerPosition + Position(y = LinesPathsScene.MARKER_PIN_OFFSET_Y),
                                cameraPositionProvider = labelFacing,
                                apply = {
                                    isShadowCaster = false
                                    isShadowReceiver = false
                                    isHittable = false
                                },
                            )
                        }
                    }
                }
            }

            // Below SceneView, whose render quality would otherwise turn bloom back on.
            LaunchedEffect(view) {
                // Keep bright text pills sharp in dark mode instead of blooming into halos.
                view.bloomOptions = view.bloomOptions.apply { enabled = false }
                renderInvalidator.requestRender()
            }
        }
    }
}

@Composable
private fun CurveModeBar(curve: CurveKind, onSelect: (CurveKind) -> Unit) {
    GlassChipBar(sideVerticalSpacing = 0.dp) {
        CurveKind.entries.forEach { kind ->
            GlassChip(
                label = stringResource(kind.label),
                selected = curve == kind,
                toggle = false,
                onClick = { onSelect(kind) },
            )
        }
    }
}

/**
 * The largest text size, in texture pixels, at which [text] fits on one line of a `TextNode`: its
 * texture is 512 px wide, and the default [maxWidthPx] leaves 32 px of margin on each side.
 */
private fun fittedTextNodeFontSize(
    text: String,
    typeface: Typeface = Typeface.DEFAULT_BOLD,
    maxWidthPx: Float = 448f,
    maxSizePx: Float = 72f,
    minSizePx: Float = 32f,
): Float {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = maxSizePx
    }
    val measured = paint.measureText(text).coerceAtLeast(1f)
    return if (measured <= maxWidthPx) {
        maxSizePx
    } else {
        (maxSizePx * (maxWidthPx / measured)).coerceIn(minSizePx, maxSizePx)
    }
}

private fun createWaypointPinBitmap(text: String, isDark: Boolean): Bitmap {
    val width = 1024
    val height = 384
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val pillBottom = 320f
    val pillPath = Path().apply {
        addRoundRect(RectF(6f, 6f, width - 6f, pillBottom), 157f, 157f, Path.Direction.CW)
    }
    val pointerPath = Path().apply {
        moveTo(width * 0.5f - 30f, pillBottom - 2f)
        lineTo(width * 0.5f + 30f, pillBottom - 2f)
        lineTo(width * 0.5f, height - 6f)
        close()
    }
    val pinPath = Path().apply { op(pillPath, pointerPath, Path.Op.UNION) }

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (isDark) PIN_BG_DARK else PIN_BG_LIGHT
    }
    canvas.drawPath(pinPath, fillPaint)

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = if (isDark) PIN_BORDER_DARK else PIN_BORDER_LIGHT
    }
    canvas.drawPath(pinPath, strokePaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = 116f
        textAlign = Paint.Align.LEFT
        color = if (isDark) PIN_TEXT_DARK else PIN_TEXT_LIGHT
    }
    val dotRadius = 22f
    val gap = 34f
    val maxTextWidth = 740f
    val measured = textPaint.measureText(text).coerceAtLeast(1f)
    if (measured > maxTextWidth) {
        textPaint.textSize = (textPaint.textSize * (maxTextWidth / measured)).coerceAtLeast(64f)
    }
    val fittedWidth = textPaint.measureText(text)
    val contentWidth = dotRadius * 2f + gap + fittedWidth
    val startX = (width - contentWidth) * 0.5f
    val centerY = 163f

    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = (if (isDark) MARKER_DARK else MARKER_LIGHT).toArgb()
    }
    canvas.drawCircle(startX + dotRadius, centerY, dotRadius, dotPaint)

    val baselineY = centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
    canvas.drawText(text, startX + dotRadius * 2f + gap, baselineY, textPaint)
    return bitmap
}

private const val DROP_STEM_RADIUS = 0.0034f
private const val DIMENSION_STROKE_RADIUS = 0.0028f

private const val SHADOW_INTENSITY_LIGHT = 0.34f
private const val SHADOW_INTENSITY_DARK = 0.24f

private val ROUTE_LIGHT = Color(0xFF155EEF)
private val ROUTE_DARK = Color(0xFF3B9EFF)
private val MARKER_LIGHT = Color(0xFFEF4B3C)
private val MARKER_DARK = Color(0xFFFF6A57)
private val VERTEX_GOLD_LIGHT = Color(0xFFE89A1C)
private val VERTEX_GOLD_DARK = Color(0xFFFFCC52)
private val GROUND_LIGHT = Color(0xFF6B7890)
private val GROUND_DARK = Color(0xFF8EA8D2)
private val STEM_LIGHT = Color(0xFF96A3B8)
private val STEM_DARK = Color(0xFF7690B8)

private const val CURVE_BG_LIGHT = 0xED121722.toInt()
private const val CURVE_TEXT_LIGHT = android.graphics.Color.WHITE
private const val CURVE_BG_DARK = 0xF2EEF3FA.toInt()
private const val CURVE_TEXT_DARK = 0xFF121722.toInt()

private const val ELEVATION_BG_LIGHT = 0xEB364359.toInt()
private const val ELEVATION_TEXT_LIGHT = android.graphics.Color.WHITE
private const val ELEVATION_BG_DARK = 0xEBDBE4F3.toInt()
private const val ELEVATION_TEXT_DARK = 0xFF121722.toInt()

private const val PIN_BG_LIGHT = 0xF7FFFFFF.toInt()
private const val PIN_BORDER_LIGHT = 0x38121722
private const val PIN_TEXT_LIGHT = 0xFF121722.toInt()
private const val PIN_BG_DARK = 0xF0172133.toInt()
private const val PIN_BORDER_DARK = 0x80FF6A57.toInt()
private const val PIN_TEXT_DARK = 0xFFF4F7FC.toInt()

private const val GROUND_TEXT_LIGHT = 0xFF2C3950.toInt()
private const val GROUND_TEXT_DARK = 0xFFE6EEFC.toInt()

@Preview(name = "Lines & curves (light)", showBackground = true)
@Composable
private fun LinesPathsDemoPreviewLight() {
    SceneViewDemoTheme(darkTheme = false) { LinesPathsDemo(onBack = {}) }
}

@Preview(
    name = "Lines & curves (dark)",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun LinesPathsDemoPreviewDark() {
    SceneViewDemoTheme(darkTheme = true) { LinesPathsDemo(onBack = {}) }
}

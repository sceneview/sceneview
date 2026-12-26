@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScatterPlot
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.google.android.filament.LightManager
import com.google.android.filament.View
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.CurveKind
import io.github.sceneview.demo.demos.internal.LinesPathsScene
import io.github.sceneview.demo.demos.internal.MeasureUnitSystem
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.math.Position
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
import kotlin.math.roundToInt

/** One full lap of the marker around the route, in nanoseconds. */
private const val LAP_DURATION_NANOS = 9_000_000_000.0

/**
 * **Lines, paths, splines and point sets** — the reference for drawing strokes in 3D.
 *
 * ### The thing this demo exists to teach
 *
 * `LineNode` and `PathNode` draw with Filament's `PrimitiveType.LINES`. Every mobile GL and
 * Vulkan backend rasterizes that at exactly **one device pixel**, and none of them honor a
 * width request. On a 420 dpi phone that is ~0.4 dp: a line drawn that way is correct and
 * nobody can see it ([#3397](https://github.com/sceneview/sceneview/issues/3397),
 * [#3425](https://github.com/sceneview/sceneview/issues/3425)).
 *
 * A stroke you can see has to be **geometry**. `TubeNode` sweeps a circular cross-section along
 * a polyline with rotation-minimizing frames, so a line has a radius in meters, catches the
 * scene's light, occludes correctly, casts a shadow and anti-aliases like anything else on
 * screen. That is what every stroke here is built from, and it is the recipe to copy:
 *
 * ```kotlin
 * SceneView(engine = engine, materialLoader = materialLoader) {
 *     TubeNode(
 *         points = catmullRomSpline(controlPoints, segments = 24),
 *         radius = 0.011f,          // meters — a 22 mm stroke
 *         closed = true,
 *         materialInstance = rememberMaterialInstance(materialLoader, color),
 *     )
 * }
 * ```
 *
 * ### What is on screen
 *
 * One point set, drawn five ways, so the relationship between them is visible at a glance:
 *
 * - **Route** — a closed path through eight control points, swept as a tube. The curve chips
 *   rebuild it as a raw **polyline**, a polyline with **rounded** corners (quadratic Bezier
 *   fillets) or an interpolating **spline** (centripetal Catmull-Rom).
 * - **Marker and trail** — a sphere traveling the route at constant speed with a brighter tube
 *   behind it, both sampled by **arc length** so they move evenly whichever curve is selected.
 * - **Ground track** — the same eight points flattened to a plane and drawn as a **dashed**
 *   polyline that marches while the animation runs.
 * - **Control points** — the point set itself, as lit spheres rather than raw GL points.
 * - **Drop stems** — a thin tube from each control point down to its place on the ground track,
 *   so the height of the loop can be read from any angle.
 *
 * Curves, arc-length sampling and framing live in [LinesPathsScene] as pure functions, covered
 * by `LinesPathsSceneTest`.
 *
 * ### The studio around it
 *
 * The scene draws no background of its own: `isOpaque = false` on a [SurfaceType.TextureSurface]
 * lets the Compose gradient behind it show through, and a `ShadowGround` — which draws nothing
 * but the shadow it receives — puts the loop's shadow on that gradient. The camera is placed by
 * hand, at the distance [LinesPathsScene.cameraDistance] fits to the area the controls leave free.
 *
 * ### Why the buffers never reallocate
 *
 * Every route is [LinesPathsScene.ROUTE_SAMPLES] points long whatever the curve kind, every
 * dash is [LinesPathsScene.DASH_SAMPLES] and the trail is [LinesPathsScene.TRAIL_SAMPLES]. Point
 * counts are therefore constant for the life of the screen, so changing the curve, dragging the
 * stroke slider or advancing the animation re-uploads vertices into the Filament buffers the
 * tubes already own — no reallocation, nothing to free, and the dashes and the trail can be
 * rewritten every frame.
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
    var animating by rememberSaveable { mutableStateOf(true) }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val firstFrame = rememberFirstFrameState(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()

    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }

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
    val strokeRadius = LinesPathsScene.strokeRadius(strokeMillimetres)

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
        peekHeader = if (compactHeight) null else stringResource(R.string.ui_follow_the_moving_marker_along_the_curve),
        onResetSettings = {
            curve = CurveKind.Smooth
            strokeMillimetres = LinesPathsScene.DEFAULT_STROKE_MM
            showPoints = true
            animating = true
            recenter.recenter()
        },
        bottomOverlay = if (compactHeight) null else {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                CurveKind.entries.forEach { kind ->
                    FilterChip(
                        selected = curve == kind,
                        onClick = { curve = kind },
                        label = { Text(stringResource(kind.label)) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

            LabeledSlider(
                label = stringResource(R.string.ui_stroke),
                value = strokeMillimetres,
                onValueChange = { strokeMillimetres = it },
                valueRange = LinesPathsScene.MIN_STROKE_MM..LinesPathsScene.MAX_STROKE_MM,
                valueText = when (MeasureUnitSystem.forLocale(locale)) {
                    MeasureUnitSystem.Metric -> "${strokeMillimetres.roundToInt()} mm"
                    MeasureUnitSystem.Imperial -> formatMeasureLength(
                        strokeMillimetres / 1000f, MeasureUnitSystem.Imperial, locale, millimeterPrecision = true,
                    )
                },
            )

            Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))
            SwitchRow(stringResource(R.string.ui_control_points), showPoints) { showPoints = it }
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
            SwitchRow(stringResource(R.string.demo_geometry_animate), animating) { animating = it }
        },
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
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

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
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
                modifier = Modifier.fillMaxSize(),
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
                // Just under the ground track. Only what stands above it casts: the route, the
                // marker with its trail, and the control points.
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
                }
            }
        }
    }
}

@Composable
private fun CurveModeBar(curve: CurveKind, onSelect: (CurveKind) -> Unit) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Row(
        modifier = Modifier
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SceneViewTokens.Space.sm, vertical = SceneViewTokens.Space.xs),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CurveKind.entries.forEach { kind ->
            FilterChip(
                selected = curve == kind,
                onClick = { onSelect(kind) },
                label = { Text(stringResource(kind.label)) },
            )
        }
    }
}

private const val DROP_STEM_RADIUS = 0.0034f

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

@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import io.github.sceneview.demo.common.demoStrings
import io.github.sceneview.demo.common.DemoStrings
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager.PrimitiveType
import com.google.android.filament.View
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberMaterialsShowcaseEnvironment
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.KnotParameters
import io.github.sceneview.demo.demos.internal.TorusKnot
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.safeDestroyGeometry
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.rememberUnlitMaterialInstance
import io.github.sceneview.sample.ui.LabeledSlider

/**
 * **Custom Geometry** — a mesh whose every vertex is computed in Kotlin at runtime.
 *
 * The other geometry demo in this app, [GeometryDemo], shows the *built-in* primitives:
 * `CubeNode`, `SphereNode`, `CylinderNode`, `PlaneNode`. This one shows what to do when the
 * shape you need is not one of them — you generate the vertices yourself and hand them to
 * Filament. The subject is a **(2, 3) torus knot** swept by a twisting, rippling ribbon:
 * 2 197 vertices and 4 032 triangles at the default resolution — 125 to 5 035 across the
 * Segments slider — rebuilt live every time a slider moves.
 *
 * ## The pipeline, in the order the code runs
 *
 * 1. [TorusKnot.vertices] returns `List<Geometry.Vertex>` — position, normal and UV per
 *    vertex. Plain arithmetic, no engine types, unit-tested in `TorusKnotTest`.
 * 2. [TorusKnot.triangleIndices] (or [TorusKnot.lineIndices] in Wireframe) returns the
 *    triangle list. Topology depends only on the segment count, so twisting or rippling the
 *    knot never touches it.
 * 3. `Geometry.Builder().vertices(…).indices(…).build(engine)` uploads both into a Filament
 *    `VertexBuffer` + `IndexBuffer`.
 * 4. `MeshNode(primitiveType, vertexBuffer, indexBuffer, …)` draws them.
 *
 * ## Rebuilding without churning GPU buffers
 *
 * Twist and Ripple move vertices but do **not** change how many there are, so they go
 * through `Geometry.update(engine, vertices)`, which writes into the buffers already
 * allocated. Only the Segments slider — which changes the vertex *count* — allocates new
 * ones, which is why the geometry is `remember`ed on the segment count alone and freed by a
 * matching `DisposableEffect`. Copy that pair: a demo that rebuilt the buffers on every
 * slider tick would leak a `VertexBuffer` per frame of the drag.
 *
 * Every one of those calls is a Filament JNI call and therefore **main-thread only**. The
 * generation in step 1 is pure Kotlin and could move off-thread for a much heavier mesh; the
 * upload cannot.
 *
 * Rebuilt from scratch for [#3423](https://github.com/sceneview/sceneview/issues/3423). The
 * demo it replaces composed built-in `SphereNode`s and `CylinderNode`s into a molecule and
 * drew flat 2D polygons through `ShapeNode` — two built-in node types, no custom vertex
 * anywhere, which is the one thing its name promised. The retired `custom-mesh` and `shape`
 * deep links still resolve here through
 * [io.github.sceneview.demo.DeepLinkRouter.DEMO_ID_ALIASES].
 */
@Composable
fun CustomGeometryDemo(onBack: () -> Unit) {
    // Inspection mode (Android Studio @Preview pane, Robolectric tests): bypass the
    // Filament-backed body BEFORE any rememberEngine() call — LayoutLib ships no .so files.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_custom_geometry_title), onBack = onBack)
        return
    }

    var segmentsSlider by remember { mutableFloatStateOf(TorusKnot.DEFAULT_SEGMENTS.toFloat()) }
    var twistSlider by remember { mutableFloatStateOf(TorusKnot.DEFAULT_TWIST_TURNS) }
    var ripple by remember { mutableFloatStateOf(TorusKnot.DEFAULT_RIPPLE) }
    var wireframe by remember { mutableStateOf(false) }

    // Snapped, not raw: a stepped Slider still hands back 167.99998, and the parameters are
    // the `remember` key the whole mesh hangs off — a value that jitters in the last bit
    // would rebuild an identical mesh on every recomposition.
    val parameters = KnotParameters(
        segments = TorusKnot.snapSegments(segmentsSlider),
        twistTurns = TorusKnot.snapTwist(twistSlider),
        ripple = ripple,
    )

    val engine = rememberEngine()
    val view = rememberView(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }

    // Polished metallic cobalt: specular reflections make the ribbon twist read cleanly on
    // both bright studio paper and dark studio slate.
    val solidMaterial = rememberMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) KNOT_COBALT_DARK else KNOT_COBALT_LIGHT,
        metallic = 0.72f,
        roughness = 0.22f,
        reflectance = 0.65f,
    )
    // The ribbon is a closed surface, so back faces are normally hidden — but at high ripple
    // the band folds enough to show its own inside, and a single-sided material would punch
    // a hole there. Filament flips the shading normal for back faces of a double-sided
    // material, so the inside lights correctly too. Per-instance override on the ubershader:
    // no .filamat recompile.
    DisposableEffect(solidMaterial) {
        solidMaterial.setDoubleSided(true)
        onDispose { }
    }
    // Wireframe draws lines, which have no meaningful surface normal — an unlit material is
    // the honest choice, tuned for contrast on both light and dark studio backgrounds.
    val wireMaterial = rememberUnlitMaterialInstance(
        materialLoader = materialLoader,
        color = if (isDark) WIRE_DARK else WIRE_LIGHT,
    )

    // Continuous Y spin off the Choreographer, shared with GeometryDemo's DemoMath helper.
    // Slower than the default 36°/s: the knot is a dense object and a leisurely turn reads
    // better than a whirl. QA mode freezes it at a recognisable angle for screenshot tests.
    var spinDegrees by remember { mutableFloatStateOf(0f) }
    LifecycleAwareLaunchedEffect(DemoSettings.qaMode) {
        if (DemoSettings.qaMode) {
            spinDegrees = QA_SPIN_DEGREES
            return@LifecycleAwareLaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    spinDegrees = DemoMath.nextSpinDegrees(
                        previousDegrees = spinDegrees,
                        deltaNanos = nanos - lastNanos,
                        ratePerSecond = SPIN_DEGREES_PER_SECOND,
                    )
                }
                lastNanos = nanos
            }
        }
    }

    val firstFrame = rememberFirstFrameState(engine)
    val recenter = rememberCameraRecenter()

    DemoScaffold(
        title = stringResource(R.string.demo_custom_geometry_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        // The live proof that the mesh is generated, not loaded: the counts move with the
        // Segments slider, under the user's thumb.
        peekHeader = meshCountsLabel(parameters.segments, demoStrings()),
        onResetSettings = {
            segmentsSlider = TorusKnot.DEFAULT_SEGMENTS.toFloat()
            twistSlider = TorusKnot.DEFAULT_TWIST_TURNS
            ripple = TorusKnot.DEFAULT_RIPPLE
            wireframe = false
        },
        dock = listOf(
            DockItem(
                icon = Icons.Filled.GridOn,
                label = WIREFRAME_LABEL,
                onClick = { wireframe = !wireframe },
                selected = wireframe,
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            CustomGeometryControls(
                segments = segmentsSlider,
                onSegmentsChange = { segmentsSlider = it },
                segmentCount = parameters.segments,
                twistTurns = twistSlider,
                onTwistChange = { twistSlider = it },
                ripple = ripple,
                onRippleChange = { ripple = it },
            )
        },
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = demoSceneFrame().contentPadding,
                onFrame = firstFrame.onFrame,
                engine = engine,
                view = view,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                renderInvalidator = renderInvalidator,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                autoCenterContent = false,
                // Photo-studio IBL, no skybox: metallic reflections stay crisp while the
                // Atelier studio backdrop shows seamlessly behind the knot in light & dark themes.
                environment = rememberMaterialsShowcaseEnvironment(environmentLoader, firstFrame),
                // Framing lives in TorusKnot so the fit is arithmetic a unit test checks, not a
                // number tuned by eye. `camera_distance` (#2652) is honoured here too.
                cameraManipulator = rememberCameraManipulator(
                    orbitHomePosition = TorusKnot.orbitHomeOffset(
                        DemoSettings.cameraDistance ?: TorusKnot.CAMERA_DISTANCE
                    ),
                    targetPosition = Position(0f, 0f, TorusKnot.TARGET_Z),
                    key = recenter.generation,
                ),
            ) {
                // Warm key accent from upper front-left; SceneView's default directional main light
                // casts the live shadow onto ShadowGround below.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    apply = {
                        color(1f, 0.96f, 0.90f)
                        intensity(6_000f)
                        direction(0.35f, -0.8f, -0.5f)
                        castShadows(false)
                    },
                )
                // Cool rim from behind separates the knot's overlapping lobes cleanly.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    apply = {
                        color(0.68f, 0.78f, 1f)
                        intensity(5_500f)
                        direction(-0.45f, 0.35f, 0.8f)
                        castShadows(false)
                    },
                )

                // Honest directional shadow catcher directly beneath the morphing ribbon.
                if (!wireframe) {
                    ShadowGround(
                        size = Size(4f, 0f, 4f),
                        position = Position(y = KNOT_SHADOW_FLOOR_Y),
                        shadowIntensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                    )
                }

                // The knot lies almost flat in XY (its Z extent is a third of its width), so
                // face-on it reads as a rosette. A fixed tilt plus the Y spin turns it into a
                // solid that passes in front of and behind itself.
                Node(rotation = Rotation(x = KNOT_TILT_DEGREES, y = spinDegrees)) {
                    ProceduralKnot(
                        parameters = parameters,
                        wireframe = wireframe,
                        materialInstance = if (wireframe) wireMaterial else solidMaterial,
                    )
                }
            }
        }
    }
}

/**
 * Generates the knot and draws it — the four steps of the custom-geometry pipeline, in
 * about twenty lines. Lift this whole function into your own app and change
 * [TorusKnot.vertices] for your own generator.
 *
 * The lifecycle is the part worth copying carefully:
 *
 * - `vertices` is `remember`ed on the **parameters**, so nothing regenerates until a value
 *   actually changes.
 * - `geometry` is `remember`ed on the **topology** only (segment count + primitive type).
 *   Twist and Ripple keep the same vertex count, so they reuse the same GPU buffers.
 * - `SideEffect` pushes new vertex data into those buffers via `Geometry.update`.
 * - `DisposableEffect` frees them with `Engine.safeDestroyGeometry` when the topology
 *   changes or the demo leaves. `MeshNode` deliberately does **not** own buffers it was
 *   handed, so this is the caller's job — skip it and every Segments change leaks a
 *   `VertexBuffer` into Filament's native heap.
 */
@Composable
private fun SceneScope.ProceduralKnot(
    parameters: KnotParameters,
    wireframe: Boolean,
    materialInstance: MaterialInstance,
) {
    val vertices = remember(parameters) { TorusKnot.vertices(parameters) }
    val primitiveType = if (wireframe) PrimitiveType.LINES else PrimitiveType.TRIANGLES
    val geometry = remember(engine, parameters.segments, wireframe) {
        Geometry.Builder(primitiveType)
            .vertices(vertices)
            .indices(
                if (wireframe) {
                    TorusKnot.lineIndices(parameters.segments)
                } else {
                    TorusKnot.triangleIndices(parameters.segments)
                }
            )
            .build(engine)
    }
    // Same vertex count, new positions: rewrite the existing buffer. `Geometry.update` is a
    // no-op when the list is unchanged, so this costs nothing on an idle recomposition.
    SideEffect { geometry.update(engine, vertices) }
    DisposableEffect(geometry) {
        onDispose { engine.safeDestroyGeometry(geometry) }
    }

    MeshNode(
        primitiveType = primitiveType,
        vertexBuffer = geometry.vertexBuffer,
        indexBuffer = geometry.indexBuffer,
        boundingBox = geometry.boundingBox,
        materialInstance = materialInstance,
        apply = {
            isShadowCaster = !wireframe
            isShadowReceiver = false
        },
    )
}

/**
 * Controls panel for [CustomGeometryDemo] — stateless, so a Robolectric test can
 * capture it in pure JVM with no Filament Engine. Pattern from issue #880.
 *
 * @param segments Raw Segments slider position; [segmentCount] is the snapped value the mesh
 * was actually generated at, and the one shown to the reader.
 */
@Composable
internal fun CustomGeometryControls(
    segments: Float,
    onSegmentsChange: (Float) -> Unit,
    segmentCount: Int,
    twistTurns: Float,
    onTwistChange: (Float) -> Unit,
    ripple: Float,
    onRippleChange: (Float) -> Unit,
) {
    HintText(stringResource(R.string.demo_custom_geometry_explainer))
    // Without this the caption's last line sits directly on the first slider's label and the
    // two read as one paragraph. `space-md` is DESIGN.md's block separator.
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))

    LabeledSlider(
        label = stringResource(R.string.ui_segments),
        value = segments,
        onValueChange = onSegmentsChange,
        valueRange = TorusKnot.MIN_SEGMENTS.toFloat()..TorusKnot.MAX_SEGMENTS.toFloat(),
        steps = TorusKnot.segmentSliderSteps,
        valueText = stringResource(R.string.ui_1_s_rings , segmentCount),
    )

    LabeledSlider(
        label = stringResource(R.string.ui_twist),
        value = twistTurns,
        onValueChange = onTwistChange,
        valueRange = 0f..TorusKnot.MAX_TWIST_TURNS,
        // Stepped, and not by taste: the ribbon only joins up at half-turn multiples.
        steps = TorusKnot.twistSliderSteps,
        valueText = stringResource(R.string.demo_custom_geometry_turns, twistTurns),
    )

    LabeledSlider(
        label = stringResource(R.string.ui_ripple),
        value = ripple,
        onValueChange = onRippleChange,
        valueRange = 0f..TorusKnot.MAX_RIPPLE,
        decimals = 2,
    )
}

/** Live mesh size, shown as the scaffold's status pill. */
internal fun meshCountsLabel(segments: Int, strings: DemoStrings): String {
    val locale = strings.locale
    return strings.get(
        R.string.demo_custom_geometry_counts,
        ArDebugFormat.count(TorusKnot.vertexCount(segments), locale),
        ArDebugFormat.count(TorusKnot.triangleCount(segments), locale),
    )
}

/** Content description of the dock's wireframe toggle — also its UI-test handle. */
internal val WIREFRAME_LABEL: String @Composable get() = stringResource(R.string.ui_wireframe)

/** Fixed tilt about X, in degrees, so the knot never reads as a flat rosette. */
private const val KNOT_TILT_DEGREES = 24f
private const val KNOT_SHADOW_FLOOR_Y = -0.44f
private const val SHADOW_INTENSITY_LIGHT = 0.34f
private const val SHADOW_INTENSITY_DARK = 0.24f
private val KNOT_COBALT_LIGHT = Color(0xFF155EEF)
private val KNOT_COBALT_DARK = Color(0xFF3A8BFF)
private val WIRE_LIGHT = Color(0xFF155EEF)
private val WIRE_DARK = Color(0xFF66B2FF)

/** Spin rate about Y, in degrees per second. One revolution every 18 s. */
private const val SPIN_DEGREES_PER_SECOND = 20f

/** Frozen spin angle under `DemoSettings.qaMode`, for deterministic screenshot captures. */
private const val QA_SPIN_DEGREES = 30f

// ── Android Studio @Preview support ────────────────────────────────────────────

@Preview(name = "Demo (light)", showBackground = true)
@Composable
private fun CustomGeometryDemoPreview_Light() {
    SceneViewDemoTheme(darkTheme = false) {
        CustomGeometryDemo(onBack = {})
    }
}

@Preview(
    name = "Demo (dark)",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun CustomGeometryDemoPreview_Dark() {
    SceneViewDemoTheme(darkTheme = true) {
        CustomGeometryDemo(onBack = {})
    }
}

@Preview(name = "Controls only", showBackground = true)
@Composable
private fun CustomGeometryControlsPreview() {
    SceneViewDemoTheme(darkTheme = false) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(16.dp),
        ) {
            CustomGeometryControls(
                segments = TorusKnot.DEFAULT_SEGMENTS.toFloat(),
                onSegmentsChange = {},
                segmentCount = TorusKnot.DEFAULT_SEGMENTS,
                twistTurns = TorusKnot.DEFAULT_TWIST_TURNS,
                onTwistChange = {},
                ripple = TorusKnot.DEFAULT_RIPPLE,
                onRippleChange = {},
            )
        }
    }
}

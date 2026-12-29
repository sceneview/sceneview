package io.github.sceneview.demo.demos

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.createDefaultCameraManipulator
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.common.rememberMaterialsShowcaseEnvironment
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demoStudioBackdrop
import io.github.sceneview.demo.demos.internal.DemoMath
import io.github.sceneview.demo.demos.internal.GeometryDemoState
import io.github.sceneview.demo.demos.internal.GeometryFinish
import io.github.sceneview.demo.demos.internal.GeometryLayout
import io.github.sceneview.demo.demos.internal.GeometryShape
import io.github.sceneview.demo.demos.internal.StudioMaterial
import io.github.sceneview.demo.demos.internal.studioFinish
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.isDemoSideLayout
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import io.github.sceneview.demo.ui.GlassChip
import io.github.sceneview.demo.ui.ScrollingChipRow
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.ui.LabeledSlider

/** Where the stand is parked in QA mode, so two captures of the same state are the same picture. */
private const val QA_SPIN_DEGREES = 0f

/** The stand turns once every 20 s, slowly enough to look at a shape as it passes. */
private const val SPIN_DEGREES_PER_SECOND = 18f

/**
 * Tessellation of the round shapes, set once at creation: the library defaults (24 sides) show
 * their facets on the silhouette of a mirror finish at this size.
 */
private const val ROUND_SEGMENTS = 48

/** The rim of the stand spans the screen: more sides than the shapes. */
private const val STAND_SEGMENTS = 128
private const val STAND_ROUGHNESS = 0.5f
private val STAND_COLOR_DARK = Color(0xFF56607A)

private val KEY_LIGHT_DIRECTION = Direction(0.4f, -0.7f, 0.55f)

/** A disc the size of the stand, and how far its shadow fades past the rim. */
private const val STAND_SHADOW_FADE = 0.2f

/** Light: any darker and the rim melts into its own shadow on the light backdrop. */
private const val STAND_SHADOW_INTENSITY = 0.16f
private val STAND_SHADOW = ContactShadowFootprint(
    halfU = GeometryLayout.STAND_RADIUS,
    halfV = GeometryLayout.STAND_RADIUS,
    fade = STAND_SHADOW_FADE,
    cornerRadius = GeometryLayout.STAND_RADIUS,
)
private val STAND_SHADOW_SIZE = Size(
    x = 2f * (GeometryLayout.STAND_RADIUS + STAND_SHADOW_FADE),
    y = 0f,
    z = 2f * (GeometryLayout.STAND_RADIUS + STAND_SHADOW_FADE),
)

/** Dielectric reflectance of the shared material — `createColorInstance`'s default, 4 % F0. */
private const val UNIFORM_REFLECTANCE = 0.5f

/** From this width the two sliders sit side by side, so both fit a landscape sheet's peek. */
private val SIDE_BY_SIDE_CONTROLS_MIN_WIDTH = 560.dp

/**
 * The seven built-in geometry primitives of `SceneScope` — `CubeNode`, `SphereNode`,
 * `CylinderNode`, `ConeNode`, `TorusNode`, `CapsuleNode`, `PlaneNode` — together on a display stand.
 *
 * On screen:
 * - The **stand** is one parent `Node`: turning it turns the seven shapes. It takes their shadows,
 *   so each one is seen to rest on something, in the light theme and in the dark one.
 * - **Shape chips** over the scene show or hide each primitive. A hidden shape leaves its place
 *   empty; nothing else moves and the camera stays where it is.
 * - **Animate** (dock) starts and stops the turn; **Recenter** (dock) brings the camera home.
 * - The shapes open in **studio finishes**, one material each — chrome, gold, copper, satin
 *   aluminium, glazed ceramic, anodised blue ([studioFinish]) — lit by the warm
 *   studio HDR, so what reads first is the light they reflect, not a flat tint.
 * - **Settings** switches them to **one material** they all share: Metallic and Roughness, the
 *   whole PBR range from chalk to mirror. Dragging either slider makes that switch on its own.
 *   Reset restores the screen as it opens.
 *
 * The scene is full-bleed and fitted to the band the chrome leaves free, in portrait and in
 * landscape: the band goes to `SceneView(contentPadding = …)`, [GeometryLayout] places the shapes
 * and frames the stand with `fitCameraToBounds`, [GeometryDemoState] holds what the user changed,
 * and this file wires them to the screen.
 */
@Composable
fun GeometryDemo(onBack: () -> Unit) {
    // Inspection mode (Android Studio @Preview pane, Robolectric tests): leave before any
    // rememberEngine() call — LayoutLib does not ship Filament's native libraries.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_geometry_title), onBack = onBack)
        return
    }

    val state = rememberSaveable(saver = GeometryDemoState.Saver) { GeometryDemoState() }

    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    // Material parameters are written straight into Filament, which an on-demand scene cannot
    // see: with the spin paused, nothing else would draw the change.
    val renderInvalidator = rememberRenderInvalidator()

    val firstFrame = rememberFirstFrameState(engine)
    // Warm studio HDR IBL with no skybox: chrome, gold and copper reflect its softboxes, and the
    // light or dark Atelier studio backdrop shows behind them.
    val environment = rememberMaterialsShowcaseEnvironment(environmentLoader, firstFrame)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val materials =
        rememberShapeMaterials(materialLoader, state.finish, isDark, state.metallic, state.roughness)
    LaunchedEffect(state.finish, isDark, state.metallic, state.roughness) { renderInvalidator.requestRender() }

    // The stand is no part of the finishes: a plain neutral, light enough to show the shadows.
    val standMaterial = rememberMaterialInstance(
        materialLoader,
        color = if (isDark) STAND_COLOR_DARK else Color.White,
        metallic = 0f,
        roughness = STAND_ROUGHNESS,
    )

    // From behind, on the left: the shadows fall toward the camera, where they are seen.
    val keyLight = rememberMainLightNode(engine) { lightDirection = KEY_LIGHT_DIRECTION }

    val spinDegrees = rememberSpinDegrees(spinning = state.spinning)

    DemoScaffold(
        title = stringResource(R.string.demo_geometry_title),
        onBack = onBack,
        // The cover lifts on the lit scene, not on the first frame: the studio's light lands a
        // moment after the shapes, and lifting in between showed the scene twice.
        firstFrameRendered = firstFrame.sceneReady,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        onResetSettings = state::reset,
        dock = listOf(
            DockItem(
                icon = if (state.spinning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                label = stringResource(R.string.demo_geometry_animate),
                selected = state.spinning,
                onClick = { state.spinning = !state.spinning },
            ),
            DockItem(
                icon = Icons.Outlined.RestartAlt,
                label = stringResource(R.string.demo_geometry_recenter),
                onClick = state::recenter,
            ),
        ),
        bottomOverlay = {
            GeometryShapeChips(
                visibleShapes = state.visibleShapes,
                finish = state.finish,
                isDark = isDark,
                onToggle = state::toggle,
            )
        },
        controls = {
            GeometryDemoControls(
                finish = state.finish,
                onFinishChange = { state.finish = it },
                metallic = state.metallic,
                onMetallicChange = state::dialMetallic,
                roughness = state.roughness,
                onRoughnessChange = state::dialRoughness,
            )
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Fit once at rest. The live padding follows Settings without rebuilding the orbit.
            val frame = geometrySceneFrame()
            val restAspect = frame.restingAspect
            val qaDistance = DemoSettings.cameraDistance
            val home = remember(restAspect, qaDistance) { GeometryLayout.framing(restAspect, qaDistance) }

            // A Filament manipulator has no "go home": the orbit is rebuilt at its framing on
            // Recenter and Reset, and the continuity layer eases the camera there from wherever
            // the user left it. Before the scene is shown there is nothing to ease from.
            val homeOrbit = remember(home, state.cameraHomeGeneration) {
                createDefaultCameraManipulator(eyePosition = home.eye, targetPosition = home.target)
            }
            val cameraManipulator = rememberContinuousCameraManipulator(pivot = home.target)
                .driving(homeOrbit, contentShown = firstFrame.sceneReady.value)
            // `SceneView` asks for a frame when it is handed another manipulator; this one stays
            // the same and only changes what it drives. With the spin paused the scene is parked,
            // and Recenter would wait for the next touch to be seen.
            LaunchedEffect(homeOrbit) { renderInvalidator.requestRender() }

            val cameraNode = rememberCameraNode(engine) { focalLength = GeometryLayout.FOCAL_LENGTH_MM }

            SceneView(
                modifier = Modifier.fillMaxSize().demoStudioBackdrop(frame.contentPadding),
                contentPadding = frame.contentPadding,
                cameraNode = cameraNode,
                mainLightNode = keyLight,
                onFrame = firstFrame.onFrame,
                engine = engine,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = environment,
                cameraManipulator = cameraManipulator,
                renderInvalidator = renderInvalidator,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                // Every shape owns a place. Auto-centring would move the survivors each time one
                // is hidden, and the camera with them.
                autoCenterContent = false,
            ) {
                // The parent of the stand and of the shapes: one rotation turns them all.
                Node(rotation = Rotation(y = spinDegrees.floatValue)) {
                    CylinderNode(
                        radius = GeometryLayout.STAND_RADIUS,
                        height = GeometryLayout.STAND_THICKNESS,
                        sideCount = STAND_SEGMENTS,
                        materialInstance = standMaterial,
                        position = Position(y = -GeometryLayout.STAND_THICKNESS / 2f),
                    )
                    GeometryShapes(visibleShapes = state.visibleShapes, materials = materials)
                }
                // The soft band around the foot of the stand: there is no floor to take a real shadow.
                ContactShadow(
                    size = STAND_SHADOW_SIZE,
                    footprint = STAND_SHADOW,
                    intensity = STAND_SHADOW_INTENSITY,
                    position = Position(y = -GeometryLayout.STAND_THICKNESS),
                )
            }
        }
    }
}

/** In a narrow split window the shape grid still starts below the title (#4335). */
@Composable
internal fun BoxWithConstraintsScope.geometrySceneFrame() = demoSceneFrame(floatTitle = isDemoSideLayout())

/**
 * The two brand blues and purples of [GeometryFinish.Uniform], in turn around the stand, so no two
 * neighbors share one. The stage follows the theme and so do they: the deep pair stands out on the
 * light backdrop, where the pale one measures under 2:1, and the pale pair on the dark one, where
 * it is the deep one that sinks.
 */
private val LIGHT_STAGE_TONES = listOf(SceneViewColors.Primary, SceneViewColors.Accent)
private val DARK_STAGE_TONES = listOf(SceneViewColors.TintLight, SceneViewColors.TintSoft)

/** The shape's color in [GeometryFinish.Uniform], on the light or the dark stage. */
internal fun GeometryShape.uniformColor(isDark: Boolean): Color {
    val tones = if (isDark) DARK_STAGE_TONES else LIGHT_STAGE_TONES
    val slot = GeometryLayout.RING.indexOf(this).coerceAtLeast(0)
    return tones[slot % tones.size]
}

/**
 * The colour of the shape's chip dot under [finish]: its studio finish's base colour, or its
 * stage tone. A metal's base colour is its linear reflectance, so its dot reads a little darker
 * than the polished shape — the same trade the *Materials* demo makes for its swatches.
 */
internal fun GeometryShape.swatch(finish: GeometryFinish, isDark: Boolean): Color = when (finish) {
    GeometryFinish.Studio -> studioFinish.color
    GeometryFinish.Uniform -> uniformColor(isDark)
}

@get:StringRes
internal val GeometryShape.labelRes: Int
    get() = when (this) {
        GeometryShape.Cube -> R.string.demo_geometry_shape_cube
        GeometryShape.Sphere -> R.string.demo_geometry_shape_sphere
        GeometryShape.Cylinder -> R.string.demo_geometry_shape_cylinder
        GeometryShape.Cone -> R.string.demo_geometry_shape_cone
        GeometryShape.Torus -> R.string.demo_geometry_shape_torus
        GeometryShape.Capsule -> R.string.demo_geometry_shape_capsule
        GeometryShape.Plane -> R.string.demo_geometry_shape_plane
    }

// ── Scene ────────────────────────────────────────────────────────────────────────────────────────

/**
 * One `studio_pbr` instance per shape. In [GeometryFinish.Studio] each carries its shape's
 * [studioFinish]; in [GeometryFinish.Uniform] they all take [metallic] and [roughness] over the
 * shape's stage tone. The instances live as long as the screen; a change only rewrites their
 * parameters, on the main thread.
 *
 * `studio_pbr` rather than `materialLoader.createColorInstance`: the finishes are those of the
 * *Materials* demo, written for that material.
 */
@Composable
private fun rememberShapeMaterials(
    materialLoader: MaterialLoader,
    finish: GeometryFinish,
    isDark: Boolean,
    metallic: Float,
    roughness: Float,
): Map<GeometryShape, MaterialInstance> {
    val studioPbr = remember(materialLoader) {
        materialLoader.createMaterial("materials/studio_pbr.filamat")
    }
    val materials = GeometryShape.entries.associateWith { shape ->
        val instance = remember(studioPbr, shape) { materialLoader.createInstance(studioPbr) }
        DisposableEffect(instance) {
            onDispose { materialLoader.destroyMaterialInstance(instance) }
        }
        // Written in the apply step of the composition, before the frame that shows it.
        SideEffect {
            when (finish) {
                GeometryFinish.Studio -> instance.push(shape.studioFinish)
                GeometryFinish.Uniform -> instance.push(
                    shape.studioFinish.copy(
                        color = shape.uniformColor(isDark),
                        colorIsLinear = false,
                        reflectance = UNIFORM_REFLECTANCE,
                        clearCoat = 0f,
                    ),
                    metallic = metallic,
                    roughness = roughness,
                )
            }
        }
        instance
    }
    return materials
}

/** Applies the live parameters on the main thread during composition's apply step. */
private fun MaterialInstance.push(
    material: StudioMaterial,
    metallic: Float = material.metallic,
    roughness: Float = material.roughness,
) {
    val base = colorOf(material.color).let { if (material.colorIsLinear) it else it.toLinearSpace() }
    setParameter("color", base.x, base.y, base.z, 1f)
    setParameter("metallic", metallic)
    setParameter("roughness", roughness)
    setParameter("reflectance", material.reflectance)
    setParameter("clearCoat", material.clearCoat)
    setParameter("clearCoatRoughness", material.clearCoatRoughness)
    setParameter("sheenColor", 0f, 0f, 0f)
    setParameter("sheenRoughness", material.clearCoatRoughness)
    setParameter("emissive", 0f, 0f, 0f)
}

/**
 * The angle the stand has turned by, advancing while [spinning] and the screen is resumed.
 * QA mode parks it, so a capture does not depend on when it was taken.
 */
@Composable
private fun rememberSpinDegrees(spinning: Boolean): MutableFloatState {
    // Saved, so a paused pose survives whatever rebuilds the screen.
    val degrees = rememberSaveable { mutableFloatStateOf(0f) }
    LifecycleAwareLaunchedEffect(DemoSettings.qaMode, spinning) {
        if (DemoSettings.qaMode) {
            degrees.floatValue = QA_SPIN_DEGREES
            return@LifecycleAwareLaunchedEffect
        }
        if (!spinning) return@LifecycleAwareLaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    degrees.floatValue = DemoMath.nextSpinDegrees(
                        previousDegrees = degrees.floatValue,
                        deltaNanos = nanos - lastNanos,
                        ratePerSecond = SPIN_DEGREES_PER_SECOND,
                    )
                }
                lastNanos = nanos
            }
        }
    }
    return degrees
}

/**
 * The primitives themselves, each in its place on the stand. This is the part of the demo that is
 * the public API: one `SceneScope` composable per shape, sized by plain parameters.
 */
@Composable
private fun SceneScope.GeometryShapes(
    visibleShapes: Set<GeometryShape>,
    materials: Map<GeometryShape, MaterialInstance>,
) {
    if (GeometryShape.Cube in visibleShapes) {
        CubeNode(
            size = Size(GeometryLayout.CUBE_EDGE),
            materialInstance = materials.getValue(GeometryShape.Cube),
            position = GeometryLayout.position(GeometryShape.Cube),
            rotation = GeometryLayout.rotation(GeometryShape.Cube),
        )
    }
    if (GeometryShape.Sphere in visibleShapes) {
        SphereNode(
            radius = GeometryLayout.SPHERE_RADIUS,
            stacks = ROUND_SEGMENTS,
            slices = ROUND_SEGMENTS,
            materialInstance = materials.getValue(GeometryShape.Sphere),
            position = GeometryLayout.position(GeometryShape.Sphere),
        )
    }
    if (GeometryShape.Cylinder in visibleShapes) {
        CylinderNode(
            radius = GeometryLayout.CYLINDER_RADIUS,
            height = GeometryLayout.CYLINDER_HEIGHT,
            sideCount = ROUND_SEGMENTS,
            materialInstance = materials.getValue(GeometryShape.Cylinder),
            position = GeometryLayout.position(GeometryShape.Cylinder),
        )
    }
    if (GeometryShape.Cone in visibleShapes) {
        ConeNode(
            radius = GeometryLayout.CONE_RADIUS,
            height = GeometryLayout.CONE_HEIGHT,
            sideCount = ROUND_SEGMENTS,
            materialInstance = materials.getValue(GeometryShape.Cone),
            position = GeometryLayout.position(GeometryShape.Cone),
        )
    }
    if (GeometryShape.Torus in visibleShapes) {
        TorusNode(
            majorRadius = GeometryLayout.TORUS_MAJOR_RADIUS,
            minorRadius = GeometryLayout.TORUS_MINOR_RADIUS,
            majorSegments = ROUND_SEGMENTS,
            minorSegments = ROUND_SEGMENTS / 2,
            materialInstance = materials.getValue(GeometryShape.Torus),
            position = GeometryLayout.position(GeometryShape.Torus),
        )
    }
    if (GeometryShape.Capsule in visibleShapes) {
        CapsuleNode(
            radius = GeometryLayout.CAPSULE_RADIUS,
            height = GeometryLayout.CAPSULE_HEIGHT,
            sideSlices = ROUND_SEGMENTS,
            materialInstance = materials.getValue(GeometryShape.Capsule),
            position = GeometryLayout.position(GeometryShape.Capsule),
            rotation = GeometryLayout.rotation(GeometryShape.Capsule),
        )
    }
    if (GeometryShape.Plane in visibleShapes) {
        PlaneNode(
            // `x` and `z`: a flat quad. `x` and `y` would stand it upright.
            size = Size(GeometryLayout.PLANE_EDGE, 0f, GeometryLayout.PLANE_EDGE),
            materialInstance = materials.getValue(GeometryShape.Plane),
            position = GeometryLayout.position(GeometryShape.Plane),
            rotation = GeometryLayout.rotation(GeometryShape.Plane),
        )
    }
}

// ── Controls ─────────────────────────────────────────────────────────────────────────────────────

/**
 * One switch per shape, floating over the scene — interactive monochrome glass pills with a dot of
 * each shape's colour ([swatch]).
 */
@Composable
internal fun GeometryShapeChips(
    visibleShapes: Set<GeometryShape>,
    finish: GeometryFinish,
    isDark: Boolean,
    onToggle: (GeometryShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrollingChipRow(modifier) {
        GeometryShape.entries.forEach { shape ->
            GlassChip(
                label = stringResource(shape.labelRes),
                selected = shape in visibleShapes,
                toggle = true,
                onClick = { onToggle(shape) },
                swatch = shape.swatch(finish, isDark),
            )
        }
    }
}

/**
 * The settings sheet: studio finishes or one shared material, and the two sliders of that
 * material. Nothing else, so the sheet stays at its content height and the scene stays visible
 * while a value is dragged.
 */
@Composable
internal fun GeometryDemoControls(
    finish: GeometryFinish,
    onFinishChange: (GeometryFinish) -> Unit,
    metallic: Float,
    onMetallicChange: (Float) -> Unit,
    roughness: Float,
    onRoughnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metallicLabel = stringResource(R.string.demo_geometry_metallic)
    val roughnessLabel = stringResource(R.string.demo_geometry_roughness)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
    ) {
        ConnectedChoiceRow(
            options = GeometryFinish.entries,
            selected = finish,
            onSelect = onFinishChange,
            label = { stringResource(it.labelRes) },
        )
        GeometryMaterialSliders(
            metallicLabel = metallicLabel,
            metallic = metallic,
            onMetallicChange = onMetallicChange,
            roughnessLabel = roughnessLabel,
            roughness = roughness,
            onRoughnessChange = onRoughnessChange,
        )
    }
}

@get:StringRes
private val GeometryFinish.labelRes: Int
    get() = when (this) {
        GeometryFinish.Studio -> R.string.demo_geometry_finish_studio
        GeometryFinish.Uniform -> R.string.demo_geometry_finish_uniform
    }

/** Metallic and Roughness: stacked on a phone, side by side from [SIDE_BY_SIDE_CONTROLS_MIN_WIDTH]. */
@Composable
private fun GeometryMaterialSliders(
    metallicLabel: String,
    metallic: Float,
    onMetallicChange: (Float) -> Unit,
    roughnessLabel: String,
    roughness: Float,
    onRoughnessChange: (Float) -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val metallicText = "%.2f".format(locale, metallic)
    val roughnessText = "%.2f".format(locale, roughness)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= SIDE_BY_SIDE_CONTROLS_MIN_WIDTH) {
            Row(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.lg)) {
                LabeledSlider(
                    label = metallicLabel,
                    value = metallic,
                    onValueChange = onMetallicChange,
                    valueRange = 0f..1f,
                    valueText = metallicText,
                    modifier = Modifier.weight(1f),
                )
                LabeledSlider(
                    label = roughnessLabel,
                    value = roughness,
                    onValueChange = onRoughnessChange,
                    valueRange = 0f..1f,
                    valueText = roughnessText,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md)) {
                LabeledSlider(
                    label = metallicLabel,
                    value = metallic,
                    onValueChange = onMetallicChange,
                    valueRange = 0f..1f,
                    valueText = metallicText,
                )
                LabeledSlider(
                    label = roughnessLabel,
                    value = roughness,
                    onValueChange = onRoughnessChange,
                    valueRange = 0f..1f,
                    valueText = roughnessText,
                )
            }
        }
    }
}

// ── Android Studio @Preview support ──────────────────────────────────────────────────────────────
//
// In the preview pane the demo body short-circuits to DemoPreviewPlaceholder (see the top of
// GeometryDemo); the chips and the sheet content are plain Compose and preview as they are.

@Preview(name = "Demo (light)", showBackground = true)
@Composable
private fun GeometryDemoPreview_Light() {
    SceneViewDemoTheme(darkTheme = false) {
        GeometryDemo(onBack = {})
    }
}

@Preview(name = "Demo (dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GeometryDemoPreview_Dark() {
    SceneViewDemoTheme(darkTheme = true) {
        GeometryDemo(onBack = {})
    }
}

@Preview(name = "Controls", showBackground = true)
@Composable
private fun GeometryDemoControlsPreview() {
    SceneViewDemoTheme(darkTheme = false) {
        Box(modifier = Modifier.padding(SceneViewTokens.Space.md)) {
            GeometryDemoControls(
                finish = GeometryFinish.Studio,
                onFinishChange = {},
                metallic = GeometryDemoState.DEFAULT_METALLIC,
                onMetallicChange = {},
                roughness = GeometryDemoState.DEFAULT_ROUGHNESS,
                onRoughnessChange = {},
            )
        }
    }
}

@Preview(name = "Shape chips", showBackground = true, backgroundColor = 0xFF0B0F16)
@Composable
private fun GeometryShapeChipsPreview() {
    SceneViewDemoTheme(darkTheme = true) {
        GeometryShapeChips(
            visibleShapes = GeometryDemoState.ALL_SHAPES - GeometryShape.Cone,
            finish = GeometryFinish.Studio,
            isDark = true,
            onToggle = {},
            modifier = Modifier.padding(SceneViewTokens.Space.md),
        )
    }
}

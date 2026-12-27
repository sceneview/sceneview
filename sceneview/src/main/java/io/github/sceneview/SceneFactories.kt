package io.github.sceneview

import android.content.Context
import android.opengl.EGLContext
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.utils.KTX1Loader
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.managers.color
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toColor
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.VideoNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.utils.OpenGL
import io.github.sceneview.utils.readBuffer

// Initialize Filament once (triggered when this file's class is first loaded). When
// [EngineWarmUp] already loaded the libraries on its own thread, this returns at once.
private val filamentInit: Unit = loadFilamentLibraries()

const val DEFAULT_MAIN_LIGHT_COLOR_TEMPERATURE = 6_500.0f

/**
 * Main directional light intensity (lux).
 *
 * Lowered from the previous photographic value of `100_000` (full noon sun) to `10_000` —
 * closer to RealityKit's default sun on iOS — so default Filament renders no longer look
 * washed out / blown out. Combined with the secondary fill light
 * ([DEFAULT_FILL_LIGHT_COLOR_INTENSITY]), this yields a balanced 3-point–style key+fill
 * setup out of the box. See audit `project_plan_v1_hybrid_2026-05-10`.
 */
const val DEFAULT_MAIN_LIGHT_COLOR_INTENSITY = 10_000.0f
val DEFAULT_MAIN_LIGHT_COLOR = Colors.cct(DEFAULT_MAIN_LIGHT_COLOR_TEMPERATURE, null).toColor()
val DEFAULT_MAIN_LIGHT_INTENSITY = DEFAULT_MAIN_LIGHT_COLOR_INTENSITY

/**
 * Secondary "fill" directional light — softens the shadows cast by the main light.
 *
 * Color temperature matches the main light (neutral 6500 K). Intensity is 30 % of the main
 * light, matching the ratio used by RealityKit's default scene lighting (sun ~1000, fill ~300).
 */
const val DEFAULT_FILL_LIGHT_COLOR_TEMPERATURE = 6_500.0f
const val DEFAULT_FILL_LIGHT_COLOR_INTENSITY = 3_000.0f
val DEFAULT_FILL_LIGHT_COLOR = Colors.cct(DEFAULT_FILL_LIGHT_COLOR_TEMPERATURE, null).toColor()
val DEFAULT_FILL_LIGHT_INTENSITY = DEFAULT_FILL_LIGHT_COLOR_INTENSITY

/**
 * Direction the default main light travels in (world space, not normalised; Filament normalises).
 *
 * A studio key: high above the subject, a little to the right of and in front of a camera
 * looking down `-Z`. Steep enough that the cast shadow pools under the model and grounds it (a
 * key from lower in front throws the shadow behind the subject, where the camera cannot see it,
 * and the model reads as floating), tilted enough that the front faces catch some key light and
 * the shadow has a direction. It used to point straight down (`0, -1, 0`), which lit only the
 * top faces. The fill ([DefaultFillLightNode]) comes from the opposite side, upper-left-back. In
 * AR, ARCore's environmental HDR estimate replaces this direction from the first frame.
 */
val DEFAULT_MAIN_LIGHT_DIRECTION = Direction(-0.25f, -1.0f, -0.25f)

val DEFAULT_OBJECT_POSITION = Position(0.0f, 0.0f, -4.0f)

/**
 * Default `IndirectLight` intensity (lux).
 *
 * Lowered from Filament's hard-coded `30_000` default — too bright after the v4.1.0
 * main+fill rebalancing (10k+3k direct + 30k IBL = ambient dominated everything,
 * shadows looked weak, key-vs-fill ratio invisible). 10k matches the main light so
 * direct + indirect are roughly balanced (≈ 60/40), giving the carefully-tuned 3-point
 * setup actual visible contrast. See [#1075](https://github.com/sceneview/sceneview/issues/1075).
 *
 * Cross-platform parity note: iOS RealityKit uses `IBLComponent.intensityExponent = 0`
 * which exposes-out at ≈1000 lux equivalent. Android stays at 10× that for now (Filament
 * doesn't have an exposure-relative IBL knob); the absolute values diverge but the
 * key:IBL ratio matches.
 */
const val DEFAULT_IBL_INTENSITY = 10_000.0f

/**
 * Creates the EGL context a Filament [Engine][com.google.android.filament.Engine] shares, current on
 * the calling thread on a 1×1 pbuffer.
 *
 * When the app started [EngineWarmUp] and it prepared one, this hands that one over instead,
 * waiting at most 300 ms for a warm-up still under way, and only makes it current here.
 */
fun createEglContext(): EGLContext {
    filamentInit  // ensure init
    return EngineWarmUp.takeEglContext() ?: OpenGL.createEglContext()
}

/**
 * The Filament feature flag that stops each frame from parking a job thread in an unbounded GPU
 * fence wait just to timestamp the frame's completion on the GPU.
 *
 * `Engine.destroyRenderer` joins that thread (`FrameInfoManager::terminate`, Filament v1.72.1), so
 * a driver slow to signal the fence — `eglClientWaitSyncKHR` on PowerVR GE8320, in field ANR
 * reports — blocks the main thread inside the destroy. SceneView never reads that timestamp;
 * dynamic resolution uses the GPU timer queries, which the flag leaves alone.
 */
internal const val DISABLE_GPU_COMPLETE_METRIC = "engine.frame_info.disable_gpu_complete_metric"

/**
 * The Filament feature flag that runs the shader compiler thread ten nice levels below the
 * render thread (`ANDROID_PRIORITY_BACKGROUND`) and only raises it while a frame waits for it.
 *
 * Off, the thread runs at the render thread's priority, which `ShaderCompilerService::init`
 * (Filament v1.77.3) calls "the safest choice that avoids priority inversions". A program asked
 * for ahead of its first draw is the one case where no frame waits: the thread stayed in the
 * background while a model was held back for its programs, and what the render thread builds in
 * 0.2 s at a first draw took a second more (Galaxy A05s, #6130). PowerVR and ANGLE keep their
 * background threads either way.
 */
internal const val COMPILER_PRIORITY_MITIGATION = "backend.enable_priority_override_mitigation"

/**
 * Creates the Filament [Engine] SceneView renders with, sharing [eglContext].
 *
 * Built with the `engine.frame_info.disable_gpu_complete_metric` feature flag, and without
 * `backend.enable_priority_override_mitigation`: constant flags, only settable at creation.
 */
fun createEngine(eglContext: EGLContext): Engine = try {
    Engine.Builder()
        .sharedContext(eglContext)
        .feature(DISABLE_GPU_COMPLETE_METRIC, true)
        .feature(COMPILER_PRIORITY_MITIGATION, false)
        .build()
} catch (e: IllegalStateException) {
    // Filament only says "Couldn't create Engine". How many contexts SceneView still holds tells
    // a leak or a backlog of engines waiting for their teardown from a driver refusal (#5202).
    throw IllegalStateException(
        "Couldn't create Engine with ${OpenGL.liveContextCount} SceneView EGL context(s) alive, " +
            "this engine's own included",
        e,
    )
}

fun createScene(engine: Engine): com.google.android.filament.Scene = engine.createScene()

/**
 * Creates the [View] `SceneView` renders with by default: [RenderQuality.Default] and the Khronos
 * PBR Neutral tone mapper, in a [ColorGrading] built for this view.
 *
 * [rememberView] destroys both. Calling this directly, destroy the view with
 * `engine.destroyView(view)`, then its grading with `engine.destroyColorGrading(grading)`, the one
 * read from `view.colorGrading` before you replace it: `destroyView` leaves it alive (#5232).
 */
fun createView(engine: Engine): View = engine.createView().apply {
    // The out-of-the-box look is [RenderQuality.Default]: FXAA, MEDIUM HDR buffer, SSAO at
    // MEDIUM quality with bilateral upsampling, bloom 0.10, soft (DPCF) shadows. `SceneView`
    // re-applies the same preset from its `renderQuality` parameter; writing it here too keeps a
    // view used outside the composable (plain `SceneView` View, `rememberView` + custom host)
    // identical to the composable's. The soft (DPCF) shadow filter and the SSAO quality are
    // creation defaults the preset leaves alone, so a caller's own choice survives it.
    applyRenderQualitySpec(RenderQuality.Default.spec())
    applyCreationRenderDefaults()
    // Khronos PBR Neutral tone mapper. It is the identity up to 0.76 and only
    // compresses what is brighter, so a base colour displays as authored: measured on the
    // demo's brand ramp, Filmic kept 40–57 % of the light blue's chroma and 45–65 % of the
    // lilac's (its shoulder bleaches pastels, its toe crushes darks), PBR Neutral 90–99 %.
    // ACES (tested 2026-05-11) grades toward a cooler, desaturated film look. Opt back into
    // the old look with `view.colorGrading = ColorGrading.Builder()
    // .toneMapper(ToneMapper.Filmic()).build(engine)`. AR keeps Filmic — see [createARView].
    // SplatNode and the demo's ViewerBackdrop invert this exact curve: change the tone mapper,
    // update them too.
    // Filament v1.77.3 excludes toneMapper from BuilderDetails::operator==: with all other
    // defaults, hasAdjustments is false, so hdrColorAt skips the D65 adaptation used in AR.
    colorGrading = ColorGrading.Builder()
        .toneMapper(ToneMapper.PBRNeutral())
        .build(engine)
        .also { sdkColorGradings[this] = it }
}

/**
 * Creates a [View] tuned for AR (ARScene).
 *
 * **Note:** This factory lives in the `sceneview` module (not `arsceneview`) because it only
 * depends on Filament — no ARCore types are involved. The `arsceneview` module calls it via
 * [rememberARView]. This avoids duplicating Filament View configuration across modules.
 *
 * The AR camera stream materials (`camera_stream_flat.mat`, `camera_stream_depth.mat`,
 * `camera_stream_person_occlusion.mat`) draw the live camera feed. ARCore hands the buffer over
 * with dataspace `0x08810000` (`STANDARD_BT709 | TRANSFER_SRGB | RANGE_FULL`), so the EGL external
 * sampler has already done YUV→RGB and what the fragment shader reads is sRGB-encoded, full-range
 * BT.709 RGB. To reach the framebuffer untouched, that pixel must be pre-distorted by the exact
 * analytic inverse of everything Filament applies downstream. Two legs cancel analytically:
 *
 *   camera sRGB → sRGB EOTF → B⁻¹ → inverse luminance Filmic → (D·A)⁻¹ → scene Rec.709
 *               → D·A → Filmic + luminance scaling → B → sRGB OETF → camera sRGB
 *
 * Here A = XYZ_to_Rec2020 · sRGB_to_XYZ, B = XYZ_to_sRGB · Rec2020_to_XYZ, and D is
 * Filament's default D65 adaptation. Enabling luminance scaling activates `hasAdjustments`,
 * so D is applied even with zero white-balance offsets; it is close to, but not, identity.
 *
 * **Tone-map leg.** Filmic with luminance scaling (Filament EVILS) grades luminance in
 * Rec.2020 and scales RGB together. Its exact inverse in the shared material include uses
 * `o * Finv(L(o)) / L(o)` with Filament's Rec.2020 luminance weights (#5219). This fixes the
 * orange halo of AR shadows: channel-by-channel Filmic compressed the warm floor's red more
 * than its blue, so black translucent shadows increased saturation. Shadows now preserve linear
 * chromaticity; sRGB's transfer function can still slightly change measured HSV saturation.
 * Bright saturated virtual content also retains more colour instead of fading towards white.
 * An app restoring Filmic without luminance scaling must also supply matching camera / view
 * materials using the old per-channel inverse; doing so restores the orange shadow halo.
 *
 * **LUT precision.** Before buffer clipping, the analytic round trip is exact up to matrix /
 * floating-point rounding (the full 17³ sRGB grid stays within 1/255). D65 can require tiny
 * negative scene channels at the gamut boundary; the non-negative buffer clamp alone adds
 * 1.37/255 red on pure cyan. Rendering additionally uses Filament's default
 * 32³ RGB10_A2 grading LUT, indexed in LogC and interpolated trilinearly. At the EVILS knee
 * (max = 1), near-255 channels incur larger LUT errors. Camera round-trip simulation gives
 * p95 ≤ 0.85/255 for maximum channel ≤ 225; at 240, p95 is about 3/255; at 255, p95 is about 18/255
 * and the maximum about 100/255 (scratch simulation, seed-dependent) (yellow 255,255,0 → 250,252,104). For near-neutral camera
 * highlights (max ≥ 235, max − min ≤ 30), the simulated p95 maximum channel error rises
 * from 0.36/255 with per-channel Filmic to 6.1/255 with EVILS. Grey 248 becomes 244,249,244.
 * A warm highlight (255,240,200) becomes (248,240,204). With `.dimensions(64)`, the simulated
 * near-neutral p95 falls to 2.65/255. Measure the highlights on device before resizing the LUT.
 *
 * **Transfer leg.** Filament's color-grading output stage is Rec709-sRGB-D65, i.e. the exact
 * piecewise sRGB OETF. The materials used to decode with Filament's `inverseTonemapSRGB()` helper,
 * which expands to `Inverse_Tonemap_Filmic(pow(c, 2.2))` — and `pow(c, 2.2)` only approximates the
 * sRGB curve, so `sRGB_OETF(pow(c, 2.2))` was not the identity. The residual reached −8.5/255 in
 * the shadows (peak at code 16) and crossed to +1.5/255 in the highlights: achromatic, so not a
 * tint, but an S-curve contrast boost applied to the camera background only, grading the real
 * world differently from the virtual content composited over it (issue #3338). The materials now
 * decode with the exact IEC 61966-2-1 EOTF, which analytically round-trips at every 8-bit code.
 *
 * Both legs live in the `.mat` sources — changing the tone mapper here without changing them (or
 * vice versa) breaks the cancellation.
 *
 * Unlike [createView], the AR view keeps bloom and ambient occlusion **off** so they cannot tint
 * the camera background — those were the real source of the oversaturation/vignetting in #657.
 *
 * Shadows are enabled by default, soft (`ShadowType.DPCF`), because AR users commonly want 3D
 * content to cast shadows on detected planes. Disable via `View.setShadowingEnabled(false)` when
 * not needed.
 *
 * [rememberARView] destroys the view and its Filmic [ColorGrading]. Calling this directly, destroy
 * the view with `engine.destroyView(view)`, then its grading with
 * `engine.destroyColorGrading(grading)`, the one read from `view.colorGrading` before you replace
 * it: `destroyView` leaves it alive (#5232).
 */
fun createARView(engine: Engine): View = engine.createView().apply {
    // [RenderQuality.Default] minus SSAO and bloom (#657): FXAA, MEDIUM HDR buffer, soft (DPCF)
    // shadows on detected planes.
    applyRenderQualitySpec(RenderQuality.Default.spec(isArView = true))
    applyCreationRenderDefaults()
    // Keep this paired with the shared inverse: EVILS avoids the orange halo of AR shadows.
    colorGrading = ColorGrading.Builder()
        .toneMapper(ToneMapper.Filmic())
        .luminanceScaling(true)
        .build(engine)
        .also { sdkColorGradings[this] = it }
    filmicViews += this
}

/**
 * The [ColorGrading] that [createView] or [createARView] built for each view: the SDK's own, a 3D
 * LUT that `Engine.destroyView` leaves behind (#5232). [destroyViewAndSdkGrading] frees it with its
 * view, whether the view still holds it or the app replaced it. A grading the app set is never
 * here: it may be shared with another view. Weak: a view nobody destroys drops out with its key.
 */
internal val sdkColorGradings: MutableMap<View, ColorGrading> =
    java.util.Collections.synchronizedMap(java.util.WeakHashMap())

/**
 * Destroys [view], then the [ColorGrading] [createView] or [createARView] built for it, if any.
 *
 * The view goes first: a grading is never freed while a view still holds it. Only the SDK's own
 * grading is freed, even when the app replaced it with `view.colorGrading = …`; the app's stays
 * the app's to destroy. A view from another factory is destroyed alone.
 */
internal fun Engine.destroyViewAndSdkGrading(view: View) {
    val sdkGrading = sdkColorGradings.remove(view)
    safeDestroyView(view)
    // Already freed through the same Java object (by an app that worked around #5232), the call
    // throws before it reaches Filament: nothing is freed twice.
    sdkGrading?.let { runCatching { destroyColorGrading(it) } }
}

/**
 * Views created by [createARView], whose tone mapper is Filmic rather than [createView]'s PBR
 * Neutral. A material that pre-distorts its colour by the inverse of the view's tone mapper
 * (`splat.mat`) reads it to pick the matching inverse. Weak: a destroyed view drops out.
 */
internal val filmicViews: MutableSet<View> =
    java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(java.util.WeakHashMap()))

/**
 * Matches the materials of a node to [view]'s tone mapper: a [VideoNode] or [ViewNode], and any
 * other renderable whose material has an `inverseFilmic` parameter, such as a quad drawn with
 * [io.github.sceneview.loaders.MaterialLoader.createSemanticsOverlayInstance] (#5102). A client
 * material that declares a bool `inverseFilmic` parameter gets it set too: `true` in a
 * [createARView] view, `false` in any other. The sub-nodes of a glTF model
 * ([ModelNode.RenderableNode]) are skipped, their materials have no such parameter. Every other
 * material is left as is. [RenderableNode.setMaterialInstanceAt] does the same for an instance set
 * after the node was added.
 */
internal fun Node.matchToneMapInverse(view: View?) {
    when (this) {
        is VideoNode -> materialInstance.matchToneMapInverse(view)
        is ViewNode -> materialInstance.matchToneMapInverse(view)
        is ModelNode.RenderableNode -> Unit
        is RenderableNode -> {
            // A destroyed renderable has no instance left to read a material from.
            if (view == null || renderableInstance == 0) return
            materialInstances.forEach { it.matchToneMapInverse(view) }
        }
    }
}

/**
 * Points a material that pre-distorts its colour by the inverse of the view's tone mapper
 * (`video_texture*.mat`, `view_texture_*.mat`,
 * `semantics_overlay.mat`) at the inverse matching [view]: Filmic for a
 * [createARView] view, PBR Neutral for every other one (#4595). No-op without a view, or for a
 * material that has no `inverseFilmic` parameter.
 */
internal fun MaterialInstance.matchToneMapInverse(view: View?) {
    if (view == null || materialOrNull?.hasParameter("inverseFilmic") != true) return
    setParameter("inverseFilmic", view in filmicViews)
}

fun createRenderer(engine: Engine): Renderer = engine.createRenderer()

fun createCameraNode(engine: Engine): CameraNode = DefaultCameraNode(engine)

fun createMainLightNode(engine: Engine): LightNode = DefaultLightNode(engine)

/**
 * Creates the secondary "fill" directional light.
 *
 * Pairs with [createMainLightNode] to produce a soft key+fill setup similar to the default
 * RealityKit lighting on iOS. The fill light is offset from the main light direction so it
 * lifts the unlit side of objects without flattening them, and does not cast shadows
 * (only the main light contributes shadows by default).
 */
fun createFillLightNode(engine: Engine): LightNode = DefaultFillLightNode(engine)

/**
 * Creates the default orbit/pan/zoom [CameraGestureDetector.DefaultCameraManipulator] — the
 * non-Compose twin of `rememberCameraManipulator`, for `SceneView` used as a plain View.
 *
 * @param eyePosition    Camera's initial eye position in **world space** (optional). It is
 *                       Filament's `orbitHomePosition`, taken verbatim; double-tap toggles
 *                       close-up/home to restore the initial framing.
 *                       Under `SceneView`'s default `autoCenterContent = true`
 *                       the subject is framed from `|eyePosition|`; see
 *                       `rememberCameraManipulator`. `null` keeps Filament's `(0, 0, 1)`.
 * @param targetPosition Point in world space the camera orbits around and initially looks at
 *                       (optional; defaults to the origin). Does not affect the distance.
 */
fun createDefaultCameraManipulator(
    eyePosition: Position? = null,
    targetPosition: Position? = null
) = CameraGestureDetector.DefaultCameraManipulator(
    eyePosition = eyePosition,
    targetPosition = targetPosition
)

/**
 * Creates the default orbit/pan/zoom [CameraGestureDetector.DefaultCameraManipulator] with the
 * camera [orbitRadius] metres from [targetPosition], along
 * [io.github.sceneview.gesture.DEFAULT_ORBIT_DIRECTION] (see
 * [io.github.sceneview.gesture.orbitEyePosition]).
 *
 * @param orbitRadius    Camera-to-target distance in metres. Must be `> 0`.
 * @param targetPosition Point in world space the camera orbits around and initially looks at
 *                       (optional; defaults to the origin).
 */
fun createDefaultCameraManipulator(
    orbitRadius: Float,
    targetPosition: Position? = null
) = CameraGestureDetector.DefaultCameraManipulator(
    orbitRadius = orbitRadius,
    targetPosition = targetPosition
)

/**
 * Deprecated spelling of [createDefaultCameraManipulator] — `orbitHomePosition` promised a
 * "home" gesture; the default manipulator now toggles close-up/home. Same behavior, new name.
 */
@Deprecated(
    message = "orbitHomePosition is the camera's initial eye position — double-tap toggles " +
        "close-up/home. Use eyePosition, or the orbitRadius overload (#2932).",
    replaceWith = ReplaceWith(
        "createDefaultCameraManipulator(eyePosition = orbitHomePosition, targetPosition = targetPosition)"
    ),
    level = DeprecationLevel.WARNING
)
@JvmName("createDefaultCameraManipulatorOrbitHome")
fun createDefaultCameraManipulator(
    orbitHomePosition: Position,
    targetPosition: Position? = null
) = createDefaultCameraManipulator(eyePosition = orbitHomePosition, targetPosition = targetPosition)

fun createViewNodeManager(context: Context) = ViewNode.WindowManager(context)

fun createEnvironment(
    environmentLoader: EnvironmentLoader,
    isOpaque: Boolean = true
): Environment {
    val indirectLightBundle = KTX1Loader.createIndirectLight(
        environmentLoader.engine,
        environmentLoader.context.assets.readBuffer("environments/neutral/neutral_ibl.ktx"),
    )
    return createEnvironment(
        engine = environmentLoader.engine,
        isOpaque = isOpaque,
        indirectLight = indirectLightBundle.indirectLight
            ?.also { it.intensity = DEFAULT_IBL_INTENSITY },
        textures = listOfNotNull(indirectLightBundle.cubemap),
    )
}

fun createEnvironment(
    engine: Engine,
    isOpaque: Boolean = true,
    indirectLight: IndirectLight? = null,
    skybox: Skybox? = Skybox.Builder()
        .color(colorOf(rgb = 0.0f, a = if (isOpaque) 1.0f else 0.0f).toFloatArray())
        .build(engine),
    sphericalHarmonics: List<Float>? = null
): Environment =
    createEnvironment(engine, isOpaque, indirectLight, skybox, sphericalHarmonics, emptyList())

/**
 * Creates an environment that owns the [textures] its indirect light and skybox sample.
 *
 * Filament does not destroy a texture with the `IndirectLight` or `Skybox` built on it, so a
 * cubemap left out of [textures] stays on the GPU until the engine is destroyed (#4358) — the
 * `cubemap` half of a `KTX1Loader` bundle is the usual one. Ownership moves to the returned
 * [Environment]: `Engine.safeDestroyEnvironment` and `EnvironmentLoader.destroyEnvironment` both
 * destroy them, once, after the light and the skybox. Do not destroy them yourself, and do not
 * hand the same texture to two environments.
 *
 * A `copy()` of the returned environment shares its handles without owning the textures: the
 * environment to destroy is this one.
 *
 * @param textures The cubemaps [indirectLight] and [skybox] sample. A texture listed twice — one
 * cubemap serving both — is destroyed once.
 */
fun createEnvironment(
    engine: Engine,
    isOpaque: Boolean = true,
    indirectLight: IndirectLight? = null,
    skybox: Skybox? = Skybox.Builder()
        .color(colorOf(rgb = 0.0f, a = if (isOpaque) 1.0f else 0.0f).toFloatArray())
        .build(engine),
    sphericalHarmonics: List<Float>? = null,
    textures: List<Texture>,
): Environment = Environment(indirectLight, skybox, sphericalHarmonics).also {
    it.ownTextures(textures)
}

fun createCollisionSystem(view: View) = CollisionSystem(view)

class DefaultCameraNode(engine: Engine) : CameraNode(engine) {
    init {
        // 3/4 view: slightly elevated and pulled back so a typical 0.3–1 m model placed
        // at the world origin is fully framed and centered (#1080, re-tuned in #1427).
        // The original `(0, 0, 1)` placement sat the camera 1 m dead-ahead of origin —
        // too close for anything but a tiny object and, with no Y elevation, produced a
        // flat, under-framed front-on view. The #1080 `(0, 0.3, 2)` placement was still
        // "beaucoup trop zoomé" in the 2026-05-16 on-device QA, so #1427 pulls the camera
        // further back to `(0, DEFAULT_Y, DEFAULT_Z)` + `lookAt(origin)` for more headroom.
        // iOS RealityKit still uses `[0, 0.3, 2]` (`SceneViewSwift/.../SceneView.swift`) —
        // a matching iOS bump is tracked alongside the auto-framing work (#1439). Pinned
        // in `SceneFactoriesTest.defaultCameraNodePositionIsPinned()`.
        position = Position(0.0f, DEFAULT_Y, DEFAULT_Z)
        lookAt(Position(0.0f, 0.0f, 0.0f))
        // Neutral, less photographic exposure.
        // The previous setting (`f/16, 1/125 s, ISO 100` ≈ EV 15) is "sunny-16" — a real-world
        // outdoor exposure that makes Filament renders look much darker than the iOS
        // RealityKit defaults. Opening up the aperture, slowing the shutter and bumping
        // the ISO produces a brighter, more predictable baseline that matches the
        // RealityKit look out of the box. AR mirrors these values via
        // `ARDefaultCameraNode.DEFAULT_APERTURE/SHUTTER_SPEED/ISO`; the pin lives in
        // `SceneFactoriesTest.defaultExposureMatchesAR()`.
        setExposure(DEFAULT_APERTURE, DEFAULT_SHUTTER_SPEED, DEFAULT_ISO)
    }

    companion object {
        /**
         * Default camera Y elevation. Small positive lift gives a natural 3/4 angle
         * looking slightly down on origin-placed content. Re-tuned in #1427 from `0.3`
         * to keep the 3/4 angle proportional to the larger [DEFAULT_Z] dolly-back.
         */
        const val DEFAULT_Y = 0.4f

        /**
         * Default camera Z distance from origin. Pulls the camera back far enough to
         * frame a typical 0.3–1 m model with comfortable headroom. Re-tuned in #1427
         * from `2.0` — the pre-#1427 value framed origin-placed models too tight
         * ("beaucoup trop zoomé", 2026-05-16 on-device QA).
         */
        const val DEFAULT_Z = 2.75f

        /** Aperture (f-stop). AR mirrors via `ARDefaultCameraNode.DEFAULT_APERTURE`. */
        const val DEFAULT_APERTURE = 12.0f

        /** Shutter speed (seconds). AR mirrors via `ARDefaultCameraNode.DEFAULT_SHUTTER_SPEED`. */
        const val DEFAULT_SHUTTER_SPEED = 1.0f / 200.0f

        /** ISO sensitivity. AR mirrors via `ARDefaultCameraNode.DEFAULT_ISO`. */
        const val DEFAULT_ISO = 200.0f
    }
}

class DefaultLightNode(engine: Engine) : LightNode(
    engine = engine,
    type = LightManager.Type.DIRECTIONAL,
    apply = {
        color(DEFAULT_MAIN_LIGHT_COLOR)
        intensity(DEFAULT_MAIN_LIGHT_COLOR_INTENSITY)
        direction(
            DEFAULT_MAIN_LIGHT_DIRECTION.x,
            DEFAULT_MAIN_LIGHT_DIRECTION.y,
            DEFAULT_MAIN_LIGHT_DIRECTION.z
        )
        castShadows(true)
    }
)

/**
 * Default secondary "fill" directional light.
 *
 * Direction is offset from the main light so the unlit side of objects gets a soft kick,
 * matching the RealityKit-style key+fill look. Does not cast shadows (only the main light
 * contributes shadows by default).
 */
class DefaultFillLightNode(engine: Engine) : LightNode(
    engine = engine,
    type = LightManager.Type.DIRECTIONAL,
    apply = {
        color(DEFAULT_FILL_LIGHT_COLOR)
        intensity(DEFAULT_FILL_LIGHT_COLOR_INTENSITY)
        // Offset direction: lights the side opposite to the main light from a slightly
        // higher angle. The main light points straight down (0, -1, 0); this fill comes
        // from upper-back-left to lift shadow-side faces without flattening the model.
        direction(0.5f, -0.5f, 0.5f)
        castShadows(false)
    }
)

@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.ui.home

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Engine
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.StartupMarker
import io.github.sceneview.demo.common.qaStateOverridesAllowed
import io.github.sceneview.demo.demos.contactShadowGrounding
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.rememberFitOrbitRadius
import io.github.sceneview.demo.telemetry.CrashKey
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.viewer.ShowroomFloor
import io.github.sceneview.demo.ui.viewer.ShowroomMath
import io.github.sceneview.demo.ui.viewer.ShowroomStage
import io.github.sceneview.demo.ui.viewer.ShowroomViewOptions
import io.github.sceneview.demo.ui.viewer.rememberShowroomStage
import io.github.sceneview.demo.ui.viewer.showroomIsDark
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.toAabb
import io.github.sceneview.utils.OpenGL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The watch is a temporary stand-in for the future SceneView 3D logo. */
internal val HOME_HERO_MODEL: String = DemoSubjects.modelViewer.assetPath

/**
 * A bounds-fitted watch in the themed showroom. The engine survives visits, the stage survives
 * scrolling, and its own lifecycle parks rendering while the band is off screen (#3949, #5202).
 * Loads are cancelled when Home leaves the resumed destination. GPU tiers retain the existing
 * crash protection and frame-budget fallback. Reduced motion holds the opening angle.
 */
@Composable
internal fun HomeHeroScene(
    active: Boolean,
    modifier: Modifier = Modifier,
    scroll: () -> Float = { 0f },
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Null until Compose has presented the app's first frame *and* the GL implementation
    // has been read — off the main thread, once per process.
    var surface by remember { mutableStateOf<HeroSurface?>(null) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        surface = withContext(Dispatchers.Default) { heroSurface }
    }
    // `--ez qa_mode true --es qa_state hero_still`: the only way to look at the still on a
    // device that can run the stage — no device this project tests on renders with that library.
    val pinnedStill = DemoSettings.qaDemoState == HERO_STILL_QA_STATE && qaStateOverridesAllowed()
    val shown = if (pinnedStill) HeroSurface.Still else surface
    // The still remains empty until the watch can be recaptured on the bench.
    // Keep the existing reveal and fallback entry points for that future capture.
    var stageDrawn by remember { mutableStateOf(false) }
    val coverAlpha by animateFloatAsState(
        targetValue = if (stageDrawn) 0f else 1f,
        animationSpec = if (LocalMotionEnabled.current) tween(HERO_REVEAL_MILLIS) else snap(),
        label = "hero-still-cover",
    )
    Box(modifier) {
        HomeHeroSurface(
            shown = shown,
            onDrawn = { stageDrawn = true },
            scroll = scroll,
            contentPadding = contentPadding,
            active = active,
        )
        if (shown != HeroSurface.Still && coverAlpha > 0f) {
            HomeHeroStill(Modifier.fillMaxSize().graphicsLayer { alpha = coverAlpha })
        }
    }
}

@Composable
private fun HomeHeroSurface(
    shown: HeroSurface?,
    onDrawn: () -> Unit,
    scroll: () -> Float,
    contentPadding: PaddingValues,
    active: Boolean,
) {
    val modifier = Modifier.fillMaxSize()
    when (shown) {
        HeroSurface.Live -> {
            val hostResumed = rememberHostResumed()
            // Latched: once the stage exists it stays for the screen's life (#3949) —
            // tearing it down on a pause would reload everything on the way back.
            var started by remember { mutableStateOf(false) }
            if (hostResumed) started = true
            // The engine outlives the visit (#5202): see [HomeHeroEngineHost].
            val engine = if (started) rememberHomeHeroEngine() else null
            if (engine != null) {
                HomeHeroStage(
                    engine = engine,
                    active = active,
                    loadsAllowed = hostResumed,
                    scroll = scroll,
                    contentPadding = contentPadding,
                    modifier = modifier,
                    onDrawn = onDrawn,
                )
            }
        }
        HeroSurface.Still -> HomeHeroStill(modifier)
        null -> Unit
    }
}

/**
 * What this device's hero stage shows, read once per process: [OpenGL.queryRenderer] makes a
 * throwaway GL context, so the first read belongs off the main thread. The answer also goes
 * to the crash reports — a Filament abort leaves no readable stack, and until #4411 nothing
 * in a report said what the device rendered with.
 */
private val heroSurface: HeroSurface by lazy {
    val renderer = runCatching { OpenGL.queryRenderer() }.getOrNull()
    val surface = HeroSurface.forRenderer(renderer)
    if (BuildConfig.DEBUG) Log.d(HERO_TAG, "hero surface=$surface on $renderer")
    with(Telemetry.analytics) {
        setCrashKey(CrashKey.GlRenderer, renderer?.renderer ?: NO_GL)
        setCrashKey(CrashKey.GlVersion, renderer?.version ?: NO_GL)
        setCrashKey(CrashKey.Abi, Build.SUPPORTED_ABIS.joinToString(","))
        setCrashKey(CrashKey.HeroSurface, surface.name.lowercase())
    }
    surface
}

private const val HERO_TAG = "HomeHero"

/** How long the still covering the stage takes to fade once the stage has drawn the watch. */
private const val HERO_REVEAL_MILLIS = 450
private const val NO_GL = "none"

/** The `qa_state` id that pins the home stage to [HomeHeroStill] ([DemoSettings.qaDemoState]). */
internal const val HERO_STILL_QA_STATE = "hero_still"

/** Awaiting a fresh watch capture; the retired circuit still is deliberately not drawn. */
@Composable
internal fun HomeHeroStill(modifier: Modifier = Modifier) {
    Box(modifier = modifier)
}

@Composable
private fun HomeHeroStage(
    /** Not this stage's: it outlives the visit, and everything below made with it does not. */
    engine: Engine,
    active: Boolean,
    /** False while the screen is not the resumed destination: nothing new is loaded. */
    loadsAllowed: Boolean,
    scroll: () -> Float,
    contentPadding: PaddingValues,
    modifier: Modifier,
    /** Called on the first frame that shows the model textured. */
    onDrawn: () -> Unit = {},
) {
    val context = LocalContext.current
    val latestOnDrawn by rememberUpdatedState(onDrawn)
    val drawn = remember { BooleanArray(1) }
    var tier by remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        mutableStateOf(startHeroTierTrial(context, am.isLowRamDevice))
    }
    // When the current rung first drew its model textured (`System.nanoTime`), 0 before that.
    // [HERO_TIER_PROOF_NANOS] later the rung's shaders have all compiled and its trial mark comes
    // off — counted in time, not frames, since reduced motion and QA mode draw on demand only.
    val trialFrom = remember { LongArray(1) }
    var trialOver by remember { mutableStateOf(false) }
    LaunchedEffect(tier, trialOver) {
        Telemetry.analytics.setCrashKey(CrashKey.HeroTier, tier.name.lowercase())
        while (!trialOver) {
            delay(HERO_TIER_PROOF_POLL_MILLIS)
            val from = trialFrom[0]
            if (from != 0L && System.nanoTime() - from >= HERO_TIER_PROOF_NANOS) {
                clearHeroTierOnTrial(context)
                trialOver = true
            }
        }
    }
    // Leaving the home or the app is no crash: without this, a quick tap away would read as one at
    // the next launch. Coming back mid-trial puts the mark back.
    val hostLifecycle = LocalLifecycleOwner.current.lifecycle
    val stoppedMidTrial = remember { BooleanArray(1) }
    DisposableEffect(hostLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> if (!trialOver) {
                    clearHeroTierOnTrial(context)
                    // Time away proves nothing: the trial starts over at the next textured frame.
                    trialFrom[0] = 0L
                    stoppedMidTrial[0] = true
                }
                // Not the ON_START replayed when the observer is added: the mark is already down.
                Lifecycle.Event.ON_START -> if (stoppedMidTrial[0] && !trialOver) {
                    stoppedMidTrial[0] = false
                    markHeroTierOnTrial(context, tier)
                }
                else -> Unit
            }
        }
        hostLifecycle.addObserver(observer)
        onDispose {
            hostLifecycle.removeObserver(observer)
            clearHeroTierOnTrial(context)
        }
    }
    val motionEnabled = LocalMotionEnabled.current && !DemoSettings.qaMode
    val moving = active && motionEnabled
    val clock = remember { HeroClock() }
    val budget = remember { HeroFrameBudget() }
    val scrollFollow = remember { HeroScrollFollow() }
    val stageLifecycle = rememberHeroLifecycle(active, clock, scrollFollow)
    val view = rememberView(engine)
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val dark = showroomIsDark()
    val environmentPath = DemoSubjects.modelViewer.environmentPath(dark)
    val showroom = rememberShowroomStage(engine, view, materialLoader)
    val fallbackEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
    var iblLanded by remember(environmentPath) { mutableStateOf(false) }
    val loadedEnvironment = if (loadsAllowed || iblLanded) {
        rememberHDREnvironment(environmentLoader, environmentPath, createSkybox = false)
            ?.also { iblLanded = true }
    } else null
    LaunchedEffect(loadedEnvironment) {
        loadedEnvironment?.indirectLight?.intensity = ShowroomMath.baseIntensity(environmentPath)
        renderInvalidator.requestRender()
    }
    val environment = remember(loadedEnvironment, fallbackEnvironment, showroom) {
        (loadedEnvironment ?: fallbackEnvironment).copy(skybox = showroom.skybox)
    }
    var modelLanded by remember { mutableStateOf(false) }
    val modelInstance = if (loadsAllowed || modelLanded) {
        rememberModelInstance(modelLoader, HOME_HERO_MODEL)?.also { modelLanded = true }
    } else null
    // Normalise the longest loaded dimension to one stage unit. The authored 5 cm watch and
    // an eventual metre-sized logo therefore share the same bounds-derived camera and ground.
    val bounds = remember(modelInstance) { modelInstance?.model?.restPoseBoundingBox?.toAabb() }
    val grounding = remember(bounds) {
        contactShadowGrounding(
            center = bounds?.center ?: Position(),
            halfExtent = bounds?.halfExtent ?: Size(0.5f),
            sizeMeters = 1f,
        )
    }
    val halfExtent = remember(bounds, grounding) {
        (bounds?.halfExtent ?: Size(0.5f)) * grounding.scale
    }
    val center = Position(y = grounding.height / 2f)
    val stageRadius = kotlin.math.sqrt(
        halfExtent.x * halfExtent.x + halfExtent.y * halfExtent.y + halfExtent.z * halfExtent.z,
    )
    val orbitRadius = rememberFitOrbitRadius(
        halfExtent.x * 2f, halfExtent.y * 2f, halfExtent.z * 2f,
        elevationDegrees = 20f, fill = 0.65f,
    )
    val cameraNode = rememberCameraNode(engine)
    fun aim(seconds: Double, followed: Float) {
        val angle = (Math.PI / 4.0 + seconds * Math.PI / 18.0 + followed * 0.25).toFloat()
        val distance = orbitRadius * (1f + followed * 0.15f)
        cameraNode.lookAt(
            eye = Position(
                kotlin.math.sin(angle) * distance,
                center.y + distance * 0.364f,
                kotlin.math.cos(angle) * distance,
            ),
            center = center,
            up = io.github.sceneview.math.Direction(0f, 1f, 0f),
        )
    }
    SideEffect {
        cameraNode.near = stageRadius * 0.01f
        cameraNode.far = orbitRadius * 100f
        aim(clock.seconds, scrollFollow.value)
        val look = ShowroomStage.Look(
            palette = if (dark) SceneViewTokens.Showroom.Dark else SceneViewTokens.Showroom.Light,
            isDark = dark, neutral = true,
            irradiance = ShowroomMath.upwardIrradiance(environmentPath),
            baseIntensity = ShowroomMath.baseIntensity(environmentPath),
            slider = 1f,
            exposure = ShowroomMath.exposure(
                cameraNode.aperture, cameraNode.shutterSpeed, cameraNode.sensitivity,
            ),
            lights = false, staged = true, center = center, floorY = 0f, radius = stageRadius,
        )
        if (showroom.dress(look, cameraNode.worldPosition)) renderInvalidator.requestRender()
    }
    LaunchedEffect(moving) {
        clock.pause()
        scrollFollow.pause()
        budget.reset()
        if (moving) renderInvalidator.requestRender()
    }
    Box(modifier.clearAndSetSemantics { }) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            surfaceType = SurfaceType.TextureSurface,
            isOpaque = false,
            engine = engine, view = view,
            modelLoader = modelLoader, materialLoader = materialLoader,
            environmentLoader = environmentLoader, environment = environment,
            cameraNode = cameraNode,
            mainLightNode = null, fillLightNode = null,
            cameraManipulator = null, onGestureListener = null,
            autoCenterContent = false, lifecycle = stageLifecycle,
            renderQuality = if (tier.performancePreset) RenderQuality.Performance else RenderQuality.Default,
            frameRatePolicy = if (moving) FrameRatePolicy.Continuous(maxFps = HERO_MAX_FPS)
                else FrameRatePolicy.OnDemand(maxFps = HERO_MAX_FPS),
            renderInvalidator = renderInvalidator,
            contentPadding = contentPadding,
            onFrame = { nanos ->
                val seconds = clock.frame(nanos, moving)
                val followed = scrollFollow.follow(
                    target = scroll(), nanos = nanos, snap = !motionEnabled,
                )
                aim(seconds, followed)
                if (showroom.onFrame(cameraNode.worldPosition)) renderInvalidator.requestRender()
                val textured = modelInstance != null && !modelLoader.isLoading && loadedEnvironment != null
                if (modelInstance != null) StartupMarker.mark("first_model_frame")
                if (textured) {
                    StartupMarker.mark("model_textured_frame")
                    if (!drawn[0]) {
                        drawn[0] = true
                        latestOnDrawn()
                    }
                    if (trialFrom[0] == 0L) trialFrom[0] = System.nanoTime()
                }
                if (textured && moving && budget.frame(nanos)) {
                    val step = if (budget.farBelow) tier.lower?.lower ?: tier.lower else tier.lower
                    step?.let { lower ->
                        markHeroTierOnTrial(context, lower)
                        trialFrom[0] = 0L
                        trialOver = false
                        tier = lower
                        rememberSettledHeroTier(context, lower)
                    }
                }
            },
        ) {
            modelInstance?.let { instance ->
                ModelNode(
                    modelInstance = instance, scaleToUnits = null,
                    scale = Scale(grounding.scale), position = grounding.offset,
                    autoAnimate = false,
                )
                ShowroomFloor(
                    stage = showroom, center = center, floorY = 0f, radius = stageRadius,
                    halfWidth = halfExtent.x, halfDepth = halfExtent.z,
                    yawDegrees = 0f, showFloor = true, shadowAlpha = 1f,
                )
            }
        }
        ShowroomViewOptions(
            view = view, isDark = dark, staged = true, showroomLit = true,
            radius = stageRadius, requestRender = renderInvalidator::requestRender,
        )
    }
}

/**
 * The rung this install's GPU last settled on, if any. A device that had to step down starts
 * there next time instead of replaying seconds of a rung it cannot draw. Keyed by the app's
 * version: a new build, with its own shaders and set, is judged afresh.
 */
private fun settledHeroTier(context: Context): HeroTier? {
    val name = heroPrefs(context).getString(settledTierKey(), null) ?: return null
    return HeroTier.entries.firstOrNull { it.name == name }
}

private fun rememberSettledHeroTier(context: Context, tier: HeroTier) {
    heroPrefs(context).edit().putString(settledTierKey(), tier.name).apply()
}

/**
 * Picks the launch rung and puts it on trial, in one synchronous write.
 *
 * A rung is written down as on trial before its first frame and cleared once it has drawn for
 * [HERO_TIER_PROOF_NANOS]; a mark still there at the next launch means the process died on that
 * rung, which is then never started again. A driver that cannot compile a rung's shader aborts
 * inside Filament, on the render thread, where nothing catches it. The crashed rung is keyed to
 * the Filament version: the shader that failed is Filament's, and a new Filament may fix it.
 */
private fun startHeroTierTrial(context: Context, lowRam: Boolean): HeroTier {
    val prefs = heroPrefs(context)
    val onTrial = prefs.getString(TIER_ON_TRIAL_KEY, null)?.let(::heroTierNamed)
    val crashedBefore = prefs.getString(crashedTierKey(), null)?.let(::heroTierNamed)
    val crashed = listOfNotNull(onTrial, crashedBefore).minOrNull()
    val pick = HeroTier.forDevice(lowRam, settled = settledHeroTier(context), crashed = crashed)
    prefs.edit()
        .apply { if (crashed != null) putString(crashedTierKey(), crashed.name) }
        .putString(TIER_ON_TRIAL_KEY, pick.name)
        .commit()
    return pick
}

private fun heroTierNamed(name: String) = HeroTier.entries.firstOrNull { it.name == name }

/** Written with `commit`: the abort it guards against comes within the next frames. */
private fun markHeroTierOnTrial(context: Context, tier: HeroTier) {
    heroPrefs(context).edit().putString(TIER_ON_TRIAL_KEY, tier.name).commit()
}

private fun clearHeroTierOnTrial(context: Context) {
    heroPrefs(context).edit().remove(TIER_ON_TRIAL_KEY).apply()
}

// Keyed to the Filament version too: a crash under one version, relaunched after an update to the
// next, must not be put down to the new one.
private val TIER_ON_TRIAL_KEY = "tier_on_trial@filament-${BuildConfig.FILAMENT_VERSION}"

private fun crashedTierKey() = "tier_crashed@filament-${BuildConfig.FILAMENT_VERSION}"

/** A rung's shaders compile on the frames that first use them, in parallel on some drivers. */
private const val HERO_TIER_PROOF_NANOS = 3_000_000_000L
private const val HERO_TIER_PROOF_POLL_MILLIS = 500L

private fun heroPrefs(context: Context) =
    context.getSharedPreferences("home_hero", Context.MODE_PRIVATE)

private fun settledTierKey() = "tier@${BuildConfig.VERSION_CODE}"

/** Limit the home turntable to 60 presented frames a second. */
private const val HERO_MAX_FPS = 60

/** Whether the screen hosting the stage is the resumed destination, as state. */
@Composable
private fun rememberHostResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}

private class HeroLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
    override val lifecycle: Lifecycle get() = registry
}

/**
 * The stage's own lifecycle: RESUMED only while [active] *and* the host is resumed.
 *
 * SceneView stops submitting frames below RESUMED and never detaches the surface, so
 * the last frame stays on screen — which is exactly the state the band must come back
 * in (#3949). The clock and the scroll follow pause on the way down so the next frame gets
 * no delta.
 */
@Composable
private fun rememberHeroLifecycle(
    active: Boolean,
    clock: HeroClock,
    scrollFollow: HeroScrollFollow,
): Lifecycle {
    val parent = LocalLifecycleOwner.current.lifecycle
    val owner = remember { HeroLifecycleOwner() }
    DisposableEffect(parent, owner, active) {
        fun sync() {
            val resumed = active && parent.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!resumed) {
                clock.pause()
                scrollFollow.pause()
            }
            owner.registry.currentState =
                if (resumed) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        }
        val observer = LifecycleEventObserver { _, _ -> sync() }
        parent.addObserver(observer)
        sync()
        onDispose { parent.removeObserver(observer) }
    }
    DisposableEffect(owner) {
        onDispose { owner.registry.currentState = Lifecycle.State.DESTROYED }
    }
    return owner.lifecycle
}

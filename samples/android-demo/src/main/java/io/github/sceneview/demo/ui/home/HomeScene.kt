package io.github.sceneview.demo.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.HomeComposeLockup
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.ModelViewerDemo
import io.github.sceneview.demo.demos.codeNameOf
import io.github.sceneview.demo.demos.homeCodePillShown
import io.github.sceneview.demo.demos.homeGestureHintFits
import io.github.sceneview.demo.demos.homeLockupFits
import io.github.sceneview.demo.demos.posterFrame
import io.github.sceneview.demo.demos.viewerModelBand
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.isLandscapeHome
import io.github.sceneview.demo.resolveQaCleanHomeFrame
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.OpenSource
import io.github.sceneview.demo.telemetry.SampleTelemetry
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.LocalStageChrome
import kotlin.math.roundToInt
import io.github.sceneview.demo.ui.viewer.showroomIsDark

/** The real viewer, parked under Samples; navigation can show its poster without an engine. */
@Composable
internal fun HomeScene(
    state: HomeModelViewerState,
    active: Boolean,
    onSamples: () -> Unit,
    visible: Boolean = true,
    chromeState: HomeChromeState? = null,
    viewer: @Composable (Lifecycle) -> Unit = { lifecycle ->
        SampleTelemetry("model-viewer", source = OpenSource.HomeScene, countsAsVisit = false, lifecycleOverride = lifecycle) {
            ModelViewerDemo(onBack = {}, homeState = state, onSamples = onSamples, homeLifecycle = lifecycle)
        }
    },
) {
    val owner = rememberHomeSceneLifecycleOwner(visible)
    // Park the viewer and scaffold Back handlers alongside the renderer under Samples or About.
    CompositionLocalProvider(
        LocalLifecycleOwner provides owner,
        LocalHomeChromeState provides chromeState,
    ) {
        Box(Modifier.fillMaxSize().testTag("home-model-viewer")
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})) {
            if (active) {
                viewer(owner.lifecycle)
            } else {
                // Same chrome while Navigation owns the transition, without a second live engine.
                var snippetShown by remember { mutableStateOf(!state.gestureSeen) }
                CompositionLocalProvider(LocalSampleId provides "model-viewer") {
                    DemoScaffold(
                        title = stringResource(R.string.demo_model_viewer_screen_title),
                        onBack = {},
                        onSamples = onSamples,
                        homeCodePill = homeCodePillShown(snippetShown),
                        topOverlay = if (!state.gestureSeen && homeLockupFits()) {{
                            HomeComposeLockup(
                                modelName = codeNameOf(state.selectedModel.takeIf { state.streamedFileUrl == null }),
                                onSnippetShown = { snippetShown = it },
                            )
                        }} else null,
                        modeSwitch = null,
                        qaCleanHomeFrame = DemoSettings.qaCleanHomeFrame,
                        hasScene = false,
                        bottomOverlay = if (!state.gestureSeen && homeGestureHintFits()) {{
                            Text(
                                stringResource(R.string.home_scene_gesture_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalStageChrome.current.onGlassMuted,
                                modifier = Modifier.testTag("home-scene-gesture-hint"),
                            )
                        }} else null,
                        themedStage = true,
                        dock = listOf(
                            DockItem(Icons.Outlined.Category, stringResource(R.string.demo_model_picker_title), {}, enabled = false),
                            DockItem(Icons.Outlined.WbSunny, stringResource(R.string.home_scene_light), {}, enabled = false),
                            DockItem(Icons.Outlined.PlayCircle, stringResource(R.string.viewer_dock_animate), {},
                                enabled = false, caption = homeAnimateCaption()),
                            DockItem(Icons.Outlined.RestartAlt, stringResource(R.string.viewer_dock_recenter), {}, enabled = false),
                        ),
                        dockAccent = DockItem(Icons.Filled.ViewInAr, stringResource(R.string.scan_result_view_ar), {}, enabled = false, inlineLabel = true),
                    ) { HomeScenePoster(presented = false, frame = state.posterFrame(showroomIsDark())) }
                }
            }
        }
    }
}

internal val LocalHomePosterDrawn = compositionLocalOf<(() -> Unit)?> { null }

/** A cover never times out to a blank stage. Only a presented, textured model releases it. */
@Composable
internal fun HomeScenePoster(presented: Boolean, modifier: Modifier = Modifier, frame: Bitmap? = null) {
    // A clean capture must contain no fading poster once the real frame is presented.
    if (presented && resolveQaCleanHomeFrame(DemoSettings.qaCleanHomeFrame)) return
    val alpha by animateFloatAsState(
        targetValue = if (presented) 0f else 1f,
        animationSpec = if (presented && frame == null && LocalMotionEnabled.current) {
            tween(SceneViewTokens.Duration.handoverMillis)
        } else snap(),
        label = "home-scene-poster",
    )
    if (alpha > 0f) {
        val onDrawn = LocalHomePosterDrawn.current
        val reportDraw = if (onDrawn == null) Modifier else Modifier.drawWithContent {
            drawContent()
            if (!size.isEmpty()) onDrawn()
        }
        val imageModifier = modifier.fillMaxSize().then(reportDraw)
            .graphicsLayer { this.alpha = alpha }.testTag("home-scene-poster")
        if (frame != null) Image(
            bitmap = frame.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = imageModifier,
        ) else Image(
            painter = painterResource(
                if (showroomIsDark()) R.drawable.home_scene_poster_dark else R.drawable.home_scene_poster_light,
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = homeStillAlignment(),
            modifier = imageModifier,
        )
    }
}

/**
 * Where the bundled still goes so that its model is where the first live frame draws it. Centred,
 * it jumped 35 px on a phone with three navigation buttons: the still has a gesture bar's height.
 */
@Composable
private fun homeStillAlignment(): Alignment {
    // Sideways, the still has its own shape and the camera no chrome to aim around.
    if (isDemoCompactHeight() || isLandscapeHome()) return Alignment.Center
    val modelOffset = viewerModelBand(home = true).modelOffset
    return HomeStillAlignment(
        liveOffsetPx = with(LocalDensity.current) { modelOffset.toPx() },
        stillOffset = HOME_STILL_MODEL_OFFSET,
    )
}

/**
 * How far below its middle an upright still has its model, as a share of its height: 4 dp of 696,
 * which is [viewerModelBand]'s offset on the phone it was captured on (1080 x 1828, 420 dpi, gesture bar).
 */
internal const val HOME_STILL_MODEL_OFFSET = 4f / 696.4f

/**
 * Centres a cropped image, then moves it until its model, [stillOffset] of its height below its own
 * middle, is [liveOffsetPx] below the middle of the scene. Never so far that an edge shows.
 */
internal data class HomeStillAlignment(val liveOffsetPx: Float, val stillOffset: Float) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset {
        val centred = (space.height - size.height) / 2f
        val moved = (centred + liveOffsetPx - stillOffset * size.height).roundToInt()
        return IntOffset(
            x = (space.width - size.width) / 2,
            y = moved.coerceIn(minOf(space.height - size.height, 0), 0),
        )
    }
}

private class HomeSceneLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
    override val lifecycle: Lifecycle get() = registry
}

/** Parking below RESUMED stops Filament without detaching its surface or losing the orbit. */
@Composable
private fun rememberHomeSceneLifecycleOwner(visible: Boolean): LifecycleOwner {
    val parent = LocalLifecycleOwner.current.lifecycle
    val owner = remember { HomeSceneLifecycleOwner() }
    DisposableEffect(parent, owner, visible) {
        fun sync() {
            owner.registry.currentState = if (visible && parent.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                Lifecycle.State.RESUMED
            } else Lifecycle.State.CREATED
        }
        val observer = LifecycleEventObserver { _, _ -> sync() }
        parent.addObserver(observer)
        sync()
        onDispose { parent.removeObserver(observer) }
    }
    DisposableEffect(owner) { onDispose { owner.registry.currentState = Lifecycle.State.DESTROYED } }
    return owner
}

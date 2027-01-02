@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
)

package io.github.sceneview.demo.ui.explore

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import io.github.sceneview.demo.theme.SceneViewTokens
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.TextButton
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.sceneview.demo.R
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sceneview.Aabb
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.toAabb
import io.github.sceneview.verticalFovDegreesForFocalLength
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.HeroOrbitCameraManipulator
import io.github.sceneview.demo.OrbitSpin
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.ModelSource
import io.github.sceneview.demo.sources.attributionLine
import io.github.sceneview.demo.sources.formattedFaceCount
import io.github.sceneview.demo.sources.preferredThumbnailUrl
import io.github.sceneview.demo.sources.primaryTagDisplay
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import com.google.android.filament.Engine
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import io.github.sceneview.math.Direction
import io.github.sceneview.demo.ui.viewer.ViewerGroundGrid
import io.github.sceneview.demo.ui.viewer.rememberViewerOpeningMove
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import java.util.Collections
import java.util.IdentityHashMap
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import io.github.sceneview.model.restPoseBoundingBox

/** Downloads the selected model and opens an interactive, full-height viewer. */
@Composable
fun GalleryModelViewerScreen(
    model: GalleryModel,
    source: ModelSource,
    onDismiss: () -> Unit,
) {
    // Present loading feedback before native engine initialization on the main thread.
    var engineNeeded by remember(model.cardKey) { mutableStateOf(false) }
    LaunchedEffect(model.cardKey) {
        if (model.downloadable) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            engineNeeded = true
        }
    }
    val engine: Engine? = if (engineNeeded) rememberEngine() else null
    val modelLoader: ModelLoader? = engine?.let { rememberModelLoader(it) }
    val environmentLoader: EnvironmentLoader? = engine?.let { rememberEnvironmentLoader(it) }

    GalleryModelViewerStages(model, source, onDismiss) { file, heroModifier, heroBack, onCamera, onLoadFailed ->
        if (engine == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator() }
        } else RenderContent(
            file = file,
            model = model,
            // The loaders exist whenever the engine does (see `engineNeeded` above).
            engine = engine!!,
            modelLoader = modelLoader!!,
            environmentLoader = environmentLoader!!,
            heroModifier = heroModifier,
            heroBack = heroBack,
            onCamera = onCamera,
            onLoadFailed = onLoadFailed,
        )
    }
}

/**
 * The viewer's stages around the live scene: download, [viewer], and the error card with its
 * retry. [viewer] is a slot so a JVM test can stand in for the Filament scene, which needs a
 * device; it reports a model that could not be decoded through its `onLoadFailed`.
 */
@Composable
internal fun GalleryModelViewerStages(
    model: GalleryModel,
    source: ModelSource,
    onDismiss: () -> Unit,
    viewer: @Composable (
        file: File,
        heroModifier: Modifier,
        heroBack: HeroPredictiveBack,
        onCamera: (() -> Unit) -> Unit,
        onLoadFailed: (Throwable) -> Unit,
    ) -> Unit,
) {
    val unavailableMessage = stringResource(R.string.gallery_not_downloadable)
    val context = LocalContext.current
    var stage by remember(model.cardKey) {
        mutableStateOf<Stage>(if (model.downloadable) Stage.Downloading(attempt = 0) else Stage.Error(unavailableMessage))
    }
    fun onModelLoadFailed(rendering: Stage.Rendering, error: Throwable) {
        if (stage != rendering) return
        android.util.Log.w("GalleryViewer", "Model load failed: ${error.javaClass.name}")
        stage = if (error is UnsupportedGltfExtensionException) {
            Stage.Error(
                context.resources.getQuantityString(
                    R.plurals.gallery_unsupported_extensions, error.extensions.size, error.extensions.joinToString(),
                ),
            )
        } else {
            Stage.Error(
                message = "",
                retry = Stage.Downloading(
                    attempt = rendering.attempt + 1,
                    invalidateDownload = !error.hasOutOfMemoryCause(),
                ),
            )
        }
    }

    // The full-screen dialog leaves vertical drags to the orbit camera (#2227).
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // System back exits the viewer (Compose Dialog handles this for
            // us); the in-app X button below is the primary exit affordance.
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // The dialog is its own window, drawn edge to edge, so the activity's status-bar
        // appearance does not reach it: it kept the platform default — dark icons — over
        // the dark viewer in dark theme (#3984). Match the icons to the viewer's surface.
        val dialogView = LocalView.current
        val darkIcons = MaterialTheme.colorScheme.surface.luminance() >= 0.5f
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, dialogView).isAppearanceLightStatusBars = darkIcons
            }
        }
        BackHandler(onBack = onDismiss)
        // Registered after the plain BackHandler so it wins while the live scene is up:
        // the back gesture then shrinks the hero toward its thumbnail under the finger.
        val heroBack = rememberHeroPredictiveBack(enabled = stage is Stage.Rendering, onBack = onDismiss)
        // The toolbar calls the live controller directly, before any recomposition.
        val viewerCamera = remember { arrayOfNulls<() -> Unit>(1) }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) { Box(modifier = Modifier.fillMaxSize()) {
        // SharedTransitionLayout + AnimatedContent so the hero thumbnail
        // morphs smoothly between Preview (220 dp card) → Downloading
        // (440 dp Ken-Burns) → Rendering (live SceneView surface). Each
        // stage receives a `heroModifier` slot carrying `sharedBounds` +
        // a matching `clip(RoundedCornerShape(SceneViewTokens.Radius.lg))` so the corner
        // radius stays consistent through the morph (without the clip
        // baked into the shared modifier, Preview's rounded corners
        // would snap to square corners at frame 1 of the animation).
        // Stage.Error opts out — there is no hero so reusing the bounds
        // would animate the error card sliding out of empty space.
        val heroShape = RoundedCornerShape(SceneViewTokens.Radius.lg)
        val heroKey = "gallery-hero-${model.cardKey}"
        SharedTransitionLayout {
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    // Stages that share the hero (Preview / Downloading /
                    // Rendering) opt out of fade so only `sharedBounds`
                    // drives the morph — a parallel fadeIn/fadeOut would
                    // wash the hero semi-transparent halfway through. Only
                    // Stage.Error (no shared element) uses a real fade.
                    val errorInvolved = initialState is Stage.Error || targetState is Stage.Error
                    if (errorInvolved) {
                        fadeIn(animationSpec = tween(300)) togetherWith
                            fadeOut(animationSpec = tween(300))
                    } else {
                        EnterTransition.None togetherWith ExitTransition.None
                    }
                },
                label = "sketchfab-stage",
            ) { s ->
                val heroModifier: Modifier = when (s) {
                    is Stage.Downloading, is Stage.Rendering ->
                        Modifier
                            .sharedBounds(
                                sharedContentState = rememberSharedContentState(key = heroKey),
                                animatedVisibilityScope = this@AnimatedContent,
                            )
                            .clip(heroShape)
                    is Stage.Error -> Modifier
                }
                when (s) {
                    is Stage.Downloading -> DownloadingContent(
                        model = model,
                        source = source,
                        download = s,
                        onResult = { if (stage == s) stage = it },
                        heroModifier = heroModifier,
                    )
                    is Stage.Rendering -> viewer(
                        s.file,
                        heroModifier.heroBackLayer(heroBack, SceneViewTokens.Radius.lg),
                        heroBack,
                        { viewerCamera[0] = it },
                        { error -> onModelLoadFailed(s, error) },
                    )
                    is Stage.Error -> ErrorContent(
                        message = s.message,
                        onAction = {
                            if (s.retry == null) onDismiss()
                            else if (stage == s) stage = s.retry
                        },
                        actionLabel = stringResource(
                            if (s.retry == null) R.string.gallery_back else R.string.demo_loading_retry,
                        ),
                    )
                }
            }
        }

        // Top-end close button — the only exit affordance now that the
        // bottom-sheet drag handle is gone (#2227). System back gesture also
        // dismisses (see BackHandler / DialogProperties.dismissOnBackPress).
        //
        // Recenter sits beside it while the model is live: the orbit keeps the user's framing
        // after a drag (see `HeroOrbitCameraManipulator`), so a model dragged out of frame had no
        // way back but closing the viewer (29/11 QA).
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(SceneViewTokens.Space.sm),
        ) {
            if (stage is Stage.Rendering) {
                IconButton(onClick = { viewerCamera[0]?.invoke() }) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(R.string.demo_recenter),
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.feedback_cd_close),
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        } } // close Box, Surface
    } // close Dialog
}

private fun Throwable.hasOutOfMemoryCause(): Boolean {
    if (this is OutOfMemoryError) return true
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    return generateSequence(cause) { it.cause }.takeWhile(seen::add).any { it is OutOfMemoryError }
}

private sealed interface Stage {
    // AnimatedContent can still hold the previous load at this path during its error fade.
    data class Downloading(val attempt: Int, val invalidateDownload: Boolean = false) : Stage
    data class Rendering(val file: File, val attempt: Int) : Stage

    /** [message] is the line under the card's title; blank when the title says it all. */
    data class Error(val message: String, val retry: Downloading? = null) : Stage
}

// ── Downloading ───────────────────────────────────────────────────────────

/**
 * Hero state while the GLB is downloading. Shows the Sketchfab thumbnail with a
 * slow Ken-Burns zoom (1.0 → 1.18) and a soft blur, so the screen feels like a
 * premium preview instead of a spinner. Morphs into the live SceneView via
 * the parent [SharedTransitionLayout] + [AnimatedContent] when [RenderContent]
 * takes over — the 440 dp hero Box keeps its shared bounds across the swap.
 *
 * When the server sends a `Content-Length` header the card switches from an
 * indeterminate M3 Expressive [LoadingIndicator] to a determinate
 * [LinearWavyProgressIndicator] + `X.X / Y.Y MB` counter so the user knows how
 * long they are waiting (#2232).
 */
@Composable
private fun DownloadingContent(
    model: GalleryModel,
    source: ModelSource,
    download: Stage.Downloading,
    onResult: (Stage) -> Unit,
    heroModifier: Modifier = Modifier,
) {
    // Capture outside the coroutine so stringResource() is called on the composition thread.
    val downloadFailedMsg = stringResource(R.string.sketchfab_download_failed)

    // (bytesRead, totalBytes) — totalBytes == -1L when server omits Content-Length.
    var downloadProgress by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    LaunchedEffect(model.cardKey, download) {
        // Conflated channel: only the latest progress event matters for the UI.
        val progressChannel = Channel<Pair<Long, Long>>(Channel.CONFLATED)
        // Collect on the main coroutine so Compose state is written on the UI thread.
        val collector = launch {
            for (p in progressChannel) { downloadProgress = p }
        }
        val nextStage = withContext(Dispatchers.IO) {
            var needsInvalidation = download.invalidateDownload
            runCatching {
                if (needsInvalidation) {
                    source.invalidateDownload(model)
                    needsInvalidation = false
                }
                val file = source.download(model) { read, total ->
                    progressChannel.trySend(Pair(read, total))
                }
                Stage.Rendering(file, download.attempt)
            }.getOrElse {
                // The class only: a message may carry a signed CDN URL.
                android.util.Log.w("GalleryViewer", "Model download failed: ${it.javaClass.name}")
                Stage.Error(downloadFailedMsg, retry = Stage.Downloading(download.attempt + 1, needsInvalidation))
            }
        }
        progressChannel.close()
        collector.join()
        onResult(nextStage)
    }

    val infinite = rememberInfiniteTransition(label = "thumb-zoom")
    val zoom by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "thumb-zoom",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(SceneViewTokens.Layout.heroStageHeight)
            .then(heroModifier),
    ) {
        AsyncNetworkImage(
            url = model.preferredThumbnailUrl(minWidth = 640, maxWidth = 1280),
            contentDescription = model.name,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = zoom; scaleY = zoom }
                .blur(SceneViewTokens.Space.sm),
            contentScale = ContentScale.Crop,
        )
        // Darken the thumbnail so the foreground progress card stays legible.
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))

        Column(
            modifier = Modifier.fillMaxSize().padding(SceneViewTokens.Space.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(SceneViewTokens.Space.md),
                    )
                    .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.md),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(0.72f),
                ) {
                    val progress = downloadProgress
                    val fraction = progress?.let { (read, total) ->
                        if (total > 0L) read.toFloat() / total else null
                    }
                    if (fraction != null) {
                        // A real byte count exists: the wavy determinate bar, whose
                        // amplitude flattens out as it approaches 100 %.
                        LinearWavyProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LoadingIndicator()
                    }
                    Spacer(Modifier.height(SceneViewTokens.Space.sm))
                    Text(
                        text = stringResource(R.string.sketchfab_loading_model, model.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(SceneViewTokens.Space.xs))
                    // Show "X.X / Y.Y MB" when total is known, fallback label otherwise.
                    val streamingFrom = stringResource(R.string.gallery_streaming_from, source.id.displayName)
                    val progressText = progress?.let { (read, total) ->
                        when {
                            total > 0L -> stringResource(
                                R.string.gallery_download_progress, read / 1_000_000.0, total / 1_000_000.0,
                            )
                            // No reliable Content-Length: still surface the cumulative
                            // bytes downloaded so the counter animates instead of freezing
                            // on a static label next to the spinner.
                            read > 0L -> stringResource(
                                R.string.gallery_download_received, read / 1_000_000.0, streamingFrom,
                            )
                            else -> streamingFrom
                        }
                    } ?: streamingFrom
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Advisory for very heavy models (≥ 500k polys).
                    if (model.faceCount >= 500_000) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.sketchfab_heavy_model_warning,
                                model.formattedFaceCount(LocalLocale.current.platformLocale),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ── Rendering (SceneView Compose) ─────────────────────────────────────────

/** The camera orbits the downloaded model under studio lighting until the first touch. */
@OptIn(ExperimentalSceneViewApi::class)
@Composable
private fun RenderContent(
    file: File,
    model: GalleryModel,
    engine: Engine,
    modelLoader: ModelLoader,
    environmentLoader: EnvironmentLoader,
    heroModifier: Modifier = Modifier,
    heroBack: HeroPredictiveBack? = null,
    onCamera: (() -> Unit) -> Unit = {},
    onLoadFailed: (Throwable) -> Unit = {},
) {
    // Surface local file errors in the same card as download errors.
    val loadState = rememberModelLoadState(
        modelLoader = modelLoader,
        fileLocation = "file://${file.absolutePath}",
    )
    val instance = (loadState as? ModelLoadState.Ready)?.instance
    val currentOnLoadFailed by rememberUpdatedState(onLoadFailed)
    LaunchedEffect(loadState) {
        (loadState as? ModelLoadState.Failed)?.let { currentOnLoadFailed(it.error) }
    }

    val environment = rememberModelDemoEnvironment(environmentLoader)
    var viewportAspect by remember(instance) { mutableStateOf(0f) }
    val framing = remember(instance, viewportAspect) {
        instance?.let { computeAutoFitFraming(it, viewportAspect) }
    }

    // Orbit radius (fit distance) for the current model — falls back to 2.2 m while the
    // bounds are not yet measurable so the camera is never at radius 0.
    val autoFitRadius = framing?.radius ?: 2.2f

    // Recenter must wake the on-demand render loop.
    val renderInvalidator = rememberRenderInvalidator()
    var cameraTouched by remember(instance) { mutableStateOf(false) }
    val startingYawDegrees = 45f
    val spin = remember(instance) { OrbitSpin().apply { reset(startingYawDegrees) } }
    val orbitTarget = Position(0f, framing?.lookAtY ?: 0f, 0f)
    val orbitRadius = DemoSettings.cameraDistance ?: autoFitRadius
    val orbit = remember(instance, orbitRadius, framing) {
        HeroOrbitCameraManipulator(
            yawProvider = { if (DemoSettings.qaMode) startingYawDegrees else spin.yawDegrees },
            radius = orbitRadius,
            yHeight = orbitTarget.y + (framing?.eyeHeightOffset ?: autoFitRadius * 0.06f),
            target = orbitTarget,
            spin = spin,
            spinDegreesPerSecond = {
                if (instance != null && !cameraTouched && !DemoSettings.qaMode) 18f else 0f
            },
        )
    }
    val cameraManipulator = rememberContinuousCameraManipulator(pivot = orbitTarget)
        .driving(orbit, contentShown = instance != null)
    // The opening move every viewer shares (#4651): the camera flies onto the orbit's framing as
    // the model appears, and the first touch takes it over without a cut.
    val openingCamera = rememberViewerOpeningMove(
        inner = cameraManipulator,
        target = orbitTarget,
        subject = instance,
        ready = instance != null && framing != null,
        requestRender = { renderInvalidator.requestRender() },
    )
    val roundTripCamera = io.github.sceneview.demo.ui.viewer.rememberViewerDoubleTap(
        screen = "explore",
        source = openingCamera,
        homeEye = {
            val yaw = Math.toRadians(startingYawDegrees.toDouble())
            orbitTarget + Position(
                kotlin.math.sin(yaw).toFloat() * autoFitRadius,
                orbitTarget.y + (framing?.eyeHeightOffset ?: autoFitRadius * 0.06f),
                kotlin.math.cos(yaw).toFloat() * autoFitRadius,
            )
        },
        homeTarget = { orbitTarget },
        key = instance,
        contentReady = instance != null && framing != null,
        presentsStartingView = true,
        modelPolicy = io.github.sceneview.demo.ui.viewer.ViewerModelPolicy.KeepAngle,
        modelCenter = Position(0f),
        onInteraction = { cameraTouched = true; spin.reset(spin.yawDegrees) },
    )
    SideEffect { onCamera { roundTripCamera.recenter(); renderInvalidator.requestRender() } }
    // The grid is drawn over the sheet, so it takes the sheet's theme.
    val gridDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { size ->
                    if (size.height > 0) viewportAspect = size.width.toFloat() / size.height
                }
                .then(heroModifier),
        ) {
            // Keep the entire placeholder visible until the model is ready (#1201).
            if (instance != null) {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    // The grid spans the view. Only the model should cast a shadow on it.
                    stage = SceneStage(groundShadow = false),
                    autoCenterContent = false,
                    engine = engine,
                    modelLoader = modelLoader,
                    environmentLoader = environmentLoader,
                    environment = environment,
                    mainLightNode = rememberMainLightNode(engine) {
                        lightDirection = Direction(x = -0.5f, y = -1f, z = -0.4f)
                        color = colorOf(1f, 1f, 1f)
                        intensity = 80_000f
                    },
                    cameraManipulator = roundTripCamera,
                    onTouchEvent = { event, hit ->
                        roundTripCamera.touch(event, hit)
                    },
                    renderInvalidator = renderInvalidator,
                ) {
                    framing?.bounds?.let { bounds ->
                        val half = bounds.halfExtent
                        val floor = -half.y
                        val span = (maxOf(half.x, half.z) * 6f).coerceAtLeast(1f)
                        ViewerGroundGrid(floorY = floor, target = orbitTarget, isDark = gridDark)
                        ShadowGround(size = Size(span, 0f, span), position = Position(y = floor))
                    }
                    // Keep the authored scale and put the model's center on the orbit axis.
                    ModelNode(
                        modelInstance = instance,
                        position = framing?.let { -it.bounds.center } ?: Position(),
                    )
                }
                // Keep the vignette off the loading placeholder.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.0f),
                                    Color.Black.copy(alpha = 0.35f),
                                ),
                                radius = 800f,
                                center = Offset.Unspecified,
                            ),
                        ),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            }
            heroBack?.let {
                HeroBackThumbnail(
                    back = it,
                    url = model.preferredThumbnailUrl(minWidth = 640, maxWidth = 1280),
                    contentDescription = model.name,
                )
            }
        }
        Spacer(Modifier.height(SceneViewTokens.Space.sm))
        ModelCaption(model)
    }
}

/**
 * The model's name, its author and licence, the gesture hint and the way to the 3D AR Model
 * Viewer app. The credit is never cut short: most of these models are CC BY, which requires it.
 */
@Composable
internal fun ModelCaption(model: GalleryModel) {
    Column {
        Text(
            text = model.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
        )
        Text(
            text = model.attributionLine(LocalResources.current),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
        )
        Text(
            text = stringResource(R.string.home_scene_gesture_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
        )
        ModelViewerAppAction(model = model)
    }
}

/**
 * The one discreet way from this viewer to the 3D AR Model Viewer app (#4622): "Open in 3D AR
 * Model Viewer" when it is installed, "Get 3D AR Model Viewer" (its Play listing) when it is
 * not, nothing for a model that app cannot open. A text button, under the hint, so the model
 * stays the screen's subject. The install check runs again on every resume, so coming back
 * from the store after installing turns "Get" into "Open".
 */
@Composable
private fun ModelViewerAppAction(model: GalleryModel) {
    val context = LocalContext.current
    var installed by remember { mutableStateOf(context.isModelViewerAppInstalled()) }
    LifecycleResumeEffect(Unit) {
        installed = context.isModelViewerAppInstalled()
        onPauseOrDispose {}
    }
    val handoff = ModelViewerAppLink.handoff(model, installed) ?: return
    TextButton(
        onClick = { context.launchModelViewerHandoff(handoff) },
        modifier = Modifier
            .padding(horizontal = SceneViewTokens.Space.xs)
            .testTag(GalleryViewerTestTags.MODEL_VIEWER_APP),
    ) {
        Icon(
            imageVector = if (handoff is ModelViewerHandoff.OpenInApp) {
                Icons.AutoMirrored.Filled.OpenInNew
            } else {
                Icons.Filled.ViewInAr
            },
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(
            text = stringResource(
                if (handoff is ModelViewerHandoff.OpenInApp) {
                    R.string.gallery_open_in_model_viewer_app
                } else {
                    R.string.gallery_get_model_viewer_app
                },
            ),
        )
    }
}

/** Test tags of the gallery viewer. */
object GalleryViewerTestTags {
    const val MODEL_VIEWER_APP = "gallery-viewer-model-viewer-app"
}

// ── Error ─────────────────────────────────────────────────────────────────

@Composable
private fun ErrorContent(message: String, onAction: () -> Unit, actionLabel: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SceneViewTokens.Layout.heroStageHeight)
            .padding(SceneViewTokens.Space.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.sketchfab_could_not_open),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
        )
        if (message.isNotBlank()) {
            Spacer(Modifier.height(SceneViewTokens.Space.sm))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(SceneViewTokens.Space.md))
        Button(onClick = onAction) { Text(actionLabel) }
    }
}

// ── Camera framing ────────────────────────────────────────────────────────

/** The orbit and ground share the model's rest pose at its authored scale. */
private data class ModelFraming(
    val radius: Float,
    val bounds: Aabb,
    val lookAtY: Float,
    val eyeHeightOffset: Float,
)

/** Fit every angle of the turn, using a portrait aspect until the viewport is measured. */
private fun computeAutoFitFraming(instance: ModelInstance, aspect: Float): ModelFraming? {
    val bounds = runCatching { instance.model.restPoseBoundingBox.toAabb() }.getOrNull()
    if (bounds == null || bounds.isEmpty) return null
    val safeAspect = if (aspect.isFinite() && aspect > 0f) aspect.toDouble() else 0.5
    val radius = fitDistanceForBounds(
        bounds = bounds,
        verticalFovDegrees = verticalFovDegreesForFocalLength(28.0),
        aspect = safeAspect,
        // Slightly tighter than the SDK's 0.15 default — this hero viewer auto-orbits
        // 360°, so the bounding-SPHERE fit already guarantees the model never clips at any
        // yaw; 0.08 fills a bit more of the viewport while keeping that safety margin.
        padding = 0.08f,
    ).coerceIn(0.2f, 50f)

    // Aim a little high to leave space for the ground. Raise the eye for flat models
    // such as rugs, which would otherwise appear edge-on.
    val half = bounds.halfExtent
    val footprint = maxOf(half.x, half.z)
    val flatness = if (footprint > 0f) half.y / footprint else Float.MAX_VALUE
    val elevationFactor = if (flatness >= FLAT_MODEL_RATIO) {
        HERO_EYE_TILT
    } else {
        // Continuous ramp: HERO_EYE_TILT at the threshold → FLAT_MODEL_EYE_TILT fully flat.
        val t = (flatness / FLAT_MODEL_RATIO).coerceIn(0f, 1f)
        FLAT_MODEL_EYE_TILT + (HERO_EYE_TILT - FLAT_MODEL_EYE_TILT) * t
    }

    return ModelFraming(
        radius = radius,
        bounds = bounds,
        lookAtY = half.y * 0.55f,
        eyeHeightOffset = radius * elevationFactor,
    )
}

// Calibrated gentle hero down-tilt for normal 3-D models: the orbit eye sits
// radius * this above the look target. atan(0.06) ≈ 3.4°. Unchanged from #2348 —
// Scifi Girl / Porsche are framed on it and must not move.
private const val HERO_EYE_TILT = 0.06f

// A model counts as "flat" when its half-height is below this fraction of its larger
// half-footprint. Cars/characters/furniture sit well above it (≈0.3+), so their framing
// never changes; grass/terrain/rugs (ratio → 0) fall below it and get lifted.
private const val FLAT_MODEL_RATIO = 0.15f

// Eye tilt for a fully-flat model: atan(0.42) ≈ 23°, a clear top-down look at the surface.
// Interpolated back down to HERO_EYE_TILT as the model approaches FLAT_MODEL_RATIO.
private const val FLAT_MODEL_EYE_TILT = 0.42f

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.createEnvironment
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.toAabb
import io.github.sceneview.verticalFovDegreesForFocalLength
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.HeroOrbitCameraManipulator
import io.github.sceneview.demo.OrbitSpin
import io.github.sceneview.demo.driving
import io.github.sceneview.demo.rememberContinuousCameraManipulator
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.ModelSource
import io.github.sceneview.demo.sources.attributionLine
import io.github.sceneview.demo.sources.formattedFaceCount
import io.github.sceneview.demo.sources.preferredThumbnailUrl
import io.github.sceneview.demo.sources.primaryTagDisplay
import io.github.sceneview.demo.ui.explore.components.AsyncNetworkImage
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import io.github.sceneview.math.Direction
import io.github.sceneview.demo.ui.viewer.ViewerGroundGrid
import io.github.sceneview.demo.ui.viewer.rememberViewerOpeningMove
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.InvalidObjectException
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
    // A downloaded file the loader refused used to leave `Stage.Rendering` on its spinner for
    // good: `rememberModelInstance` answers `null` for a failure as for a load in progress.
    // The failure now ends on the error card, and an unreadable file leaves the cache first,
    // so that Retry downloads it again instead of being handed the same bytes.
    val stageScope = rememberCoroutineScope()
    val onModelLoadFailed: (Stage.Rendering, Throwable) -> Unit = { rendering, error ->
        stageScope.launch {
            if (stage != rendering) return@launch
            // The class only, as for a failed download.
            android.util.Log.w("GalleryViewer", "Model load failed: ${error.javaClass.name}")
            if (error is UnsupportedGltfExtensionException) {
                stage = Stage.Error(
                    context.resources.getQuantityString(
                        R.plurals.gallery_unsupported_extensions, error.extensions.size, error.extensions.joinToString(),
                    ),
                )
                return@launch
            }
            if (error.meansUnreadableFile()) {
                try {
                    withContext(Dispatchers.IO) { source.invalidateDownload(model, rendering.file) }
                } catch (denied: SecurityException) {
                    android.util.Log.w("GalleryViewer", "Cache invalidation failed: ${denied.javaClass.name}")
                }
            }
            if (stage == rendering) stage = Stage.Error(message = "", retryAttempt = rendering.attempt + 1)
        }
    }

    // Fullscreen Dialog instead of ModalBottomSheet (#2227). The bottom-sheet
    // drag gesture conflicted with the SceneView orbit / pinch gestures inside
    // RenderContent — vertical drags closed the sheet instead of tilting the
    // camera. Dialog with `usePlatformDefaultWidth = false` + `Surface` filling
    // the screen gives the viewer the entire viewport (no gesture rival) and
    // lets the new ground-shadow plane (#2235) read against a stable backdrop.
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
                        onReady = { file -> if (stage == s) stage = Stage.Rendering(file, s.attempt) },
                        onError = { if (stage == s) stage = Stage.Error(it, retryAttempt = s.attempt + 1) },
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
                            if (s.retryAttempt == null) onDismiss()
                            else if (stage == s) stage = Stage.Downloading(s.retryAttempt)
                        },
                        actionLabel = stringResource(
                            if (s.retryAttempt == null) R.string.gallery_back else R.string.demo_loading_retry,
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
        // after a drag (the hero orbit's `KeepUserFraming`), so a model dragged out of frame had no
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

private sealed interface Stage {
    // AnimatedContent can still hold the previous load at this path during its error fade.
    data class Downloading(val attempt: Int) : Stage
    data class Rendering(val file: File, val attempt: Int) : Stage

    /** [message] is the line under the card's title; blank when the title says it all. */
    data class Error(val message: String, val retryAttempt: Int? = null) : Stage
}

/** Evict only for missing, truncated or invalid data reported by the loader. */
private fun Throwable.meansUnreadableFile(): Boolean = generateSequence(this) { it.cause }.any {
    it is FileNotFoundException || it is EOFException || it is InvalidObjectException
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
    onReady: (File) -> Unit,
    onError: (String) -> Unit,
    heroModifier: Modifier = Modifier,
) {
    // Capture outside the coroutine so stringResource() is called on the composition thread.
    val downloadFailedMsg = stringResource(R.string.sketchfab_download_failed)

    // (bytesRead, totalBytes) — totalBytes == -1L when server omits Content-Length.
    var downloadProgress by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    LaunchedEffect(model.cardKey) {
        // Conflated channel: only the latest progress event matters for the UI.
        val progressChannel = Channel<Pair<Long, Long>>(Channel.CONFLATED)
        // Collect on the main coroutine so Compose state is written on the UI thread.
        val collector = launch {
            for (p in progressChannel) { downloadProgress = p }
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                source.download(model) { read, total ->
                    progressChannel.trySend(Pair(read, total))
                }
            }
        }
        progressChannel.close()
        collector.join()
        result.fold(
            onSuccess = onReady,
            onFailure = {
                // The class only: a message may carry a signed CDN URL.
                android.util.Log.w("GalleryViewer", "Model download failed: ${it.javaClass.name}")
                onError(downloadFailedMsg)
            },
        )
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
                            total > 0L -> {
                                val readMb = "%.1f".format(Locale.US, read / 1_000_000.0)
                                val totalMb = "%.1f".format(Locale.US, total / 1_000_000.0)
                                "$readMb / $totalMb MB"
                            }
                            // No reliable Content-Length: still surface the cumulative
                            // bytes downloaded so the counter animates instead of freezing
                            // on a static label next to the spinner.
                            read > 0L -> {
                                val readMb = "%.1f".format(Locale.US, read / 1_000_000.0)
                                "$readMb MB · $streamingFrom"
                            }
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
                                model.faceCount / 1_000,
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

/**
 * Live SceneView render of the downloaded GLB. Wow-factor polish (2026-05-11):
 *
 *  - **Premium studio HDR by default** — `studio_2k.hdr` instead of the SDK's
 *    neutral_ibl, with `createSkybox = false` so the background stays the
 *    sheet's clean surface and the IBL just flatters the PBR materials.
 *  - **Hero auto-rotate** — `HeroOrbitCameraManipulator` cycles the
 *    camera around the model on a 20 s loop, so the model presents itself
 *    from every angle without the user touching the screen.
 *  - **Cinematic vignette** — radial dark gradient on the corners (multiply
 *    blend) for the "Apple Store" framing.
 */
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
    // Engine + loaders are now hoisted to the sheet root and pre-warmed on
    // Preview → Downloading transition (see KDoc on `engineNeeded` in
    // [GalleryModelViewerScreen]). By the time RenderContent enters the
    // composition, Filament is already initialised; this composable just
    // wires the (already-async) glTF parse into the live SceneView surface.
    // #2193 root-cause + follow-up review.

    // `rememberModelLoadState` accepts asset paths or URIs; we pass a `file://`
    // URI so Filament reads from the local on-disk cache without re-decoding
    // through the asset pipeline. Unlike `rememberModelInstance` it tells a failed
    // load from one in progress: `Failed` goes up to the stage, which shows the
    // error card, instead of leaving the spinner below up for good.
    val loadState = rememberModelLoadState(
        modelLoader = modelLoader,
        fileLocation = "file://${file.absolutePath}",
    )
    val instance = (loadState as? ModelLoadState.Ready)?.instance
    val currentOnLoadFailed by rememberUpdatedState(onLoadFailed)
    LaunchedEffect(loadState) {
        (loadState as? ModelLoadState.Failed)?.let { currentOnLoadFailed(it.error) }
    }

    // Material loader for the ground-shadow plane (#2235).
    val materialLoader = rememberMaterialLoader(engine)

    // Shadow-receiver material — `plane_renderer_shadow.filamat` is a Filament
    // material from arsceneview that writes only to the shadow buffer (no colour
    // output). It gives the model a soft ground shadow without a visible floor.
    val shadowMaterialInstance = remember(materialLoader) {
        materialLoader.createMaterial("materials/plane_renderer_shadow.filamat")
            .createInstance()
    }
    DisposableEffect(shadowMaterialInstance) {
        onDispose { materialLoader.destroyMaterialInstance(shadowMaterialInstance) }
    }

    // Premium studio HDR — much more flattering on PBR materials than the
    // neutral_ibl SDK default. `createSkybox = false` (no big white skybox behind
    // the model) pairs with `isOpaque = false` on the SceneView below: together
    // they let the sheet's Compose `Surface` show through as the backdrop, which
    // is what makes the ground shadow visible (#2581).
    val environment: Environment = remember(environmentLoader) {
        environmentLoader.createHDREnvironment(
            assetFileLocation = "environments/studio_2k.hdr",
            createSkybox = false,
        ) ?: createEnvironment(environmentLoader)
    }
    DisposableEffect(environment) {
        onDispose { environmentLoader.destroyEnvironment(environment) }
    }

    // Live viewport aspect (width / height) of the 440 dp render Box, measured via
    // `onSizeChanged` below. Seeded to 0f ("unknown"); `computeAutoFitFraming` falls back
    // to a portrait-phone aspect until the first measured size arrives, then re-frames.
    var viewportAspect by remember(instance) { mutableStateOf(0f) }

    // Auto-fit camera framing (#2348). The previous `computeAutoFitRadius` scaled the
    // orbit to the model's *raw* glTF bounding box while the model was rendered with
    // `scaleToUnits = 1f` (normalised to a unit cube) — so the orbit radius and the
    // rendered size were computed in two different scales. A car authored in large glTF
    // units got a huge radius (tiny in a black void); a small-unit character got a tiny
    // radius (over-zoomed, legs only). This now mirrors the correctly-framed
    // `ModelViewerDemo`: render the model at its TRUE glTF size (no `scaleToUnits`),
    // recenter it on its bounding-box centre (glTF pivots are frequently off-origin —
    // the prime cause of "cut off at the legs"), and derive the orbit radius from the
    // library helper `fitDistanceForBounds` (bounding-sphere fit on BOTH axes via the
    // real viewport aspect + the stock 28 mm lens FOV), so tall and wide models both
    // frame to ~85 % of the viewport.
    val framing = remember(instance, viewportAspect) {
        instance?.let { computeAutoFitFraming(it, viewportAspect) }
    }

    // Orbit radius (fit distance) for the current model — falls back to 2.2 m while the
    // bounds are not yet measurable so the camera is never at radius 0.
    val autoFitRadius = framing?.radius ?: 2.2f

    // 20 s automatic orbit around the (recentred) model. `trigger = instance != null`
    // makes the orbit start the moment the GLB finishes loading. A touch stops it
    // for the rest of this viewer's lifetime.
    // Wakes the on-demand loop for Recenter's ease home, which `SceneView` cannot see happen.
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
        target = Position(0f, framing?.lookAtY ?: 0f, 0f),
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
        homeTarget = { Position(0f, framing?.lookAtY ?: 0f, 0f) },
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
                // Feed the live render-surface aspect into the auto-fit framing so a
                // tall model gets pushed back enough to clear the top/bottom and a wide
                // model fills the width — both on THIS viewport, not a guessed one (#2348).
                .onSizeChanged { size ->
                    if (size.height > 0) viewportAspect = size.width.toFloat() / size.height
                }
                .then(heroModifier),
        ) {
            // Defer SceneView mount until the GLB has finished loading
            // (issue #1201). Previously the SceneView was always composed and
            // a CircularProgressIndicator-over-opaque-surface placeholder was
            // layered ON TOP — but during the bottom-sheet expand transition
            // the opaque surface faded relative to the still-rendering
            // SceneView surface underneath, producing a brief "model inside a
            // circular crop / porthole" frame (the user could see the model
            // through the fading surface overlay, with the centered spinner
            // ring framing the visible area). Mounting the SceneView only
            // when `instance != null` means the underlying Surface never
            // exists during the transition and the placeholder owns the full
            // 440 dp box cleanly.
            if (instance != null) {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    // TextureSurface so the live render respects the Compose
                    // layer alpha during the SharedTransitionLayout morph and
                    // the surrounding cinematic-vignette overlay. The default
                    // SurfaceView is a hardware overlay punched through the
                    // window and ignores Compose's fadeOut/fadeIn during the
                    // stage transition — the viewport would pop in opaque
                    // instead of morphing in. (Carried over from #1203.)
                    surfaceType = SurfaceType.TextureSurface,
                    // Translucent render target so the ground shadow is actually
                    // VISIBLE (#2581). `plane_renderer_shadow` only DARKENS what is
                    // behind it (transparent unlit quad, baseColor black α 0.6,
                    // shadowMultiplier). With the default `isOpaque = true` the
                    // framebuffer is cleared to opaque black (`createSkybox = false`
                    // → no skybox to fill it), so the shadow multiplies black onto
                    // black and never shows — even on a real FL2+ device. With
                    // `isOpaque = false` the clear alpha is 0 (SceneView.kt) and the
                    // TextureView composites the ~0.6-α shadow texels over the sheet's
                    // light Compose `Surface` behind it, so the contact shadow reads
                    // as a soft dark patch under the model — the sheet-surface backdrop
                    // this viewer was always documented to want (RenderContent KDoc).
                    isOpaque = false,
                    engine = engine,
                    modelLoader = modelLoader,
                    environmentLoader = environmentLoader,
                    environment = environment,
                    cameraManipulator = roundTripCamera,
                    onTouchEvent = { event, hit ->
                        roundTripCamera.touch(event, hit)
                    },
                    renderInvalidator = renderInvalidator,
                ) {
                    // The model renders at its TRUE glTF size and is recentred so its
                    // bounding-box centre lands on the world origin the hero orbit pivots
                    // around (#2348). After recentring, the model's bottom sits at
                    // −halfExtent.y in true world units, and the shadow plane is sized to
                    // the model's footprint so the shadow reads at any model scale.
                    val he = remember(instance) { instance.model.restPoseBoundingBox.halfExtent }
                    val groundY = remember(he) { -he[1] }
                    // Plane spanning ~3× the model's horizontal footprint, clamped so a
                    // near-degenerate bbox still gets a sane catcher.
                    val planeSize = remember(he) {
                        (maxOf(he[0], he[2]) * 6f).coerceAtLeast(1f)
                    }

                    // The ground grid every viewer shares (#4651), on the shadow catcher's floor.
                    ViewerGroundGrid(
                        floorY = groundY,
                        target = Position(0f, framing?.lookAtY ?: 0f, 0f),
                        isDark = gridDark,
                    )

                    // Directional light angled to cast a soft shadow under the model.
                    // Intensity 80 000 lx matches the studio_2k IBL contribution so
                    // the shadow is visible but not harsh.
                    LightNode(
                        type = LightManager.Type.DIRECTIONAL,
                        intensity = 80_000f,
                        direction = Direction(x = -0.5f, y = -1f, z = -0.4f),
                        apply = { castShadows(true) },
                    )

                    // Invisible shadow-receiver plane at the model's ground level.
                    // plane_renderer_shadow.filamat writes only to the shadow buffer —
                    // the plane itself is transparent, but the shadow cast by the
                    // model onto it is rendered (#2235).
                    //
                    // The quad MUST be an XZ (horizontal) plane — Size(x, y = 0, z) —
                    // not XY. plane_renderer_shadow's vertex shader FORCES `pos.y =
                    // 0.005` (see arsceneview/src/main/materials/plane_renderer_shadow.mat),
                    // so an XY quad (Size(x, y), z = 0) whose two triangles vary only in
                    // x and y collapses every vertex onto y = 0.005 → a zero-area line
                    // segment that catches no shadow. An XZ quad varies in x and z, so
                    // the forced-y is a harmless z-fight lift and the footprint survives.
                    // This matches ShadowReceiverPlaneNode.meshSize()'s XZ convention (#2581).
                    //
                    // FL2+ shadow-receiver hardening (#2699) — mirror the device-proven
                    // flat-quad recipe that `ShadowReceiverPlaneNode` (#2620) documents.
                    // A flat (zero-Y) shadow catcher latently crashes the FL2+ cascaded
                    // shadow path on real devices unless it also:
                    //   • never casts (`isShadowCaster = false`) — a flat receiver has no
                    //     business feeding the shadow caster set;
                    //   • explicitly receives (`isShadowReceiver = true`);
                    //   • skips frustum culling (`setCulling(false)`) — a zero-thickness
                    //     quad otherwise feeds a degenerate volume into the shadow-focus
                    //     math; and
                    //   • carries a NON-degenerate AABB. The geometry-derived box of a flat
                    //     quad has a zero Y half-extent, which is exactly what crashes the
                    //     cascade build. We override it with a box that also encloses the
                    //     model standing above the floor (local y 0 → model height).
                    // The FL1 SwiftShader emulator never exercises this path, so the bug
                    // only ever surfaces on-device — hence the belt-and-braces guard here.
                    PlaneNode(
                        size = Size(x = planeSize, y = 0f, z = planeSize),
                        materialInstance = shadowMaterialInstance,
                        position = Position(x = 0f, y = groundY, z = 0f),
                        apply = {
                            isHittable = false
                            isShadowCaster = false
                            isShadowReceiver = true
                            setCulling(false)
                            // Non-degenerate AABB, in node-local space: half-height = the
                            // model's half-height (coerced > 0) so the box spans local
                            // y 0 → model top and encloses the shadow caster above the
                            // catcher. `planeSize` is stable for this node's lifetime (one
                            // model per detail sheet), so the composable never re-derives
                            // the flat geometry AABB and clobbers this override.
                            val halfHeight = he[1].coerceAtLeast(0.5f)
                            axisAlignedBoundingBox = FilamentBox(
                                0f, halfHeight, 0f,
                                planeSize / 2f, halfHeight, planeSize / 2f,
                            )
                        },
                    )

                    // No `scaleToUnits` — render at true glTF size; the orbit radius is
                    // auto-fit to that size instead (mirrors ModelViewerDemo). Recenter
                    // on the bbox centre so off-origin glTF pivots don't push the model
                    // off the top of the viewport.
                    ModelNode(
                        modelInstance = instance,
                        position = framing?.let { -it.center } ?: Position(0f, 0f, 0f),
                    )
                }
                // Cinematic vignette — costs ~0 GPU and lifts the model in
                // the centre without obscuring it. Only drawn once the
                // SceneView is mounted so it doesn't tint the loading
                // placeholder.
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
        Text(
            text = model.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
        )
        Text(
            // Hide the "· N polys" suffix rather than show a misleading "0 polys" when the
            // source exposes no face count (e.g. Poly Haven). Mirrors the StatsRow poly
            // chip, which is likewise gated on faceCount > 0.
            text = "Drag to orbit · Pinch to zoom",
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

/**
 * Auto-fit framing for a loaded model (#2348): the orbit [radius] (fit distance), the
 * bounding-box [center] to recenter the model onto the orbit pivot, the camera [lookAtY]
 * (world-Y the orbit pivot aims at, above the recentred model's origin) that vertically
 * centres the model in the render surface, and [eyeHeightOffset] — how far above [lookAtY]
 * the orbit eye sits, which is raised for flat models so they are not viewed edge-on.
 */
private data class ModelFraming(
    val radius: Float,
    val center: Position,
    val lookAtY: Float,
    val eyeHeightOffset: Float,
)

/**
 * Computes the auto-fit framing for [instance] using the library helper
 * [fitDistanceForBounds] — the SAME path `ModelViewerDemo` (which frames correctly) uses,
 * so the Sketchfab viewer and the bundled Models demo frame identically (#2348).
 *
 * Unlike the old `computeAutoFitRadius`, this:
 *  - fits the model's **bounding sphere** on **both** axes (so a tall model is pushed back
 *    far enough to clear the top and bottom, and a wide model fills the width), via the
 *    real viewport [aspect] (width / height) and the stock 28 mm lens FOV;
 *  - returns the bounding-box **centre** so the caller can translate the ModelNode onto the
 *    orbit pivot — off-origin glTF pivots were a prime cause of "cut off at the legs".
 *
 * @param aspect Live render-surface aspect (width / height). A non-positive value (the
 *   bounds-not-yet-measured frame) falls back to a portrait-phone `0.5`, matching
 *   `ModelViewerDemo`; the camera re-frames once the real aspect is measured.
 */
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

    // Vertical look-target (#2348). The model is recentred so its bbox centre is at the
    // world origin, but the 440 dp render surface is only the TOP slice of a taller camera
    // viewport — so aiming the orbit at origin floats the model in the upper half. Raising
    // the look-point to ~55 % of the model's half-height drops the model to the visual centre
    // of the surface (measured on Scifi Girl + Porsche).
    val he = instance.model.restPoseBoundingBox.halfExtent
    val lookAtY = he[1] * 0.55f

    // Adaptive camera elevation. A flat model — half-height small vs its larger
    // half-footprint max(he[0], he[2]) — was orbited at the gentle ~3° hero tilt and so
    // showed edge-on, "by the slice" (a Poly Haven grass patch looked like a thin line).
    // `flatness` = he[1] / max(he[0], he[2]): a normal 3-D object (character, car,
    // furniture) sits at flatness > FLAT_MODEL_RATIO and keeps the calibrated 0.06 tilt
    // UNCHANGED (Scifi Girl, Porsche); a pancake-flat model (grass/terrain/rug, flatness
    // → 0) ramps the eye up toward a ~23° top-down look so its surface is actually seen.
    val footprint = maxOf(he[0], he[2])
    val flatness = if (footprint > 0f) he[1] / footprint else Float.MAX_VALUE
    val elevationFactor = if (flatness >= FLAT_MODEL_RATIO) {
        HERO_EYE_TILT
    } else {
        // Continuous ramp: HERO_EYE_TILT at the threshold → FLAT_MODEL_EYE_TILT fully flat.
        val t = (flatness / FLAT_MODEL_RATIO).coerceIn(0f, 1f)
        FLAT_MODEL_EYE_TILT + (HERO_EYE_TILT - FLAT_MODEL_EYE_TILT) * t
    }

    return ModelFraming(
        radius = radius,
        center = bounds.center,
        lookAtY = lookAtY,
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

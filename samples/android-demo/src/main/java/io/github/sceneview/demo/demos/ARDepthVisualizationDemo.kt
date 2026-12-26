package io.github.sceneview.demo.demos


import io.github.sceneview.demo.demos.internal.formatMeasureLength
import androidx.compose.ui.platform.LocalLocale
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import io.github.sceneview.ar.depth.ArDepthFrame
import io.github.sceneview.ar.depth.MlDepthSession
import io.github.sceneview.ar.depth.MlDepthState
import io.github.sceneview.ar.depth.ml.DepthAnythingV2Estimator
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.DemoBottomOverlayScope
import io.github.sceneview.demo.common.ArOverlayMeter
import io.github.sceneview.demo.common.CardShell
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.ConnectedChoiceRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ForceTrackingFailureMenu
import io.github.sceneview.demo.demos.internal.DepthVisualization
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader

/**
 * AR demo — render ARCore's environment depth image as a false-color overlay on
 * top of the live camera feed, with a slider that blends camera (0.0) ↔ depth
 * visualization (1.0).
 *
 * Pipeline:
 *
 * 1. Configure the session with [Config.DepthMode.AUTOMATIC]. On devices that
 *    don't support it, the toggle is greyed out and an explanatory banner appears
 *    so the screen is never just black (a repo non-negotiable — see #1617).
 * 2. On every `onSessionUpdated`, acquire the depth image
 *    ([Frame.acquireDepthImage16Bits]), copy the 16-bit unsigned millimetre buffer
 *    into an `IntArray` of ARGB-coloured pixels via
 *    [DepthVisualization.depthBufferToArgb], then upload it into a recycled
 *    Compose [Bitmap]. ARCore delivers depth in the landscape **camera sensor** frame,
 *    so the colorize pass also turns it to match the display rotation — without that,
 *    the overlay sits 90° off the camera feed in portrait (#3184).
 * 3. Render the bitmap as an [Image] overlay sized to fill the [ARSceneView],
 *    with `alpha = slider`. At `0.0` the overlay is invisible and the live
 *    camera feed shows through; at `1.0` the overlay covers everything.
 *
 * The slider blends *visually* through Compose's alpha channel — this is the
 * "obvious, correct" path because ARCore's depth image (typically ~240×180) is
 * far smaller than the camera feed, so we let Compose's `ContentScale.Crop`
 * upscale it instead of trying to feed both into a Filament material variant.
 * The cost (one bitmap allocation per depth-resolution change, one CPU pass per
 * frame to colorize) is acceptable for a demo and keeps the pure colorize logic
 * in JVM-testable Kotlin.
 *
 * **ML mode.** The pill over the camera switches the source to an on-device estimate —
 * Depth Anything V2 Small on LiteRT, from `arsceneview-depth-ml` — scaled to metres on
 * ARCore's planes and feature points by [MlDepthSession]. It works where ARCore's Depth API
 * does not, so it stays available when the device reports no depth support. The model
 * (27.7 MB) is downloaded on first use and checked against its SHA-256. While ML is shown,
 * ARCore's own depth is switched off (`depthMode = DISABLED`): nothing reads it.
 *
 * Closes [#1714](https://github.com/sceneview/sceneview/issues/1714).
 */
@Composable
fun ARDepthVisualizationDemo(onBack: () -> Unit) {
    val locale = LocalLocale.current.platformLocale
    val context = LocalContext.current
    // Resolved once: the Display is stable, and the `rotation` read on every frame is live.
    val display = remember(context) { ContextCompat.getDisplayOrDefault(context) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    // Blend factor [0..1]. 0 = camera feed only; 1 = depth false-color only.
    var blend by remember { mutableStateOf(0.6f) }
    var depthSupported by remember { mutableStateOf<Boolean?>(null) }
    var isTracking by remember { mutableStateOf(false) }
    var trackingFailureReason by remember { mutableStateOf<TrackingFailureReason?>(null) }

    // One bitmap recycled across frames, null until the first depth map of the current source.
    var depthBitmap by remember { mutableStateOf<Bitmap?>(null) }
    // Counts the uploads: the pixels change while the Bitmap reference stays the same.
    var depthFrameVersion by remember { mutableStateOf(0) }

    // Which depth feeds the overlay. ML is built only once picked: it downloads a model.
    var source by remember { mutableStateOf(DepthSource.ARCore) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    val mlDepth = remember(source) {
        if (source == DepthSource.Ml) {
            MlDepthSession(
                estimator = DepthAnythingV2Estimator(
                    context = context,
                    onDownloadProgress = { downloadProgress = it },
                ),
                context = context,
            )
        } else {
            null
        }
    }
    DisposableEffect(mlDepth) {
        onDispose { mlDepth?.close() }
    }
    val mlState = mlDepth?.state?.collectAsState()?.value

    /** Uploads one colourised map into the recycled overlay bitmap. */
    fun upload(pixels: IntArray, outW: Int, outH: Int) {
        if (depthBitmap?.width != outW || depthBitmap?.height != outH) {
            depthBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        }
        depthBitmap?.setPixels(pixels, 0, outW, 0, 0, outW, outH)
        depthFrameVersion++
    }

    // Switching source clears the overlay: an ARCore map must never pass for an ML one.
    LaunchedEffect(source) {
        depthBitmap = null
        downloadProgress = 0f
    }

    // ML maps arrive at up to 5 Hz from the estimator thread; colourise off the main thread.
    LaunchedEffect(mlDepth) {
        mlDepth?.depthFrames?.filterNotNull()?.collect { frame: ArDepthFrame ->
            val rotation = DepthVisualization.displayRotationToDegrees(display.rotation)
            val pixels = withContext(Dispatchers.Default) {
                DepthVisualization.millimetresToArgb(
                    millimetres = frame.millimetres,
                    width = frame.width,
                    height = frame.height,
                    rotationDegrees = rotation,
                )
            }
            upload(
                pixels,
                DepthVisualization.rotatedWidth(frame.width, frame.height, rotation),
                DepthVisualization.rotatedHeight(frame.width, frame.height, rotation),
            )
        }
    }

    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(R.string.demo_ar_depth_visualization_title),
        onBack = onBack,
        controls = {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.ui_how_to_read),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.depth_color_legend, formatMeasureLength(0.3f, locale), formatMeasureLength(5f, locale),
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (depthSupported == false && source == DepthSource.ARCore) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = stringResource(R.string.ui_your_device_doesn_t_support_the_arcore_depth_api_try_a_pixel_4_de),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.demo_mode_camera),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.ui_depth),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Slider(
                value = blend,
                onValueChange = { blend = DepthVisualization.clampUnit(it) },
                enabled = depthSupported != false || source == DepthSource.Ml,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.ui_blend_1_s , (blend * 100).toInt()),
                style = MaterialTheme.typography.labelMedium
            )
            // Developer-only debug toggle — visible when QA mode is on. Lets QA
            // force-emit each TrackingFailureReason so the actionable-message
            // overlay can be validated without staging a real failure. See
            // io.github.sceneview.demo.common.ForcedTrackingFailure / #1881.
            ForceTrackingFailureMenu()
        },
        // "Waiting for depth" overlay — shown until the first depth frame
        // lands. Crucial: never leave the user staring at a black screen
        // (see #1617) if depth takes a moment to warm up.
        topOverlay = {
            AnimatedVisibility(
                visible = source == DepthSource.ARCore && depthSupported == true && depthBitmap == null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = MaterialTheme.shapes.large
                ) {
                    Text(
                        text = stringResource(R.string.ui_warming_up_depth_move_the_camera_slowly_across_a_textured_scene),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        },
        // Legend pill + tracking-failure banner are hosted by the scaffold's
        // `bottomOverlay` slot, a bottom-aligned Column: they stack instead of sharing
        // the same band, and the banner is laid out against the Settings FAB (#2779).
        bottomOverlay = {
            DepthSourcePill(source = source, onSelect = { source = it })
            if (mlState != null) {
                MlDepthCard(state = mlState, downloadProgress = downloadProgress)
            }
            // Bottom legend pill — only relevant once we're actually showing depth.
            if (source == DepthSource.ARCore && depthBitmap != null && blend > 0.05f) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White,
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stringResource(R.string.depth_distance_near, formatMeasureLength(0.3f, locale)), style = MaterialTheme.typography.labelMedium)
                            Text(stringResource(R.string.depth_distance_far, formatMeasureLength(5f, locale)), style = MaterialTheme.typography.labelMedium)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(
                                    brush = Brush.horizontalGradient(
                                        listOf(0f, 1f / 3f, 2f / 3f, 1f).map {
                                            Color(DepthVisualization.falseColorArgb(it))
                                        },
                                    ),
                                    shape = RoundedCornerShape(3.dp),
                                ),
                        )
                    }
                }
            }

            TrackingFailureBanner(isTracking, trackingFailureReason)
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ARSceneView(
                lifecycle = rememberHostLifecycle(),
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                // ARCore's Depth API costs camera and CPU time on every frame: it runs only while
                // it feeds the overlay, and is switched off live when ML depth is picked (the ML
                // session scales its maps against planes and feature points, never ARCore depth).
                depthMode = if (source == DepthSource.ARCore && depthSupported != false) {
                    Config.DepthMode.AUTOMATIC
                } else {
                    Config.DepthMode.DISABLED
                },
                sessionConfiguration = { session: Session, config: Config ->
                    val supported = session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                    depthSupported = supported
                    config.depthMode = if (supported && source == DepthSource.ARCore) {
                        Config.DepthMode.AUTOMATIC
                    } else {
                        Config.DepthMode.DISABLED
                    }
                },
                onSessionUpdated = { session: Session, frame: Frame ->
                    isTracking = frame.camera.trackingState == TrackingState.TRACKING
                    mlDepth?.onSessionUpdated(session, frame)
                    if (source == DepthSource.ARCore && depthSupported == true && isTracking) {
                        val depthImage = runCatching { frame.acquireDepthImage16Bits() }.getOrNull()
                        if (depthImage != null) {
                            try {
                                val plane = depthImage.planes[0]
                                val w = depthImage.width
                                val h = depthImage.height
                                val rowStride = plane.rowStride
                                // Read the rotation per frame, not once at composition: the
                                // display can turn between two depth frames and the overlay
                                // has to follow it in the same frame the camera feed does.
                                val rotation = DepthVisualization.displayRotationToDegrees(display.rotation)
                                val pixels = DepthVisualization.depthBufferToArgb(
                                    depthBytes = plane.buffer,
                                    width = w,
                                    height = h,
                                    rowStrideBytes = rowStride,
                                    rotationDegrees = rotation,
                                )
                                // Post-rotation dimensions — swapped on a quarter turn, which
                                // is the portrait case (#3184).
                                val outW = DepthVisualization.rotatedWidth(w, h, rotation)
                                val outH = DepthVisualization.rotatedHeight(w, h, rotation)
                                // Reallocates the bitmap if the depth resolution — or the
                                // orientation it is displayed at — changed.
                                upload(pixels, outW, outH)
                            } finally {
                                runCatching { depthImage.close() }
                            }
                        }
                    }
                },
                onTrackingFailureChanged = { reason ->
                    trackingFailureReason = reason
                },
            )

            depthBitmap?.let { bitmap ->
                Image(
                    // A new wrapper per upload makes the Image draw the rewritten pixels.
                    bitmap = remember(bitmap, depthFrameVersion) { bitmap.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = blend,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** Where the overlay's depth comes from. */
private enum class DepthSource { ARCore, Ml }

/**
 * ARCore / ML: the segmented over-media pill of `DESIGN.md` (`mode-pill-*`), the same one
 * Cosmos uses for its two views — opaque, so it reads on any camera frame in both themes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DepthSourcePill(source: DepthSource, onSelect: (DepthSource) -> Unit) {
    val pill = SceneViewTokens.ModePill
    val arcore = stringResource(R.string.demo_ar_depth_source_arcore)
    val ml = stringResource(R.string.demo_ar_depth_source_ml)
    Surface(
        shape = CircleShape,
        color = pill.container,
        contentColor = pill.onContainer,
        border = BorderStroke(pill.outlineWidth, pill.outline),
    ) {
        ConnectedChoiceRow(
            options = DepthSource.entries,
            selected = source,
            onSelect = onSelect,
            label = { if (it == DepthSource.Ml) ml else arcore },
            modifier = Modifier.padding(horizontal = SceneViewTokens.Space.xs),
            optionTestTag = { if (it == DepthSource.Ml) "depth_source_ml" else "depth_source_arcore" },
            colors = ToggleButtonDefaults.colors(
                containerColor = pill.container,
                contentColor = pill.onContainer,
                checkedContainerColor = pill.selectedContainer,
                checkedContentColor = pill.onSelected,
            ),
            fillWidth = false,
        )
    }
}

/** Model download meter resolution: one segment per 10 %. */
private const val DOWNLOAD_SEGMENTS = 10

private const val ML_DEPTH_CARD_TAG = "ml_depth_card"

/**
 * What the ML estimate is doing, as a `DESIGN.md` AR Overlay Card: the state in plain words,
 * the measured cost once it runs (median ms, published Hz, anchors kept, fit error), and the
 * model credit — Depth Anything V2 Small is Apache-2.0, the larger variants are not.
 */
@Composable
private fun DemoBottomOverlayScope.MlDepthCard(state: MlDepthState, downloadProgress: Float) {
    val locale = LocalLocale.current.platformLocale
    CardShell(Modifier, ML_DEPTH_CARD_TAG) {
        Text(
            text = stringResource(R.string.demo_ar_depth_ml_title),
            style = SceneViewTokens.Type.card,
            color = SceneViewTokens.ArOverlay.onScrim,
        )
        val downloading = state is MlDepthState.Preparing && downloadProgress > 0f && downloadProgress < 1f
        val body = when (state) {
            MlDepthState.Preparing -> if (downloading) {
                stringResource(R.string.demo_ar_depth_ml_downloading, (downloadProgress * 100).roundToInt())
            } else {
                stringResource(R.string.demo_ar_depth_ml_preparing)
            }
            is MlDepthState.WaitingForAnchors -> stringResource(R.string.demo_ar_depth_ml_waiting, state.anchors)
            is MlDepthState.Running -> if (state.stats.holding) {
                stringResource(R.string.demo_ar_depth_ml_holding)
            } else {
                stringResource(
                    R.string.demo_ar_depth_ml_running,
                    state.stats.medianInferenceMs.roundToInt(),
                    state.stats.publishedHz,
                    state.stats.inliers,
                    (state.stats.rmsRelativeError * 100).roundToInt(),
                )
            }
            MlDepthState.Throttled -> stringResource(R.string.demo_ar_depth_ml_throttled)
            is MlDepthState.Failed -> stringResource(R.string.demo_ar_depth_ml_failed)
        }
        Text(
            text = body,
            style = SceneViewTokens.Type.body,
            color = SceneViewTokens.ArOverlay.onScrimMuted,
        )
        if (downloading) {
            ArOverlayMeter(
                filled = (downloadProgress * DOWNLOAD_SEGMENTS).toInt(),
                segments = DOWNLOAD_SEGMENTS,
                accent = SceneViewTokens.ArOverlay.accentProgress,
                description = stringResource(R.string.demo_ar_depth_ml_download_meter),
            )
        }
        Text(
            text = stringResource(
                R.string.demo_ar_depth_ml_credit, formatMeasureLength(0.3f, locale), formatMeasureLength(5f, locale),
            ),
            style = SceneViewTokens.Type.caption,
            color = SceneViewTokens.ArOverlay.onScrimMuted,
        )
    }
}

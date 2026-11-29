package io.github.sceneview.demo.demos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.sceneview.demo.ui.GlassPill
import io.github.sceneview.demo.ui.GlassSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.sceneview.demo.demos.internal.FLYER_COUNT
import io.github.sceneview.demo.demos.internal.flyerPoint
import io.github.sceneview.demo.demos.internal.flyerScore
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.demo.demos.internal.OrbitalSessionState
import io.github.sceneview.ar.arcore.getProjectionTransform
import io.github.sceneview.ar.arcore.transform
import io.github.sceneview.ar.arcore.viewTransform
import io.github.sceneview.ar.rememberARCameraStream
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.QaCameraBackdrop
import io.github.sceneview.demo.common.qaCameraBackdropEnabled
import io.github.sceneview.demo.common.qaCameraBackdropSurfaceType
import io.github.sceneview.demo.common.rememberQaCameraBackdropActive
import io.github.sceneview.demo.demos.internal.CameraStartAction
import io.github.sceneview.demo.demos.internal.cameraStartAction
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/** Four original, offline PBR butterflies in a reachable garden in front of the launch pose. */
private val FlyerCobalt = Color(0xFF245CFF)
private val FlyerCobaltLight = Color(0xFF8FB0FF)

/**
 * Radius, in dp, of the tap-to-catch hit disc around a flyer's projected screen
 * position — see [nearestCatchTarget].
 *
 * It is deliberately far larger than the models themselves. The mechanic the QA report
 * asked for ("you never manage to catch one" — #3341) is *catching a moving thing on a
 * hand-held phone*: the target drifts between the moment the finger starts moving and
 * the moment it lands, the phone drifts too, and a 0.18-unit butterfly at 1.5 m covers
 * well under 48 dp on screen. A mesh-exact ray cast would be technically correct and
 * unplayable. 72 dp is 1.5× Material 3's 48 dp minimum touch target, and that minimum
 * is the floor for a *stationary* control.
 */
private const val CATCH_RADIUS_DP = 72f

/** Lifetime of the tap-feedback ring, in seconds. */
private const val CATCH_FEEDBACK_SECONDS = 0.45f

/** Radius the tap-feedback ring expands to, as a multiple of [CATCH_RADIUS_DP]. */
private const val CATCH_FEEDBACK_MAX_RADIUS_FACTOR = 1.6f

/**
 * The last tap on the AR viewport, kept just long enough to draw a ring at it.
 *
 * Both outcomes are drawn, and that is the point: the original complaint was "you feel
 * you never manage to catch one" (#3341). A tap that does nothing at all is
 * indistinguishable from a tap the app never received, so a miss gets its own dim ring —
 * the user learns the aim was off, not that the demo is broken.
 *
 * @param x tap position in viewport pixels.
 * @param y tap position in viewport pixels.
 * @param startSeconds value of the demo's orbit clock when the tap landed; the ring's
 *   progress is `(now - startSeconds) / CATCH_FEEDBACK_SECONDS`. Reusing the orbit clock
 *   rather than an animation of its own keeps the ring on the same frame callback as
 *   everything else in the demo.
 * @param hit true when the tap caught a flyer.
 */
private data class CatchFeedback(
    val x: Float,
    val y: Float,
    val startSeconds: Float,
    val hit: Boolean,
)

/**
 * Near/far clip planes (metres) used when asking ARCore for the camera projection
 * matrix. The values are not visually critical here — they only affect the depth
 * range of the projection, and we discard depth (we keep only the clip-space sign
 * and the x/y direction). The range simply has to bracket the 1.5 m orbit radius.
 */
private const val PROJECTION_NEAR = 0.05f
private const val PROJECTION_FAR = 30f

/**
 * On-screen state for the directional indicator that points at an off-screen target
 * (issue #1482, #3269). `null` whenever the target is comfortably inside the camera
 * frustum — in that case no arrow is drawn and the user can simply see the model.
 *
 * @param angleRad direction, in radians, from the screen centre toward the target,
 *   measured in Compose screen space (0 = +X / right, π/2 = +Y / down). Used both to
 *   place the arrow on the viewport edge and to rotate the arrow glyph.
 * @param distanceMeters straight-line distance from the camera to the target, in
 *   metres. Shown next to the arrow so the user knows how far to walk/turn (#3269).
 */
internal data class OffscreenTarget(val angleRad: Float, val distanceMeters: Float)

/**
 * Pure projection of [targetWorld] into the camera described by [viewProjection] /
 * [cameraPosition]. Returns an [OffscreenTarget] with the screen-space direction and
 * distance toward it, or `null` when the target is inside the camera frustum.
 *
 * No ARCore types involved — [viewProjection] is `projection · view` and
 * [cameraPosition] is the camera's world-space translation — so this is plain JVM math,
 * unit-testable without a device or an ARCore mock (#3269, see
 * `OffscreenTargetProjectionTest`).
 *
 * The projection is the standard `clip = viewProjection · worldPoint`:
 *
 * - `clip.w <= 0` means the point is **behind** the camera. The perspective divide
 *   would mirror x/y, so we negate the clip x/y to recover the true direction and
 *   always treat the point as off-screen.
 * - otherwise `ndc = clip.xy / clip.w` is in `[-1, 1]` when on-screen. The point is
 *   considered visible only when both components are within `[-1, 1]`.
 *
 * The returned angle is in Compose screen space, where +Y points **down** — hence the
 * `-ndcY` (NDC / OpenGL Y points up).
 */
internal fun projectOffscreenTarget(
    viewProjection: Transform,
    cameraPosition: Position,
    targetWorld: Position,
): OffscreenTarget? =
    // Viewport size is irrelevant to the off-screen answer (it only scales screenX/Y),
    // so a 1×1 viewport keeps this overload free of a size parameter it never needed.
    projectTarget(viewProjection, cameraPosition, targetWorld, 1f, 1f).asOffscreenTarget()

/**
 * Full screen-space state of one orbiting flyer: where it lands on the viewport, whether
 * it is visible at all, and the edge-arrow direction/distance to use when it is not.
 *
 * This is the superset [projectOffscreenTarget] used to return half of. The catch
 * mechanic (#3341) needs the *on-screen pixel position* to hit-test a tap against, and
 * the arrow overlay needs the direction/distance — both fall out of the same single
 * projection, so they are computed together, once per flyer per AR frame.
 *
 * @param screenX horizontal position in viewport pixels. Meaningless (and unused) when
 *   [onScreen] is false — a point behind the camera has no screen position.
 * @param screenY vertical position in viewport pixels, +Y down (Compose convention).
 * @param onScreen true when the flyer is inside the camera frustum, i.e. tappable.
 * @param angleRad direction from the screen centre toward the flyer, in Compose screen
 *   space (0 = +X / right, π/2 = +Y / down).
 * @param distanceMeters straight-line camera-to-flyer distance, in metres.
 */
internal data class ProjectedTarget(
    val screenX: Float,
    val screenY: Float,
    val onScreen: Boolean,
    val angleRad: Float,
    val distanceMeters: Float,
) {
    /** The arrow-overlay view of this projection: `null` while the flyer is visible. */
    fun asOffscreenTarget(): OffscreenTarget? =
        if (onScreen) null else OffscreenTarget(angleRad, distanceMeters)
}

/**
 * Pure projection of [targetWorld] into the camera described by [viewProjection] /
 * [cameraPosition], onto a [viewportWidth] × [viewportHeight] viewport.
 *
 * No ARCore types involved — [viewProjection] is `projection · view` and
 * [cameraPosition] is the camera's world-space translation — so this is plain JVM math,
 * unit-testable without a device or an ARCore mock (#3269, #3341; see
 * `OffscreenTargetProjectionTest` and `CatchTargetTest`). That matters more here than
 * usual: the emulator can never run an AR session (#2754), so pure functions plus JVM
 * tests are the only way any of this is verifiable off a physical device.
 */
internal fun projectTarget(
    viewProjection: Transform,
    cameraPosition: Position,
    targetWorld: Position,
    viewportWidth: Float,
    viewportHeight: Float,
): ProjectedTarget {
    val clip = viewProjection * Float4(targetWorld, w = 1.0f)

    val behindCamera = clip.w <= 0f
    // Guard against a near-zero w (target almost exactly on the camera plane) which
    // would blow the divide up — treat it as "behind" and use raw clip x/y direction.
    val safeW = if (abs(clip.w) < 1e-4f) 1e-4f else clip.w
    val ndcX = if (behindCamera) -clip.x else clip.x / safeW
    val ndcY = if (behindCamera) -clip.y else clip.y / safeW

    val onScreen = !behindCamera && ndcX in -1f..1f && ndcY in -1f..1f

    val dx = targetWorld.x - cameraPosition.x
    val dy = targetWorld.y - cameraPosition.y
    val dz = targetWorld.z - cameraPosition.z

    return ProjectedTarget(
        // NDC [-1, 1] → pixels, flipping Y (NDC / OpenGL Y points up, Compose Y down).
        screenX = (ndcX + 1f) * 0.5f * viewportWidth,
        screenY = (1f - ndcY) * 0.5f * viewportHeight,
        onScreen = onScreen,
        angleRad = atan2(-ndcY, ndcX),
        distanceMeters = sqrt(dx * dx + dy * dy + dz * dz),
    )
}

/**
 * Index of the flyer a tap at ([tapX], [tapY]) catches, or `null` for a miss.
 *
 * A flyer is catchable when it is on screen, not already caught, and its projected
 * position is within [radiusPx] of the tap. When several qualify — they do overlap, the
 * ring is only 1.5 m across — the **nearest** one wins, so a tap aimed between two
 * flyers resolves the way the user expects rather than by list order.
 *
 * Distance is compared squared: no `sqrt`, and no behaviour change.
 */
internal fun nearestCatchTarget(
    projected: Map<Int, ProjectedTarget>,
    tapX: Float,
    tapY: Float,
    radiusPx: Float,
    caught: Set<Int>,
): Int? {
    val radiusSq = radiusPx * radiusPx
    var bestIndex: Int? = null
    var bestDistanceSq = Float.MAX_VALUE
    projected.forEach { (index, target) ->
        if (!target.onScreen || index in caught) return@forEach
        val dx = target.screenX - tapX
        val dy = target.screenY - tapY
        val distanceSq = dx * dx + dy * dy
        if (distanceSq <= radiusSq && distanceSq < bestDistanceSq) {
            bestDistanceSq = distanceSq
            bestIndex = index
        }
    }
    return bestIndex
}

/**
 * Orbit angle of a flyer at [seconds], in radians, wrapped to `[0, 2π)`.
 *
 * [angleOffsetRad] is the per-flyer phase shift accumulated by catch/release cycles (see
 * [releaseAngleOffset]); it is 0 for a flyer that has never been caught. The modulo
 * before the caller's `sin`/`cos` keeps Float precision over a long session (#978).
 */
internal fun orbitAngleRad(
    initialAngleRad: Float,
    orbitSpeed: Float,
    angleOffsetRad: Float,
    seconds: Float,
): Float {
    val twoPi = 2f * PI.toFloat()
    val raw = (initialAngleRad + angleOffsetRad + orbitSpeed * seconds) % twoPi
    return if (raw < 0f) raw + twoPi else raw
}

/**
 * Phase offset that makes a released flyer resume from exactly where it was frozen.
 *
 * Catching a flyer stops it in place while the clock keeps running, so releasing it
 * naively would teleport it forward by however long it was held. Solving
 * `orbitAngleRad(initial, speed, offset, seconds) == frozenAngleRad` for `offset` gives
 * the shift that makes the release continuous.
 */
internal fun releaseAngleOffset(
    initialAngleRad: Float,
    orbitSpeed: Float,
    seconds: Float,
    frozenAngleRad: Float,
): Float {
    val twoPi = 2f * PI.toFloat()
    val raw = (frozenAngleRad - initialAngleRad - orbitSpeed * seconds) % twoPi
    return if (raw < 0f) raw + twoPi else raw
}

/**
 * ARCore-facing wrapper around [projectTarget]: pulls the view/projection matrix and
 * camera position off [frame] and delegates the actual math.
 */
private fun computeProjectedTarget(
    frame: Frame,
    targetWorld: Position,
    viewportWidth: Float,
    viewportHeight: Float,
): ProjectedTarget? {
    val camera = frame.camera
    if (camera.trackingState != TrackingState.TRACKING) return null

    val viewProjection =
        camera.getProjectionTransform(PROJECTION_NEAR, PROJECTION_FAR) * camera.viewTransform
    val cameraPose = camera.pose
    val cameraPosition = Position(cameraPose.tx(), cameraPose.ty(), cameraPose.tz())
    return projectTarget(
        viewProjection, cameraPosition, targetWorld, viewportWidth, viewportHeight,
    )
}

@Composable
fun OrbitalARDemo(onBack: () -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val arPlaybackDataset = rememberArPlaybackDataset()
    val sessionState = remember { OrbitalSessionState<Anchor>() }
    var userAnchor by sessionState::userAnchor
    var isTracking by remember { mutableStateOf(false) }
    var cameraReady by remember { mutableStateOf(false) }
    var arCoreAvailability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var arSessionFailed by remember { mutableStateOf(false) }
    var sessionGeneration by remember { mutableIntStateOf(0) }
    var recallRequested by remember { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var projectedTargets by remember { mutableStateOf<Map<Int, ProjectedTarget>>(emptyMap()) }
    var caughtAt by remember { mutableStateOf<Map<Int, Float>>(emptyMap()) }
    var catchFeedback by remember { mutableStateOf<CatchFeedback?>(null) }
    var misses by remember { mutableIntStateOf(0) }
    var elapsedNanos by remember { mutableLongStateOf(0L) }
    var effectNanos by remember { mutableLongStateOf(0L) }
    var finishSeconds by remember { mutableStateOf<Float?>(null) }
    var bestScore by rememberSaveable { mutableIntStateOf(0) }
    var loadedFlyers by remember { mutableStateOf(emptySet<Int>()) }
    var modelGeneration by remember { mutableIntStateOf(0) }
    var loadTimedOut by remember { mutableStateOf(false) }
    val allCaught = caughtAt.size == FLYER_COUNT
    val seconds = elapsedNanos / 1_000_000_000f
    val effectSeconds = effectNanos / 1_000_000_000f
    val score = flyerScore(caughtAt.size, misses, finishSeconds ?: seconds)
    val qaBackdrop = rememberQaCameraBackdropActive(cameraReady)
    val haptics = LocalHapticFeedback.current
    val radius = with(LocalDensity.current) { CATCH_RADIUS_DP.dp.toPx() }

    LaunchedEffect(cameraReady, loadedFlyers.size, modelGeneration) {
        loadTimedOut = false
        if (cameraReady && loadedFlyers.size < FLYER_COUNT) {
            delay(8_000L)
            loadTimedOut = true
        }
    }

    LaunchedEffect(isTracking, allCaught, userAnchor, loadedFlyers.size) {
        var previous = 0L
        while (true) withFrameNanos { now ->
            if (previous != 0L) {
                val delta = (now - previous).coerceAtMost(100_000_000L)
                effectNanos += delta
                if (isTracking && userAnchor != null && loadedFlyers.size == FLYER_COUNT && !allCaught) elapsedNanos += delta
            }
            previous = now
        }
    }
    LaunchedEffect(sessionGeneration, cameraReady, arCoreAvailability, arSessionFailed) {
        if (qaCameraBackdropEnabled()) return@LaunchedEffect
        var waited = 0L
        while (true) {
            when (cameraStartAction(waited, cameraReady, sessionGeneration, arCoreAvailability != null || arSessionFailed)) {
                CameraStartAction.IDLE -> return@LaunchedEffect
                CameraStartAction.WAIT -> {
                    delay(CAMERA_WATCHDOG_TICK_MS)
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    ) waited += CAMERA_WATCHDOG_TICK_MS
                }
                CameraStartAction.RESTART_SESSION -> { sessionGeneration++; return@LaunchedEffect }
                CameraStartAction.GIVE_UP -> { arSessionFailed = true; return@LaunchedEffect }
            }
        }
    }

    fun restart() {
        caughtAt = emptyMap()
        projectedTargets = emptyMap()
        catchFeedback = null
        misses = 0
        elapsedNanos = 0L
        finishSeconds = null
        recallRequested = true
    }
    fun catch(index: Int?, at: Offset) {
        if (!isTracking || userAnchor == null || loadedFlyers.size != FLYER_COUNT || allCaught) return
        if (index != null) {
            caughtAt = caughtAt + (index to seconds)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (caughtAt.size == FLYER_COUNT) {
                finishSeconds = seconds
                bestScore = max(bestScore, flyerScore(FLYER_COUNT, misses, seconds))
            }
        } else misses++
        catchFeedback = CatchFeedback(at.x, at.y, effectSeconds, index != null)
    }
    val onTap by rememberUpdatedState<(Offset) -> Unit> { at ->
        catch(nearestCatchTarget(projectedTargets, at.x, at.y, radius, caughtAt.keys), at)
    }

    DemoScaffold(
        monitorArMotionSensors = true,
        title = stringResource(R.string.demo_ar_orbital_title),
        onBack = onBack,
        arSessionFailed = arSessionFailed,
        topOverlay = {
            // One capsule, read at a glance: a silhouette per butterfly, lit once caught, and the score.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GlassPill(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(FLYER_COUNT) { index -> FlyerGlyph(caught = index in caughtAt) }
                    }
                    Box(Modifier.padding(horizontal = 12.dp).size(width = 1.dp, height = 18.dp).background(Color(0x40FFFFFF)))
                    Text(
                        stringResource(R.string.flyer_score, score),
                        color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.flyer_collection, caughtAt.size, FLYER_COUNT)
                        },
                    )
                }
            }
        },
        bottomOverlay = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (allCaught) {
                    // The finish: the one moment that earns a card.
                    GlassSurface(shape = RoundedCornerShape(SceneViewTokens.Radius.lg)) {
                        Column(
                            Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(stringResource(R.string.flyer_complete), color = Color.White,
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.flyer_result, finishSeconds ?: seconds, bestScore),
                                color = Color(0xD9FFFFFF), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            Surface(onClick = { restart() }, color = FlyerCobalt, contentColor = Color.White,
                                shape = RoundedCornerShape(SceneViewTokens.Radius.full)) {
                                Text(stringResource(R.string.flyer_again), Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    val hint = when {
                        !isTracking -> stringResource(R.string.flyer_tracking)
                        loadTimedOut -> stringResource(R.string.flyer_load_failed)
                        loadedFlyers.size < FLYER_COUNT -> stringResource(R.string.flyer_loading)
                        else -> stringResource(R.string.flyer_instruction)
                    }
                    GlassPill {
                        Text(hint, color = Color.White, style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    val visible = projectedTargets.filter { it.value.onScreen && it.key !in caughtAt }
                    GlassSurface(shape = RoundedCornerShape(SceneViewTokens.Radius.full)) {
                        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (loadTimedOut) {
                                FlyerAction(stringResource(R.string.flyer_retry), primary = true) {
                                    loadedFlyers = emptySet()
                                    modelGeneration++
                                    loadTimedOut = false
                                }
                            } else {
                                FlyerAction(stringResource(R.string.flyer_recall), enabled = isTracking) { recallRequested = true }
                                FlyerAction(
                                    stringResource(R.string.flyer_catch), primary = true,
                                    enabled = isTracking && visible.isNotEmpty(),
                                ) {
                                    val target = visible.minByOrNull {
                                        val dx = it.value.screenX - viewportSize.width / 2f
                                        val dy = it.value.screenY - viewportSize.height / 2f
                                        dx * dx + dy * dy
                                    }
                                    if (target != null) catch(target.key, Offset(target.value.screenX, target.value.screenY))
                                }
                            }
                        }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { viewportSize = it }) {
            if (qaBackdrop) QaCameraBackdrop(seed = "ar-orbital")
            key(sessionGeneration) {
                val cameraStream = rememberARCameraStream(materialLoader)
                ARSceneView(
                    lifecycle = rememberHostLifecycle(), modifier = Modifier.fillMaxSize(),
                    engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
                    isOpaque = !qaCameraBackdropEnabled(), surfaceType = qaCameraBackdropSurfaceType(),
                    cameraStream = if (qaBackdrop) null else cameraStream, playbackDataset = arPlaybackDataset,
                    planeRenderer = false,
                    onARCoreAvailability = { arCoreAvailability = it },
                    onSessionFailure = {
                        arSessionFailed = true
                        if (sessionState.onFailure(fatal = true)) {
                            cameraReady = false; isTracking = false; projectedTargets = emptyMap()
                        }
                    },
                    sessionConfiguration = { _, config ->
                        config.planeFindingMode = Config.PlaneFindingMode.DISABLED
                        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                    },
                    onSessionUpdated = { session, frame ->
                        cameraReady = true
                        isTracking = frame.camera.trackingState == TrackingState.TRACKING
                        if (isTracking && (userAnchor == null || recallRequested)) {
                            // AR origin is unrelated to where the player is looking. Launch from THIS camera pose.
                            runCatching { session.createAnchor(frame.camera.pose) }.getOrNull()?.let {
                                userAnchor = it
                                recallRequested = false
                            }
                        }
                        val anchor = userAnchor
                        projectedTargets = if (isTracking && anchor != null && viewportSize != IntSize.Zero) {
                            loadedFlyers.associateWith { index ->
                                val point = flyerPoint(index, caughtAt[index] ?: seconds)
                                val world = anchor.pose.transform * Float4(Position(point.x, point.y, point.z), 1f)
                                computeProjectedTarget(frame, Position(world.x, world.y, world.z),
                                    viewportSize.width.toFloat(), viewportSize.height.toFloat())
                            }.mapNotNull { (index, target) -> target?.let { index to it } }.toMap()
                        } else emptyMap()
                    },
                ) {
                    userAnchor?.let { anchor ->
                        AnchorNode(anchor = anchor) {
                            repeat(FLYER_COUNT) { index ->
                                key(modelGeneration, index) {
                                    val instance = rememberModelInstance(modelLoader, "procedural/cobalt-butterfly.glb")
                                    SideEffect { if (instance != null && index !in loadedFlyers) loadedFlyers = loadedFlyers + index }
                                    val point = flyerPoint(index, caughtAt[index] ?: seconds)
                                    instance?.let {
                                        ModelNode(
                                            modelInstance = it, scaleToUnits = if (index in caughtAt) 0.13f else 0.20f,
                                            position = Position(point.x, point.y, point.z),
                                            rotation = Rotation(z = sin(seconds * 1.2f + index) * 8f), autoAnimate = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            ARCameraInitScrim(initializing = !cameraReady, arCoreAvailability = arCoreAvailability)
            val offscreen = projectedTargets.filterKeys { it !in caughtAt }.values.mapNotNull { it.asOffscreenTarget() }
            if (offscreen.isNotEmpty()) OffscreenTargetArrows(offscreen.take(1))
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap(it) } })
            catchFeedback?.let { feedback ->
                val progress = (effectSeconds - feedback.startSeconds) / CATCH_FEEDBACK_SECONDS
                if (progress in 0f..1f) CatchFeedbackRing(feedback, progress)
            }
        }
    }
}

/** A butterfly seen from above, cobalt once caught, a hollow outline while it is still free. */
@Composable
private fun FlyerGlyph(caught: Boolean) {
    Canvas(Modifier.size(width = 22.dp, height = 18.dp)) {
        val w = size.width
        val h = size.height
        val wings = listOf(
            Offset(w * 0.27f, h * 0.34f) to Size(w * 0.46f, h * 0.52f),
            Offset(w * 0.73f, h * 0.34f) to Size(w * 0.46f, h * 0.52f),
            Offset(w * 0.32f, h * 0.74f) to Size(w * 0.32f, h * 0.38f),
            Offset(w * 0.68f, h * 0.74f) to Size(w * 0.32f, h * 0.38f),
        )
        wings.forEach { (centre, wing) ->
            val topLeft = Offset(centre.x - wing.width / 2f, centre.y - wing.height / 2f)
            if (caught) drawOval(FlyerCobaltLight, topLeft, wing)
            else drawOval(Color(0x99FFFFFF), topLeft, wing, style = Stroke(1.5.dp.toPx()))
        }
        drawLine(if (caught) Color.White else Color(0x99FFFFFF), Offset(w / 2f, h * 0.18f), Offset(w / 2f, h * 0.92f),
            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** A dock action: cobalt for the one that plays, glass for the helper beside it. */
@Composable
private fun FlyerAction(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled,
        color = if (primary) FlyerCobalt.copy(alpha = if (enabled) 1f else 0.45f) else Color.Transparent,
        contentColor = Color.White.copy(alpha = if (enabled) 1f else 0.55f),
        shape = RoundedCornerShape(SceneViewTokens.Radius.full),
    ) {
        Text(label, Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The expanding ring drawn at the user's last tap (issue #3341).
 *
 * Two states, and the miss state is the important one: a tap that hits nothing still
 * draws — dimmer, thinner, and without the filled centre — because "nothing happened at
 * all" is exactly what the original report described. A visible miss tells the user the
 * app saw the tap and the aim was off, which is a thing they can correct.
 *
 * @param progress 0 at the tap, 1 when the ring has finished; the radius eases outward
 *   and the alpha fades linearly to nothing.
 */
@Composable
private fun CatchFeedbackRing(feedback: CatchFeedback, progress: Float) {
    val maxRadius = with(LocalDensity.current) {
        (CATCH_RADIUS_DP * CATCH_FEEDBACK_MAX_RADIUS_FACTOR).dp.toPx()
    }
    val strokeWidth = with(LocalDensity.current) { (if (feedback.hit) 4f else 2f).dp.toPx() }
    // Ease-out: fast at the start, so the ring reads as a response to the finger rather
    // than as an animation that happens to begin near it.
    val eased = 1f - (1f - progress) * (1f - progress)
    val radius = maxRadius * (0.35f + 0.65f * eased)
    val alpha = (1f - progress) * (if (feedback.hit) 0.9f else 0.45f)
    val color = if (feedback.hit) {
        FlyerCobalt
    } else {
        SceneViewTokens.ArOverlay.onScrim
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = radius,
            center = Offset(feedback.x, feedback.y),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
        if (feedback.hit) {
            repeat(12) { index ->
                val angle = index * PI.toFloat() / 6f
                val centre = Offset(feedback.x, feedback.y)
                val direction = Offset(cos(angle), sin(angle))
                drawLine(
                    color = (if (index % 3 == 0) Color(0xFFFFCD76) else Color(0xFF9BB7FF)).copy(alpha = 1f - progress),
                    start = centre + direction * radius * 0.72f,
                    end = centre + direction * radius * (0.85f + 0.25f * progress),
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Full-screen [Canvas] overlay that draws one directional arrow per entry in [targets]
 * on the viewport edge, each pointing toward an off-screen orbiting object and labelled
 * with the live distance to it (issue #1482, #3269, #3304).
 *
 * Each arrow is placed by casting a ray from the screen centre in its target's
 * direction (Compose screen space: 0 = right, π/2 = down) and clamping the hit point to
 * a rounded-rectangle inset from the viewport edge, then rotating the glyph to that same
 * direction. The distance label sits behind the glyph, in its own scrim pill, formatted
 * with the device locale's decimal separator.
 *
 * **The glyph's silhouette is the whole point** (#3304). It is a shaft + head arrow,
 * ~2:1 long, so head and tail are told apart at a glance; every layer of it is
 * shape-following, because the previous version drew the triangle inside a
 * rotationally-symmetric translucent disc *wider than the triangle itself* — the disc
 * won the silhouette and the indicator read as a dot, with no readable direction. Never
 * put a symmetric shape behind a directional one.
 *
 * Colours come from `DESIGN.md`'s AR coaching overlay tokens, not from the Material
 * scheme, and deliberately do **not** flip with the app theme: what this is read against
 * is an arbitrary camera frame, never `surface`. `accentGuidance` is the token for
 * "waiting on the user to move the phone", which is exactly what this arrow says.
 *
 * @param targets one entry per currently off-screen object — arbitrary order, drawn
 *   independently so overlapping targets never hide one another's arrow.
 */
@Composable
internal fun OffscreenTargetArrows(targets: List<OffscreenTarget>) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val centerX = width / 2f
        val centerY = height / 2f

        // Keep every arrow fully inside the viewport: inset the clamp rectangle by
        // enough to fit the glyph + a small margin, and never let the inset collapse
        // past the centre on a very small surface.
        val margin = SceneViewTokens.Space.x2l.toPx()
        val halfW = max(1f, centerX - margin)
        val halfH = max(1f, centerY - margin)

        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            // `this.` is load-bearing: bare `color = ...` here resolves against a
            // Compose `Color` in scope rather than this `Paint` receiver's `color: Int`.
            this.color = SceneViewTokens.ArOverlay.onScrim.toArgb()
            textSize = 14.sp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val placements = declutterOffscreenArrowPlacements(
            targets = targets,
            centerX = centerX,
            centerY = centerY,
            halfW = halfW,
            halfH = halfH,
            minSpacingPx = MIN_ARROW_SPACING_DP.dp.toPx(),
        )

        for (placement in placements) {
            drawOffscreenTargetArrow(
                target = placement.target,
                arrowX = placement.x,
                arrowY = placement.y,
                labelPaint = labelPaint,
            )
        }
    }
}

/**
 * Minimum on-screen gap, in dp, kept between two off-screen arrows landing on the same
 * viewport edge. Below this the triangle glyphs overlap into one illegible blob and the
 * distance labels print on top of each other. Two orbiting objects can transiently align
 * behind one another from the camera's viewpoint — their true bearings (`angleRad`) end
 * up a fraction of a degree apart, which used to place both arrows within a few px of
 * each other on the same edge (device QA on a Pixel 4a hit this live — #3296 follow-up,
 * see [declutterOffscreenArrowPlacements]).
 */
private const val MIN_ARROW_SPACING_DP = 64

/** Which viewport edge an off-screen arrow lands on. */
private enum class ArrowEdge { LEFT, RIGHT, TOP, BOTTOM }

/** Final screen-space position for one [OffscreenTarget]'s arrow + label. */
private data class ArrowPlacement(val target: OffscreenTarget, val x: Float, val y: Float)

/** A target's raw (pre-declutter) hit point on the clamp rectangle, decomposed by edge. */
private data class RawArrowHit(
    val target: OffscreenTarget,
    val edge: ArrowEdge,
    /** Position along the edge — the Y clamp for LEFT/RIGHT, the X clamp for TOP/BOTTOM. */
    val along: Float,
    /** The edge's fixed coordinate — X for LEFT/RIGHT, Y for TOP/BOTTOM. */
    val fixed: Float,
)

/**
 * Casts every target's ray to the clamp rectangle (same math [drawOffscreenTargetArrow]
 * used to do inline), then spreads out any that land within [minSpacingPx] of another on
 * the *same* edge — the only case that can actually overlap, since the four edges never
 * touch except at corners. Arrow **rotation** stays exactly the target's true bearing;
 * only the drawn position is nudged, the standard trade-off radar-style HUDs make to keep
 * clustered indicators legible (issue #3296 follow-up).
 */
private fun declutterOffscreenArrowPlacements(
    targets: List<OffscreenTarget>,
    centerX: Float,
    centerY: Float,
    halfW: Float,
    halfH: Float,
    minSpacingPx: Float,
): List<ArrowPlacement> {
    val rawHits = targets.map { target ->
        val dirX = cos(target.angleRad)
        val dirY = sin(target.angleRad)
        val tX = if (dirX != 0f) halfW / abs(dirX) else Float.MAX_VALUE
        val tY = if (dirY != 0f) halfH / abs(dirY) else Float.MAX_VALUE
        if (tX <= tY) {
            val edge = if (dirX >= 0f) ArrowEdge.RIGHT else ArrowEdge.LEFT
            RawArrowHit(
                target = target,
                edge = edge,
                along = centerY + dirY * tX,
                fixed = centerX + if (dirX >= 0f) halfW else -halfW,
            )
        } else {
            val edge = if (dirY >= 0f) ArrowEdge.BOTTOM else ArrowEdge.TOP
            RawArrowHit(
                target = target,
                edge = edge,
                along = centerX + dirX * tY,
                fixed = centerY + if (dirY >= 0f) halfH else -halfH,
            )
        }
    }

    val placements = mutableListOf<ArrowPlacement>()
    for (edge in ArrowEdge.entries) {
        val bucket = rawHits.filter { it.edge == edge }.sortedBy { it.along }
        if (bucket.isEmpty()) continue
        val (lo, hi) = if (edge == ArrowEdge.LEFT || edge == ArrowEdge.RIGHT) {
            (centerY - halfH) to (centerY + halfH)
        } else {
            (centerX - halfW) to (centerX + halfW)
        }
        val declutteredAlong = declutter1D(bucket.map { it.along }, minSpacingPx, lo, hi)
        bucket.forEachIndexed { index, hit ->
            val along = declutteredAlong[index]
            placements += if (edge == ArrowEdge.LEFT || edge == ArrowEdge.RIGHT) {
                ArrowPlacement(hit.target, x = hit.fixed, y = along)
            } else {
                ArrowPlacement(hit.target, x = along, y = hit.fixed)
            }
        }
    }
    return placements
}

/**
 * Spreads already-ascending [values] apart so consecutive entries are at least
 * [minSpacing] px apart, then keeps the whole run inside `[lo, hi]`: first pushing later
 * entries forward, then — only if that pushed the run past `hi` — sliding everything back
 * so it ends exactly on `hi` (and, if the run is wider than `[lo, hi]`, back further so
 * the first entry lands on `lo`, spacing still preserved even if a few entries spill past
 * the nominal edge — better than any two of them stacking exactly on top of each other).
 */
private fun declutter1D(values: List<Float>, minSpacing: Float, lo: Float, hi: Float): List<Float> {
    if (values.size <= 1) return values
    val result = values.toMutableList()
    for (i in 1 until result.size) {
        val minAllowed = result[i - 1] + minSpacing
        if (result[i] < minAllowed) result[i] = minAllowed
    }
    val overflow = result.last() - hi
    if (overflow > 0f) {
        for (i in result.indices) result[i] -= overflow
        val deficit = lo - result.first()
        if (deficit > 0f) {
            for (i in result.indices) result[i] += deficit
        }
    }
    return result
}

/** Draws a single off-screen arrow + distance label. See [OffscreenTargetArrows]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOffscreenTargetArrow(
    target: OffscreenTarget,
    arrowX: Float,
    arrowY: Float,
    labelPaint: android.graphics.Paint,
) {
    val angleRad = target.angleRad
    val dirX = cos(angleRad)
    val dirY = sin(angleRad)

    // Glyph outline, drawn pointing along +X and spun to `angleRad` by `rotateRad`. The
    // position (`arrowX`, `arrowY`) is the already-decluttered placement computed by
    // [declutterOffscreenArrowPlacements] — the ray-cast to the clamp rectangle happens
    // once there, not per draw call. Head is 22 dp long for 28 dp of base — a ~60° apex,
    // pointed enough to read as a tip — and the shaft adds another 20 dp of unmistakable
    // tail behind it.
    val tipX = ARROW_TIP_DP.dp.toPx()
    val headBackX = ARROW_HEAD_BACK_DP.dp.toPx()
    val headHalfBase = ARROW_HEAD_HALF_BASE_DP.dp.toPx()
    val tailX = ARROW_TAIL_DP.dp.toPx()
    val shaftHalfWidth = ARROW_SHAFT_HALF_WIDTH_DP.dp.toPx()

    val arrowPath = Path().apply {
        moveTo(arrowX + tipX, arrowY)
        lineTo(arrowX + headBackX, arrowY - headHalfBase)
        lineTo(arrowX + headBackX, arrowY - shaftHalfWidth)
        lineTo(arrowX + tailX, arrowY - shaftHalfWidth)
        lineTo(arrowX + tailX, arrowY + shaftHalfWidth)
        lineTo(arrowX + headBackX, arrowY + shaftHalfWidth)
        lineTo(arrowX + headBackX, arrowY + headHalfBase)
        close()
    }

    rotateRad(radians = angleRad, pivot = Offset(arrowX, arrowY)) {
        // Three shape-following layers, widest first — a halo and a keyline that hug
        // the arrow instead of a disc that hides it (#3304). The halo lifts the glyph
        // off a busy frame, the keyline keeps its edge crisp on a light one, and the
        // bright fill carries it on a dark one. Rounded joins so the barbs read as
        // barbs rather than as aliased spikes at this size.
        drawPath(
            path = arrowPath,
            color = SceneViewTokens.ArOverlay.scrimDark,
            style = Stroke(
                width = ARROW_HALO_WIDTH_DP.dp.toPx(),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round,
            ),
        )
        drawPath(
            path = arrowPath,
            color = SceneViewTokens.ArOverlay.scrimLight,
            style = Stroke(
                width = ARROW_KEYLINE_WIDTH_DP.dp.toPx(),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round,
            ),
        )
        drawPath(path = arrowPath, color = SceneViewTokens.ArOverlay.accentGuidance)
    }

    // Distance label (#3269), locale-aware with one decimal — e.g. "3.2 m" or, under a
    // comma-decimal locale, "3,2 m". Drawn upright (outside the `rotateRad` block, so it
    // stays readable whichever way the arrow points) on its own AR-scrim pill, pulled
    // toward the screen centre far enough to clear the tail.
    val labelOffset = SceneViewTokens.Space.x3l.toPx()
    val labelX = arrowX - dirX * labelOffset
    val labelY = arrowY - dirY * labelOffset
    val distanceText = String.format(Locale.getDefault(), "%.1f m", target.distanceMeters)

    val metrics = labelPaint.fontMetrics
    val pillHalfWidth =
        labelPaint.measureText(distanceText) / 2f + SceneViewTokens.Space.sm.toPx()
    val pillHalfHeight =
        (metrics.descent - metrics.ascent) / 2f + SceneViewTokens.Space.xs.toPx()
    drawRoundRect(
        color = SceneViewTokens.ArOverlay.scrimLight,
        topLeft = Offset(labelX - pillHalfWidth, labelY - pillHalfHeight),
        size = Size(pillHalfWidth * 2f, pillHalfHeight * 2f),
        cornerRadius = CornerRadius(pillHalfHeight),
    )
    // `drawText` takes a baseline, not a centre: shift by the mean of the font's
    // ascent/descent to sit the glyphs' optical middle on `labelY`.
    val baselineY = labelY - (metrics.ascent + metrics.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText(distanceText, labelX, baselineY, labelPaint)
}

// Off-screen arrow glyph, in dp along its pointing axis, origin at the anchor point on
// the inset viewport rectangle. Kept together so the proportions that make the head
// distinguishable from the tail are readable in one place (#3304).
private const val ARROW_TIP_DP = 24f
private const val ARROW_HEAD_BACK_DP = 2f
private const val ARROW_HEAD_HALF_BASE_DP = 14f
private const val ARROW_TAIL_DP = -20f
private const val ARROW_SHAFT_HALF_WIDTH_DP = 6f
private const val ARROW_HALO_WIDTH_DP = 10f
private const val ARROW_KEYLINE_WIDTH_DP = 4f


/** How often the camera-start watchdog checks for a first frame (#4069). */
private const val CAMERA_WATCHDOG_TICK_MS = 250L

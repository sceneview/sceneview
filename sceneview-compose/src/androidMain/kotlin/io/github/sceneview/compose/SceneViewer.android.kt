package io.github.sceneview.compose

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import io.github.sceneview.SceneView
import io.github.sceneview.collision.HitResult
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.animatedZoomDistance
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.isDestroyed
import io.github.sceneview.model.model
import io.github.sceneview.node.CameraNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Android implementation: delegates to the Filament renderer in `:sceneview`.
 *
 * Nothing here reaches into that module — it composes the public `SceneView { }` exactly
 * as an application would, so the façade cannot drift from the API it claims to mirror.
 */
@Composable
public actual fun SceneViewer(
    model: ModelSource,
    modifier: Modifier,
    camera: CameraState,
    lighting: Lighting,
    environment: EnvironmentSource,
    onTap: ((ModelHit?) -> Unit)?,
    onFrame: ((frameTimeNanos: Long) -> Unit)?,
    onError: ((SceneViewerError) -> Unit)?,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, model, onError)

    val filamentEnvironment = rememberEnvironment(engine, environmentLoader, environment, onError)

    // Filament keeps no authored intensity: `intensity` is the last value written. So multiply
    // a baseline captured once per Environment. Scaling the live value compounds, and one 0
    // latches at 0.
    val authoredAmbient = remember(filamentEnvironment) {
        filamentEnvironment.indirectLight?.intensity
    }
    LaunchedEffect(filamentEnvironment, lighting.ambientIntensity) {
        val baseline = authoredAmbient ?: return@LaunchedEffect
        filamentEnvironment.indirectLight?.intensity = baseline * lighting.ambientIntensity
    }

    SceneView(
        modifier = modifier,
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = filamentEnvironment,
        isOpaque = environment.isOpaque,
        // Both built-in lights are suppressed: the key light is declared in the content
        // block below so `Lighting` changes flow through recomposition, and the fill
        // light would otherwise light the scene a second time with an intensity this
        // façade neither exposes nor can disable.
        mainLightNode = null,
        fillLightNode = null,
        cameraNode = rememberOrbitCameraNode(engine, camera),
        // `null`, NOT the default manipulator. SceneView's frame loop unconditionally
        // assigns `cameraNode.transform = manipulator.getTransform()` on every rendered
        // frame, which would silently overwrite everything CameraState writes and make
        // the whole `camera` parameter decorative. Gestures are handled below instead,
        // writing back into CameraState so reads observe what the user did.
        cameraManipulator = null,
        onTouchEvent = rememberGestureHandler(camera, onTap),
        onFrame = onFrame,
    ) {
        // Keyed on castShadows: it is applied through the LightManager builder, which
        // runs only at node creation — the reactive path upstream pushes intensity,
        // direction and colour but not shadow casting. Re-keying recreates the node so
        // a runtime toggle actually takes effect.
        key(lighting.castShadows) {
            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                intensity = lighting.intensity,
                direction = lighting.direction,
                apply = { castShadows(lighting.castShadows) },
            )
        }

        // A model destroyed under the composition has nothing left to show.
        modelInstance?.takeUnless { it.isDestroyed }?.let { instance ->
            ModelNode(modelInstance = instance)
        }
    }
}

/**
 * Loads [model] into a Filament [ModelInstance], whatever its source.
 *
 * Filament's JNI calls must run on the main thread; **reading the bytes must not**. Every
 * source that has bytes to fetch reads them off it, because `produceState` runs its
 * producer in the composition's context — which on Android is the main thread — so any
 * blocking read left in this block blocks the frame that started it.
 *
 * The instance is destroyed when its replacement is published or the composable leaves —
 * `produceState` alone would cancel the producer but never free the GPU-side model,
 * which is the leak described in #2459.
 */
@Composable
private fun rememberModelInstance(
    modelLoader: ModelLoader,
    model: ModelSource,
    onError: ((SceneViewerError) -> Unit)?,
): ModelInstance? {
    // Kept fresh without restarting the load: `onError` is a lambda, so using it as a
    // `produceState` key would re-download the model on every recomposition that passed
    // a new one. Capturing the first one instead would send failures to a stale handler.
    val currentOnError by rememberUpdatedState(onError)

    val instance = produceState<ModelInstance?>(
        initialValue = null,
        key1 = modelLoader,
        key2 = model,
    ) {
        loadViewerSource(modelLoader, model) { currentOnError?.invoke(it) }
    }.value

    // Frees the previous instance on a source swap and on leave-composition. Registered
    // before the consuming ModelNode is declared, so on a swap the node detaches and
    // destroys itself first and the buffers are freed after — the ordering #2424 needs.
    DisposableEffect(instance) {
        onDispose { instance?.let { modelLoader.destroyModel(it.model) } }
    }

    return instance
}

/** Publish only after a replacement can take over from the displayed instance. */
internal suspend fun MutableState<ModelInstance?>.loadViewerSource(
    modelLoader: ModelLoader,
    model: ModelSource,
    onError: (SceneViewerError) -> Unit,
) {
    val replacing = value != null
    val next = when (model) {
        is ModelSource.Asset -> modelLoader.loadViewerAsset(model, onError)

        is ModelSource.Bytes -> runCatching {
            modelLoader.createModelInstance(ByteBuffer.wrap(model.bytes))
        }.orReport(model.loadDescription(), onError)

        is ModelSource.Url -> {
            // `runCatching` outside the IO block, so `onError` runs on the main thread.
            val bytes = runCatching {
                withContext(Dispatchers.IO) { fetchModelBytes(model.url) }
            }.orReport(model.loadDescription(), onError)
            bytes?.let {
                runCatching {
                    modelLoader.createModelInstance(ByteBuffer.wrap(it))
                }.orReport("parsing the model downloaded from ${model.url}", onError)
            }
        }
    } ?: return
    runCatching {
        if (replacing) modelLoader.waitForViewerTextures()
        check(!next.isDestroyed)
        value = next
    }.onFailure {
        // The disposal effect owns only published instances.
        modelLoader.destroyModel(next.model)
    }.orReport(model.loadDescription(), onError)
}

/** The viewer owns its loader, so all outstanding textures belong to this swap. */
private suspend fun ModelLoader.waitForViewerTextures() {
    var last = progress
    var since = SystemClock.uptimeMillis()
    while (isLoading) {
        updateLoad()
        val current = progress
        if (current >= 1f) break
        if (current != last) {
            last = current
            since = SystemClock.uptimeMillis()
        } else if (SystemClock.uptimeMillis() - since >= 10_000L) break
        delay(16L)
    }
}

/** Keep the usual first frame. Retry only a failed load to get [SceneViewerError.cause]. */
internal suspend fun ModelLoader.loadViewerAsset(
    model: ModelSource.Asset,
    onError: (SceneViewerError) -> Unit,
): ModelInstance? = runCatching {
    loadModelInstance(model.path) ?: awaitModelInstance(model.path)
}.orReport(model.loadDescription(), onError)

/** Report exceptions and null results to the app. Propagate cancellation without reporting it. */
private fun <T : Any> Result<T?>.orReport(
    what: String,
    onError: ((SceneViewerError) -> Unit)?,
): T? = fold(
    onSuccess = { value ->
        if (value == null) report(what, cause = null, onError = onError)
        value
    },
    onFailure = { cause ->
        if (cause is CancellationException) throw cause
        report(what, cause, onError)
        null
    },
)

/** Writes a failure to logcat, and hands it to the app when it asked for one. */
private fun report(what: String, cause: Throwable?, onError: ((SceneViewerError) -> Unit)?) {
    // Both the description and the exception can contain the signed download URL.
    val description = what.substringBefore('?').substringBefore('#')
    val detail = cause?.let { ": ${it.javaClass.simpleName}" }.orEmpty()
    Log.e(TAG, "SceneViewer failed $description$detail")
    onError?.invoke(SceneViewerError(what, cause))
}

private const val TAG = "SceneViewer"

/** Distance ratio of one double-tap: it halves the distance, a two-finger tap doubles it back. */
private const val DOUBLE_TAP_ZOOM_FACTOR = 2f

/** The platform's own double-tap zoom timing, in milliseconds. */
private const val DOUBLE_TAP_ZOOM_DURATION_MS = 300L

/**
 * Maps the portable [EnvironmentSource] onto a Filament [Environment].
 *
 * The neutral fallback is built only in the branches that use it: it reads an asset and uploads
 * a cubemap.
 */
@Composable
private fun rememberEnvironment(
    engine: Engine,
    environmentLoader: EnvironmentLoader,
    source: EnvironmentSource,
    onError: ((SceneViewerError) -> Unit)?,
): Environment {
    val isOpaque = source.isOpaque
    val currentOnError by rememberUpdatedState(onError)

    return when (source) {
        is EnvironmentSource.Default -> rememberEnvironment(environmentLoader, isOpaque)

        // Remembered on explicit value keys rather than through the `environment = { }`
        // factory overload: that overload takes the factory lambda as a `remember` key
        // too, and this lambda captures the Filament `Engine`, whose Compose stability is
        // inferred from a class this module does not own. Keying on (engine, loader,
        // source) does not depend on that inference — the skybox is rebuilt when, and
        // only when, one of the three actually changes.
        is EnvironmentSource.Color -> {
            val colorEnvironment = remember(engine, environmentLoader, source) {
                environmentLoader.createEnvironment(
                    skybox = Skybox.Builder()
                        .color(source.red, source.green, source.blue, source.alpha)
                        .build(engine),
                )
            }
            DisposableEffect(colorEnvironment) {
                onDispose { environmentLoader.destroyEnvironment(colorEnvironment) }
            }
            colorEnvironment
        }

        // HDR loading is suspending and may fail (missing file, unreadable format). Until
        // it resolves — and if it never does — fall back to the default environment
        // rather than rendering an unlit scene that looks like a broken model.
        is EnvironmentSource.Hdr -> {
            val loaded = produceState<Environment?>(null, environmentLoader, source) {
                value = runCatching {
                    environmentLoader.loadHDREnvironment(
                        url = source.path,
                        createSkybox = source.showSkybox,
                    )
                }.orReport("loading HDR environment '${source.path}'", currentOnError)
            }.value

            // Only environments this branch created are ours to free. The fallback below
            // is owned by `rememberEnvironment`, which destroys it itself — destroying it
            // here too would be a double free.
            DisposableEffect(loaded) {
                onDispose { loaded?.let { environmentLoader.destroyEnvironment(it) } }
            }

            // Conditional on purpose: once the HDR resolves, the fallback leaves
            // composition and its own DisposableEffect frees the neutral cubemap.
            loaded ?: rememberEnvironment(environmentLoader, isOpaque)
        }
    }
}

/**
 * Turns raw touch events into camera orbit, zoom and tap callbacks.
 *
 * This is the only camera driver — `SceneView` is given `cameraManipulator = null` — so
 * gestures mutate [state] and the camera follows from it. That keeps reads of
 * [CameraState] truthful about what the user is doing, which the API promises.
 *
 * A tap is a down/up pair that never travelled beyond the touch slop; without that check
 * every orbit would end in a spurious tap, since a drag also ends with `ACTION_UP`.
 *
 * Two taps inside the platform's double-tap window zoom in, a two-finger tap zooms out — the
 * Maps / Photos convention. Both are animated and both respect [CameraState.gesturesEnabled].
 * `onTap` still fires for every tap, double-tap included.
 *
 * Always returns `false`: this observes events, it does not consume them.
 */
@Composable
private fun rememberGestureHandler(
    state: CameraState,
    onTap: ((ModelHit?) -> Unit)?,
): ((MotionEvent, HitResult?) -> Boolean) {
    // Kept fresh without re-creating the handler: re-creating it mid-gesture would drop
    // the accumulated down position and turn an orbit into a phantom tap.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentState by rememberUpdatedState(state)

    val touchSlop = ViewConfiguration.get(LocalContext.current).scaledTouchSlop.toFloat()
    val doubleTapTimeoutMs = ViewConfiguration.getDoubleTapTimeout().toLong()
    // The zoom animation outlives the touch event that started it, so it needs a scope tied to
    // the composition rather than to the handler.
    val scope = rememberCoroutineScope()

    return remember(touchSlop, doubleTapTimeoutMs, scope) {
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var lastSpan = 0f
        var moved = false
        var lastTapUpTimeMs = 0L
        var twoFingerTapCandidate = false
        var twoFingerTapDownTimeMs = 0L
        var zoomJob: Job? = null

        // One animation at a time: a second tap retargets from wherever the first one had got
        // to, instead of two jobs fighting over `distance` frame by frame.
        fun zoomBy(cameraState: CameraState, ratio: Float) {
            zoomJob?.cancel()
            zoomJob = scope.launch {
                val start = cameraState.distance
                val target = start * ratio
                val startedAt = withFrameMillis { it }
                var progress = 0f
                while (progress < 1f) {
                    val now = withFrameMillis { it }
                    progress = (now - startedAt).toFloat() / DOUBLE_TAP_ZOOM_DURATION_MS
                    cameraState.distance = animatedZoomDistance(start, target, progress)
                }
            }
        }

        handler@{ event, hitResult ->
            val cameraState = currentState

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    lastX = event.x
                    lastY = event.y
                    moved = false
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    lastSpan = event.spanOrZero()
                    // Read before `moved` is set below: a second finger landing *while nothing
                    // has moved yet* is a two-finger-tap candidate, one arriving mid-orbit is
                    // not. A pinch disqualifies itself further down, as soon as the span drifts.
                    twoFingerTapCandidate = event.pointerCount == 2 && !moved
                    moved = true
                    twoFingerTapDownTimeMs = event.eventTime
                    // A pending single tap cannot become a double-tap once a second finger is
                    // involved — that would turn "tap, then pinch" into a spurious zoom.
                    lastTapUpTimeMs = 0L
                }

                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        moved = true
                    }
                    if (!cameraState.gesturesEnabled) return@handler false

                    // The user's own gesture wins over an animation still playing.
                    zoomJob?.cancel()

                    if (event.pointerCount >= 2) {
                        val span = event.spanOrZero()
                        if (abs(span - lastSpan) > touchSlop) {
                            twoFingerTapCandidate = false
                        }
                        if (lastSpan > 0f && span > 0f) {
                            // Pinch out brings the camera closer, so divide.
                            cameraState.distance /= (span / lastSpan)
                        }
                        lastSpan = span
                    } else {
                        cameraState.orbitBy(event.x - lastX, event.y - lastY)
                    }
                    lastX = event.x
                    lastY = event.y
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    lastSpan = 0f
                    val tapped = twoFingerTapCandidate &&
                            event.eventTime - twoFingerTapDownTimeMs <= doubleTapTimeoutMs
                    twoFingerTapCandidate = false
                    if (tapped && cameraState.gesturesEnabled) {
                        zoomBy(cameraState, DOUBLE_TAP_ZOOM_FACTOR)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val isDoubleTap =
                            event.eventTime - lastTapUpTimeMs <= doubleTapTimeoutMs
                        // A third quick tap starts a new pair rather than zooming again on the
                        // second one's timestamp — the platform's own double-tap bookkeeping.
                        lastTapUpTimeMs = if (isDoubleTap) 0L else event.eventTime
                        if (isDoubleTap && cameraState.gesturesEnabled) {
                            zoomBy(cameraState, 1f / DOUBLE_TAP_ZOOM_FACTOR)
                        }
                        currentOnTap?.invoke(
                            hitResult?.nodeOrNull?.let {
                                ModelHit(
                                    position = hitResult.getWorldPosition(),
                                    distance = hitResult.getDistance(),
                                )
                            },
                        )
                    } else {
                        lastTapUpTimeMs = 0L
                    }
                }
            }
            false
        }
    }
}

/** Distance between the first two pointers, or `0` when there are fewer than two. */
private fun MotionEvent.spanOrZero(): Float =
    if (pointerCount < 2) 0f else hypot(getX(0) - getX(1), getY(0) - getY(1))

/**
 * Derives the Filament camera position from the portable orbit [state].
 *
 * Spherical (azimuth, elevation, distance) around [CameraState.target], with the
 * elevation clamp in [CameraState] keeping the basis non-degenerate.
 */
@Composable
private fun rememberOrbitCameraNode(
    engine: Engine,
    state: CameraState,
): CameraNode {
    val cameraNode = rememberCameraNode(engine)

    LaunchedEffect(cameraNode, state.target, state.distance, state.azimuth, state.elevation) {
        cameraNode.position = state.orbitEye()
        cameraNode.lookAt(state.target)
    }

    return cameraNode
}

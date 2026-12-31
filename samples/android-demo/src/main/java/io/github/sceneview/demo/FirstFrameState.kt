package io.github.sceneview.demo

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import com.google.android.filament.Engine
import io.github.sceneview.loaders.ModelLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * When a SceneView demo is really on screen: lifts the [DemoScaffold] loading cover ([rendered])
 * and names the viewport "Scene ready" ([sceneReady]).
 *
 * ```kotlin
 * val firstFrame = rememberFirstFrameState(engine)
 * DemoScaffold(title = …, onBack = onBack, firstFrameRendered = firstFrame.rendered) {
 *     SceneView(onFrame = firstFrame.onFrame, …) { … }
 * }
 * ```
 *
 * **The cover** lifts after [READY_PRESENTED_FRAMES] presented frames and one backend drain. A
 * presented frame is only *submitted* (#3444): while shaders compile the driver runs seconds behind, so
 * the fence ([BackendDrainWait], polled: waiting on it blocks the main thread into an ANR, #3799) is
 * what says the frames were drawn. The frame rate says nothing: an on-demand scene presents a few
 * frames and parks, and a parked scene is a ready scene (#3108).
 *
 * **"Scene ready"** is what the render goldens and device QA capture on, so it also waits for the
 * content the picture needs: the HDR ([holdUntil], #4174) and the models with their textures
 * ([holdUntilModels], #4459). Content that lands after a first frame gets its own drain, behind the frame
 * that carries it. The cover does not wait for any of it. A wait longer than
 * [CONTENT_WAIT_TIMEOUT_MS] shows [DemoContentIssue.Slow] over the stage and goes on waiting; a
 * load the demo saw fail ([reportContentFailed]) shows [DemoContentIssue.Failed] and leaves the
 * scene ready as it is.
 *
 * @property rendered Drives the loading cover. Never goes back to `false`.
 * @property sceneReady Drives the "Scene ready" name. Never goes back to `false`.
 * @property contentIssue What to say over the stage, `null` when there is nothing to say.
 * @property onFrame Pass straight to `SceneView(onFrame = …)`.
 */
class FirstFrameState internal constructor(
    private val renderedState: MutableState<Boolean>,
    private val backendDrain: BackendDrainWait? = null,
    private val contentDrain: BackendDrainWait? = null,
) : RememberObserver {
    /** How many frames the scene has presented so far, capped once [rendered] latches. */
    private var presentedFrames: Int = 0

    /** What "Scene ready" is held for, by name, and whether each has landed; see [holdUntil]. */
    private val holds = LinkedHashMap<String, Boolean>()

    /** Asked on every frame: is a model's texture load still in flight? See [holdUntilModels]. */
    private var texturesPending: (() -> Boolean)? = null

    /** `false` while content "Scene ready" must show is still loading. */
    private val contentLanded: Boolean
        get() = holds.values.all { it } && texturesPending?.invoke() != true

    /** Set once the content wait is over: frames count whether the content landed or not. */
    private var contentWaitOver: Boolean = false

    /** The frame that first carried late content has been executed by the backend. */
    private var contentDrawn: Boolean = false

    private val contentIssueState: MutableState<DemoContentIssue?> = mutableStateOf(null)

    /**
     * `true` once the scene has presented a frame while its content was still loading. The
     * bounded wait of [rememberFirstFrameState] starts here, not at composition: on a software GL
     * the first frame alone can take longer than any sensible content budget.
     */
    internal val waitingOnContent: MutableState<Boolean> = mutableStateOf(false)

    private val sceneReadyState: MutableState<Boolean> = mutableStateOf(false)

    val rendered: State<Boolean> get() = renderedState

    val sceneReady: State<Boolean> get() = sceneReadyState

    val contentIssue: State<DemoContentIssue?> get() = contentIssueState

    val onFrame: (frameTimeNanos: Long) -> Unit = {
        if (!renderedState.value) {
            if (presentedFrames < READY_PRESENTED_FRAMES) presentedFrames++
            if (presentedFrames >= READY_PRESENTED_FRAMES) latch()
        }
        // Nothing below is asked once the scene is ready: `contentLanded` reaches the model
        // loader, and a ready scene presents frames for as long as it is on screen.
        if (!sceneReadyState.value) {
            if (contentWaitOver) {
                markSceneReady()
            } else if (contentLanded) {
                // Late, and here after all: the "still loading" card goes with the wait.
                if (contentIssueState.value == DemoContentIssue.Slow) contentIssueState.value = null
                onFrameWithContent()
            } else if (!waitingOnContent.value) {
                // A frame without the content: real pixels, but not the demo's picture.
                waitingOnContent.value = true
            }
        }
    }

    /**
     * Holds [sceneReady] at `false` until [landed] is `true`: pass "has this demo's HDR environment
     * been applied?". Call it from composition, where that answer is read, so it follows the
     * state. Once [sceneReady] is `true` it stays `true` whatever [landed] does next: an
     * environment swap is not a cold start.
     *
     * A demo that waits on several things names each with [what]: every one has to land, and
     * a later call with the same name replaces the earlier answer.
     */
    fun holdUntil(landed: Boolean, what: String = HOLD_ENVIRONMENT) {
        holds[what] = landed
    }

    /**
     * Holds [sceneReady] until the demo's glTF models are in the scene. [instancesLoaded] is
     * "does every instance this screen draws exist?", read in composition; [modelLoader]
     * answers the part an instance cannot: gltfio decodes textures after the instance is
     * returned, so a model can be in the scene for several frames without its materials.
     */
    fun holdUntilModels(modelLoader: ModelLoader, instancesLoaded: Boolean) =
        holdUntilModels(instancesLoaded) { modelLoader.isLoading }

    /** [holdUntilModels] with the loader's answer as a lambda, asked on every frame. */
    internal fun holdUntilModels(instancesLoaded: Boolean, texturesPending: () -> Boolean) {
        holds[HOLD_MODELS] = instancesLoaded
        this.texturesPending = texturesPending
    }

    /**
     * The demo knows a load failed (it caught the error, rather than waiting on a `null` that
     * never changes): stop holding and say so now, instead of at the end of the bounded wait.
     */
    fun reportContentFailed() {
        contentIssueState.value = DemoContentIssue.Failed
        contentWaitOver = true
        markSceneReady()
    }

    /**
     * [CONTENT_WAIT_TIMEOUT_MS] have passed since the first frame without the content. Nobody
     * reported a failure, so the load is slow, not lost: say so ([DemoContentIssue.Slow]) and
     * keep holding.
     *
     * Safe to call again: [rememberFirstFrameState] does, for the scene that parked before
     * its content landed and so has no frame left to notice it on.
     */
    internal fun contentWaitExpired() {
        if (sceneReadyState.value || contentIssueState.value == DemoContentIssue.Failed) return
        if (contentLanded) {
            // Landed since the last presented frame, and the scene has parked: nothing is late.
            contentIssueState.value = null
            contentWaitOver = true
            markSceneReady()
        } else {
            contentIssueState.value = DemoContentIssue.Slow
        }
    }

    /** A frame was presented with every held content landed. */
    private fun onFrameWithContent() {
        if (!waitingOnContent.value || contentDrawn) {
            // Never presented a frame without the content: the cover's own drain is behind
            // frames that carried it.
            markSceneReady()
            return
        }
        // Content that landed after a frame without it: this frame is the first to carry it,
        // and it is only submitted. Ask the backend, once; later frames find the fence out.
        val drain = contentDrain
        if (drain == null) onContentDrawn() else drain.start(::onContentDrawn)
    }

    private fun onContentDrawn() {
        contentDrawn = true
        markSceneReady()
    }

    private fun markSceneReady() {
        if (!renderedState.value) return
        val shown = !waitingOnContent.value || contentDrawn
        if (contentWaitOver || (contentLanded && shown)) sceneReadyState.value = true
    }

    /** Asks the backend whether the frames were drawn; no-op while the question is out. */
    private fun latch() {
        val drain = backendDrain
        if (drain == null) onDrained() else drain.start(::onDrained)
    }

    private fun onDrained() {
        renderedState.value = true
        // A scene can park on the frame that latched: "Scene ready" must not wait for another.
        markSceneReady()
    }

    override fun onRemembered() = Unit

    override fun onForgotten() {
        backendDrain?.cancel()
        contentDrain?.cancel()
    }

    override fun onAbandoned() = onForgotten()

    private companion object {
        const val HOLD_ENVIRONMENT = "environment"
        const val HOLD_MODELS = "models"
    }
}

/** What `DemoScaffold` says over a stage whose content is not all there; see [FirstFrameState]. */
enum class DemoContentIssue {
    /** The bounded wait is over and a load is still in flight. Clears itself when it lands. */
    Slow,

    /** A demo reported that a load failed. Never taken back. */
    Failed,
}

/** The same content diagnosis on the loading cover and over a visible stage. */
@Composable
internal fun DemoContentIssue.message(failureLabel: String?): String = when (this) {
    DemoContentIssue.Failed -> failureLabel ?: stringResource(R.string.demo_content_failed)
    DemoContentIssue.Slow -> stringResource(R.string.demo_content_slow)
}

/**
 * Submitted frames [FirstFrameState] waits for, at any interval. Two: the scene is drawn again
 * after its first frame. Filament can accept both before it finishes the first, so they do not
 * prove that pixels are on screen: the drain of the backend does. No more: an
 * on-demand scene parks after a handful and would never reach a higher count.
 */
private const val READY_PRESENTED_FRAMES = 2

/**
 * How long "Scene ready" waits in silence for content, from the first frame presented without it.
 * Sized for the slowest case, a debug build decoding an HDR on CI's software GL (up to 17 s).
 */
private const val CONTENT_WAIT_TIMEOUT_MS = 30_000L

/** How often a scene that is [DemoContentIssue.Slow] and presenting no frame is asked again. */
private const val CONTENT_SLOW_RECHECK_MS = 500L

/**
 * Whether the viewport is worth looking at, behind the "Scene ready" accessibility name that
 * TalkBack announces and device QA waits on. `null` is a demo without a first-frame state (AR: the
 * viewport is the camera feed), ready at once, or a flow waiting on it would hang.
 */
internal fun demoSceneReady(firstFrameRendered: Boolean?): Boolean = firstFrameRendered ?: true

/**
 * A [FirstFrameState] for the scene drawn on [engine], the one the `SceneView` gets. With none (a
 * test), the cover lifts on the presented-frame count alone.
 */
@Composable
fun rememberFirstFrameState(engine: Engine?): FirstFrameState {
    val rendered = remember { mutableStateOf(false) }
    val state = remember(engine) {
        FirstFrameState(
            rendered,
            backendDrain = engine?.let(::filamentBackendDrainWait),
            contentDrain = engine?.let(::filamentBackendDrainWait),
        )
    }
    // The bound on FirstFrameState.holdUntil: it starts at the first frame presented without
    // the content, so a demo that never holds never starts it.
    LaunchedEffect(state) {
        snapshotFlow { state.waitingOnContent.value }.first { it }
        val heldSince = SystemClock.elapsedRealtime()
        val latched = withTimeoutOrNull(CONTENT_WAIT_TIMEOUT_MS) {
            snapshotFlow { state.sceneReady.value }.first { it }
        }
        val heldMs = SystemClock.elapsedRealtime() - heldSince
        if (latched != null) {
            // Grep-able in the render goldens' logcat: how long "Scene ready" waited on the HDR.
            Log.i(FIRST_FRAME_LOG_TAG, "held for content ${heldMs}ms")
        } else {
            Log.w(
                FIRST_FRAME_LOG_TAG,
                "content did not land within ${heldMs}ms of the first frame; " +
                    "saying so over the stage and still waiting",
            )
            // Asked again at a slow beat rather than once: a scene that parked before the
            // content landed presents no frame to take the card down on.
            while (!state.sceneReady.value) {
                state.contentWaitExpired()
                delay(CONTENT_SLOW_RECHECK_MS)
            }
        }
    }
    return state
}

private const val FIRST_FRAME_LOG_TAG = "FirstFrameState"

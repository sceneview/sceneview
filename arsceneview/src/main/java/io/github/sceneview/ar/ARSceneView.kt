@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

// ARScene lives in the separate `arsceneview` module intentionally: apps that only need 3D
// can depend on `sceneview` alone without pulling in ARCore.
//
//  Migration checklist:
//  1. Move ar/ package contents into sceneview/src/main/java/io/github/sceneview/ar/
//  2. Change ARCore from `api` to `compileOnly` in sceneview/build.gradle
//  3. Guard ARCore usage with runtime classpath checks (Class.forName or similar)
//  4. Update build.gradle consumers: replace `arsceneview` dependency with `sceneview`
//  5. Update llms.txt and docs to reflect single-module architecture

// File renamed ARScene.kt -> ARSceneView.kt (the primary composable is `ARSceneView`; the bare
// `ARScene` is a deprecated backward-compat alias). `@file:JvmName("ARSceneKt")` pins the published
// JVM facade class name so the rename is SOURCE-only — pre-compiled Kotlin consumers that reference
// the `ARSceneKt` facade in their bytecode keep working without a recompile (no binary-compat break).
@file:JvmName("ARSceneKt")

package io.github.sceneview.ar

import android.content.Context.WINDOW_SERVICE
import android.util.Size
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager as AndroidWindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.material.EmissiveScale
import io.github.sceneview.utils.readBuffer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.ar.core.Anchor
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult as ARHitResult
import com.google.ar.core.Plane
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Session
import com.google.ar.core.Trackable
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.EngineRenderInvalidators
import io.github.sceneview.FrameRateGate
import io.github.sceneview.ProvideHotspots
import io.github.sceneview.ProvideSceneAudio
import io.github.sceneview.ProvideSceneStats
import io.github.sceneview.ProvideViewNodeHost
import io.github.sceneview.SceneScope
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneFrameActivity
import io.github.sceneview.SceneFrameDispatch
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.SceneRenderer
import io.github.sceneview.utils.SurfaceMirrorer
import io.github.sceneview.utils.motionEventToRay
import io.github.sceneview.RenderQuality
import io.github.sceneview.SurfaceType
import io.github.sceneview.applyRenderQuality
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.configure
import io.github.sceneview.ar.arcore.imagePixels
import io.github.sceneview.ar.arcore.readUnlessClosed
import io.github.sceneview.ar.camera.ARCameraStream
import io.github.sceneview.ar.camera.CAMERA_COVER_REVEAL_FRAMES
import io.github.sceneview.ar.camera.STALE_CAMERA_COVER_TIMEOUT_NANOS
import io.github.sceneview.ar.camera.cameraCoverVisible
import io.github.sceneview.ar.camera.freshCameraImage
import io.github.sceneview.ar.camera.presentedCameraFrames
import io.github.sceneview.ar.camera.staleCameraCoverExpired
import io.github.sceneview.ar.depth.GroundContactUpdate
import io.github.sceneview.ar.depth.GroundContacts
import io.github.sceneview.ar.light.LightEstimator
import io.github.sceneview.ar.node.ARCameraNode
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.node.DepthMeshNode
import io.github.sceneview.ar.node.PointCloudNode
import io.github.sceneview.ar.node.PoseNode
import io.github.sceneview.ar.node.TrackableNode
import io.github.sceneview.ar.replay.LocalARSessionProbe
import io.github.sceneview.ar.replay.beforeARSessionUpdate
import io.github.sceneview.ar.scene.PlaneRenderer
import io.github.sceneview.ar.scene.PlaneRendererBase
import io.github.sceneview.ar.scene.PlaneVisualDefaults
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.ar.scene.applyModelDepthOcclusion
import io.github.sceneview.ar.scene.resolvePlaneVisibility
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.arTouchDispatcher
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
import io.github.sceneview.node.ViewNode
import io.github.sceneview.node.ViewNode.WindowManager
import io.github.sceneview.node.releaseEnvironmentLight
import io.github.sceneview.node.setEnvironmentLight
import io.github.sceneview.rememberCollisionSystem
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberFillLightNode
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberARView
import io.github.sceneview.safeDestroyEnvironment
import io.github.sceneview.sortTransformsIfUnsorted
import io.github.sceneview.safeDestroyIndirectLight
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.EnumSet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * URI schemes accepted for `playbackDatasetUri`: `content://`, which
 * [com.google.ar.core.Session.setPlaybackDatasetUri] is documented for, and `file://`, like a
 * `playbackDataset`. ARCore ignores any other scheme, or fails on it with an opaque
 * [com.google.ar.core.exceptions.PlaybackFailedException] from `session.resume()`.
 */
internal val PLAYBACK_DATASET_URI_ALLOWED_SCHEMES: Set<String> = setOf("content", "file")

/**
 * The node a gesture begun on empty space edits ([GestureDetector.emptySpaceEditTarget]);
 * `AutoPlacementScene` provides the placed object. `null` everywhere else.
 */
internal val LocalEmptySpaceEditTarget = staticCompositionLocalOf<(() -> Node?)?> { null }

/** `null` means no playback; any other [uri] needs a [PLAYBACK_DATASET_URI_ALLOWED_SCHEMES] scheme. */
internal fun isAllowedPlaybackDatasetUri(uri: android.net.Uri?): Boolean =
    uri == null || uri.scheme in PLAYBACK_DATASET_URI_ALLOWED_SCHEMES

/**
 * Node ticks, model uploads and presentation require an open session; `null` means no session.
 * A nonfatal resume failure can publish [ARCoreAvailability.SessionFailed] while keeping the
 * session open, so availability alone must not freeze scene work. Paused sessions are safe here:
 * [ARSession.updateOrNull] independently gates native frame updates on resume.
 */
internal fun canTickARScene(sessionIsClosed: Boolean?): Boolean = sessionIsClosed == false

/**
 * The lifecycle gate of `ARSceneView`'s render loop (#5330): suspends until [isResumed] reads
 * `true`. Returns `false` at once, without suspending or allocating, when the host is already
 * resumed (the per-frame hot path), and `true` after it had to wait.
 *
 * A paused host must **park** the loop, not poll it: Android kills an app that keeps waking the main
 * thread from the background for excessive CPU. Suspending on the [StateFlow] schedules nothing
 * until the lifecycle observer writes `true`, and resumes on that write itself, so the first frame
 * after `ON_RESUME` is not delayed by a poll tick.
 */
internal suspend fun awaitHostResumed(isResumed: StateFlow<Boolean>): Boolean {
    if (isResumed.value) return false
    isResumed.first { it }
    return true
}

/** Selects a timestamp to hold while a live camera or active recording can supply another image. */
internal fun cameraTimestampToHold(
    boundCameraTimestamp: Long,
    playbackStatus: PlaybackStatus?,
): Long = if (playbackStatus == null || playbackStatus == PlaybackStatus.FINISHED) 0L else boundCameraTimestamp

/**
 * Gates GPU submissions to the surface (#3108, #4493, #5137).
 *
 * Leave the last submitted buffer on the surface while a system overlay pauses the host.
 * After a successful resume, hold it until a different camera image is bound, the viewport size
 * changes, or the timeout expires. A fresh image is eligible on every tick until a submission
 * succeeds. When resume fails, the open session can still draw its nodes.
 *
 * When the retained surface is destroyed, the startup cover handles the replacement surface.
 * Outside a lifecycle interruption, preserve the normal rules for camera handover and new swap
 * chains. A session the app paused itself can still draw its nodes while the host stays resumed.
 *
 * Lifecycle, surface and render-loop callbacks all use this gate on the main thread.
 */
internal class ARFramePresentGate(private val nanoTime: () -> Long = System::nanoTime) {
    private var hasPresentedCameraImage = false
    private var pausedCameraTimestamp = 0L
    private var resumedAtNanos = 0L
    private var viewportWidth = 0
    private var viewportHeight = 0

    /** Even finished playback (no timestamp to hold) may have a last draw in flight. */
    fun onHostPaused(boundCameraTimestamp: Long): Boolean {
        pausedCameraTimestamp = if (hasPresentedCameraImage) boundCameraTimestamp else 0L
        return hasPresentedCameraImage
    }

    fun onHostResumed(sessionIsResumed: Boolean) {
        if (!sessionIsResumed) pausedCameraTimestamp = 0L
        if (pausedCameraTimestamp != 0L) resumedAtNanos = nanoTime()
    }

    fun onPresented(boundCameraTimestamp: Long) {
        hasPresentedCameraImage = boundCameraTimestamp != 0L
        pausedCameraTimestamp = 0L
    }

    fun onSurfaceDestroyed() {
        hasPresentedCameraImage = false
        pausedCameraTimestamp = 0L
    }

    fun onSurfaceResized(width: Int, height: Int) {
        if (width == viewportWidth && height == viewportHeight) return
        viewportWidth = width
        viewportHeight = height
        pausedCameraTimestamp = 0L
    }

    /**
     * Whether this tick's frame should be submitted to the surface.
     *
     * @param sessionIsClosed `null` without a session, see [canTickARScene].
     * @param hostIsResumed whether the host lifecycle is resumed.
     * @param cameraInUseByAnotherSession whether another SceneView currently holds the camera.
     * @param hasCameraStream whether the view has a camera stream.
     * @param boundCameraTimestamp timestamp of the camera image bound for drawing, or zero.
     * @param hasNewArFrame whether this tick's `session.update()` returned a new camera image.
     * @param sceneChanged whether virtual content changed (the settle window is open).
     * @param framesOwed frames owed to a new or resized viewport.
     */
    @Suppress("LongParameterList")
    fun shouldPresent(
        sessionIsClosed: Boolean?,
        hostIsResumed: Boolean,
        cameraInUseByAnotherSession: Boolean,
        hasCameraStream: Boolean,
        boundCameraTimestamp: Long,
        hasNewArFrame: Boolean,
        sceneChanged: Boolean,
        framesOwed: Int,
    ): Boolean {
        if (!hostIsResumed || !canTickARScene(sessionIsClosed)) return false
        if (hasCameraStream && pausedCameraTimestamp != 0L) {
            if (nanoTime() - resumedAtNanos < STALE_CAMERA_COVER_TIMEOUT_NANOS) {
                return !cameraInUseByAnotherSession &&
                    freshCameraImage(boundCameraTimestamp, pausedCameraTimestamp)
            }
            pausedCameraTimestamp = 0L
        }
        return when {
            framesOwed > 0 -> true
            cameraInUseByAnotherSession && boundCameraTimestamp != 0L -> false
            else -> hasNewArFrame || sceneChanged
        }
    }
}

/**
 * Tells "the caller changed this parameter" apart from the first run of a `LaunchedEffect(value)`,
 * which entering composition always causes.
 *
 * On that first run the session may rightly differ from the parameter: `sessionConfiguration` is
 * applied after the typed parameters, and wins. Comparing the two then would undo its choice.
 */
internal class ChangeGate<T>(initial: T) {
    private var last: T = initial

    fun shouldApply(next: T): Boolean {
        if (last == next) return false
        last = next
        return true
    }
}

/**
 * Resolves SceneView's plane-only depth default without changing an explicit app request.
 *
 * Device support only controls the implicit [Config.DepthMode.AUTOMATIC] default. Explicit modes
 * are returned unchanged and remain subject to the central support downgrade in
 * [io.github.sceneview.ar.arcore.configure].
 */
internal fun resolvePlaneDepthMode(
    requestedDepthMode: Config.DepthMode?,
    automaticDepthSupported: Boolean,
    planeDepthOcclusion: Boolean,
): Config.DepthMode = requestedDepthMode ?: if (
    planeDepthOcclusion && automaticDepthSupported
) {
    Config.DepthMode.AUTOMATIC
} else {
    Config.DepthMode.DISABLED
}

/**
 * ARCore exposes the resulting mode, but cannot distinguish a callback writing the default
 * from one leaving it untouched. Give callbacks the pre-plane-depth baseline (DISABLED).
 * This preserves both explicit opt-outs and callback-only model occlusion, and avoids
 * replaying arbitrary app setup on every drag.
 */
internal data class PlaneDepthRequest(
    val mode: Config.DepthMode?,
    val planeOnly: Boolean,
    val callbackOwnsDepth: Boolean,
) {
    inline fun resolve(supportsAutomatic: () -> Boolean) = resolvePlaneDepthMode(
        requestedDepthMode = mode,
        automaticDepthSupported = planeOnly && supportsAutomatic(),
        planeDepthOcclusion = planeOnly,
    )

    /**
     * What this request changes on a session that is already running with [current] depth.
     *
     * SceneView never switches depth off on its own there (#5931). ARCore can kill the process when
     * depth goes off while its depth thread works on a frame: a signal in `libarcore_c.so`, thread
     * `ms_depth`, 10 times in 70 on a Pixel 4a, within 48 ms of `configure`. Most AR apps hide the
     * plane marks after a placement, so the marks only stop being drawn and sampled: the depth
     * they asked for stays on until the session closes, and still belongs to the marks alone.
     * A typed mode or a callback keeps the last word; [ARSession.configure] makes it safe.
     */
    inline fun onRunningSession(
        current: Config.DepthMode,
        supportsAutomatic: () -> Boolean,
    ): LiveDepthChange {
        val resolved = resolve(supportsAutomatic)
        val implicit = mode == null && !callbackOwnsDepth
        if (implicit && resolved == Config.DepthMode.DISABLED && current != resolved) {
            return LiveDepthChange(mode = current, reconfigure = false, planeOnly = true)
        }
        return LiveDepthChange(resolved, callbackOwnsDepth || current != resolved, planeOnly)
    }
}

/** The outcome of [PlaneDepthRequest.onRunningSession]. */
internal data class LiveDepthChange(
    val mode: Config.DepthMode,
    val reconfigure: Boolean,
    val planeOnly: Boolean,
)

internal fun planeDepthConfigurationKey(
    depthMode: Config.DepthMode?,
    planeDepthOcclusion: Boolean,
    planesVisible: Boolean = true,
    hasSessionConfiguration: Boolean = false,
) = PlaneDepthRequest(
    mode = depthMode,
    planeOnly = depthMode == null && !hasSessionConfiguration && planesVisible && planeDepthOcclusion,
    callbackOwnsDepth = depthMode == null && hasSessionConfiguration,
)

/**
 * An ARCore session declared as Compose UI.
 *
 * `ARSceneView` is a `@Composable` that embeds a Filament + ARCore viewport. Its trailing [content]
 * block is an **[ARSceneScope]** DSL where AR-tracked nodes — anchors, augmented images, face
 * meshes, cloud anchors, hit-result cursors — are composable functions that follow the same
 * Compose lifecycle as any other UI element.
 *
 * Drive AR state with ordinary Compose `mutableStateOf`: when state changes, the composition
 * updates and the 3D scene reflects it on the next frame.
 *
 * When several scenes are resumed, the last one to resume holds the device camera. The others
 * show a built-in "Camera in use" card until the holder pauses or leaves composition, then
 * resume automatically. This temporary wait is not a session failure.
 *
 * ### Minimal usage
 * ```kotlin
 * var anchor by remember { mutableStateOf<Anchor?>(null) }
 *
 * ARSceneView(
 *     modifier = Modifier.fillMaxSize(),
 *     onSessionUpdated = { _, frame ->
 *         if (anchor == null) {
 *             anchor = frame.getUpdatedPlanes()
 *                 .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
 *                 ?.let { it.createAnchorOrNull(it.centerPose) }
 *         }
 *     }
 * ) {
 *     anchor?.let { a ->
 *         AnchorNode(anchor = a) {
 *             rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
 *                 ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * When `anchor` is set, `AnchorNode` enters the composition and the model appears in AR.
 * When cleared, both are removed and destroyed automatically — no cleanup code needed.
 *
 * ### Configuring the session
 * The typed `*Mode` parameters, from [flashMode] to [focusMode], are written to the ARCore [Config]
 * before [sessionConfiguration] runs, so the callback wins. They follow state: a new value
 * reconfigures the running session. Most do it cheaply, but turning depth on can drop frames and
 * tracking for a moment, and a depth mode that already runs does not change at once (see
 * [depthMode]).
 *
 * The rest is read once: [sessionFeatures], [playbackDataset] and [playbackDatasetUri] at the first
 * composition, [sessionCameraConfig] and [sessionConfiguration] when the session is created. To
 * change it, wrap the `ARSceneView` in `key(value) { … }`, which creates a new session.
 *
 * @param modifier                 Modifier for the underlying AR surface.
 * @param surfaceType              [SurfaceType.Surface] (SurfaceView, drawn behind Compose, best GPU
 *                                 performance) or [SurfaceType.TextureSurface] (TextureView, drawn
 *                                 inline, supports alpha blending).
 * @param engine                   Filament [Engine]. Use [rememberEngine], or pass your own to share
 *                                 Filament resources between views.
 * @param modelLoader              Loader for GLB, glTF, STL, OBJ, PLY and 3MF models. Use [rememberModelLoader].
 * @param materialLoader           Loader for Filament material templates. Use [rememberMaterialLoader].
 * @param environmentLoader        Loader for HDR and KTX1 environments. Use [rememberEnvironmentLoader].
 * @param sessionFeatures          ARCore [Session.Feature]s to enable (e.g. front camera).
 * @param playbackDataset          Optional MP4 dataset [File] recorded with
 *                                 [ARRecorder][io.github.sceneview.ar.recording.ARRecorder] or
 *                                 [Session.startRecording][com.google.ar.core.Session.startRecording].
 *                                 When non-null, ARCore replays its camera frames, IMU data, planes,
 *                                 anchors and depth instead of using the live camera. Useful for
 *                                 record-replay debugging, deterministic AR tests, and sharing
 *                                 reproducers without the original device or location.
 * @param playbackDatasetUri       Scoped-storage equivalent of [playbackDataset] (Android 10+).
 *                                 Setting both throws an `IllegalArgumentException`, and so does any
 *                                 scheme other than `content://` (`MediaStore`, Storage Access
 *                                 Framework picker, `FileProvider`) and `file://`, which ARCore would
 *                                 fail on silently. A `content://` URI needs a read grant: a picker's
 *                                 lasts as long as the activity, call
 *                                 [takePersistableUriPermission][android.content.ContentResolver.takePersistableUriPermission]
 *                                 to keep it longer, and set
 *                                 [FLAG_GRANT_READ_URI_PERMISSION][android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION]
 *                                 on an `Intent` that forwards the URI. Without a grant, ARCore raises
 *                                 `PlaybackFailedException`, routed to [onPlaybackFailed].
 * @param sessionCameraConfig      Selects the ARCore [CameraConfig] for the session, among those of
 *                                 [Session.getSupportedCameraConfigs]. Defaults to
 *                                 [highestResolutionCameraConfig], which picks the highest-resolution
 *                                 BACK-facing 30 FPS config the device exposes, so [ARRecorder]
 *                                 recordings capture at full camera resolution instead of ARCore's
 *                                 low-res 640×480 CPU-stream default. Pass `null` to keep ARCore's
 *                                 stock default config, [frontCameraConfig] for an Augmented Faces
 *                                 session, or a custom selector (e.g. `cameraConfigFilter { … }`).
 *                                 The new session a swap needs (e.g. BACK→FRONT) costs a black flash
 *                                 and loses the anchors, planes and world frame: show a spinner over
 *                                 it, as in the "Camera config swap" example in `llms.txt`.
 *                                 Front-camera configs expose no ARCore Depth, so occlusion silently
 *                                 downgrades.
 * @param flashMode                SceneView passes [Config.FlashMode.OFF] (default) or
 *                                 [Config.FlashMode.TORCH] directly to ARCore, which ignores it on a
 *                                 device without flash hardware. Before offering the torch, check
 *                                 `CameraCharacteristics.FLASH_INFO_AVAILABLE` for the active camera
 *                                 (`session.cameraConfig.cameraId`).
 * @param planeFindingMode         Which plane orientations the session tracks. Default
 *                                 `HORIZONTAL_AND_VERTICAL`.
 * @param depthMode                With no mode or [sessionConfiguration], visible plane marks
 *                                 ([planeRenderer], [sceneUnderstanding]) request supported
 *                                 `AUTOMATIC` depth when [planeDepthOcclusion] is true, for the plane
 *                                 material alone, and keep it until the session closes, marks hidden
 *                                 or not. This adds compute and battery cost, and can add `DepthPoint`
 *                                 hits to [Frame.hitTest], because ARCore depth is session-wide:
 *                                 filter for `Plane`, or avoid it from the start with
 *                                 [Config.DepthMode.DISABLED] or `planeDepthOcclusion = false`.
 *                                 A [sessionConfiguration] callback receives the typed mode or
 *                                 `DISABLED` and owns the final choice. Model occlusion needs an
 *                                 explicit depth mode, here or in the callback, plus
 *                                 [ARCameraStream.isDepthOcclusionEnabled] or
 *                                 [SceneUnderstanding.occlusion]. A mode the device does not support
 *                                 becomes `DISABLED` (see [onConfigDowngraded]). With
 *                                 [geospatialMode] and [streetscapeGeometryMode] enabled, depth
 *                                 reaches about 65 m (Geospatial Depth).
 *                                 Once depth runs, ARCore keeps its mode until the session resumes
 *                                 from a pause of at least a second, or closes ([ARSession.configure]
 *                                 says why). Meanwhile, back to `DISABLED`, SceneView stops using
 *                                 depth but ARCore computes it; from `RAW_DEPTH_ONLY` to `AUTOMATIC`,
 *                                 SceneView uses raw depth. To switch for good at once, wrap the
 *                                 `ARSceneView` in `key(depthMode) { … }`.
 * @param instantPlacementMode     Places anchors before a plane has been found, by estimating the
 *                                 surface from screen-space cues. Default `DISABLED`.
 * @param geospatialMode           Earth-anchored tracking: Terrain and Rooftop anchors,
 *                                 [GeospatialPose][com.google.ar.core.GeospatialPose], the VPS-backed
 *                                 coordinate frame. Default `DISABLED`. Requires an ARCore Cloud API
 *                                 key and `ACCESS_FINE_LOCATION`: without the permission, ARCore
 *                                 throws `FineLocationPermissionNotGrantedException` on resume.
 * @param streetscapeGeometryMode  Building and terrain meshes around the user. Default `DISABLED`.
 *                                 Requires `geospatialMode = ENABLED`, or ARCore rejects the config.
 * @param cloudAnchorMode          Hosts and resolves [CloudAnchorNode][io.github.sceneview.ar.node.CloudAnchorNode]s.
 *                                 Default `DISABLED`. Requires an ARCore Cloud API key.
 * @param augmentedFaceMode        Face mesh tracking, for
 *                                 [AugmentedFaceNode][io.github.sceneview.ar.node.AugmentedFaceNode].
 *                                 Default `DISABLED`. Requires `Session.Feature.FRONT_CAMERA` and
 *                                 [frontCameraConfig].
 * @param imageStabilizationMode   Electronic image stabilization of the camera stream. Default `OFF`.
 * @param semanticMode             Scene Semantics labels, read with `Frame.acquireSemanticImage` and
 *                                 `acquireSemanticConfidenceImage`. Default `DISABLED`.
 * @param updateMode               Whether [Session.update] returns the latest camera frame at once
 *                                 (`LATEST_CAMERA_IMAGE`, default) or waits for a new one
 *                                 (`BLOCKING`). The render loop follows the display's vsync and is
 *                                 built for the default: `BLOCKING` parks the main thread.
 * @param focusMode                `AUTO` (default) lets the camera driver autofocus; `FIXED` turns it
 *                                 off, for sharp far-field tracking: ARCore recommends it for most AR
 *                                 experiences.
 * @param sessionConfiguration     Callback to configure the ARCore [Session] and [Config]: the escape
 *                                 hatch for any [Config] property without a typed parameter. It runs
 *                                 once, when the session is created, so a state read inside it has no
 *                                 effect later.
 *                                 SceneView pre-sets `config.lightEstimationMode = ENVIRONMENTAL_HDR`
 *                                 (replacing ARCore's `AMBIENT_INTENSITY` default) before invoking
 *                                 this callback, so the IBL baseline shipped by [rememberAREnvironment]
 *                                 is replaced by ARCore's real-environment estimate once stable.
 *                                 Front-camera sessions still force `DISABLED` regardless. Override
 *                                 inside this callback to choose a different mode if needed.
 * @param planeRenderer            Whether to draw the surfaces ARCore detects, with
 *                                 [PlaneRenderer]: round dots on floors, upright dashes on
 *                                 walls, hollow rings on ceilings. Turning it off fades the
 *                                 surfaces out; plane detection, hit tests and gestures on
 *                                 placed nodes keep working. Planes are drawn only when this
 *                                 AND `sceneUnderstanding?.planeVisualization` (when given)
 *                                 are `true`: `sceneUnderstanding` never turns planes back on
 *                                 over `planeRenderer = false`.
 * @param planeRendererVersion     **Deprecated, ignored since 4.57.0.** There is one plane
 *                                 renderer, [PlaneRenderer]; `V1` and `V2` both draw with it.
 *                                 Kept so that existing calls compile and existing binaries
 *                                 link. Delete the argument.
 * @param sceneUnderstanding       Optional high-level [SceneUnderstanding] bundle, like RealityKit's
 *                                 `sceneUnderstanding.options`. When non-null, `occlusion` and
 *                                 `lighting` are applied on every recomposition, overriding
 *                                 [ARCameraStream.isDepthOcclusionEnabled] and
 *                                 [LightEstimator.isEnabled]; `planeVisualization` can only hide the
 *                                 planes that [planeRenderer] draws; `physics` is reserved. It does
 *                                 not enable ARCore's depth mode. `null` (default) leaves these flags
 *                                 to you.
 * @param cameraStream             [ARCameraStream] for camera texture rendering and occlusion.
 * @param view                     Filament [View] for this scene. Use [rememberARView] (default),
 *                                 which is tuned so the live camera background round-trips back to
 *                                 the original camera pixels (see `createARView`).
 * @param renderQuality            Optional [RenderQuality] preset applied to [view], e.g.
 *                                 [RenderQuality.Performance] to save battery. `null` (default) keeps
 *                                 the camera-feed-tuned settings of [rememberARView]: no SSAO, no
 *                                 bloom, MEDIUM HDR buffer. No preset turns SSAO or bloom on over the
 *                                 camera feed, nor changes the tone mapper that gives the camera
 *                                 pixels back.
 * @param isOpaque                 Whether the render target is opaque. Default `true`.
 * @param renderer                 Filament [Renderer]. Use [rememberRenderer].
 * @param scene                    Filament [Scene] graph. Use [rememberScene], or pass your own to
 *                                 share it between views.
 * @param environment              IBL + skybox environment. Use [rememberAREnvironment], whose neutral
 *                                 IBL gives PBR materials something to reflect until ARCore's light
 *                                 estimate is stable.
 * @param mainLightNode            Primary directional light, required for shadows. Use
 *                                 [rememberMainLightNode]. ARCore's light estimate drives its color,
 *                                 intensity and direction.
 * @param fillLightNode            Secondary fill light (opposite-side directional at ~30% of the main
 *                                 intensity) that softens the shadows of [mainLightNode], as in the 3D
 *                                 [SceneView]. Use [rememberFillLightNode], or pass `null` for a
 *                                 single-light setup. ARCore's light estimate leaves its color and
 *                                 intensity untouched.
 * @param cameraNode               AR camera node. Use [rememberARCameraNode].
 * @param emissiveFollowsLightEstimate Whether the glow of glTF emissive materials follows the room's
 *                                 brightness under `ENVIRONMENTAL_HDR` light estimation (default
 *                                 `true`): proportional to it, never above the authored
 *                                 `KHR_materials_emissive_strength`, down to a fifth in a dark room.
 *                                 Filament adds emissive after lighting, so without it a glow shines
 *                                 in a dim room as if in the dark. Pass `false` when the app sets
 *                                 `emissiveStrength` itself, which this overwrites each time the
 *                                 room's light changes; turning it off puts the authored glow back.
 * @param collisionSystem          Hit-testing and collision system. Use [rememberCollisionSystem].
 * @param viewNodeWindowManager    Optional window shared by [SceneScope.ViewNode] panels, including
 *                                 those under anchors. By default the first panel creates one.
 *                                 A supplied manager follows [lifecycle] and remains caller-owned.
 * @param onSessionCreated         Called once when the ARCore [Session] is ready.
 * @param onSessionResumed         Called each time the session is resumed.
 * @param onSessionPaused          Called each time the session is paused.
 * @param onSessionFailed          Called with the raw [Exception] if the session cannot be created,
 *                                 resumed or configured (missing ARCore install, permission denied,
 *                                 unsupported device…), or, once per session, when a fatal frame
 *                                 update closes it. SceneView releases its own anchors and caches
 *                                 before the close: discard app-held session objects and placement
 *                                 state, a retry creates a new session and needs fresh anchors.
 *                                 Playback failures come here only when [onPlaybackFailed] is `null`.
 *                                 Prefer [onSessionFailure] in new code: both fire when set, this one
 *                                 first, and this one stays for backwards compatibility.
 * @param onSessionFailure         Typed equivalent of [onSessionFailed]: a sealed [ARSessionFailure],
 *                                 so an exhaustive `when` covers every failure mode.
 * @param onPlaybackFailed         Called if binding [playbackDataset] / [playbackDatasetUri] fails:
 *                                 typically `PlaybackFailedException`, when the MP4 cannot be opened
 *                                 or parsed, or a recording is active. When `null`, the failure goes
 *                                 to [onSessionFailed] and [onSessionFailure].
 * @param onConfigDowngraded       Called when the device does not support a requested capability and
 *                                 SceneView fell back to a working one: a [depthMode] that became
 *                                 `DISABLED`, or a [sessionCameraConfig] ignored for ARCore's default.
 *                                 The [ARConfigDowngrade] carries the requested and the effective
 *                                 values, so the app can adapt its UI. Fires once per downgrade, on the
 *                                 main thread, right after the session is configured at creation.
 *                                 `null` keeps downgrades silent.
 * @param onSessionUpdated         Called once per AR frame, after the camera, lights, planes and AR
 *                                 nodes were updated with it and before it is drawn. An
 *                                 exception it throws is logged under its name (tag `SceneView`)
 *                                 and stays in that frame: the session and the frame loop carry on.
 * @param onTrackingFailureChanged Called when the camera [TrackingFailureReason] changes. An
 *                                 exception it throws is logged and isolated the same way, and
 *                                 does not skip that frame's [onSessionUpdated].
 * @param surfaceMirrorer          Mirrors every rendered frame (camera feed + virtual content
 *                                 composited) to additional [android.view.Surface]s — attach a
 *                                 `MediaRecorder` input surface for clean in-app AR video
 *                                 recording (no MediaProjection). Use
 *                                 [rememberSurfaceMirrorer][io.github.sceneview.rememberSurfaceMirrorer]
 *                                 and pass it unconditionally: it costs nothing outside
 *                                 [startMirroring][SurfaceMirrorer.startMirroring] /
 *                                 [stopMirroring][SurfaceMirrorer.stopMirroring].
 * @param onTap                    A confirmed single tap, including a miss. See [ARTap] for the
 *                                 node, world position and plane. For example, with a state list
 *                                 of anchors: `onTap = { it.createAnchorOrNull()?.let(anchors::add) }`.
 *                                 A visible, touchable node blocks the plane behind it.
 *                                 Runs after [onGestureListener].
 * @param onPlaneTap               Only confirmed taps on a tracked plane within five meters and
 *                                 inside its polygon. Runs after [onTap] with the same ARCore hit.
 *                                 Use `plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING` for floors
 *                                 and tables. Neither callback creates anchors on its own.
 *                                 Each must stay enabled from finger down to confirmation.
 *                                 Pausing the AR session cancels pending taps, including part taps.
 * @param onGestureListener        The first finger picks the node for a drag, twist or pinch.
 *                                 An empty-space tap still reports a null node.
 * @param onTouchEvent             The original event and the hit at its current position. Return
 *                                 true to consume the event before it reaches nodes and gestures.
 * @param permissionHandler        [ARPermissionHandler] for camera permission and ARCore install
 *                                 checks. Auto-created from the host [ComponentActivity][androidx.activity.ComponentActivity]
 *                                 when available, registered under a key of its own
 *                                 and released when this view leaves composition.
 *                                 Pass `null` to skip permission checks.
 * @param lifecycle                Lifecycle that binds the AR session resume/pause cycle.
 *                                 Defaults to `LocalLifecycleOwner`. For an AR screen inside a
 *                                 `NavHost` with transitions, pass [rememberHostLifecycle] so the
 *                                 camera stays live while the screen animates out instead of
 *                                 freezing on its last image. Once this lifecycle pauses, the
 *                                 last presented image stays on screen. The camera can stay
 *                                 active for up to two seconds while submitted draws finish.
 *                                 Stopping releases it immediately. Resuming before that pause
 *                                 cancels it without a session pause/resume pair. After a successful
 *                                 resume, the same viewport can keep it for up to two seconds
 *                                 while it waits to draw a fresh camera image. While another
 *                                 `ARSceneView` holds the camera, nodes keep ticking but nothing
 *                                 is drawn until the camera is back.
 * @param cameraPermissionOverlay  Drawn over the scene while the camera permission is denied. Its
 *                                 [ARCameraPermissionState] shows the system dialog again
 *                                 ([request][ARCameraPermissionState.request]) or opens App Info
 *                                 ([openSettings][ARCameraPermissionState.openSettings], the way out
 *                                 once [permanentlyDenied][ARCameraPermissionState.permanentlyDenied]);
 *                                 read [recovery][ARCameraPermissionState.recovery] to retain the
 *                                 request after an ambiguous answer. Anything the host stacks over the
 *                                 scene covers it: take that chrome down from
 *                                 [onCameraPermissionStateChanged]. Defaults to the built-in
 *                                 [ARCameraPermissionOverlay]; pass `null` to draw nothing.
 * @param arCoreAvailabilityOverlay Drawn over the scene when ARCore cannot start here: device not
 *                                 capable, Google Play Services for AR missing or too old, or
 *                                 availability check failed. [ARCoreAvailabilityState.retry] launches
 *                                 the install or update, or runs the check again. Defaults to the
 *                                 built-in [ARCoreAvailabilityOverlay]; pass `null` to draw
 *                                 nothing and handle [onARCoreAvailability] yourself: without either,
 *                                 the host's own "initializing" copy stays up forever.
 * @param onARCoreAvailability     Called when the ARCore availability verdict changes. `null` means AR
 *                                 can start, or the check is still running; any other value is terminal
 *                                 until the user acts.
 * @param onCameraPermissionStateChanged Called when the camera permission verdict changes. Non-null (the
 *                                 instance [cameraPermissionOverlay] receives) means the session waits
 *                                 for the camera: replace your own "initializing" chrome, which would
 *                                 hide the built-in explanation. `null` means it is granted and AR is
 *                                 starting. Not called once the scene has left composition: drop what
 *                                 you keep from it along with the scene.
 * @param planeDepthOcclusion      Whether plane marks use available depth to hide behind real objects.
 *                                 Defaults to true. With no [depthMode] or [sessionConfiguration], the
 *                                 first visible marks turn depth on for the rest of the session.
 *                                 Turning it off leaves explicit depth and model occlusion alone.
 *                                 Without a depth image, marks draw normally.
 * @param objectExposure           Makes the lit objects brighter or darker, in stops: `0f` changes
 *                                 nothing, `1f` doubles their exposure, `-1f` halves it. Pass a
 *                                 Compose state to change it live. The camera image, unlit
 *                                 materials, the glow of emissive ones and contact shadows stay the
 *                                 same. It starts from the exposure [cameraNode] has when this
 *                                 value is applied and gives it back at `0f`: set your own exposure
 *                                 when you create the node. With the default camera, the range is
 *                                 about -4 to +10 stops.
 * @param content                  Declare AR scene content using the [ARSceneScope] composable DSL.
 */
// `planeRendererVersion` is deprecated and ignored; it only keeps old calls compiling.
@Suppress("DEPRECATION", "UNUSED_PARAMETER", "UnusedParameter")
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    playbackDatasetUri: android.net.Uri? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    sceneUnderstanding: SceneUnderstanding? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    emissiveFollowsLightEstimate: Boolean = true,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = {
        ARCameraPermissionOverlay(it)
    },
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = {
        ARCoreAvailabilityOverlay(it)
    },
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,
    planeDepthOcclusion: Boolean = true,
    objectExposure: Float = 0f,
    onTap: ((hit: ARTap) -> Unit)? = null,
    onPlaneTap: ((hit: ARHitResult, plane: Plane) -> Unit)? = null,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) {
    if (LocalInspectionMode.current) {
        ARScenePreview(modifier)
        return
    }

    val context = LocalContext.current

    // An AR session is used without touching the screen: the display must not time out in the
    // middle of a scan (#4392). Held for as long as the scene is composed, then handed back.
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        KeepScreenOnLeases.acquire(hostView)
        onDispose { KeepScreenOnLeases.release(hostView) }
    }

    // ── AR subsystems ─────────────────────────────────────────────────────────────────────────────

    val arPlaneRenderer = remember(engine, materialLoader, scene) {
        PlaneRenderer(engine, materialLoader, scene)
    }
    val lightEstimator = remember(engine, environmentLoader) {
        LightEstimator(engine, environmentLoader.iblPrefilter)
    }
    DisposableEffect(arPlaneRenderer, lightEstimator) {
        onDispose {
            arPlaneRenderer.destroy()
            lightEstimator.destroy()
        }
    }

    // ── ARCore session lifecycle ──────────────────────────────────────────────────────────────────

    // Read by the session callbacks and the frame loop, which outlive a composition.
    val onSessionCreatedRef = rememberLatest(onSessionCreated)
    val onSessionResumedRef = rememberLatest(onSessionResumed)
    val onSessionPausedRef = rememberLatest(onSessionPaused)
    val onSessionFailedRef = rememberLatest(onSessionFailed)
    val onSessionFailureRef = rememberLatest(onSessionFailure)
    val onPlaybackFailedRef = rememberLatest(onPlaybackFailed)
    val onConfigDowngradedRef = rememberLatest(onConfigDowngraded)
    val onSessionUpdatedRef = rememberLatest(onSessionUpdated)
    val onTrackingFailureChangedRef = rememberLatest(onTrackingFailureChanged)
    val sessionConfigurationRef = rememberLatest(sessionConfiguration)
    val sessionCameraConfigRef = rememberLatest(sessionCameraConfig)
    val flashModeRef = rememberLatest(flashMode)
    val planesVisible = resolvePlaneVisibility(planeRenderer, sceneUnderstanding)
    val depthRequest = planeDepthConfigurationKey(
        depthMode, planeDepthOcclusion, planesVisible, sessionConfiguration != null,
    )
    val depthRequestRef = rememberLatest(depthRequest)
    val planeFindingModeRef = rememberLatest(planeFindingMode)
    val instantPlacementModeRef = rememberLatest(instantPlacementMode)
    val geospatialModeRef = rememberLatest(geospatialMode)
    val streetscapeGeometryModeRef = rememberLatest(streetscapeGeometryMode)
    val cloudAnchorModeRef = rememberLatest(cloudAnchorMode)
    val augmentedFaceModeRef = rememberLatest(augmentedFaceMode)
    val imageStabilizationModeRef = rememberLatest(imageStabilizationMode)
    val semanticModeRef = rememberLatest(semanticMode)
    val updateModeRef = rememberLatest(updateMode)
    val focusModeRef = rememberLatest(focusMode)
    val emissiveFollowsLightEstimateRef = rememberLatest(emissiveFollowsLightEstimate)

    // `null` leaves the settings `createARView` tuned for the camera feed. Never SSAO or bloom on an
    // AR view, even one the caller supplied; the tone mapper is out of a preset's reach.
    LaunchedEffect(view, renderQuality) {
        renderQuality?.let { view.applyRenderQuality(it, isArView = true) }
    }

    val prevTrackingFailureRef = remember { AtomicReference<TrackingFailureReason?>(null) }
    val isFrontFaceWindingInvertedRef = remember { AtomicBoolean(false) }
    // The frame loop scaled a glow: turning the option off puts the authored glow back once.
    val emissiveScaledRef = remember { AtomicBoolean(false) }

    // The [IndirectLight] last built from a light estimate, which this composable owns whatever
    // sits on `scene.indirectLight` by now: a probe or app code may have replaced it there. Each
    // rebuild destroys the one before, and leaving composition destroys the last.
    val builtIndirectLightRef = remember { AtomicReference<IndirectLight?>(null) }
    // Keyed on `environment` too (#4358): the light built from an estimate without reflections
    // samples the baseline's cubemap, and the baseline now releases that cubemap when it is
    // destroyed. This effect is remembered after the caller's `rememberAREnvironment`, so it is
    // disposed first — on a baseline swap as on leaving the screen, the built light is gone
    // before the texture it reads, and `DisposableEffect(environment, scene)` below then installs
    // the new baseline.
    DisposableEffect(engine, builtIndirectLightRef, scene, environment) {
        onDispose {
            // Withdraw the fallback BEFORE freeing it (#1814, #4939). A probe or a light the
            // caller wrote remains attached; only the built light belongs to this effect.
            builtIndirectLightRef.getAndSet(null)?.let {
                scene.releaseEnvironmentLight(it)
                engine.safeDestroyIndirectLight(it)
            }
        }
    }

    // The main light's own color and intensity, captured with the first estimate. An estimate is
    // absolute: it multiplies this baseline every frame, not the previous frame's result, which
    // would decay to black within a few frames. A new light gets a new baseline.
    val baselineMainLightColorRef = remember(mainLightNode) {
        AtomicReference<io.github.sceneview.math.Color?>(null)
    }
    val baselineMainLightIntensityRef = remember(mainLightNode) {
        AtomicReference<Float?>(null)
    }

    require(playbackDataset == null || playbackDatasetUri == null) {
        "ARSceneView: pass either playbackDataset (File) OR playbackDatasetUri (Uri), not both."
    }
    require(isAllowedPlaybackDatasetUri(playbackDatasetUri)) {
        "ARSceneView: playbackDatasetUri scheme '${playbackDatasetUri?.scheme}' is not " +
            "allowed — expected one of $PLAYBACK_DATASET_URI_ALLOWED_SCHEMES."
    }
    // Frame observation and optional QA replay injection: see [ARSessionProbe].
    val sessionProbe = LocalARSessionProbe.current
    val sessionProbeRef = remember { AtomicReference(sessionProbe) }
    sessionProbeRef.set(sessionProbe)

    // Keep a thread-safe ref so lifecycle callbacks and the render loop always use the latest
    // camera stream instance, even if it was recreated by a recomposition.
    val cameraStreamRef = remember { AtomicReference<ARCameraStream?>(cameraStream) }
    val currentEngine by rememberUpdatedState(engine)
    val framePresentGate = remember { ARFramePresentGate() }
    // The StateFlow suspends the render loop while paused without polling (#5330).
    // Reading `.value` in the loop never recomposes the call.
    val isResumed = remember { MutableStateFlow(false) }

    // Camera permission denial (#3308): `null` while granted or not yet answered, otherwise
    // whether the system has stopped asking. Cleared when a session finally comes up.
    var cameraPermissionState by remember { mutableStateOf<ARCameraPermissionState?>(null) }
    // ARCore availability (#3374): `null` while AR can start or the check is still running,
    // otherwise why it cannot. Cleared when a session finally comes up.
    var arCoreAvailability by remember { mutableStateOf<ARCoreAvailability?>(null) }
    val arCore = remember {
        val dispatchSessionFailure: (Exception) -> Unit = { exception ->
            onSessionFailedRef.get()?.invoke(exception)
            onSessionFailureRef.get()?.invoke(ARSessionFailure.from(exception))
        }
        // Read once: ARCore wants the playback source before the first resume.
        // A QA probe above this view (LocalARSessionProbe) supplies the dataset when the call
        // site passes none — one injection point for a whole app's replay run.
        val initialPlaybackDataset = playbackDataset
            ?: sessionProbe?.playbackDataset?.takeIf { playbackDatasetUri == null }
        val initialPlaybackDatasetUri = playbackDatasetUri
        ARCore(
            onSessionCreated = { session ->
                cameraPermissionState = null
                // Availability is cleared by a successful resume, through ARCore's callback.
                // Permission may arrive after recomposition replaced the original stream.
                val stream = cameraStreamRef.get()
                stream?.let { session.setCameraTextureNames(it.cameraTextureIds) }
                // The first resume follows this callback. At most one of the two datasets is set.
                try {
                    initialPlaybackDataset?.let { session.setPlaybackDataset(it.absolutePath) }
                    initialPlaybackDatasetUri?.let { session.setPlaybackDatasetUri(it) }
                } catch (e: Exception) {
                    // Not only PlaybackFailedException: ARCore may throw IllegalStateException when
                    // the session has already been resumed elsewhere.
                    (onPlaybackFailedRef.get() ?: dispatchSessionFailure)(e)
                }
                val requestedCameraConfig = sessionCameraConfigRef.get()?.invoke(session)
                requestedCameraConfig?.let { session.cameraConfig = it }

                val request = depthRequestRef.get()
                val config = session.config
                // The typed parameters first, so that `sessionConfiguration` wins.
                config.updateMode = updateModeRef.get()
                // ARCore's own default, AMBIENT_INTENSITY, only returns a brightness: metals would
                // reflect the neutral baseline of `rememberAREnvironment` for good. This mode adds
                // the direction of the main light, the ambient light and the reflections of the real
                // room. `ARSession.configure` still forces DISABLED on a front-camera session.
                config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                config.flashMode = flashModeRef.get()
                config.planeFindingMode = planeFindingModeRef.get()
                config.depthMode = request.resolve {
                    session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                }
                config.instantPlacementMode = instantPlacementModeRef.get()
                config.geospatialMode = geospatialModeRef.get()
                config.streetscapeGeometryMode = streetscapeGeometryModeRef.get()
                config.cloudAnchorMode = cloudAnchorModeRef.get()
                config.augmentedFaceMode = augmentedFaceModeRef.get()
                config.imageStabilizationMode = imageStabilizationModeRef.get()
                config.semanticMode = semanticModeRef.get()
                config.focusMode = focusModeRef.get()
                sessionConfigurationRef.get()?.invoke(session, config)
                // Read before `configure`, which writes back what the device supports.
                val requestedDepthMode = config.depthMode.takeIf { it != Config.DepthMode.DISABLED }
                session.configure(config)
                (session as? ARSession)?.planeOnlyDepth = request.planeOnly
                // What was asked for against what ARCore applied. A camera config that
                // `sessionConfiguration` sets itself is not compared: ARCore validates it on assignment.
                onConfigDowngradedRef.get()?.let { onDowngraded ->
                    detectConfigDowngrades(
                        requestedDepthMode = requestedDepthMode,
                        effectiveDepthMode = session.config.depthMode,
                        requestedCameraConfig = requestedCameraConfig,
                        effectiveCameraConfig = session.cameraConfig
                    ).forEach(onDowngraded)
                }
                // A cold launch attaches the stream here: the camera-stream SideEffect below ran while
                // there was no session yet, and does not run again for the same stream. Without
                // `attachedScene`, the stream's `destroy()` would recycle an entity id the scene
                // still holds.
                stream?.let {
                    scene.addEntity(it.entity)
                    it.attachedScene = scene
                }
                onSessionCreatedRef.get()?.invoke(session)
            },
            // The session keeps its config across a pause: applying the typed parameters again here
            // would undo what `sessionConfiguration` chose.
            onSessionResumed = { session ->
                // Playback time can stand still across a pause. Start the next view without history.
                cameraStreamRef.get()?.depthFilter?.discardHistory()
                onSessionResumedRef.get()?.invoke(session)
            },
            onSessionPaused = { session -> onSessionPausedRef.get()?.invoke(session) },
            onArSessionFailed = dispatchSessionFailure,
            onSessionConfigChanged = { session, _ ->
                isFrontFaceWindingInvertedRef.set(
                    session.cameraConfig.facingDirection == CameraConfig.FacingDirection.FRONT
                )
            }
        )
    }

    // One state per verdict, shared by the overlay and the host. Its actions read the handler
    // of the latest composition, so a state the host keeps never asks through a stale one.
    val currentPermissionHandler by rememberUpdatedState(permissionHandler)
    arCore.onCameraPermissionRecoveryChanged = { recovery ->
        val state = recovery?.let {
            ARCameraPermissionState(
                recovery = it,
                request = { arCore.retryCameraPermission(currentPermissionHandler) },
                openSettings = { arCore.openAppSettings(currentPermissionHandler) },
            )
        }
        // A grant clears the card before session creation or any later ARCore failure.
        cameraPermissionState = state
        onCameraPermissionStateChanged?.invoke(state)
    }
    // Reassigned on each composition like the recovery callback above, so the host lambda is
    // never stale. Both are set during composition, before the `DisposableEffect` below runs
    // `arCore.create()` — the first verdict is therefore never missed (#3374).
    arCore.onARCoreAvailability = { availability ->
        arCoreAvailability = availability
        onARCoreAvailability?.invoke(availability)
    }

    // This effect closes the session on disposal. The DSL `content` must stay composed AFTER it
    // (see "DSL content" below): Compose forgets effects in reverse order, so the content's
    // disposals run first, while the session is still open. `Compat2xARChildNodes` relies on this
    // to give the 2.x `childNodes` anchors back before the close (#5216, crash class of #4026).
    DisposableEffect(lifecycle) {
        arCore.create(context, permissionHandler, sessionFeatures)

        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                arCore.resume(context, permissionHandler)
                framePresentGate.onHostResumed(sessionIsResumed = arCore.session?.isResumed == true)
                isResumed.value = true
            }

            override fun onPause(owner: LifecycleOwner) {
                isResumed.value = false
                val session = arCore.session
                val boundTimestamp = cameraStreamRef.get()?.boundFrameTimestamp ?: 0L
                // A finished recording may never supply another image to release the hold.
                val playbackStatus = if (boundTimestamp != 0L && session != null) {
                    readUnlessClosed<PlaybackStatus?>(session.isClosed, null) { session.playbackStatus }
                } else null
                val hasCameraDraw = framePresentGate.onHostPaused(
                    cameraTimestampToHold(boundTimestamp, playbackStatus)
                )
                arCore.pauseForHost(if (hasCameraDraw) FilamentCameraDrawDrain(currentEngine) else null)
            }

            override fun onStop(owner: LifecycleOwner) {
                arCore.session?.pendingHostPause?.force("stop")
            }

            override fun onDestroy(owner: LifecycleOwner) {
                arCore.session?.pendingHostPause?.force("destroy")
            }
        }
        lifecycle.addObserver(observer)

        onDispose {
            isResumed.value = false
            lifecycle.removeObserver(observer)
            // Before `destroy()`: a late permission answer, or a permission state the host
            // kept, must not start a session for a scene that is gone (#4452).
            arCore.detachHost()
            arCore.destroy() // Forces any pending pause before detaching the session.
        }
    }

    // ── Session modes ─────────────────────────────────────────────────────────────────────────────

    SessionModeEffect(arCore, "flashMode", flashMode, Config::getFlashMode, Config::setFlashMode)
    SessionModeEffect(arCore, "planeFindingMode", planeFindingMode, Config::getPlaneFindingMode, Config::setPlaneFindingMode)
    val depthModeGate = remember { ChangeGate(depthRequest) }
    LaunchedEffect(depthRequest) {
        if (!depthModeGate.shouldApply(depthRequest)) return@LaunchedEffect
        val session = arCore.session ?: return@LaunchedEffect
        val change = depthRequest.onRunningSession(session.config.depthMode) {
            session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
        }
        if (change.reconfigure) {
            val applied = session.configureOrKeep("depthMode = ${change.mode}") { config ->
                config.depthMode = change.mode
                if (depthRequest.callbackOwnsDepth) sessionConfigurationRef.get()?.invoke(session, config)
            }
            // The session runs the depth mode it had: who may use its depth image has not changed.
            if (!applied) return@LaunchedEffect
        }
        // Switching implicit ↔ explicit AUTOMATIC changes who can use the same depth image.
        session.planeOnlyDepth = change.planeOnly
    }
    SessionModeEffect(arCore, "instantPlacementMode", instantPlacementMode, Config::getInstantPlacementMode, Config::setInstantPlacementMode)
    SessionModeEffect(arCore, "geospatialMode", geospatialMode, Config::getGeospatialMode, Config::setGeospatialMode)
    SessionModeEffect(arCore, "streetscapeGeometryMode", streetscapeGeometryMode, Config::getStreetscapeGeometryMode, Config::setStreetscapeGeometryMode)
    SessionModeEffect(arCore, "cloudAnchorMode", cloudAnchorMode, Config::getCloudAnchorMode, Config::setCloudAnchorMode)
    SessionModeEffect(arCore, "augmentedFaceMode", augmentedFaceMode, Config::getAugmentedFaceMode, Config::setAugmentedFaceMode)
    SessionModeEffect(arCore, "imageStabilizationMode", imageStabilizationMode, Config::getImageStabilizationMode, Config::setImageStabilizationMode)
    SessionModeEffect(arCore, "semanticMode", semanticMode, Config::getSemanticMode, Config::setSemanticMode)
    SessionModeEffect(arCore, "updateMode", updateMode, Config::getUpdateMode, Config::setUpdateMode)
    SessionModeEffect(arCore, "focusMode", focusMode, Config::getFocusMode, Config::setFocusMode)

    // ── Scene / camera / environment setup ───────────────────────────────────────────────────────

    val nodeManager = remember(scene, collisionSystem) { SceneNodeManager(scene, collisionSystem) }

    // The baseline light and skybox, set once per `environment` rather than on each recomposition:
    // `onARFrame` replaces the light with each new estimate, which must survive a recomposition.
    //
    // A `DisposableEffect`, not a `LaunchedEffect` (#4330): the scene lets go of an
    // environment before its owner destroys it. `rememberEnvironment(key = …)` destroys the
    // previous environment in the same pass that hands over the next one, and Filament's
    // `Scene.setSkybox` reads the skybox it replaces. This effect is remembered after the
    // caller's, so its `onDispose` runs first. A light-estimation IBL built since is not this
    // effect's to clear — `builtIndirectLightRef` owns that one.
    DisposableEffect(environment, scene) {
        scene.setEnvironmentLight(environment.indirectLight)
        scene.skybox = environment.skybox
        onDispose {
            if (scene.skybox === environment.skybox) scene.skybox = null
            scene.releaseEnvironmentLight(environment.indirectLight)
        }
    }

    SideEffect {
        view.scene = scene
        view.camera = cameraNode.camera
        cameraNode.collisionSystem = collisionSystem
        cameraNode.setView(view)
    }
    ARObjectExposure(cameraNode, objectExposure)

    // ── Main light node ───────────────────────────────────────────────────────────────────────────

    val prevMainLightRef = remember { AtomicReference<LightNode?>(null) }
    SideEffect {
        val prev = prevMainLightRef.get()
        if (prev != mainLightNode) {
            prev?.let { nodeManager.removeNode(it) }
            mainLightNode?.let { nodeManager.addNode(it) }
            prevMainLightRef.set(mainLightNode)
        }
    }

    // The light estimate scales this light every frame. Once this view stops driving it, it gets
    // back the color and intensity its owner gave it: lit again, here or in a 3D view, it starts
    // from those instead of being dimmed a second time.
    ARMainLightBaseline(mainLightNode, baselineMainLightColorRef, baselineMainLightIntensityRef)

    // ── Fill light node ───────────────────────────────────────────────────────────────────────────
    //
    // Mirrors the 3D `Scene` v4.1.0 two-light setup (main + fill at 30%) so the AR scene
    // baseline matches the 3D demos. The light estimator only mutates `mainLightNode`
    // (`onARFrame` reads back its color/intensity from `baselineMainLightColorRef`); the fill
    // light keeps its `createFillLightNode` defaults each frame regardless of ARCore (#1063).
    //
    // `DisposableEffect` (not `SideEffect`) — same pattern as the 3D `SceneView.kt` `mainLight` /
    // `fillLight` wiring landed in #1131. Removes the light from the Filament scene both on
    // (a) key change AND (b) composable disposal so a shared `rememberScene(engine)` doesn't
    // leak duplicates when the AR view leaves composition.
    //
    // If a caller passes the SAME `LightNode` instance for `mainLightNode` and `fillLightNode`,
    // the duplicate `addNode` is a no-op (`SceneNodeManager.managedNodes` is a `Set`), and the
    // shared instance is removed cleanly when whichever of the two effects disposes last.
    DisposableEffect(fillLightNode) {
        fillLightNode?.let { nodeManager.addNode(it) }
        onDispose {
            fillLightNode?.let { nodeManager.removeNode(it) }
        }
    }

    // ── DSL nodes → Filament scene sync ──────────────────────────────────────────────────────────

    val scopeChildNodes: SnapshotStateList<Node> = remember { mutableStateListOf() }
    val childNodesRef = remember { AtomicReference(emptyList<Node>()) }
    // The nodes that can ask for a frame, so the loop does not re-walk the tree every tick (#3724).
    // Same contract as in `SceneView`: fed with `childNodesRef`, cleared when the scene leaves.
    val frameActivity = remember { SceneFrameActivity() }
    DisposableEffect(frameActivity) { onDispose { frameActivity.clear() } }
    // Hands each frame to the nodes that have per-frame work, instead of walking the tree (#4451).
    val frameDispatch = remember { SceneFrameDispatch() }
    DisposableEffect(frameDispatch) { onDispose { frameDispatch.clear() } }

    LaunchedEffect(nodeManager) {
        var prevNodes = emptyList<Node>()
        snapshotFlow { scopeChildNodes.toList() }.collect { newNodes ->
            (prevNodes - newNodes.toSet()).forEach { nodeManager.removeNode(it) }
            (newNodes - prevNodes.toSet()).forEach { nodeManager.addNode(it) }
            prevNodes = newNodes
            childNodesRef.set(newNodes)
            frameActivity.setRoots(newNodes)
        }
    }

    // ── Camera stream lifecycle ───────────────────────────────────────────────────────────────────

    val prevCameraStreamRef = remember { AtomicReference<ARCameraStream?>(null) }
    // Placed objects' contacts, registered through the scope and grounding the occlusion around
    // them; handed to whichever camera stream is current.
    val groundContacts = remember { GroundContacts() }
    val groundContactUpdate = remember {
        GroundContactUpdate { exception ->
            android.util.Log.e("SceneView", "Ground contact update failed", exception)
        }
    }
    SideEffect {
        cameraStreamRef.set(cameraStream)
        cameraStream?.groundContacts = groundContacts
        val prev = prevCameraStreamRef.get()
        if (prev != cameraStream) {
            prev?.let {
                scene.remove(it.entity)
                // Registration is now tracked on the stream so its `destroy()` can recycle the
                // entity id safely (#2877).
                it.attachedScene = null
            }
            cameraStream?.let { stream ->
                arCore.session?.let {
                    it.setCameraTextureNames(stream.cameraTextureIds)
                    scene.addEntity(stream.entity)
                    stream.attachedScene = scene
                }
            }
            prevCameraStreamRef.set(cameraStream)
        }
    }

    // ── Plane renderer state ──────────────────────────────────────────────────────────────────────

    // The only write of `isEnabled`: planes show when `planeRenderer` AND the grouped
    // `sceneUnderstanding.planeVisualization` agree. A placement gesture changes which marks are
    // drawn, without changing the session depth key.
    val guideVisible = LocalPlacementGuideVisible.current
    val planeShadows = LocalPlaneShadowReceiver.current
    SideEffect {
        arPlaneRenderer.isEnabled = planesVisible && guideVisible
        arPlaneRenderer.isShadowReceiver = planeShadows
        arPlaneRenderer.isDepthOcclusionEnabled = planeDepthOcclusion
    }

    // ── Grouped scene-understanding flags ─────────────────────────────────────────────────────────

    // `planeVisualization` is part of `planesVisible` above; `physics` has no implementation yet
    // (see [SceneUnderstanding.physics]).
    SideEffect {
        applyModelDepthOcclusion(sceneUnderstanding) { enabled ->
            cameraStream?.isDepthOcclusionEnabled = enabled
        }
        sceneUnderstanding?.let { lightEstimator.isEnabled = it.lighting }
    }

    // ── Gesture detection ────────────────────────────────────────────────────────────────────────

    val gestureDetector = remember(context) { GestureDetector(context = context, listener = null) }

    // A tap is confirmed from a Handler after the double-tap timeout, so the app's callback can run
    // once the session has paused; `createAnchor()` then throws SessionPausedException from the
    // main looper. The guard logs and drops that gesture instead of crashing the app.
    val safeGestureListener = remember(onGestureListener) { onGestureListener?.arSessionSafe() }
    SideEffect {
        gestureDetector.listener = safeGestureListener
        gestureDetector.collisionSystem = collisionSystem
    }
    ARTapEffect(gestureDetector, lifecycle, { arCore.session }, view::motionEventToRay, onTap, onPlaneTap)
    // A drag released mid-flick coasts along its surface, not across the screen: the phone turning
    // mid-coast must not carry the object with the camera.
    val moveCoastSpace = remember(view) { ARMoveCoastSpace(view) }
    SideEffect { gestureDetector.moveCoastSpace = moveCoastSpace }
    // AutoPlacementScene: a drag, twist or pinch begun on empty space edits the placed object.
    val emptySpaceEditTarget = LocalEmptySpaceEditTarget.current
    SideEffect { gestureDetector.emptySpaceEditTarget = emptySpaceEditTarget }

    // Both surface listeners outlive changes to the collision system and the app's callback.
    val currentCollisionSystem = rememberUpdatedState(collisionSystem)
    val currentOnTouchEvent = rememberUpdatedState(onTouchEvent)
    val touchDispatcher = remember(gestureDetector) {
        arTouchDispatcher(
            gestureDetector,
            { event -> currentCollisionSystem.value.hitTest(event) },
            { event, hitResult -> currentOnTouchEvent.value?.invoke(event, hitResult) == true },
        )
    }

    // ── SceneRenderer — encapsulates surface lifecycle + swap chain + frame pipeline ─────────────

    @Suppress("DEPRECATION")
    val display = remember(context) {
        (context.getSystemService(WINDOW_SERVICE) as AndroidWindowManager).defaultDisplay
    }

    val sceneRenderer = remember(engine, view, renderer) {
        SceneRenderer(engine, view, renderer)
    }

    // AR's clock is the camera, not the scene, so it does not use the dirty-flag gate that
    // [io.github.sceneview.SceneView] runs on — an AR view is never idle in the sense that one is,
    // and its loop must stay awake with a surface. `session.update()` drives tracking, anchor resolution
    // and plane detection, and skipping it would stall the session rather than save power. What it
    // *can* skip is drawing the same picture twice.
    //
    // `Config.UpdateMode.LATEST_CAMERA_IMAGE` (the default here) makes `session.update()` return
    // immediately with whatever frame it holds, so a 60 Hz display in front of a 30 fps camera
    // gets the *same* frame back on every other vsync: same camera image, same pose, same light
    // estimate. Re-rendering it costs a full GPU frame to produce an identical picture. ARCore
    // performs no reprojection between camera images, so an unchanged `Frame.timestamp` is an
    // exact duplicate test rather than a heuristic — the pose really has not moved.
    val lastArFrameTimestamp = remember { AtomicLong(0L) }
    // One logcat line per tracking transition, so a bug report shows where tracking stood (#4510).
    val trackingStateLog = remember { ARTrackingStateLog() }
    // Frames owed to a new or resized viewport — first attach, app foregrounded, fold, split-screen
    // resize. Separate from the timestamp test, because a brand-new swap chain needs a frame even
    // on a vsync where ARCore returns a duplicate.
    val arFramesOwed = remember { AtomicInteger(1) }
    // A host callback runs before Renderer.beginFrame, which can refuse the frame. Keep a
    // neutral cover until a camera image has actually been submitted, and a couple of presented
    // frames beyond it (see [presentedCameraFrames]), including on quick re-entry.
    var presentedCameraFrameCount by remember(sceneRenderer, cameraStream) { mutableIntStateOf(0) }
    // A stopped app loses its SurfaceView surface, which comes back black until ARCore delivers a
    // new image — a black flash on every return from the background. The cover goes back on when
    // the surface is destroyed (`onSurfaceDestroyed` below) — nothing of this view is on screen
    // any more — and waits for an image newer than the one the texture still holds. Not on a
    // lifecycle stop: inside a NavHost the entry is stopped as its exit transition starts, while
    // the frozen camera image is still sliding out. A TextureView keeps its surface, and its last
    // picture, across a stop, so it is reset only when it really loses its surface.
    val coverStaleImageTimestamp = remember(sceneRenderer, cameraStream) { AtomicLong(0L) }
    // Frame time of the first frame presented to the new surface after that reset; 0 = none yet.
    // Starts the [STALE_CAMERA_COVER_TIMEOUT_NANOS] cap on waiting for a newer image.
    val coverResetFirstPresentNanos = remember(sceneRenderer, cameraStream) { AtomicLong(0L) }

    // Virtual content changing between two camera images (#3108). A live camera feed is never
    // idle, so this gate controls only the GPU submit. Without it `shouldPresent` was the ARCore
    // timestamp alone, so a node animation, a material swap or a
    // `requestRender()` that landed between two images was simply not drawn, and the virtual
    // content ran at the *sensor's* rate. Invisible in `LATEST_CAMERA_IMAGE` on a bright scene,
    // where a new timestamp arrives nearly every vsync — and plainly visible the moment the sensor
    // drops to 30 fps in low light on a 90 or 120 Hz panel. The `||` can only ever add a presented
    // frame, never remove one.
    val frameRateGate = remember { FrameRateGate() }
    val sceneInvalidator = remember { RenderInvalidator() }
    DisposableEffect(frameRateGate, sceneInvalidator, view, modelLoader, lifecycle) {
        sceneInvalidator.attach(frameRateGate, view, modelLoader)
        // A paused view is not on screen: attached anew, it has to draw again before a model
        // waits for its shader programs (#3717).
        val observer = object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) {
                sceneInvalidator.detach(frameRateGate)
                sceneInvalidator.attach(frameRateGate, view, modelLoader)
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            sceneInvalidator.detach(frameRateGate)
        }
    }
    DisposableEffect(scene, sceneInvalidator) {
        // The one link every managed node has back to its view: `Node.requestRender()` resolves
        // through `attachedScene`, so registering here is what makes every push source in
        // `sceneview` — transforms, geometry, materials, visibility — reach the AR loop too.
        SceneRenderInvalidators.register(scene, sceneInvalidator)
        // And by engine, for the one change no node announces: a geometry upload that had to
        // wait for the previous one and left from a Filament callback (#4365). Without it that
        // upload is only drawn with the next camera image.
        EngineRenderInvalidators.register(engine, sceneInvalidator)
        onDispose {
            EngineRenderInvalidators.unregister(engine, sceneInvalidator)
            // Only this view's entry: a SceneView may render the same scene (#3723).
            SceneRenderInvalidators.unregister(scene, sceneInvalidator)
        }
    }

    // Wire resize and surface callbacks — AR needs additional display geometry + plane renderer.
    SideEffect {
        sceneRenderer.collisionSystem = collisionSystem
        sceneRenderer.surfaceMirrorer = surfaceMirrorer
        sceneRenderer.onSurfaceReady = { arFramesOwed.set(1) }
        sceneRenderer.onSurfaceResized = { width, height ->
            cameraNode.updateProjection()
            arCore.session?.setDisplayGeometry(display.rotation, width, height)
            @Suppress("DEPRECATION")
            arPlaneRenderer.viewSize = Size(width, height)
            // A size change releases the hold so the viewport can draw at its new geometry.
            framePresentGate.onSurfaceResized(width, height)
            arFramesOwed.set(1)
        }
        sceneRenderer.onSurfaceDestroyed = {
            // No presented buffer remains to protect. The startup cover handles the next surface.
            framePresentGate.onSurfaceDestroyed()
            // Main thread (UiHelper callback). See `coverStaleImageTimestamp` above.
            coverStaleImageTimestamp.set(cameraStreamRef.get()?.boundFrameTimestamp ?: 0L)
            coverResetFirstPresentNanos.set(0L)
            presentedCameraFrameCount = 0
        }
    }

    DisposableEffect(sceneRenderer) {
        onDispose { sceneRenderer.destroy() }
    }

    // Clear the swap chain every frame (#4499), as [io.github.sceneview.SceneView] does (#2400).
    // Filament defaults to `clear = false` and counts on a skybox to repaint the background; an AR
    // view has none, and its camera quad stays hidden until the first camera image (#3373). The
    // frames owed to a new swap chain (`arFramesOwed`) were therefore presented over an uncleared
    // colour buffer — undefined memory, which a tile-based GPU (the Pixel 4a's Adreno) fills with
    // whatever it last drew: pieces of the previous screen, flashed as a mauve rectangle and a white
    // frame where the camera was about to appear. Opaque black — the camera's own "no image yet" —
    // or transparent on a translucent surface, so what is composed beneath shows through.
    LaunchedEffect(renderer, isOpaque) {
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, if (isOpaque) 1.0 else 0.0)
        }
    }

    // ── Render loop ───────────────────────────────────────────────────────────────────────────────

    arCore.onSessionClosing = {
        try {
            releaseSessionNodes(scopeChildNodes.toList())
        } finally {
            cameraNode.resetSession()
            lastArFrameTimestamp.set(0L)
            prevTrackingFailureRef.set(null)
            arPlaneRenderer.resetSession()
        }
    }

    // The loop outlives a change of loader, camera, environment or main light. Update the camera the
    // view actually uses. The old camera or environment may already be destroyed.
    val currentModelLoader by rememberUpdatedState(modelLoader)
    val currentCameraNode by rememberUpdatedState(cameraNode)
    val currentEnvironment by rememberUpdatedState(environment)
    val currentMainLightNode by rememberUpdatedState(mainLightNode)
    val currentBaselineColorRef by rememberUpdatedState(baselineMainLightColorRef)
    val currentBaselineIntensityRef by rememberUpdatedState(baselineMainLightIntensityRef)
    LaunchedEffect(engine, renderer, view, scene, cameraStream) {
        val destroyQueue = EngineDestroyQueue.of(engine)
        // Previous frame time for the node-edit coast's time step; 0 = none yet (or paused).
        var lastFrameTimeNanos = 0L
        while (true) {
            // Paused: park until ON_RESUME, then render on the very next vsync. Never poll here —
            // a 16 ms poll kept the main thread waking ~60x/s in the background (#5330).
            if (awaitHostResumed(isResumed)) lastFrameTimeNanos = 0L
            // With no swap chain renderFrame skips even session.update(). Only destroys need ticks.
            if (!sceneRenderer.isAttached && destroyQueue.size == 0) {
                snapshotFlow { sceneRenderer.isAttached || destroyQueue.size > 0 }.first { it }
                lastFrameTimeNanos = 0L
                continue // The host may have paused while we waited.
            }
            withFrameNanos { frameTimeNanos ->
                // A lifecycle pause can arrive between queuing this vsync and running it.
                if (!isResumed.value) return@withFrameNanos
                var hasNewArFrame = false
                var sceneChanged = false
                val presented = sceneRenderer.renderFrame(
                    frameTimeNanos,
                    // Evaluated after the update block below, so `hasNewArFrame` and
                    // `sceneChanged` reflect the `session.update()` and the node ticks that
                    // just ran. While resumed, this gates the GPU submit only.
                    shouldPresent = {
                        val session = arCore.session
                        val stream = cameraStreamRef.get()
                        framePresentGate.shouldPresent(
                            sessionIsClosed = session?.isClosed,
                            hostIsResumed = isResumed.value,
                            cameraInUseByAnotherSession = arCore.isCameraInUseByAnotherSession,
                            hasCameraStream = stream != null,
                            boundCameraTimestamp = stream?.boundFrameTimestamp ?: 0L,
                            hasNewArFrame = hasNewArFrame,
                            sceneChanged = sceneChanged,
                            framesOwed = arFramesOwed.get(),
                        )
                    }
                ) {
                    view.isFrontFaceWindingInverted = isFrontFaceWindingInvertedRef.get()

                    val childNodes = childNodesRef.get()
                    // Use only this tick's frame; never retain it across Session.update() calls.
                    var arFrame: Frame? = null

                    // AR frame update — feed ARCore data into camera, lights, planes.
                    arCore.session?.let { session ->
                        try {
                            arCore.updateSessionOrNull {
                                beforeARSessionUpdate(sessionProbeRef.get())
                            }?.let { frame ->
                                hasNewArFrame =
                                    lastArFrameTimestamp.getAndSet(frame.timestamp) != frame.timestamp
                                val trackingFailureReason = readTrackingFailureReason(
                                    trackingStateLog, session, frame, frameTimeNanos
                                )
                                onARFrame(
                                    engine = engine,
                                    scene = scene,
                                    view = view,
                                    cameraNode = currentCameraNode,
                                    cameraStream = cameraStreamRef.get(),
                                    lightEstimator = lightEstimator,
                                    mainLightNode = currentMainLightNode,
                                    environment = currentEnvironment,
                                    arPlaneRenderer = arPlaneRenderer,
                                    childNodes = childNodes,
                                    baselineMainLightColorRef = currentBaselineColorRef,
                                    baselineMainLightIntensityRef = currentBaselineIntensityRef,
                                    builtIndirectLightRef = builtIndirectLightRef,
                                    emissiveFollowsLightEstimate =
                                        emissiveFollowsLightEstimateRef.get(),
                                    emissiveScaledRef = emissiveScaledRef,
                                    session = session,
                                    frame = frame
                                )
                                arFrame = frame
                                // Only now: a scene update that throws skips the host for this frame.
                                dispatchHostFrameCallbacks(
                                    newTrackingFailure = trackingFailureReason
                                        .takeIf { it != TrackingFailureReason.NONE },
                                    prevTrackingFailureRef = prevTrackingFailureRef,
                                    onTrackingFailureChanged = {
                                        onTrackingFailureChangedRef.get()?.invoke(it)
                                    },
                                    onSessionUpdated = {
                                        onSessionUpdatedRef.get()?.invoke(session, frame)
                                    },
                                    onThrow = { name, exception ->
                                        android.util.Log.e("SceneView", "$name threw", exception)
                                    }
                                )
                                sessionProbeRef.get()?.let { probe ->
                                    try {
                                        probe.onSessionFrame(session, frame, childNodes)
                                    } catch (e: Exception) {
                                        android.util.Log.e("SceneView", "ARSessionProbe threw", e)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e(
                                "SceneView",
                                "ARCore session update failed",
                                e
                            )
                        }
                    }

                    // Recheck after update: a fatal failure may have just closed the session.
                    if (!canTickARScene(arCore.session?.isClosed)) return@renderFrame

                    // Before any node's onFrame, as in SceneView: animator commits then reindex
                    // nothing under the nodes' cached transform handles.
                    engine.sortTransformsIfUnsorted()
                    currentModelLoader.updateLoad()
                    frameDispatch.dispatch(childNodes, frameTimeNanos)

                    // A drag / twist / pinch of an AR object still coasting after release: one
                    // step, capped like SceneView's so a stalled frame never jumps the object.
                    val inertiaDelta = if (lastFrameTimeNanos == 0L) {
                        NOMINAL_INERTIA_FRAME_SECONDS
                    } else {
                        ((frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f)
                            .coerceIn(0f, MAX_INERTIA_FRAME_SECONDS)
                    }
                    lastFrameTimeNanos = frameTimeNanos
                    gestureDetector.advanceInertia(inertiaDelta)

                    // Custom placement can move in the host callback, node ticks (including smooth
                    // transforms), or gesture inertia. Sample contacts only after all of them.
                    arFrame?.let { frame ->
                        groundContactUpdate.update {
                            cameraStreamRef.get()?.updateGroundContact(frame)
                        }
                    }

                    // Last, so the node ticks above are already accounted for: a glTF animation
                    // advanced this tick reports `isFrameActive` and keeps the budget topped up.
                    sceneChanged = frameRateGate.shouldRender(
                        frameTimeNanos = frameTimeNanos,
                        active = frameActivity.hasActiveNode ||
                                gestureDetector.isCoasting ||
                                // Not `progress < 1f`: a loader that was never asked for an async
                                // load reports 0, which reads as "loading" forever — see
                                // [io.github.sceneview.loaders.ModelLoader.isLoading].
                                currentModelLoader.isLoading
                    )
                }

                // Pay the surface's debt down only on a submitted frame —
                // `Renderer.beginFrame` can refuse one for pacing, and settling on the attempt
                // would leave a new swap chain blank.
                val boundTimestamp = cameraStreamRef.get()?.boundFrameTimestamp ?: 0L
                presentedCameraFrameCount = presentedCameraFrames(
                    count = presentedCameraFrameCount,
                    hasCameraImage = freshCameraImage(
                        boundTimestamp = boundTimestamp,
                        staleTimestamp = coverStaleImageTimestamp.get(),
                    ),
                    submitted = presented,
                )
                if (presented) {
                    framePresentGate.onPresented(boundTimestamp)
                    frameRateGate.didRender(frameTimeNanos)
                    if (arFramesOwed.get() > 0) {
                        arFramesOwed.decrementAndGet()
                    }
                    coverResetFirstPresentNanos.compareAndSet(0L, frameTimeNanos)
                }
                // A reset cover must not wait forever for an image that is not coming.
                if (cameraCoverVisible(presentedCameraFrameCount) &&
                    staleCameraCoverExpired(
                        boundTimestamp = boundTimestamp,
                        staleTimestamp = coverStaleImageTimestamp.get(),
                        framesOwed = arFramesOwed.get(),
                        firstPresentNanos = coverResetFirstPresentNanos.get(),
                        frameTimeNanos = frameTimeNanos,
                        // Read lazily: one JNI call, only once the other conditions hold. Never
                        // on a closed session (#4026): a host may have closed it itself, and
                        // the getter would then run on freed native memory.
                        playbackFinished = {
                            val session = arCore.session
                            session != null && readUnlessClosed(session.isClosed, false) {
                                session.playbackStatus == PlaybackStatus.FINISHED
                            }
                        },
                    )
                ) {
                    presentedCameraFrameCount = CAMERA_COVER_REVEAL_FRAMES
                }
            }
        }
    }

    // ── Surface view ──────────────────────────────────────────────────────────────────────────────

    // The caller's `modifier` sizes this Box; the surface fills it exactly as it used to fill
    // the bare AndroidView, and the permission overlay (#3308) can sit on top of it.
    //
    // An opaque view stands on black (#4499): a SurfaceView draws nothing in the window until its
    // surface exists, so for the first frames the window background showed through instead — a
    // white screen in light theme on the 3D Scan live view. Once the surface is up, the SurfaceView
    // punches its hole through this ground; a translucent view keeps whatever is composed beneath.
    Box(modifier = if (isOpaque) modifier.background(Color.Black) else modifier) {
        // The factory attaches one renderer. Keep the models outside its lifetime.
        key(sceneRenderer) {
            when (surfaceType) {
                // Clipped as in SceneView: up to Android 11, the hole of a SurfaceView would erase all
                // that the app drew before the scene.
                SurfaceType.Surface -> AndroidView(
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                    factory = { ctx ->
                        SurfaceView(ctx).also { sv ->
                            sceneRenderer.attachToSurfaceView(sv, isOpaque, ctx, display, touchDispatcher)
                        }
                    },
                    update = {}
                )

                SurfaceType.TextureSurface -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        TextureView(ctx).also { tv ->
                            sceneRenderer.attachToTextureView(tv, isOpaque, ctx, display, touchDispatcher)
                        }
                    },
                    update = {}
                )
            }
        }

        // ── DSL content ───────────────────────────────────────────────────────────────────────────────

        // Keep this after the session-closing `DisposableEffect(lifecycle)` above: Compose forgets the
        // content first, so its disposals still see an open session. `Compat2xARChildNodes` releases
        // the 2.x `childNodes` anchors there; composed earlier, they would be detached through a closed
        // session (#5216, crash class of #4026).
        ProvideViewNodeHost(
            viewNodeWindowManager, lifecycle, cameraNode,
            trackedSession = { cameraNode.trackedSession },
        ) {
            if (content == null) return@ProvideViewNodeHost
            val scope = remember(engine, modelLoader, materialLoader, environmentLoader, nodeManager) {
                ARSceneScope(
                    engine = engine,
                    modelLoader = modelLoader,
                    materialLoader = materialLoader,
                    environmentLoader = environmentLoader,
                    _nodes = scopeChildNodes,
                    // Synchronous detach — see ARSceneScope KDoc on `nodeRemover`.
                    nodeRemover = nodeManager::removeNode,
                    groundContacts = groundContacts,
                )
            }
            Box(Modifier.matchParentSize()) {
                ProvideSceneStats(frameRateGate, frameActivity) {
                    sceneRenderer.ProvideSceneAudio(cameraNode, lifecycle) {
                        sceneRenderer.ProvideHotspots { scope.content() }
                    }
                }
            }
        }

        // Compose draws above either surface type. Leave translucent/custom-background views
        // alone; permission and availability overlays below must remain above this cover.
        if (isOpaque && cameraStream != null && cameraCoverVisible(presentedCameraFrameCount)) {
            Box(Modifier.fillMaxSize().background(CameraStartupCoverColor))
        }

        val denial = cameraPermissionState
        if (denial != null && cameraPermissionOverlay != null) cameraPermissionOverlay(denial)

        // The camera permission card wins when both apply: granting the camera is the first
        // step, and stacking two explanations over the scene helps nobody (#3374).
        val availability = arCoreAvailability
        if (denial == null && availability != null && arCoreAvailabilityOverlay != null) {
            val state = remember(availability, permissionHandler) {
                ARCoreAvailabilityState(
                    availability = availability,
                    retry = { arCore.retryARCoreAvailability(permissionHandler) },
                )
            }
            arCoreAvailabilityOverlay(state)
        }
        if (denial == null && availability == null) {
            ARCameraInUseOverlay(arCore.isCameraInUseByAnotherSession)
        }
    }
}

/**
 * The latest [value], for code that outlives a composition. Unlike `rememberUpdatedState`, it changes
 * once the composition is applied, after its `DisposableEffect`s.
 */
@Composable
private fun <T> rememberLatest(value: T): AtomicReference<T> {
    val latest = remember { AtomicReference(value) }
    SideEffect { latest.set(value) }
    return latest
}

/**
 * Applies a changed session mode to the running session.
 *
 * The first [value] is left alone: the session was created with it, and `sessionConfiguration` may
 * have overridden it since.
 *
 * ARCore refuses some modes on a session that runs: geospatial with only approximate location, image
 * stabilization on a phone without it, faces on the back camera. An exception thrown in a
 * `LaunchedEffect` ends the app: [configureOrKeep] logs it with [name], and the session goes on.
 */
@Composable
private fun <T> SessionModeEffect(
    arCore: ARCore,
    name: String,
    value: T,
    get: (Config) -> T,
    set: (Config, T) -> Unit
) {
    val gate = remember { ChangeGate(value) }
    LaunchedEffect(value) {
        if (!gate.shouldApply(value)) return@LaunchedEffect
        val session = arCore.session ?: return@LaunchedEffect
        if (get(session.config) != value) session.configureOrKeep("$name = $value") { config -> set(config, value) }
    }
}

// ── AR frame update helpers ───────────────────────────────────────────────────────────────────────

/** Time step of the first node-edit coast frame after a start or a resume (one 60 Hz frame). */
private const val NOMINAL_INERTIA_FRAME_SECONDS = 1f / 60f

/**
 * `surface-container`, dark-scheme value (`DESIGN.md`), in both themes: the cover stands in for
 * the camera image, and the coaching scrim and its dark-scheme accents ([CoachColors]) sit on it.
 */
internal val CameraStartupCoverColor = Color(0xFF1D2026)

/** Largest step one frame advances a node-edit coast by — a stall resumes, it never jumps. */
private const val MAX_INERTIA_FRAME_SECONDS = 0.05f

private fun onARFrame(
    engine: Engine,
    scene: Scene,
    view: View,
    cameraNode: ARCameraNode,
    cameraStream: ARCameraStream?,
    lightEstimator: LightEstimator,
    mainLightNode: LightNode?,
    environment: Environment,
    arPlaneRenderer: PlaneRenderer,
    childNodes: List<Node>,
    baselineMainLightColorRef: AtomicReference<io.github.sceneview.math.Color?>,
    baselineMainLightIntensityRef: AtomicReference<Float?>,
    builtIndirectLightRef: AtomicReference<IndirectLight?>,
    emissiveFollowsLightEstimate: Boolean,
    emissiveScaledRef: AtomicBoolean,
    session: Session,
    frame: Frame
) {
    cameraStream?.update(session, frame)
    cameraNode.update(session, frame)

    // The option was turned off after it scaled a glow: put every authored glow back, once.
    if (!emissiveFollowsLightEstimate && emissiveScaledRef.getAndSet(false)) {
        EmissiveScale.apply(childNodes, 1f)
    }

    lightEstimator.update(session, frame, cameraNode.camera)?.let { estimation ->
        // Emissive is added after lighting: scale it with the room, as the lights below are.
        // Nodes already at this scale are skipped, so a steady room costs no call.
        if (emissiveFollowsLightEstimate) {
            estimation.emissiveScale?.let { scale ->
                EmissiveScale.apply(childNodes, scale)
                emissiveScaledRef.set(true)
            }
        }
        mainLightNode?.let { light ->
            val baselineColor = baselineMainLightColorRef.get()
                ?: light.color.also { baselineMainLightColorRef.set(it) }
            val baselineIntensity = baselineMainLightIntensityRef.get()
                ?: light.intensity.also { baselineMainLightIntensityRef.set(it) }
            estimation.mainLightColor?.let { light.color = baselineColor * it }
            estimation.mainLightIntensity?.let { light.intensity = baselineIntensity * it }
            estimation.mainLightDirection?.let { light.lightDirection = it }
        }
        // #1756: only rebuild the per-frame IBL when the estimator actually
        // surfaced new data this frame. `LightEstimator.update()` already
        // returns `null` when ARCore's `LightEstimate.timestamp` hasn't
        // advanced, so we're inside the `?.let { estimation ->` block —
        // therefore the estimation IS fresh. The pure decision logic for
        // "which texture/SH source do we use" is centralised in
        // [pickIndirectLightSources] so it can be exercised without a
        // Filament engine (see `IndirectLightRebuildDecisionTest`).
        //
        // #1611: skip the rebuild entirely when the resulting IBL would be
        // incomplete — i.e. either irradiance or reflections cannot be sourced
        // from estimation AND a baseline fallback is not available. Baseline
        // KTX1-loaded IBLs typically expose SH coefficients via the native
        // handle (no `getIrradianceTexture()`) so the legacy fallback
        // `baseline.irradianceTexture` returned null on them — and the rebuilt
        // IBL ended up with an explicit empty irradiance source, which
        // Filament treats as "no diffuse IBL". The visible symptom on Pixel 9
        // was placed PBR models rendering as flat-black silhouettes during
        // every transient frame where ARCore surfaced reflections only or
        // irradiance only. The new gate keeps `scene.indirectLight` on the
        // last good build (which falls back to `environment.indirectLight`
        // until the first FULL estimate lands), so partial estimations no
        // longer collapse the scene to black.
        val indirectLight = environment.indirectLight
        if (shouldRebuildIndirectLight(estimation, indirectLight)) {
            val sources = pickIndirectLightSources(estimation, indirectLight)
            val newIbl = IndirectLight.Builder().apply {
                if (sources.useEstimationIrradiance) {
                    estimation.irradiance?.let { irradiance(3, it) }
                } else {
                    indirectLight?.irradianceTexture?.let { irradiance(it) }
                }
                if (sources.useEstimationReflections) {
                    estimation.reflections?.let { reflections(it) }
                } else {
                    indirectLight?.reflectionsTexture?.let { reflections(it) }
                }
                indirectLight?.intensity?.let { intensity(it) }
                indirectLight?.getRotation(null)?.let { rotation(it) }
            }.build(engine)
            // A probe overrides the entire estimated IBL. Keep estimates current behind it,
            // so leaving its zone immediately restores the latest one (#4939).
            scene.setEnvironmentLight(newIbl)
            builtIndirectLightRef.getAndSet(newIbl)?.let { engine.safeDestroyIndirectLight(it) }
        }
    }

    arPlaneRenderer.update(session, frame)

    val (updatedTrackables, updatedAnchors) = buildFrameUpdatedSets(frame, childNodes)

    // One pass and no intermediate list: this runs on every frame.
    for (n in childNodes) when (n) {
        is PoseNode -> {
            // Taken back after the update: a node never holds a JNI-backed collection across frames.
            n.frameUpdatedTrackables = updatedTrackables
            n.frameUpdatedAnchors = updatedAnchors
            n.update(session, frame)
            n.frameUpdatedTrackables = null
            n.frameUpdatedAnchors = null
        }
        is DepthMeshNode -> n.update(session, frame)
        is PointCloudNode -> n.update(session, frame)
    }
}

/**
 * Reads the camera's tracking state **once** for the frame — for the tracking log and for the
 * host's callbacks alike — and returns why the camera is not tracking, `NONE` when it is.
 *
 * ARCore documents the failure reason as `NONE` whenever the camera tracks, so it is not asked then.
 * The log is one line per transition, repeated every ten seconds while the camera is not tracking,
 * never one per frame — see [ARTrackingStateLog].
 *
 * Not skipped on a vsync that brings no new camera image: the values are read for the host's
 * callbacks anyway, and a session that stops delivering images is one the repeat has to report.
 *
 * @param nowNanos the render loop's frame time, a monotonic clock.
 */
private fun readTrackingFailureReason(
    log: ARTrackingStateLog,
    session: Session,
    frame: Frame,
    nowNanos: Long
): TrackingFailureReason {
    val camera = frame.camera
    val state = camera.trackingState
    val reason = if (state == TrackingState.TRACKING) {
        TrackingFailureReason.NONE
    } else {
        camera.trackingFailureReason
    }
    log.transition(state, reason, nowNanos, System.identityHashCode(session))
        ?.let { android.util.Log.i("SceneView", it) }
    return reason
}

/**
 * What changed this frame, as sets: `(updatedTrackables, updatedAnchors)`.
 *
 * Asked once and handed to every [PoseNode]: N nodes cost at most two JNI calls and one hash lookup
 * each, instead of one JNI list and one linear scan per node. A set is `null` when no node in
 * [childNodes] needs it; a node that finds `null` asks ARCore itself.
 */
private fun buildFrameUpdatedSets(
    frame: Frame,
    childNodes: List<Node>
): Pair<Set<Trackable>?, Set<Anchor>?> {
    var updatedTrackables: Set<Trackable>? = null
    var updatedAnchors: Set<Anchor>? = null
    for (n in childNodes) {
        when (n) {
            is AnchorNode ->
                if (updatedAnchors == null) updatedAnchors = frame.updatedAnchors.toHashSet()
            is TrackableNode<*> ->
                if (updatedTrackables == null) {
                    updatedTrackables = frame.getUpdatedTrackables(Trackable::class.java).toHashSet()
                }
        }
        // Early-out once both sets are built — no need to keep scanning.
        if (updatedTrackables != null && updatedAnchors != null) break
    }
    return updatedTrackables to updatedAnchors
}

/**
 * Pure decision-logic helper for the per-frame `IndirectLight` rebuild (#1756).
 *
 * Given a fresh [LightEstimator.Estimation] and the environment's base
 * [IndirectLight] (may be null), picks whether each IBL source — irradiance and
 * reflections — should come from the live ARCore estimate or fall back to the
 * baked environment baseline.
 *
 * Extracted out of `onARFrame` so the (otherwise Filament-laden) rebuild block
 * has a pure-Kotlin core that can be exercised under JVM unit tests — see
 * `IndirectLightRebuildDecisionTest`. The actual Filament `IndirectLight.Builder`
 * call still lives in `onARFrame` because the builder needs a live engine.
 *
 * Rules:
 *  - **Irradiance**: use the estimation's spherical-harmonics coefficients if
 *    present; otherwise fall back to the base IBL's irradiance texture.
 *  - **Reflections**: use the estimation's cubemap if present; otherwise fall
 *    back to the base IBL's reflections texture.
 *
 * @param estimation the current frame's estimate (never null inside the
 *   rebuild path — `LightEstimator.update` already returned non-null).
 * @param baseIndirectLight the environment's static IBL or null.
 * @return [IndirectLightSources] flagging which source to use per channel.
 */
internal fun pickIndirectLightSources(
    estimation: LightEstimator.Estimation,
    baseIndirectLight: IndirectLight?
): IndirectLightSources {
    val hasIrradiance = estimation.irradiance != null
    val hasReflections = estimation.reflections != null
    return IndirectLightSources(
        useEstimationIrradiance = hasIrradiance,
        useEstimationReflections = hasReflections,
        hasBaseIndirectLight = baseIndirectLight != null
    )
}

/**
 * Returns `true` when the per-frame `IndirectLight` rebuild has enough source
 * data to produce a visually complete IBL (#1611).
 *
 * The rebuild path at [onARFrame] composes a new IBL from a mix of ARCore's
 * `LightEstimate` (irradiance SH + reflections cubemap) and the environment's
 * baseline `IndirectLight`. When neither side provides usable data for one of
 * the two channels, the resulting IBL has an empty source for that channel,
 * which Filament renders as "no IBL contribution" — diffuse base color goes
 * black on PBR materials and the placed model reads as a flat silhouette
 * against the camera feed.
 *
 * Skip the rebuild instead. `scene.indirectLight` then keeps whatever the
 * last good rebuild produced (or the environment baseline, set once per
 * `environment` change inside [ARSceneView]). The next ARCore estimate that
 * brings either channel back to a workable state triggers a fresh, complete
 * rebuild.
 *
 * Specifically:
 *  - **Irradiance is sourceable** when the estimation has SH coefficients, OR
 *    the baseline exposes an `irradianceTexture`. KTX1-loaded IBLs typically
 *    expose SH via the native handle (no `irradianceTexture`), so this gates
 *    fallback only on data Filament can actually consume.
 *  - **Reflections is sourceable** when the estimation has a freshly-uploaded
 *    cubemap, OR the baseline exposes a `reflectionsTexture` (the KTX1
 *    cubemap mip chain, present in the default `rememberAREnvironment`).
 *
 * Pure decision logic; extracted out of [onARFrame] so the rule can be pinned
 * by `IndirectLightRebuildDecisionTest` without spinning up an engine. The
 * texture nullity check requires a real `IndirectLight`, so the JVM matrix
 * exercises the "no base IBL" path only — the "base IBL with one texture"
 * branches are pinned by an instrumented test on a live engine.
 *
 * @param estimation the current frame's estimate (must be non-null — caller
 *   already entered the `?.let { estimation ->` block).
 * @param baseIndirectLight the environment's baseline IBL, may be null.
 * @return `true` if a rebuild would produce a complete IBL.
 */
internal fun shouldRebuildIndirectLight(
    estimation: LightEstimator.Estimation,
    baseIndirectLight: IndirectLight?
): Boolean {
    val irradianceAvailable = estimation.irradiance != null ||
        baseIndirectLight?.irradianceTexture != null
    val reflectionsAvailable = estimation.reflections != null ||
        baseIndirectLight?.reflectionsTexture != null
    // Require at least one fresh estimation channel — otherwise rebuilding
    // simply duplicates the baseline, wasting an `IndirectLight.Builder.build()`
    // call per frame plus the destroy on the next update.
    val anyFresh = estimation.irradiance != null || estimation.reflections != null
    return anyFresh && irradianceAvailable && reflectionsAvailable
}

/**
 * Decision record returned by [pickIndirectLightSources] (#1756).
 *
 * Plain data so unit tests can assert exact flag values without spinning up a
 * Filament engine. [hasBaseIndirectLight] mirrors the env-IBL presence so the
 * test can pin the precedence rules (estimation > base > unset).
 */
internal data class IndirectLightSources(
    val useEstimationIrradiance: Boolean,
    val useEstimationReflections: Boolean,
    val hasBaseIndirectLight: Boolean
)

// ── Camera config selection ─────────────────────────────────────────────────────────────────────

/**
 * Picks the highest-resolution BACK-facing, 30 FPS [CameraConfig] the [session] exposes.
 *
 * This is the default value of [ARSceneView]'s `sessionCameraConfig`. ARCore's stock default
 * camera config is the **lowest** CPU-image resolution the device supports (often 640×480 on
 * Pixel-class devices): fine for the tracking pipeline, but [ARRecorder] writes the CPU image stream
 * into the MP4, so recordings would be capped at 640×480 whatever the physical camera.
 *
 * Falls back to the session's current [CameraConfig][Session.getCameraConfig] when ARCore
 * exposes no matching config (degenerate device) or when [Session.getSupportedCameraConfigs]
 * throws — the call must never crash session creation.
 *
 * @param session The ARCore [Session] being configured.
 * @return The chosen [CameraConfig]; never throws.
 */
fun highestResolutionCameraConfig(session: Session): CameraConfig = largestCameraConfig(session) {
    setFacingDirection(CameraConfig.FacingDirection.BACK)
    setTargetFps(EnumSet.of(CameraConfig.TargetFps.TARGET_FPS_30))
}

/**
 * Picks a FRONT-facing [CameraConfig] for the [session].
 *
 * **Required for Augmented Faces.** Passing `Session.Feature.FRONT_CAMERA` to the ARCore
 * [Session] constructor only makes the front camera *eligible* — it does NOT switch the camera.
 * ARCore keeps the session on its default BACK config until [Session.setCameraConfig] is called
 * with a config whose [CameraConfig.getFacingDirection] is
 * [FRONT][CameraConfig.FacingDirection.FRONT]. [ARSceneView]'s default `sessionCameraConfig` is
 * [highestResolutionCameraConfig], which is **BACK-facing** — so an Augmented Faces scene that
 * only sets `sessionFeatures = setOf(Session.Feature.FRONT_CAMERA)` ends up running the back
 * camera, `AugmentedFaceMode.MESH3D` produces no trackables, and no face mesh ever appears.
 *
 * Pass this helper as `sessionCameraConfig` whenever the session enables the front camera:
 *
 * ```kotlin
 * ARSceneView(
 *     sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
 *     sessionCameraConfig = ::frontCameraConfig,
 *     sessionConfiguration = { _, config ->
 *         config.augmentedFaceMode = Config.AugmentedFaceMode.MESH3D
 *     },
 * )
 * ```
 *
 * Falls back to the session's current [CameraConfig][Session.getCameraConfig] when ARCore
 * exposes no FRONT-facing config (e.g. a device without a front camera) or when
 * [Session.getSupportedCameraConfigs] throws — the call must never crash session creation.
 *
 * @param session The ARCore [Session] being configured. Must have been created with
 *                [Session.Feature.FRONT_CAMERA] for a FRONT config to be available.
 * @return The chosen FRONT-facing [CameraConfig]; never throws.
 */
fun frontCameraConfig(session: Session): CameraConfig = largestCameraConfig(session) {
    setFacingDirection(CameraConfig.FacingDirection.FRONT)
}

private inline fun largestCameraConfig(
    session: Session,
    filter: CameraConfigFilter.() -> Unit
): CameraConfig = runCatching {
    session.getSupportedCameraConfigs(CameraConfigFilter(session).apply(filter))
        .maxByOrNull { it.imagePixels }
}.getOrNull() ?: session.cameraConfig

// ── Remember helpers ──────────────────────────────────────────────────────────────────────────────

/**
 * Creates and remembers an [ARCameraNode] configured for AR rendering.
 *
 * Unlike the standard [rememberCameraNode], the AR camera node's transform and projection are
 * updated every frame by ARCore to match the physical device camera. ARCore's light estimate
 * drives the lights. Use `objectExposure` on [ARSceneView] to adjust the lit objects in stops.
 *
 * Pass this to `ARSceneView(cameraNode = ...)` — it should not be used with a plain `SceneView`.
 *
 * @param engine  The Filament [Engine] that owns the camera.
 * @param creator Factory for the AR camera node.
 * @return An [ARCameraNode] destroyed on disposal.
 */
@Composable
fun rememberARCameraNode(
    engine: Engine,
    creator: () -> ARCameraNode = {
        createARCameraNode(engine)
    }
) = rememberNode(creator)

/**
 * Creates and remembers an [ARCameraStream] for rendering the device camera feed.
 *
 * The camera stream owns the OpenGL external texture that receives frames from ARCore, and
 * the Filament renderable that draws that texture as the scene background. It also provides
 * depth occlusion when depth mode is enabled.
 *
 * Pass the result to `ARSceneView(cameraStream = ...)`. Without a camera stream the AR background
 * will be black instead of showing the live camera image.
 *
 * @param materialLoader The [MaterialLoader] used to create the camera background material.
 * @param creator        Factory for the camera stream.
 * @return An [ARCameraStream] destroyed on disposal.
 */
@Composable
fun rememberARCameraStream(
    materialLoader: MaterialLoader,
    creator: () -> ARCameraStream = {
        createARCameraStream(materialLoader)
    }
) = remember(materialLoader) { creator() }.also { cameraStream ->
    DisposableEffect(cameraStream) {
        onDispose {
            cameraStream.destroy()
        }
    }
}

/**
 * Creates and remembers an AR-optimised [Environment] with the bundled neutral IBL baseline.
 *
 * Loads `assets/environments/neutral/neutral_ibl.ktx` so PBR materials have something
 * sensible to reflect in the first frames before ARCore's `ENVIRONMENTAL_HDR` light
 * estimate stabilises (#1063). ARCore replaces the IBL each frame in [ARSceneView]'s update
 * loop once the estimate is available; without this baseline metals show up jet-black
 * until ARCore has had a few frames of camera motion to learn the environment.
 *
 * The environment also has no skybox (transparent background so the camera feed shows
 * through).
 *
 * @param engine The Filament [Engine] that owns the IBL texture.
 * @param apply  Optional configuration block applied after creation.
 * @return An [Environment] destroyed on disposal.
 */
@Composable
fun rememberAREnvironment(
    engine: Engine,
    apply: Environment.() -> Unit = {}
): Environment {
    val context = LocalContext.current
    // Read the bundled neutral IBL. `runCatching` so a missing asset (only possible
    // if the consumer drops the `sceneview` AAR's assets) downgrades to no-IBL
    // behaviour instead of crashing — same behaviour as the pre-#1063 path.
    val iblBuffer = remember(context) {
        runCatching {
            context.assets.readBuffer("environments/neutral/neutral_ibl.ktx")
        }.getOrNull()
    }
    val environment = remember(engine, iblBuffer) {
        createAREnvironment(engine, iblBuffer).apply(apply)
    }
    DisposableEffect(environment) {
        onDispose { engine.safeDestroyEnvironment(environment) }
    }
    return environment
}

/**
 * Placeholder displayed when [ARSceneView] is composed inside Android Studio's `@Preview`
 * panel (i.e. `LocalInspectionMode.current == true`).
 *
 * ARCore + Filament are JNI-only and can't run in AS LayoutLib, so the preview pane shows
 * an informative gradient panel pointing the developer at Live Edit on a connected device
 * for the real AR session. Same rationale as the 3D-only `ScenePreview` in `SceneView.kt`.
 */
@Composable
private fun ARScenePreview(modifier: Modifier) {
    Box(
        modifier = modifier
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color(0xFF1E3A8A), // blue-900
                        androidx.compose.ui.graphics.Color(0xFF0F172A), // slate-900
                    ),
                ),
            ),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            androidx.compose.foundation.text.BasicText(
                text = "📷  ARSceneView preview",
                style = androidx.compose.ui.text.TextStyle(
                    color = androidx.compose.ui.graphics.Color(0xFFDBEAFE),
                    fontSize = 16.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
            )
            androidx.compose.foundation.text.BasicText(
                text = "AR rendering needs ARCore + Filament JNI, neither loaded by AS LayoutLib.\n" +
                    "Use Android Studio Live Edit on an ARCore-supported device for the live session.",
                style = androidx.compose.ui.text.TextStyle(
                    color = androidx.compose.ui.graphics.Color(0xFF93C5FD),
                    fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 16.sp,
                ),
            )
        }
    }
}

/**
 * @deprecated Use [ARSceneView] instead. This function is a direct alias provided for backward
 * compatibility with code written against earlier SceneView versions. It shares ARSceneView's
 * adaptive plane-depth default. With no [sessionConfiguration], supported devices request
 * `AUTOMATIC` once [planeRenderer] and [planeDepthOcclusion] are enabled. A callback starts
 * with `DISABLED` and can opt into depth explicitly.
 */
@Deprecated("Use ARSceneView instead", ReplaceWith("ARSceneView(modifier = modifier, surfaceType = surfaceType, engine = engine, modelLoader = modelLoader, materialLoader = materialLoader, environmentLoader = environmentLoader, sessionFeatures = sessionFeatures, playbackDataset = playbackDataset, sessionCameraConfig = sessionCameraConfig, flashMode = flashMode, sessionConfiguration = sessionConfiguration, planeRenderer = planeRenderer, cameraStream = cameraStream, view = view, isOpaque = isOpaque, renderer = renderer, scene = scene, environment = environment, mainLightNode = mainLightNode, fillLightNode = fillLightNode, cameraNode = cameraNode, cameraExposure = cameraExposure, collisionSystem = collisionSystem, viewNodeWindowManager = viewNodeWindowManager, onSessionCreated = onSessionCreated, onSessionResumed = onSessionResumed, onSessionPaused = onSessionPaused, onSessionFailed = onSessionFailed, onPlaybackFailed = onPlaybackFailed, onSessionUpdated = onSessionUpdated, onTrackingFailureChanged = onTrackingFailureChanged, onGestureListener = onGestureListener, onTouchEvent = onTouchEvent, permissionHandler = permissionHandler, lifecycle = lifecycle, planeDepthOcclusion = planeDepthOcclusion, content = content)"))
@Suppress("DEPRECATION")
@Composable
fun ARScene(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float? = null,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    planeDepthOcclusion: Boolean = true,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) = ARSceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    sessionFeatures = sessionFeatures,
    playbackDataset = playbackDataset,
    sessionCameraConfig = sessionCameraConfig,
    flashMode = flashMode,
    sessionConfiguration = sessionConfiguration,
    planeRenderer = planeRenderer,
    planeRendererVersion = planeRendererVersion,
    cameraStream = cameraStream,
    view = view,
    isOpaque = isOpaque,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    cameraExposure = cameraExposure,
    collisionSystem = collisionSystem,
    viewNodeWindowManager = viewNodeWindowManager,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionFailed = onSessionFailed,
    onPlaybackFailed = onPlaybackFailed,
    onSessionUpdated = onSessionUpdated,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    permissionHandler = permissionHandler,
    lifecycle = lifecycle,
    planeDepthOcclusion = planeDepthOcclusion,
    content = content
)

/** Keep the pre-4.88 Compose descriptor and defaults for compiled callers. */
@Deprecated(
    "Binary-compatibility overload. Use the ARSceneView overload that takes `onTap`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList", "DEPRECATION")
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    playbackDatasetUri: android.net.Uri? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    sceneUnderstanding: SceneUnderstanding? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    emissiveFollowsLightEstimate: Boolean = true,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = {
        ARCameraPermissionOverlay(it)
    },
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = {
        ARCoreAvailabilityOverlay(it)
    },
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,
    planeDepthOcclusion: Boolean = true,
    objectExposure: Float = 0f,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) = ARSceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    sessionFeatures = sessionFeatures,
    playbackDataset = playbackDataset,
    playbackDatasetUri = playbackDatasetUri,
    sessionCameraConfig = sessionCameraConfig,
    flashMode = flashMode,
    planeFindingMode = planeFindingMode,
    depthMode = depthMode,
    instantPlacementMode = instantPlacementMode,
    geospatialMode = geospatialMode,
    streetscapeGeometryMode = streetscapeGeometryMode,
    cloudAnchorMode = cloudAnchorMode,
    augmentedFaceMode = augmentedFaceMode,
    imageStabilizationMode = imageStabilizationMode,
    semanticMode = semanticMode,
    updateMode = updateMode,
    focusMode = focusMode,
    sessionConfiguration = sessionConfiguration,
    planeRenderer = planeRenderer,
    planeRendererVersion = planeRendererVersion,
    sceneUnderstanding = sceneUnderstanding,
    cameraStream = cameraStream,
    view = view,
    renderQuality = renderQuality,
    isOpaque = isOpaque,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    emissiveFollowsLightEstimate = emissiveFollowsLightEstimate,
    collisionSystem = collisionSystem,
    viewNodeWindowManager = viewNodeWindowManager,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionFailed = onSessionFailed,
    onSessionFailure = onSessionFailure,
    onPlaybackFailed = onPlaybackFailed,
    onConfigDowngraded = onConfigDowngraded,
    onSessionUpdated = onSessionUpdated,
    onTrackingFailureChanged = onTrackingFailureChanged,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    permissionHandler = permissionHandler,
    lifecycle = lifecycle,
    cameraPermissionOverlay = cameraPermissionOverlay,
    arCoreAvailabilityOverlay = arCoreAvailabilityOverlay,
    onARCoreAvailability = onARCoreAvailability,
    onCameraPermissionStateChanged = onCameraPermissionStateChanged,
    planeDepthOcclusion = planeDepthOcclusion,
    objectExposure = objectExposure,
    onTap = null,
    content = content,
)

/**
 * Binary-compatibility shim for the pre-`onCameraPermissionStateChanged` descriptor of
 * [ARSceneView] (v4.53). The Compose compiler puts every parameter in the JVM signature, so
 * the new callback retyped the function: this keeps a library compiled against the old
 * signature linking. It behaves as before, with no camera permission callback.
 */
@Deprecated(
    "Binary-compatibility overload. Use the ARSceneView overload that takes `onCameraPermissionStateChanged`.",
    level = DeprecationLevel.HIDDEN,
)
@Suppress("LongParameterList", "DEPRECATION")
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    playbackDatasetUri: android.net.Uri? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V1,
    sceneUnderstanding: SceneUnderstanding? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float? = null,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = {
        ARCameraPermissionOverlay(it)
    },
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = {
        ARCoreAvailabilityOverlay(it)
    },
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) = ARSceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    sessionFeatures = sessionFeatures,
    playbackDataset = playbackDataset,
    playbackDatasetUri = playbackDatasetUri,
    sessionCameraConfig = sessionCameraConfig,
    flashMode = flashMode,
    planeFindingMode = planeFindingMode,
    depthMode = depthMode,
    instantPlacementMode = instantPlacementMode,
    geospatialMode = geospatialMode,
    streetscapeGeometryMode = streetscapeGeometryMode,
    cloudAnchorMode = cloudAnchorMode,
    augmentedFaceMode = augmentedFaceMode,
    imageStabilizationMode = imageStabilizationMode,
    semanticMode = semanticMode,
    updateMode = updateMode,
    focusMode = focusMode,
    sessionConfiguration = sessionConfiguration,
    planeRenderer = planeRenderer,
    planeRendererVersion = planeRendererVersion,
    sceneUnderstanding = sceneUnderstanding,
    cameraStream = cameraStream,
    view = view,
    renderQuality = renderQuality,
    isOpaque = isOpaque,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    cameraExposure = cameraExposure,
    collisionSystem = collisionSystem,
    viewNodeWindowManager = viewNodeWindowManager,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionFailed = onSessionFailed,
    onSessionFailure = onSessionFailure,
    onPlaybackFailed = onPlaybackFailed,
    onConfigDowngraded = onConfigDowngraded,
    onSessionUpdated = onSessionUpdated,
    onTrackingFailureChanged = onTrackingFailureChanged,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    permissionHandler = permissionHandler,
    lifecycle = lifecycle,
    cameraPermissionOverlay = cameraPermissionOverlay,
    arCoreAvailabilityOverlay = arCoreAvailabilityOverlay,
    onARCoreAvailability = onARCoreAvailability,
    onCameraPermissionStateChanged = null,
    content = content,
)

/**
 * Whether the plane renderer catches the scene's cast shadows on the ARCore polygons.
 * Disabled by default: a shadow clipped by a polygon's hard edge reads as a dark patch,
 * not as the object's shadow (#5209, #5327). Apps can declare explicit shadow receivers instead.
 */
internal val LocalPlaneShadowReceiver = staticCompositionLocalOf { PlaneVisualDefaults.SHADOW_RECEIVER }

/** Temporary visibility of placement marks. The host's planeRenderer flag requests implicit depth, once. */
internal val LocalPlacementGuideVisible = compositionLocalOf { true }

private const val LEGACY_EXPOSURE =
    "cameraExposure uses Filament's absolute scale. Remove it and start with objectExposure = 0f " +
        "in stops (1f doubles exposure, -1f halves it)."

/**
 * Keeps the 4.85 JVM signature. Only explicit [cameraExposure] calls select this overload.
 * The new overload takes a Boolean in the old slot, so even a positional Float
 * still gets Filament's one-argument setter. The two scales cannot be passed together.
 */
@Deprecated(LEGACY_EXPOSURE)
@Suppress("LongParameterList", "DEPRECATION")
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    playbackDatasetUri: android.net.Uri? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    sceneUnderstanding: SceneUnderstanding? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float?,
    emissiveFollowsLightEstimate: Boolean = true,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = {
        ARCameraPermissionOverlay(it)
    },
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = {
        ARCoreAvailabilityOverlay(it)
    },
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,
    planeDepthOcclusion: Boolean = true,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) {
    if (cameraExposure != null && !LocalInspectionMode.current) {
        SideEffect { cameraNode.setExposure(cameraExposure) }
    }
    ARSceneView(
        modifier = modifier,
        surfaceType = surfaceType,
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        environmentLoader = environmentLoader,
        sessionFeatures = sessionFeatures,
        playbackDataset = playbackDataset,
        playbackDatasetUri = playbackDatasetUri,
        sessionCameraConfig = sessionCameraConfig,
        flashMode = flashMode,
        planeFindingMode = planeFindingMode,
        depthMode = depthMode,
        instantPlacementMode = instantPlacementMode,
        geospatialMode = geospatialMode,
        streetscapeGeometryMode = streetscapeGeometryMode,
        cloudAnchorMode = cloudAnchorMode,
        augmentedFaceMode = augmentedFaceMode,
        imageStabilizationMode = imageStabilizationMode,
        semanticMode = semanticMode,
        updateMode = updateMode,
        focusMode = focusMode,
        sessionConfiguration = sessionConfiguration,
        planeRenderer = planeRenderer,
        planeRendererVersion = planeRendererVersion,
        sceneUnderstanding = sceneUnderstanding,
        cameraStream = cameraStream,
        view = view,
        renderQuality = renderQuality,
        isOpaque = isOpaque,
        renderer = renderer,
        scene = scene,
        environment = environment,
        mainLightNode = mainLightNode,
        fillLightNode = fillLightNode,
        cameraNode = cameraNode,
        emissiveFollowsLightEstimate = emissiveFollowsLightEstimate,
        collisionSystem = collisionSystem,
        viewNodeWindowManager = viewNodeWindowManager,
        onSessionCreated = onSessionCreated,
        onSessionResumed = onSessionResumed,
        onSessionPaused = onSessionPaused,
        onSessionFailed = onSessionFailed,
        onSessionFailure = onSessionFailure,
        onPlaybackFailed = onPlaybackFailed,
        onConfigDowngraded = onConfigDowngraded,
        onSessionUpdated = onSessionUpdated,
        onTrackingFailureChanged = onTrackingFailureChanged,
        surfaceMirrorer = surfaceMirrorer,
        onGestureListener = onGestureListener,
        onTouchEvent = onTouchEvent,
        permissionHandler = permissionHandler,
        lifecycle = lifecycle,
        cameraPermissionOverlay = cameraPermissionOverlay,
        arCoreAvailabilityOverlay = arCoreAvailabilityOverlay,
        onARCoreAvailability = onARCoreAvailability,
        onCameraPermissionStateChanged = onCameraPermissionStateChanged,
        planeDepthOcclusion = planeDepthOcclusion,
        objectExposure = 0f,
        content = content,
    )
}

/** Keeps positional [content] calls and the 4.80 JVM signature. */
@Deprecated(LEGACY_EXPOSURE)
@Suppress("LongParameterList", "DEPRECATION")
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    playbackDatasetUri: android.net.Uri? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    sceneUnderstanding: SceneUnderstanding? = null,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float?,
    emissiveFollowsLightEstimate: Boolean = true,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = {
        ARCameraPermissionOverlay(it)
    },
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = {
        ARCoreAvailabilityOverlay(it)
    },
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) = ARSceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    sessionFeatures = sessionFeatures,
    playbackDataset = playbackDataset,
    playbackDatasetUri = playbackDatasetUri,
    sessionCameraConfig = sessionCameraConfig,
    flashMode = flashMode,
    planeFindingMode = planeFindingMode,
    depthMode = depthMode,
    instantPlacementMode = instantPlacementMode,
    geospatialMode = geospatialMode,
    streetscapeGeometryMode = streetscapeGeometryMode,
    cloudAnchorMode = cloudAnchorMode,
    augmentedFaceMode = augmentedFaceMode,
    imageStabilizationMode = imageStabilizationMode,
    semanticMode = semanticMode,
    updateMode = updateMode,
    focusMode = focusMode,
    sessionConfiguration = sessionConfiguration,
    planeRenderer = planeRenderer,
    planeRendererVersion = planeRendererVersion,
    sceneUnderstanding = sceneUnderstanding,
    cameraStream = cameraStream,
    view = view,
    renderQuality = renderQuality,
    isOpaque = isOpaque,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    cameraExposure = cameraExposure,
    emissiveFollowsLightEstimate = emissiveFollowsLightEstimate,
    collisionSystem = collisionSystem,
    viewNodeWindowManager = viewNodeWindowManager,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionFailed = onSessionFailed,
    onSessionFailure = onSessionFailure,
    onPlaybackFailed = onPlaybackFailed,
    onConfigDowngraded = onConfigDowngraded,
    onSessionUpdated = onSessionUpdated,
    onTrackingFailureChanged = onTrackingFailureChanged,
    surfaceMirrorer = surfaceMirrorer,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    permissionHandler = permissionHandler,
    lifecycle = lifecycle,
    cameraPermissionOverlay = cameraPermissionOverlay,
    arCoreAvailabilityOverlay = arCoreAvailabilityOverlay,
    onARCoreAvailability = onARCoreAvailability,
    onCameraPermissionStateChanged = onCameraPermissionStateChanged,
    content = content,
    planeDepthOcclusion = true,
)

/** Keeps the 4.80 alias callable with positional [content], including null. */
@Deprecated("Use ARSceneView instead", ReplaceWith("ARSceneView(modifier = modifier, surfaceType = surfaceType, engine = engine, modelLoader = modelLoader, materialLoader = materialLoader, environmentLoader = environmentLoader, sessionFeatures = sessionFeatures, playbackDataset = playbackDataset, sessionCameraConfig = sessionCameraConfig, flashMode = flashMode, sessionConfiguration = sessionConfiguration, planeRenderer = planeRenderer, cameraStream = cameraStream, view = view, isOpaque = isOpaque, renderer = renderer, scene = scene, environment = environment, mainLightNode = mainLightNode, fillLightNode = fillLightNode, cameraNode = cameraNode, cameraExposure = cameraExposure, collisionSystem = collisionSystem, viewNodeWindowManager = viewNodeWindowManager, onSessionCreated = onSessionCreated, onSessionResumed = onSessionResumed, onSessionPaused = onSessionPaused, onSessionFailed = onSessionFailed, onPlaybackFailed = onPlaybackFailed, onSessionUpdated = onSessionUpdated, onTrackingFailureChanged = onTrackingFailureChanged, onGestureListener = onGestureListener, onTouchEvent = onTouchEvent, permissionHandler = permissionHandler, lifecycle = lifecycle, content = content)"))
@Suppress("DEPRECATION")
@Composable
fun ARScene(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,
    flashMode: Config.FlashMode = Config.FlashMode.OFF,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    planeRenderer: Boolean = true,
    planeRendererVersion: PlaneRendererBase.Version = PlaneRendererBase.Version.V2,
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float? = null,
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = rememberActivityARPermissionHandler(),
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    content: (@Composable ARSceneScope.() -> Unit)? = null
) = ARSceneView(
    modifier = modifier,
    surfaceType = surfaceType,
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    sessionFeatures = sessionFeatures,
    playbackDataset = playbackDataset,
    sessionCameraConfig = sessionCameraConfig,
    flashMode = flashMode,
    sessionConfiguration = sessionConfiguration,
    planeRenderer = planeRenderer,
    planeRendererVersion = planeRendererVersion,
    cameraStream = cameraStream,
    view = view,
    isOpaque = isOpaque,
    renderer = renderer,
    scene = scene,
    environment = environment,
    mainLightNode = mainLightNode,
    fillLightNode = fillLightNode,
    cameraNode = cameraNode,
    cameraExposure = cameraExposure,
    collisionSystem = collisionSystem,
    viewNodeWindowManager = viewNodeWindowManager,
    onSessionCreated = onSessionCreated,
    onSessionResumed = onSessionResumed,
    onSessionPaused = onSessionPaused,
    onSessionFailed = onSessionFailed,
    onPlaybackFailed = onPlaybackFailed,
    onSessionUpdated = onSessionUpdated,
    onTrackingFailureChanged = onTrackingFailureChanged,
    onGestureListener = onGestureListener,
    onTouchEvent = onTouchEvent,
    permissionHandler = permissionHandler,
    lifecycle = lifecycle,
    content = content
)

/**
 * Applies [change] to a running session, and says whether ARCore took it.
 *
 * A mode ARCore refuses leaves the session running with the configuration it had. That is not a
 * failed session, so `onSessionFailed` is not called: the refusal is logged with [what] was asked.
 */
internal fun ARSession.configureOrKeep(what: String, change: (Config) -> Unit): Boolean =
    try {
        configure(change)
        true
    } catch (@Suppress("TooGenericExceptionCaught") refused: Exception) {
        android.util.Log.w("ARSceneView", "ARCore refused $what on the running session; it keeps its configuration", refused)
        false
    }

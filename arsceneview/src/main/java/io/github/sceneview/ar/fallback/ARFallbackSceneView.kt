package io.github.sceneview.ar.fallback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.NodeScope
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARDefaultCameraNode
import io.github.sceneview.ar.rememberAREnvironment
import io.github.sceneview.ar.rememberActivityARPermissionHandler
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import io.github.sceneview.rememberScene
import kotlin.math.PI
import kotlin.math.abs

/** Whether the camera picture is behind the model of a [ARFallbackSceneView]. */
@ExperimentalSceneViewApi
enum class ARFallbackCameraState {
    /** The camera is being asked for or opened: no picture yet. */
    Starting,

    /** The camera picture is on screen. */
    Running,

    /** The person has not allowed the camera. [ARFallbackState.requestCameraPermission] asks again. */
    PermissionDenied,

    /**
     * The camera cannot be opened for now, most often because another app holds it.
     * [ARFallbackState.retryCamera] tries again.
     */
    Unavailable,

    /**
     * There is no camera to open: the phone has no back camera, or a device policy turned the
     * camera off. Trying again changes nothing: show a plain 3D view (`SceneView`) instead.
     */
    NoCamera,
}

/**
 * What a [ARFallbackSceneView] is doing and where the model stands. Create it with
 * [rememberARFallbackState].
 *
 * The scene is measured from the person: the floor is `y = 0`, the phone stays at
 * `(0, phoneHeight, 0)` and first looks toward `-Z`. Nothing here is measured from the room.
 */
@ExperimentalSceneViewApi
@Stable
class ARFallbackState internal constructor(phoneHeight: Float) {
    /**
     * How high the phone is taken to be above the floor, in meters (0.3 to 3). It is an
     * assumption, never a measure, and it sets the model's apparent size: a phone really held at
     * 1.2 m with 1.4 m assumed shows the model about 15 % smaller than life. Lower it for a
     * person who is seated.
     */
    var phoneHeight: Float
        get() = phoneHeightState
        set(value) {
            if (value.isFinite()) phoneHeightState = value.coerceIn(0.3f, 3f)
        }
    private var phoneHeightState by mutableFloatStateOf(DEFAULT_PHONE_HEIGHT)

    init {
        this.phoneHeight = phoneHeight
    }

    /** What is followed of the phone's motion right now. It can change while the view runs. */
    var tracking: ARFallbackTracking by mutableStateOf(ARFallbackTracking.None)
        internal set

    /** Whether the camera picture is there, and why not. */
    var camera: ARFallbackCameraState by mutableStateOf(ARFallbackCameraState.Starting)
        internal set

    /**
     * Where the model stands on the floor (`y` is 0), or `null` until the view has placed it in
     * front of the person, which it does as soon as the phone's orientation is known. A touch on
     * the floor moves it, and so can you.
     */
    var position: Position? by mutableStateOf(null)

    /** The model's turn about the vertical, in degrees. A two-finger twist changes it. */
    var rotationDegrees: Float by mutableFloatStateOf(0f)

    /** The model's scale, 1 for its own size. A pinch changes it, between 0.1 and 10. */
    var scale: Float
        get() = scaleState
        set(value) {
            if (value.isFinite()) scaleState = value.coerceIn(FALLBACK_MIN_SCALE, FALLBACK_MAX_SCALE)
        }
    private var scaleState by mutableFloatStateOf(1f)

    /**
     * Puts the model back in front of the phone, at the scale it has, and makes the direction the
     * phone faces now the scene's forward again. Offer it as "Recenter": it is how a person
     * recovers after walking away or after the bearing has drifted.
     */
    fun recenter() {
        tracker?.recenter()
        position = null
    }

    /** Asks for the camera again after a refusal. Does nothing once it is allowed. */
    fun requestCameraPermission() = onRequestPermission()

    /** Opens the app's page in the system settings, where a refused camera can be allowed. */
    fun openAppSettings() = onOpenSettings()

    /** Tries to open the camera again after [ARFallbackCameraState.Unavailable]. */
    fun retryCamera() {
        cameraAttempt++
    }

    internal var tracker: ARFallbackOrientationTracker? = null
    internal var onRequestPermission: () -> Unit = {}
    internal var onOpenSettings: () -> Unit = {}
    internal var cameraAttempt by mutableStateOf(0)

    // What the last frame was drawn with, for the touches that follow it.
    internal var cameraRotation = Quaternion()
    internal var verticalFovDegrees = 60f
    internal var viewSize = IntSize.Zero

    /**
     * The point of the assumed floor under the pixel ([x], [y]) of the view, in the scene's
     * axes, or `null` above the horizon and before the first frame. What a touch handler of
     * your own needs to place or drag the model: `state.position = state.floorPointAt(x, y)`.
     */
    fun floorPointAt(x: Float, y: Float): Position? {
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        val ray = pixelRay(x, y, viewSize.width, viewSize.height, verticalFovDegrees, cameraRotation)
        return floorPoint(ray, phoneHeight)
    }

    internal fun tap(x: Float, y: Float) {
        val point = floorPointAt(x, y) ?: return
        // The way the model faces is the person's choice once it is placed: a touch moves it only.
        if (position == null) rotationDegrees = facingPhoneDegrees(point)
        position = point
    }
}

/**
 * Which touches a [ARFallbackSceneView] acts on.
 *
 * @property move  a touch on the floor places the model there, a drag slides it on the floor.
 * @property turn  a two-finger twist turns it about the vertical.
 * @property scale a pinch changes its size. Turn it off to keep the model at its real size:
 *   the preview is approximate, a pinch makes it arbitrary.
 */
@ExperimentalSceneViewApi
class ARFallbackGestures(val move: Boolean = true, val turn: Boolean = true, val scale: Boolean = true) {
    companion object {
        /** Place, drag, turn and pinch. */
        val All = ARFallbackGestures()

        /** No touch is handled: drive [ARFallbackState] yourself. */
        val None = ARFallbackGestures(move = false, turn = false, scale = false)
    }

    override fun equals(other: Any?): Boolean =
        other is ARFallbackGestures && move == other.move && turn == other.turn && scale == other.scale

    override fun hashCode(): Int = (if (move) 1 else 0) or (if (turn) 2 else 0) or (if (scale) 4 else 0)
}

/**
 * Creates and remembers the [ARFallbackState] of a [ARFallbackSceneView].
 *
 * @param phoneHeight the assumed height of the phone above the floor, in meters. See
 *   [ARFallbackState.phoneHeight]. A new value is applied to the remembered state, so
 *   `rememberARFallbackState(if (seated) 1f else 1.4f)` follows the choice; where the model
 *   stands is kept.
 */
@ExperimentalSceneViewApi
@Composable
fun rememberARFallbackState(phoneHeight: Float = 1.4f): ARFallbackState {
    val state = remember { ARFallbackState(phoneHeight) }
    LaunchedEffect(state, phoneHeight) { state.phoneHeight = phoneHeight }
    return state
}

/**
 * A model in the person's room **on a phone that cannot run ARCore**: the camera picture behind,
 * the model standing on an assumed floor with the real lens' perspective, held in place by the
 * phone's orientation sensors while the phone turns. A touch on the floor places it, a drag moves
 * it, a pinch scales it and a twist turns it.
 *
 * **This is not AR and it never tracks.** The phone's position is not measured: when the person
 * walks, crouches or steps aside the model moves with them. The floor is assumed to be
 * [ARFallbackState.phoneHeight] below the phone and level, so the size on screen is approximate,
 * and nothing is known of walls, furniture or light. Use it where `ARSceneView` reports
 * [io.github.sceneview.ar.ARCoreAvailability.Unsupported], never instead of it, and read
 * [ARFallbackState.tracking]: on a phone without a gyroscope the model does not keep its place
 * when the person turns around ([ARFallbackTracking.Tilt]).
 *
 * ```kotlin
 * var arCore by remember { mutableStateOf<ARCoreAvailability?>(null) }
 * if (arCore == ARCoreAvailability.Unsupported) {
 *     ARFallbackSceneView(Modifier.fillMaxSize()) { Chair() }
 * } else {
 *     ARSceneView(Modifier.fillMaxSize(), onARCoreAvailability = { arCore = it }) {
 *         anchor?.let { AnchorNode(it) { Chair() } }
 *     }
 * }
 * ```
 *
 * [content] is what stands on the floor, with its origin on the floor point: the same
 * `NodeScope` content an `AnchorNode` takes. Add a `ContactShadow` to it: with no real surface
 * under the model, a shadow is what makes it stand.
 *
 * The camera permission is asked for once when the view appears. It needs no ARCore, no Google
 * Play services and no library beyond this module: Camera2 feeds the image.
 *
 * @param modifier          Modifier for the view.
 * @param state             Where the model stands and what is followed. Hoist it with
 *                          [rememberARFallbackState] to read [ARFallbackState.tracking] or to offer
 *                          [ARFallbackState.recenter].
 * @param engine            Filament [Engine]. Use [rememberEngine].
 * @param modelLoader       Loader for glTF/GLB models. Use [rememberModelLoader].
 * @param materialLoader    Loader for materials. Use [rememberMaterialLoader].
 * @param environment       The light the model reflects. The room's own light is not estimated.
 * @param mainLightNode     Main directional light, or `null`.
 * @param gestures          Which touches act on the model: see [ARFallbackGestures]. For touches of
 *                          your own, [ARFallbackState.floorPointAt] gives the floor under a pixel.
 * @param lifecycle         The camera and the sensors run while it is resumed.
 * @param overlay           What tells the person this is a preview without tracking, and what
 *                          asks for the camera when it was refused. Defaults to
 *                          [ARFallbackOverlay]. Pass your own, or `null` when your screen already
 *                          says it: do not let people believe this is AR.
 * @param content           The nodes that stand on the floor.
 */
@ExperimentalSceneViewApi
@Composable
fun ARFallbackSceneView(
    modifier: Modifier = Modifier,
    state: ARFallbackState = rememberARFallbackState(),
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    gestures: ARFallbackGestures = ARFallbackGestures.All,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    overlay: (@Composable BoxScope.(state: ARFallbackState) -> Unit)? = { ARFallbackOverlay(it) },
    content: @Composable NodeScope.() -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    // The view ARSceneView draws with: the camera material undoes exactly its tone mapping.
    val view = rememberARView(engine)
    val scene = rememberScene(engine)
    val cameraNode = rememberNode { ARFallbackCameraNode(engine) }

    var resumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var granted by remember { mutableStateOf(context.hasCameraPermission()) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            // Back from the settings screen, the answer may have changed.
            if (resumed) granted = context.hasCameraPermission()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // ── Camera permission ────────────────────────────────────────────────────────────────────
    // The registration ARSceneView uses: one key per view, saved with it, released with it.
    val permission = rememberActivityARPermissionHandler()
    var asked by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(permission, state) {
        state.onRequestPermission = {
            if (permission == null || permission.hasCameraPermission()) {
                granted = context.hasCameraPermission()
            } else {
                permission.requestCameraPermission { granted = it || context.hasCameraPermission() }
            }
        }
        state.onOpenSettings = { permission?.openAppSettings() }
        onDispose {
            state.onRequestPermission = {}
            state.onOpenSettings = {}
        }
    }
    LaunchedEffect(resumed, granted) {
        if (resumed && !granted && !asked) {
            asked = true
            state.requestCameraPermission()
        }
    }

    // ── Orientation sensors ──────────────────────────────────────────────────────────────────
    val sensors = remember(context) { ARFallbackSensors(context) }
    DisposableEffect(sensors, state) {
        state.tracker = sensors.tracker
        onDispose { if (state.tracker === sensors.tracker) state.tracker = null }
    }
    DisposableEffect(sensors, resumed) {
        if (resumed) sensors.start()
        onDispose { sensors.stop() }
    }

    // ── Camera picture ───────────────────────────────────────────────────────────────────────
    val currentState by rememberUpdatedState(state)
    val feed = remember(materialLoader, scene) {
        // A RememberObserver: destroyed when forgotten, and when the composition is abandoned.
        ARFallbackCameraFeed(context, materialLoader, scene) { currentState.camera = it }
    }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val hasSize = viewSize.width > 0 && viewSize.height > 0
    DisposableEffect(feed, resumed, granted, hasSize, state.cameraAttempt) {
        when {
            // Not while the system dialog covers the view: the refusal card would show behind it.
            !granted -> state.camera =
                if (asked && resumed) ARFallbackCameraState.PermissionDenied else ARFallbackCameraState.Starting
            resumed && hasSize -> {
                state.camera = ARFallbackCameraState.Starting
                feed.open(viewSize.width, viewSize.height)
            }
        }
        onDispose { feed.close() }
    }

    // ── One frame ────────────────────────────────────────────────────────────────────────────
    val frame = remember(feed, sensors, cameraNode, state) {
        ARFallbackFrame(feed, sensors.tracker, cameraNode, state)
    }

    Box(modifier) {
        SceneView(
            modifier = Modifier.fillMaxSize().onSizeChanged { viewSize = it },
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            view = view,
            // The camera picture changes thirty times a second whether or not the scene does.
            // Never more than 60 frames: a 120 Hz screen would draw each picture four times.
            frameRatePolicy = FrameRatePolicy.Continuous(maxFps = 60),
            autoCenterContent = false,
            scene = scene,
            environment = environment,
            mainLightNode = mainLightNode,
            cameraNode = cameraNode,
            cameraManipulator = null,
            lifecycle = lifecycle,
            onAnimationFrame = { frameTimeNanos ->
                val rotation = (hostView.display?.rotation ?: 0) * 90
                frame.update(frameTimeNanos, rotation, viewSize)
            },
        ) {
            state.position?.let { position ->
                Node(
                    position = position,
                    rotation = Rotation(y = state.rotationDegrees),
                    scale = Scale(state.scale),
                    content = content,
                )
            }
        }
        if (gestures.move || gestures.turn || gestures.scale) {
            Box(Modifier.matchParentSize().pointerInput(state, gestures) { fallbackGestures(state, gestures) })
        }
        overlay?.invoke(this, state)
    }
}

/** Sets the camera and the picture for one frame, and places the model the first time. */
internal class ARFallbackFrame(
    private val feed: ARFallbackCameraFeed,
    private val tracker: ARFallbackOrientationTracker,
    private val cameraNode: ARFallbackCameraNode,
    private val state: ARFallbackState,
) {
    private val imageDelay = ARFallbackImageDelay()
    private val trackingReport = ARFallbackTrackingReport()
    private var firstFrameNanos = 0L
    private var mappingKey = -1L

    fun update(frameTimeNanos: Long, displayRotationDegrees: Int, viewSize: IntSize) {
        if (viewSize.width <= 0 || viewSize.height <= 0) return
        if (firstFrameNanos == 0L) firstFrameNanos = frameTimeNanos

        // Until a camera is open the lens is unknown: a usual one keeps the model in proportion.
        // The mapping only changes with the screen's turn, the view's size or a newly opened camera.
        val key = (feed.openCount.toLong() shl 50) or ((displayRotationDegrees / 90).toLong() shl 48) or
            (viewSize.width.toLong() shl 24) or viewSize.height.toLong()
        if (key != mappingKey) {
            mappingKey = key
            val fromCamera = feed.mapping(displayRotationDegrees, viewSize.width, viewSize.height)
            val mapping = fromCamera ?: fallbackImageMapping(
                TYPICAL_LENS, 1440, 1080, displayRotationDegrees, viewSize.width, viewSize.height,
            )
            if (fromCamera != null) feed.apply(mapping)
            cameraNode.verticalFovDegrees = mapping.verticalFovDegrees
        }

        // The camera of the moment the picture on screen was taken, and no other until the next
        // picture: see ARFallbackImageDelay and ARFallbackOrientationTracker.cameraForImage.
        val now = SystemClock.elapsedRealtimeNanos()
        val arrival = feed.imageArrivalNanos
        tracker.imageDelayNanos = imageDelay.onFrame(arrival, feed.imageTimestampNanos)
        val tracking = tracker.tracking
        val rotation = tracker.cameraForImage(displayRotationDegrees, arrival, now)
        state.tracking = trackingReport.update(if (rotation == null) ARFallbackTracking.None else tracking, now)
        val camera = rotation ?: Quaternion()
        cameraNode.worldPosition = Position(0f, state.phoneHeight, 0f)
        cameraNode.worldQuaternion = camera

        state.cameraRotation = camera
        state.verticalFovDegrees = cameraNode.verticalFovDegrees
        state.viewSize = viewSize

        // Place the model once the phone's orientation is known, or after half a second on a
        // phone whose sensors say nothing.
        if (state.position == null &&
            (rotation != null || frameTimeNanos - firstFrameNanos > 500_000_000L)
        ) {
            val point = startFloorPoint(camera, state.phoneHeight)
            state.position = point
            state.rotationDegrees = facingPhoneDegrees(point)
        }
    }
}

/**
 * The camera of a [ARFallbackSceneView]: the exposure of ARSceneView's camera, so a model is lit the
 * same in both, and a projection that keeps the measured field of view through every resize.
 */
internal class ARFallbackCameraNode(engine: Engine) : CameraNode(engine) {
    var verticalFovDegrees = 60f
        set(value) {
            if (field == value || !value.isFinite() || value <= 0f || value >= 180f) return
            field = value
            updateProjection()
        }

    init {
        setExposure(
            ARDefaultCameraNode.DEFAULT_APERTURE,
            ARDefaultCameraNode.DEFAULT_SHUTTER_SPEED,
            ARDefaultCameraNode.DEFAULT_ISO,
        )
        near = 0.05f
        far = 100f
    }

    override fun updateProjection(focalLength: Double, near: Float, far: Float, aspect: Double) {
        // The base class' constructor calls this before this class' field is set: it reads 0.
        if (verticalFovDegrees <= 0f) return
        setProjection(verticalFovDegrees.toDouble(), near, far, Camera.Fov.VERTICAL, aspect)
    }
}

/**
 * Listens to the game rotation vector and to the accelerometer. That sensor fuses the gyroscope
 * and the accelerometer without the compass: it does not jump near a magnet, and a room view
 * has no use for north. A phone without it gets [ARFallbackTracking.Tilt].
 */
internal class ARFallbackSensors(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rotation = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    val tracker = ARFallbackOrientationTracker(
        rotationSource = if (rotation != null) ARFallbackTracking.Rotation else ARFallbackTracking.None,
    )

    /** Main thread: the samples then arrive on it too, where the tracker is read. */
    fun start() {
        val manager = manager ?: return
        tracker.restart()
        // 100 Hz for the orientation, so two samples always bracket a 60 Hz frame.
        rotation?.let { manager.registerListener(this, it, 10_000) }
        accelerometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        manager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            if (v.size >= 3) tracker.onAcceleration(v[0], v[1], v[2], event.timestamp)
        } else if (v.size >= 4) {
            tracker.onRotationVector(v[0], v[1], v[2], v[3], event.timestamp)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

/**
 * A touch that does not move places the model under the finger. One that moves drags it along
 * the floor, keeping the point it was taken by, and two fingers scale and turn it.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.fallbackGestures(
    state: ARFallbackState,
    gestures: ARFallbackGestures,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var moving = false
        var pan = Offset.Zero
        var zoom = 1f
        var turn = 0f
        var fingers = 1
        // The model's position minus the floor point under the fingers, when they took it.
        var grab: Float3? = null
        var taken = false
        do {
            val event = awaitPointerEvent()
            // Something above this view took the touch: it is not ours to act on.
            if (event.changes.any { it.isConsumed }) {
                taken = true
                break
            }
            val pressed = event.changes.count { it.pressed }
            if (!moving) {
                pan += event.calculatePan()
                zoom *= event.calculateZoom()
                turn += event.calculateRotation()
                val span = event.calculateCentroidSize(useCurrent = false)
                moving = pan.getDistance() > slop ||
                    abs(1f - zoom) * span > slop ||
                    abs(turn * PI.toFloat() * span / 180f) > slop
            } else if (pressed > 0) {
                if (pressed != fingers) grab = null
                fingers = pressed
                val centroid = event.calculateCentroid(useCurrent = true)
                val position = state.position
                val floor = state.floorPointAt(centroid.x, centroid.y)
                if (gestures.move && position != null && floor != null) {
                    val offset = grab ?: (position - floor).also { grab = it }
                    state.position = floor + offset
                }
                if (pressed > 1) {
                    if (gestures.scale) state.scale *= event.calculateZoom()
                    // A clockwise twist on screen is a clockwise turn seen from above.
                    if (gestures.turn) state.rotationDegrees -= event.calculateRotation()
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (!moving && !taken && gestures.move) state.tap(down.position.x, down.position.y)
    }
}

private fun Context.hasCameraPermission(): Boolean =
    checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

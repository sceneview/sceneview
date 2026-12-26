package io.github.sceneview.ar.room

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/** Whether the camera picture is behind the model of a [RoomSceneView]. */
@ExperimentalSceneViewApi
enum class RoomCameraState {
    /** The camera is being asked for or opened: no picture yet. */
    Starting,

    /** The camera picture is on screen. */
    Running,

    /** The person has not allowed the camera. [RoomSceneState.requestCameraPermission] asks again. */
    PermissionDenied,

    /** The phone has no back camera, or another app holds it. [RoomSceneState.retryCamera] tries again. */
    Unavailable,
}

/**
 * What a [RoomSceneView] is doing and where the model stands. Create it with
 * [rememberRoomSceneState].
 *
 * The scene is measured from the person: the floor is `y = 0`, the phone stays at
 * `(0, eyeHeight, 0)` and first looks toward `-Z`. Nothing here is measured from the room.
 */
@ExperimentalSceneViewApi
@Stable
class RoomSceneState internal constructor(eyeHeight: Float) {
    /**
     * How high the phone is taken to be above the floor, in metres (0.3 to 3). It is an
     * assumption, never a measure, and it sets the model's apparent size: a phone really held at
     * 1.2 m with 1.4 m assumed shows the model about 15 % smaller than life. Lower it for a
     * person who is seated.
     */
    var eyeHeight: Float
        get() = eyeHeightState
        set(value) {
            if (value.isFinite()) eyeHeightState = value.coerceIn(0.3f, 3f)
        }
    private var eyeHeightState by mutableFloatStateOf(ROOM_DEFAULT_EYE_HEIGHT)

    init {
        this.eyeHeight = eyeHeight
    }

    /** What is followed of the phone's motion right now. It can change while the view runs. */
    var tracking: RoomTracking by mutableStateOf(RoomTracking.None)
        internal set

    /** Whether the camera picture is there, and why not. */
    var camera: RoomCameraState by mutableStateOf(RoomCameraState.Starting)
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
            if (value.isFinite()) scaleState = value.coerceIn(ROOM_MIN_SCALE, ROOM_MAX_SCALE)
        }
    private var scaleState by mutableFloatStateOf(1f)

    /**
     * Puts the model back in front of the phone, at its own size, and makes the direction the
     * phone faces now the scene's forward again. Offer it as "Recenter": it is how a person
     * recovers after walking away or after the bearing has drifted.
     */
    fun recenter() {
        tracker?.recenter()
        position = null
        scale = 1f
    }

    /** Asks for the camera again after a refusal. Does nothing once it is allowed. */
    fun requestCameraPermission() = onRequestPermission()

    /** Opens the app's page in the system settings, where a refused camera can be allowed. */
    fun openAppSettings() = onOpenSettings()

    /** Tries to open the camera again after [RoomCameraState.Unavailable]. */
    fun retryCamera() {
        cameraAttempt++
    }

    internal var tracker: RoomOrientationTracker? = null
    internal var onRequestPermission: () -> Unit = {}
    internal var onOpenSettings: () -> Unit = {}
    internal var cameraAttempt by mutableStateOf(0)

    // What the last frame was drawn with, for the touches that follow it.
    internal var cameraRotation = Quaternion()
    internal var verticalFovDegrees = 60f
    internal var viewSize = IntSize.Zero

    /** The floor point under the pixel ([x], [y]) of the view, or `null` above the horizon. */
    internal fun floorAt(x: Float, y: Float): Float3? {
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        val ray = pixelRay(x, y, viewSize.width, viewSize.height, verticalFovDegrees, cameraRotation)
        return floorPoint(ray, eyeHeight)
    }

    internal fun tap(x: Float, y: Float) {
        val point = floorAt(x, y) ?: return
        position = point
        rotationDegrees = facingPhoneDegrees(point)
    }
}

/**
 * Creates and remembers the [RoomSceneState] of a [RoomSceneView].
 *
 * @param eyeHeight the assumed height of the phone above the floor, in metres. See
 *   [RoomSceneState.eyeHeight].
 */
@ExperimentalSceneViewApi
@Composable
fun rememberRoomSceneState(eyeHeight: Float = 1.4f): RoomSceneState =
    remember { RoomSceneState(eyeHeight) }

/**
 * A model in the person's room **on a phone that cannot run ARCore**: the camera picture behind,
 * the model standing on an assumed floor with the real lens' perspective, held in place by the
 * phone's orientation sensors while the phone turns. A touch on the floor places it, a drag moves
 * it, a pinch scales it and a twist turns it.
 *
 * **This is not AR and it never tracks.** The phone's position is not measured: when the person
 * walks, crouches or steps aside the model moves with them. The floor is assumed to be
 * [RoomSceneState.eyeHeight] below the phone and level, so the size on screen is approximate,
 * and nothing is known of walls, furniture or light. Use it where `ARSceneView` reports
 * [io.github.sceneview.ar.ARCoreAvailability.Unsupported], never instead of it, and read
 * [RoomSceneState.tracking]: on a phone without a gyroscope the model does not keep its place
 * when the person turns around ([RoomTracking.Tilt]).
 *
 * ```kotlin
 * var arCore by remember { mutableStateOf<ARCoreAvailability?>(null) }
 * if (arCore == ARCoreAvailability.Unsupported) {
 *     RoomSceneView(Modifier.fillMaxSize()) { Chair() }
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
 *                          [rememberRoomSceneState] to read [RoomSceneState.tracking] or to offer
 *                          [RoomSceneState.recenter].
 * @param engine            Filament [Engine]. Use [rememberEngine].
 * @param modelLoader       Loader for glTF/GLB models. Use [rememberModelLoader].
 * @param materialLoader    Loader for materials. Use [rememberMaterialLoader].
 * @param environment       The light the model reflects. The room's own light is not estimated.
 * @param mainLightNode     Main directional light, or `null`.
 * @param gestures          Whether touches place, move, scale and turn the model. Pass `false`
 *                          to drive [RoomSceneState.position], `rotationDegrees` and `scale`
 *                          yourself.
 * @param lifecycle         The camera and the sensors run while it is resumed.
 * @param notice            What tells the person this is a preview without tracking, and what
 *                          asks for the camera when it was refused. Defaults to
 *                          [RoomSceneNotice]. Pass your own, or `null` when your screen already
 *                          says it: do not let people believe this is AR.
 * @param content           The nodes that stand on the floor.
 */
@ExperimentalSceneViewApi
@Composable
fun RoomSceneView(
    modifier: Modifier = Modifier,
    state: RoomSceneState = rememberRoomSceneState(),
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    gestures: Boolean = true,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    notice: (@Composable BoxScope.(state: RoomSceneState) -> Unit)? = { RoomSceneNotice(it) },
    content: @Composable NodeScope.() -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    // The view ARSceneView draws with: the camera material undoes exactly its tone mapping.
    val view = rememberARView(engine)
    val scene = rememberScene(engine)
    val cameraNode = rememberNode { RoomCameraNode(engine) }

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
    val permissionKey = rememberSaveable { "sceneview_room_camera_${UUID.randomUUID()}" }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = remember { arrayOfNulls<ActivityResultLauncher<String>>(1) }
    DisposableEffect(context, permissionKey, state) {
        val registry = context.findActivity()?.activityResultRegistry
        launcher[0] = registry?.register(permissionKey, ActivityResultContracts.RequestPermission()) {
            granted = it || context.hasCameraPermission()
            if (!granted) state.camera = RoomCameraState.PermissionDenied
        }
        state.onRequestPermission = {
            if (context.hasCameraPermission()) granted = true
            else runCatching { launcher[0]?.launch(Manifest.permission.CAMERA) }
        }
        state.onOpenSettings = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        onDispose {
            launcher[0]?.unregister()
            launcher[0] = null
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
    val sensors = remember(context) { RoomSensors(context) }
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
        RoomCameraFeed(context, materialLoader, scene) { running ->
            currentState.camera = if (running) RoomCameraState.Running else RoomCameraState.Unavailable
        }
    }
    DisposableEffect(feed) { onDispose { feed.destroy() } }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val hasSize = viewSize.width > 0 && viewSize.height > 0
    DisposableEffect(feed, resumed, granted, hasSize, state.cameraAttempt) {
        when {
            !granted -> state.camera =
                if (asked) RoomCameraState.PermissionDenied else RoomCameraState.Starting
            resumed && hasSize -> {
                state.camera = RoomCameraState.Starting
                feed.open(viewSize.width, viewSize.height)
            }
        }
        onDispose { feed.close() }
    }

    // ── One frame ────────────────────────────────────────────────────────────────────────────
    val frame = remember(feed, sensors, cameraNode, state) {
        RoomFrame(feed, sensors.tracker, cameraNode, state)
    }

    Box(modifier) {
        SceneView(
            modifier = Modifier.fillMaxSize().onSizeChanged { viewSize = it },
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            view = view,
            // The camera picture changes thirty times a second whether or not the scene does.
            frameRatePolicy = FrameRatePolicy.Continuous(),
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
        if (gestures) {
            Box(Modifier.matchParentSize().pointerInput(state) { roomGestures(state) })
        }
        notice?.invoke(this, state)
    }
}

/** Sets the camera and the picture for one frame, and places the model the first time. */
internal class RoomFrame(
    private val feed: RoomCameraFeed,
    private val tracker: RoomOrientationTracker,
    private val cameraNode: RoomCameraNode,
    private val state: RoomSceneState,
) {
    private val imageDelay = RoomImageDelay()
    private var firstFrameNanos = 0L
    private var mappingKey = -1L
    private var lastLogNanos = 0L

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
            val mapping = fromCamera ?: roomImageMapping(
                TYPICAL_ROOM_LENS, 1440, 1080, displayRotationDegrees, viewSize.width, viewSize.height,
            )
            if (fromCamera != null) feed.apply(mapping)
            cameraNode.verticalFovDegrees = mapping.verticalFovDegrees
        }

        // The camera of the moment the picture was taken, not of now: see RoomImageDelay.
        val now = SystemClock.elapsedRealtimeNanos()
        tracker.imageDelayNanos = imageDelay.onFrame(now, feed.imageTimestampNanos)
        val tracking = tracker.tracking
        val rotation = tracker.camera(displayRotationDegrees, now)
        // `adb shell setprop log.tag.SceneViewRoom DEBUG`: what a phone reports, once a second.
        if (now - lastLogNanos > 1_000_000_000L && Log.isLoggable("SceneViewRoom", Log.DEBUG)) {
            lastLogNanos = now
            Log.d(
                "SceneViewRoom",
                "tracking=$tracking fov=${cameraNode.verticalFovDegrees} " +
                    "imageDelayMs=${tracker.imageDelayNanos / 1_000_000} " +
                    "forward=${rotation?.let { it * Float3(0f, 0f, -1f) }} position=${state.position} " +
                    "imageAgeMs=${(now - feed.imageTimestampNanos) / 1_000_000} " +
                    "streamTimestamp=${feed.streamTimestampNanos}",
            )
        }
        state.tracking = if (rotation == null) RoomTracking.None else tracking
        val camera = rotation ?: Quaternion()
        cameraNode.worldPosition = Position(0f, state.eyeHeight, 0f)
        cameraNode.worldQuaternion = camera

        state.cameraRotation = camera
        state.verticalFovDegrees = cameraNode.verticalFovDegrees
        state.viewSize = viewSize

        // Place the model once the phone's orientation is known, or after half a second on a
        // phone whose sensors say nothing.
        if (state.position == null &&
            (rotation != null || frameTimeNanos - firstFrameNanos > 500_000_000L)
        ) {
            val point = startFloorPoint(camera, state.eyeHeight)
            state.position = point
            state.rotationDegrees = facingPhoneDegrees(point)
        }
    }
}

/**
 * The camera of a [RoomSceneView]: the exposure of ARSceneView's camera, so a model is lit the
 * same in both, and a projection that keeps the measured field of view through every resize.
 */
internal class RoomCameraNode(engine: Engine) : CameraNode(engine) {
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

/** Listens to the orientation sensor [chooseRoomSensor] picked, and to the accelerometer. */
internal class RoomSensors(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rotation = chooseRoomSensor(
        listOf(SENSOR_GYROSCOPE, SENSOR_ROTATION_VECTOR, SENSOR_GAME_ROTATION_VECTOR)
            .filterTo(HashSet()) { manager?.getDefaultSensor(it) != null }
    )?.let { manager?.getDefaultSensor(it) }

    val tracker = RoomOrientationTracker(
        rotationSource = if (rotation != null) RoomTracking.Rotation else RoomTracking.None,
    )

    /** Main thread: the samples then arrive on it too, where the tracker is read. */
    fun start() {
        val manager = manager ?: return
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
        } else if (v.size >= 3) {
            // The fourth value is optional on old sensors: a unit quaternion gives it back.
            val w = if (v.size >= 4) v[3] else sqrt((1f - v[0] * v[0] - v[1] * v[1] - v[2] * v[2]).coerceAtLeast(0f))
            tracker.onRotationVector(v[0], v[1], v[2], w, event.timestamp)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

/**
 * A touch that does not move places the model under the finger. One that moves drags it along
 * the floor, keeping the point it was taken by, and two fingers scale and turn it.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.roomGestures(state: RoomSceneState) {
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
                val floor = state.floorAt(centroid.x, centroid.y)
                if (position != null && floor != null) {
                    val offset = grab ?: (position - floor).also { grab = it }
                    state.position = floor + offset
                }
                if (pressed > 1) {
                    state.scale *= event.calculateZoom()
                    // A clockwise twist on screen is a clockwise turn seen from above.
                    state.rotationDegrees -= event.calculateRotation()
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (!moving && !taken) state.tap(down.position.x, down.position.y)
    }
}

private fun Context.hasCameraPermission(): Boolean =
    checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

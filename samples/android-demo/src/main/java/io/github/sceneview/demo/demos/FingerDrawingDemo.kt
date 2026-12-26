package io.github.sceneview.demo.demos

import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.rounded._3dRotation
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.demo.demos.internal.Drawing
import io.github.sceneview.demo.demos.internal.FingerDrawing
import io.github.sceneview.demo.demos.internal.FingerDrawingPlacement
import io.github.sceneview.demo.demos.internal.FingerPaint
import io.github.sceneview.demo.demos.internal.FingerTouchSession
import io.github.sceneview.demo.demos.internal.SteadyPen
import io.github.sceneview.demo.demos.internal.Stroke
import io.github.sceneview.demo.demos.internal.TrayStage
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.geometries.Tube
import io.github.sceneview.loaders.MaterialLoader
import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.utils.forwardDirection
import io.github.sceneview.utils.screenToRay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Finger Drawing, 3D mode — paint in the air with one finger, and zoom or orbit directly with two.
 *
 * Opens on a transparent `SurfaceType.TextureSurface` (`isOpaque = false`) over the light/dark
 * Atelier studio gradient with a real directional `ShadowGround` shadow catcher and a pre-sculpted
 * 3D starter composition so first-time users immediately see depth, glossy reflections and a real
 * cast shadow instead of an empty screen.
 *
 * - `View.screenToRay` turns a single-finger touch into a ray, and a plane intersection into a point.
 *   The plane faces the camera and goes through the center of the stage: three strokes from three
 *   angles are a sculpture, not a sketch.
 * - [StrokeMesh] draws each stroke with a capacity-backed [TubeNode] and gentle 3D depth relief.
 * - `onTouchEvent` consumes single-finger draws, discards any pinch-onset stub when a second finger
 *   lands (`ACTION_POINTER_DOWN`), and hands the multi-touch stream straight through to
 *   `CameraGestureDetector` via [TwoFingerOrbitManipulator] so **one finger draws and two fingers
 *   zoom or orbit in 3D without tapping a mode button**. The **Orbit** dock button remains available
 *   for one-handed orbiting.
 *
 * @param brush Shared with [FingerDrawingArDemo]: a mode switch keeps the color. Each mode has its own
 *              thickness, [FingerPaint].
 */
// ShadowGround is currently @ExperimentalSceneViewApi while stage shadow APIs settle.
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun FingerDrawingDemo(onBack: () -> Unit, brush: FingerBrush = rememberFingerBrush()) {
    // Inspection mode (Android Studio @Preview pane, Robolectric tests): bypass the
    // Filament-backed body BEFORE any rememberEngine() call — LayoutLib ships no .so files.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_finger_drawing_title), onBack = onBack)
        return
    }

    val sample = remember { FingerDrawing.starterDrawing() }
    var drawing by remember { mutableStateOf(sample) }
    var orbiting by rememberSaveable { mutableStateOf(false) }
    // The orbit hint has done its job at the first drag; it comes back with the next Orbit.
    var orbitHintSeen by remember { mutableStateOf(false) }

    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val view = rememberView(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val recenter = rememberCameraRecenter()
    val firstFrame = rememberFirstFrameState(engine)
    val paints = rememberPaintMaterials(materialLoader, FingerPaint.Studio)

    LaunchedEffect(view) {
        view.setShadowType(View.ShadowType.DPCF)
        renderInvalidator.requestRender()
    }
    LaunchedEffect(drawing) {
        renderInvalidator.requestRender()
    }

    val density = LocalDensity.current.density
    val pen = remember { Pen() }
    val cameraPositionScratch = remember { DoubleArray(3) }

    // Where a touch lands on the plane the current stroke is painted on.
    fun planePoint(x: Float, y: Float): Position? {
        val ray = view.screenToRay(x, y) ?: return null
        return FingerDrawingPlacement.planeHit(ray.origin, ray.direction, pen.planePoint, pen.planeNormal)
    }

    // One touch sample: the finger's speed sets the thickness, SteadyPen smooths jitter, and
    // sculptedDepthOffset weaves the stroke gently forward and back in 3D space so every user
    // stroke has real sculptural depth and casts an undulating 3D shadow.
    fun extend(from: Drawing, x: Float, y: Float, timeMillis: Long): Drawing {
        val planarPoint = planePoint(x, y) ?: return from
        val steady = pen.steady ?: return from
        val dtMillis = timeMillis - pen.lastTimeMillis
        val dtSeconds = dtMillis / MILLIS_PER_SECOND
        pen.speed = FingerDrawing.smoothedSpeed(
            previous = pen.speed,
            measured = FingerDrawing.speedDpPerSecond(x - pen.lastX, y - pen.lastY, dtMillis, density),
            dtSeconds = dtSeconds,
        )
        pen.lastX = x
        pen.lastY = y
        pen.lastTimeMillis = timeMillis
        val stepLen = length(planarPoint - pen.lastPlanarPoint)
        pen.arcLength += stepLen
        pen.lastPlanarPoint = planarPoint
        val depthShift = FingerDrawing.sculptedDepthOffset(pen.arcLength)
        val sculptedPoint = Position(
            x = planarPoint.x - pen.planeNormal.x * depthShift,
            y = planarPoint.y - pen.planeNormal.y * depthShift,
            z = planarPoint.z - pen.planeNormal.z * depthShift,
        )
        val followed = steady.follow(sculptedPoint, dtSeconds)
        pen.steady = followed
        return from.penMove(
            point = followed.paint,
            targetRadius = FingerDrawing.radiusFor(brush.thicknessDp(FingerPaint.Studio), pen.unitsPerDp, pen.speed),
        )
    }

    fun commitPendingStroke(base: Drawing): Drawing {
        val start = pen.pendingPoint ?: return base
        pen.pendingPoint = null
        pen.session.onCommitStroke()
        pen.steady = SteadyPen.at(start)
        pen.lastPlanarPoint = start
        pen.arcLength = 0f
        return base.penDown(
            point = start,
            radius = FingerDrawing.radiusFor(brush.thicknessDp(FingerPaint.Studio), pen.unitsPerDp, 0f),
            colorIndex = brush.colorIndex,
            spacing = FingerDrawing.RING_SPACING_DP * pen.unitsPerDp,
        )
    }

    fun discardOrCloseActiveForMultiTouch(eventTime: Long) {
        val wasCommitted = pen.session.onSecondaryDown()
        if (wasCommitted) {
            val active = drawing.active
            val isPinchOnsetStub = active != null &&
                (active.points.size <= 3 || (eventTime - pen.downTimeMillis) < PINCH_CANCEL_WINDOW_MS)
            drawing = if (isPinchOnsetStub) drawing.cancelActive() else drawing.penUp()
        }
        pen.pendingPoint = null
        pen.steady = null
    }

    fun penTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // The plane and the scale are fixed for the whole stroke: it is as thick on screen as
                // the slider says, wherever the camera stands.
                val camera = view.camera ?: return false
                camera.getPosition(cameraPositionScratch)
                val eye = Position(
                    cameraPositionScratch[0].toFloat(),
                    cameraPositionScratch[1].toFloat(),
                    cameraPositionScratch[2].toFloat(),
                )
                val forward = camera.forwardDirection
                pen.planeNormal = forward
                pen.planePoint = FingerDrawingPlacement.paintPlanePoint(
                    cameraPosition = eye,
                    forward = forward,
                    pivot = STAGE_CENTER,
                    minDepth = MIN_PAINT_DEPTH,
                    fallbackDepth = CAMERA_DISTANCE,
                )
                val point = planePoint(event.x, event.y)
                val aside = planePoint(event.x + SCALE_PROBE_DP * density, event.y)
                if (point != null && aside != null) {
                    pen.session.onPrimaryDown()
                    pen.unitsPerDp = FingerDrawingPlacement.unitsPerDp(point, aside, SCALE_PROBE_DP)
                    pen.downX = event.x
                    pen.downY = event.y
                    pen.downTimeMillis = event.eventTime
                    pen.lastX = event.x
                    pen.lastY = event.y
                    pen.lastTimeMillis = event.eventTime
                    pen.speed = 0f
                    // Defer creating the stroke until the finger moves past slop or lifts cleanly,
                    // so a two-finger pinch never adds a stray dot.
                    pen.pendingPoint = point
                    pen.steady = null
                } else {
                    pen.pendingPoint = null
                    pen.session.onCancel()
                    return false
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Second finger landed: erase any pinch-onset start/stub and hand the gesture
                // straight to SceneView's CameraGestureDetector so two fingers pinch-zoom and
                // orbit without tapping a button.
                discardOrCloseActiveForMultiTouch(event.eventTime)
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (pen.session.handedOffToCamera) return false
                if (event.pointerCount > 1) {
                    discardOrCloseActiveForMultiTouch(event.eventTime)
                    return false
                }
                if (pen.session.canMove(event.pointerCount)) {
                    var next = drawing
                    if (!pen.session.committed) {
                        val movedDp = hypot(event.x - pen.downX, event.y - pen.downY) / density
                        if (movedDp < DRAW_START_SLOP_DP) return true
                        next = commitPendingStroke(next)
                    }
                    // Every sample the system batched into this event, not only the last: at 120 Hz
                    // touch and 60 Hz frames, half the finger's path is in the history.
                    for (i in 0 until event.historySize) {
                        next = extend(
                            from = next,
                            x = event.getHistoricalX(i),
                            y = event.getHistoricalY(i),
                            timeMillis = event.getHistoricalEventTime(i),
                        )
                    }
                    drawing = extend(next, event.x, event.y, event.eventTime)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Keep camera handoff active until the last finger lifts so the trailing single
                // finger lifting off after a pinch/orbit never paints a stray dot.
                return !pen.session.handedOffToCamera
            }

            MotionEvent.ACTION_UP -> {
                if (pen.session.handedOffToCamera) {
                    pen.session.onAllPointersUp()
                    pen.pendingPoint = null
                    pen.steady = null
                    return false
                }
                val wasCommitted = pen.session.committed
                if (pen.session.onPrimaryUp()) {
                    drawing = if (wasCommitted) {
                        // The lift is a sample too: a finger that rested before leaving has given the
                        // paint the time to reach it, and the stroke ends where the finger did.
                        extend(drawing, event.x, event.y, event.eventTime).penUp()
                    } else {
                        // Clean single-finger tap: paint a glossy enamel dot.
                        commitPendingStroke(drawing).penUp()
                    }
                }
                pen.pendingPoint = null
                pen.steady = null
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasCommitted = pen.session.onCancel()
                if (wasCommitted) {
                    val active = drawing.active
                    val isPinchOnsetStub = active != null &&
                        (active.points.size <= 3 || (event.eventTime - pen.downTimeMillis) < PINCH_CANCEL_WINDOW_MS)
                    drawing = if (isPinchOnsetStub) drawing.cancelActive() else drawing.penUp()
                }
                pen.pendingPoint = null
                pen.steady = null
                return false
            }
        }
        return false
    }

    // Undo and Clear. There is nothing to look around on an empty stage, so the tap that empties it
    // hands the finger back to the pen: Orbit is for a drawing.
    fun erase(remaining: Drawing) {
        drawing = remaining
        if (remaining.isEmpty) orbiting = false
    }

    val strokeCount = drawing.strokeCount
    // Nobody has drawn yet: the pill says how to, rather than count the strokes of the sample.
    val onlySample = drawing.active == null && drawing.strokes === sample.strokes
    val compactHeight = isDemoCompactHeight()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    DemoScaffold(
        title = stringResource(R.string.demo_finger_drawing_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        // There from the first frame, and always one line: a pill that appeared with the first stroke
        // would grow the chrome, the stage would center itself above it, and the paint would slide
        // out from under the finger.
        peekHeader = when {
            compactHeight -> null
            orbiting && !orbitHintSeen -> stringResource(R.string.demo_finger_drawing_orbit_hint)
            !orbiting && (strokeCount == 0 || onlySample) -> stringResource(R.string.demo_finger_drawing_draw_hint)
            else -> pluralStringResource(R.plurals.demo_finger_drawing_strokes, strokeCount, strokeCount)
        },
        bottomOverlay = if (compactHeight) null else {
            {
                QuickInkBar(
                    selectedColorIndex = brush.colorIndex,
                    onSelectColor = { brush.colorIndex = it },
                )
            }
        },
        onResetSettings = {
            brush.reset()
            drawing = sample
            orbiting = false
        },
        dock = listOf(
            DockItem(
                icon = Icons.Rounded._3dRotation,
                label = stringResource(R.string.demo_finger_drawing_orbit),
                onClick = {
                    orbiting = !orbiting
                    orbitHintSeen = false
                    if (pen.session.onCancel()) drawing = drawing.penUp()
                    pen.pendingPoint = null
                    pen.steady = null
                },
                selected = orbiting,
                enabled = !drawing.isEmpty,
            ),
            DockItem(
                icon = Icons.AutoMirrored.Outlined.Undo,
                label = stringResource(R.string.demo_finger_drawing_undo),
                onClick = { erase(drawing.undo()) },
                enabled = !drawing.isEmpty,
            ),
            DockItem(
                icon = Icons.Rounded.DeleteSweep,
                label = stringResource(R.string.demo_finger_drawing_clear),
                onClick = { erase(drawing.clear()) },
                enabled = !drawing.isEmpty,
            ),
            recenterDockItem(recenter),
        ),
        controls = {
            FingerDrawingControls(
                explainer = stringResource(R.string.demo_finger_drawing_explainer),
                brush = brush,
                paint = FingerPaint.Studio,
                canUndo = !drawing.isEmpty,
                onUndo = { erase(drawing.undo()) },
                onClear = { erase(drawing.clear()) },
                onRestoreSample = {
                    drawing = sample
                    orbiting = false
                },
            )
        },
    ) {
        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }
        val studioEnvironment = rememberEnvironment(environmentLoader, isOpaque = false)
        val cameraNode = rememberCameraNode(engine) { focalLength = STUDIO_FOCAL_LENGTH_MM }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            val frame = demoSceneFrame()
            val orbitDistance = remember(frame.restingAspect) {
                fitOrbitRadius(
                    extentX = STARTER_EXTENT_X,
                    extentY = STARTER_EXTENT_Y,
                    extentZ = STARTER_EXTENT_Z,
                    aspect = frame.restingAspect,
                    elevationDegrees = CAMERA_ELEVATION_DEG,
                    fill = HERO_FILL,
                    focalLengthMm = STUDIO_FOCAL_LENGTH_MM,
                )
            }
            val orbitHome = remember(orbitDistance) {
                val az = Math.toRadians(CAMERA_AZIMUTH_DEG.toDouble())
                val el = Math.toRadians(CAMERA_ELEVATION_DEG.toDouble())
                Position(
                    x = (orbitDistance * sin(az) * cos(el)).toFloat(),
                    y = (orbitDistance * sin(el)).toFloat() + STAGE_CENTER.y,
                    z = (orbitDistance * cos(az) * cos(el)).toFloat(),
                )
            }
            val baseCameraManipulator = rememberCameraManipulator(
                orbitHomePosition = orbitHome,
                targetPosition = STAGE_CENTER,
                key = recenter.generation,
            )
            // In draw mode, two-finger drag orbits around the sculpture (`strafe = false`) while
            // two-finger pinch zooms (`scrollBegin`/`scrollUpdate`), so inspecting the drawing
            // never requires toggling the Orbit button.
            val cameraManipulator = remember(baseCameraManipulator) {
                TwoFingerOrbitManipulator(
                    delegate = baseCameraManipulator,
                    twoFingerOrbits = { !orbiting },
                )
            }

            SceneView(
                modifier = Modifier.fillMaxSize(),
                // What the chrome and the settings sheet cover: the camera centers the drawing in what
                // they leave free, and `screenToRay` follows, so the paint stays under the finger.
                contentPadding = frame.contentPadding,
                engine = engine,
                view = view,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = studioEnvironment,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                // Centering the scene on its bounds would slide every stroke at each new one.
                autoCenterContent = false,
                renderInvalidator = renderInvalidator,
                onFrame = firstFrame.onFrame,
                onTouchEvent = { event, _ ->
                    if (orbiting) {
                        if (event.actionMasked == MotionEvent.ACTION_MOVE) orbitHintSeen = true
                        false
                    } else {
                        penTouch(event)
                    }
                },
            ) {
                // Real directional shadow catcher: projects each 3D ribbon's actual silhouette
                // onto the transparent studio backdrop rather than an oval decal.
                ShadowGround(
                    size = Size(6f, 0f, 6f),
                    position = Position(y = SHADOW_FLOOR_Y),
                    shadowIntensity = if (isDark) SHADOW_INTENSITY_DARK else SHADOW_INTENSITY_LIGHT,
                )
                DrawingMeshes(drawing, paints, renderInvalidator::requestRender, castShadows = true)
            }
        }
    }
}

/** Compact glass ink palette floating directly over the canvas so colours switch in one tap. */
@Composable
private fun QuickInkBar(selectedColorIndex: Int, onSelectColor: (Int) -> Unit) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Row(
        modifier = Modifier
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SceneViewTokens.Space.sm, vertical = SceneViewTokens.Space.xs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PAINT_COLORS.forEachIndexed { index, color ->
            PaintSwatch(
                color = color,
                name = stringResource(PAINT_COLOR_NAMES[index]),
                selected = index == selectedColorIndex,
                onClick = { onSelectColor(index) },
            )
        }
    }
}

/**
 * Maps two-finger drag to 3D orbit (`strafe = false`) while draw mode is active, so one finger
 * paints and two fingers both pinch-zoom and orbit the sculpture without switching modes.
 */
private class TwoFingerOrbitManipulator(
    private val delegate: CameraGestureDetector.CameraManipulator,
    private val twoFingerOrbits: () -> Boolean,
) : CameraGestureDetector.CameraManipulator by delegate {
    override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
        delegate.grabBegin(x, y, if (twoFingerOrbits()) false else strafe)
    }
}

/** What a stroke needs to remember between two touch events. Not Compose state: nothing reads it to draw. */
private class Pen {
    val session = FingerTouchSession()
    var planePoint = Position()
    var planeNormal = Direction(z = -1f)
    var unitsPerDp = 0f
    var downX = 0f
    var downY = 0f
    var downTimeMillis = 0L
    var lastX = 0f
    var lastY = 0f
    var lastTimeMillis = 0L
    var speed = 0f
    var pendingPoint: Position? = null
    var lastPlanarPoint = Position()
    var arcLength = 0f
    var steady: SteadyPen? = null
}

/**
 * The brush of both Finger Drawing modes: the color the next stroke is painted with, and how thick
 * each mode paints it. It is held above the 3D | AR switch (`FingerDrawingFragment`), so a color picked
 * in one mode is still the one in hand in the other. The thickness is not shared: what is a ribbon on
 * the stage would be a pipe in the room ([FingerPaint]).
 */
@Stable
class FingerBrush internal constructor(colorIndex: Int, thicknessesDp: List<Float>) {
    /** Index of the color in the palette. */
    var colorIndex by mutableIntStateOf(colorIndex)

    // One per `FingerPaint`, in the order they are declared.
    private val thicknesses = thicknessesDp.map { mutableFloatStateOf(it) }

    /** Width of a stroke in this mode for a slow finger, in dp of screen. */
    internal fun thicknessDp(paint: FingerPaint): Float = thicknesses[paint.ordinal].floatValue

    internal fun setThicknessDp(paint: FingerPaint, value: Float) {
        thicknesses[paint.ordinal].floatValue = value
    }

    /** Back to the first color and to the default thickness of each mode. */
    fun reset() {
        colorIndex = 0
        FingerPaint.entries.forEach { setThicknessDp(it, it.defaultThicknessDp) }
    }

    internal companion object {
        val Saver: Saver<FingerBrush, Any> = listSaver(
            save = { brush -> listOf(brush.colorIndex.toFloat()) + FingerPaint.entries.map(brush::thicknessDp) },
            restore = { FingerBrush(colorIndex = it[0].toInt(), thicknessesDp = it.drop(1)) },
        )
    }
}

/** A [FingerBrush] that survives a rotation; call it above whatever swaps the two modes. */
@Composable
fun rememberFingerBrush(): FingerBrush =
    rememberSaveable(saver = FingerBrush.Saver) {
        FingerBrush(colorIndex = 0, thicknessesDp = FingerPaint.entries.map { it.defaultThicknessDp })
    }

/**
 * The paint: one glossy, non-metallic material per palette color — wet enamel. The gloss is
 * what gives a tube its volume: the studio highlight runs along it and breaks where it turns.
 */
@Composable
internal fun rememberPaintMaterials(materialLoader: MaterialLoader, paint: FingerPaint): List<MaterialInstance> =
    PAINT_COLORS.map { color ->
        val material = rememberMaterialInstance(
            materialLoader = materialLoader,
            color = color,
            metallic = 0f,
            roughness = paint.roughness,
            reflectance = paint.reflectance,
        )
        // A stroke that crosses itself tightly can show the inside of its own tube for a
        // ring or two; double-sided, that inside is lit like the outside instead of being a
        // hole. Per-instance override on the ubershader: no .filamat recompile.
        DisposableEffect(material) {
            material.setDoubleSided(true)
            onDispose { }
        }
        material
    }

/** Every stroke of [drawing], the one under the finger last. */
@Composable
internal fun SceneScope.DrawingMeshes(
    drawing: Drawing,
    paints: List<MaterialInstance>,
    requestRender: () -> Unit,
    castShadows: Boolean = false,
) {
    drawing.strokes.forEach { stroke ->
        key(stroke.id) { StrokeMesh(stroke, paints[stroke.colorIndex], requestRender, castShadows) }
    }
    drawing.active?.let { stroke ->
        key(stroke.id) { StrokeMesh(stroke, paints[stroke.colorIndex], requestRender, castShadows) }
    }
}

/**
 * Draws one stroke — and keeps drawing it while it grows under the finger.
 *
 * `line` is `remember`ed on the **stroke**, a value type, so nothing is regenerated for a
 * stroke that did not change — finishing the tenth stroke does not rebuild the first nine.
 * A one-point stroke (a dot) is passed twice, so the round caps close it into a sphere.
 *
 * [TubeNode] brings the radius per point, the round caps and the buffers that grow in place.
 *
 * [requestRender] is for an on-demand scene, which has to be told that the buffers changed;
 * an AR scene renders every camera frame and leaves it out.
 */
@Composable
internal fun SceneScope.StrokeMesh(
    stroke: Stroke,
    materialInstance: MaterialInstance,
    requestRender: () -> Unit = {},
    castShadows: Boolean = false,
) {
    val line = remember(stroke) {
        val points = FingerDrawing.line(stroke)
        if (points.size == 1) points + points else points
    }
    TubeNode(
        points = line.map { it.position },
        radii = line.map { it.radius },
        radialSegments = FingerDrawing.RADIAL_SEGMENTS,
        capStyle = Tube.CapStyle.Round,
        capacity = FingerDrawing.capacityFor(line.size),
        materialInstance = materialInstance,
        apply = {
            isTouchable = false
            isShadowCaster = castShadows
            isShadowReceiver = false
        },
    )
    SideEffect(requestRender)
}

/** Settings sheet of both Finger Drawing modes. */
@Composable
internal fun FingerDrawingControls(
    explainer: String,
    brush: FingerBrush,
    paint: FingerPaint,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onRestoreSample: (() -> Unit)? = null,
) {
    HintText(explainer)
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))

    Text(
        text = stringResource(R.string.demo_finger_drawing_colour),
        style = MaterialTheme.typography.labelLarge,
    )
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        PAINT_COLORS.forEachIndexed { index, color ->
            PaintSwatch(
                color = color,
                name = stringResource(PAINT_COLOR_NAMES[index]),
                selected = index == brush.colorIndex,
                onClick = { brush.colorIndex = index },
            )
        }
    }
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

    val thicknessDp = brush.thicknessDp(paint)
    LabeledSlider(
        label = stringResource(R.string.demo_finger_drawing_thickness),
        value = thicknessDp,
        onValueChange = { brush.setThicknessDp(paint, it) },
        valueRange = paint.thicknessDp,
        valueText = stringResource(R.string.demo_finger_drawing_thickness_value, thicknessDp.roundToInt()),
    )
    Spacer(modifier = Modifier.height(SceneViewTokens.Space.sm))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        OutlinedButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.demo_finger_drawing_undo))
        }
        OutlinedButton(onClick = onClear, enabled = canUndo, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.demo_finger_drawing_clear_all))
        }
    }
    if (onRestoreSample != null) {
        Spacer(modifier = Modifier.height(SceneViewTokens.Space.xs))
        TextButton(onClick = onRestoreSample, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.demo_finger_drawing_restore_sample))
        }
    }
}

/** One colour of the palette: a dot, ringed when it is the one the finger paints with. */
@Composable
private fun PaintSwatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(SWATCH_TOUCH_TARGET)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(SWATCH_RING)
                .then(
                    if (selected) {
                        Modifier.border(SWATCH_RING_WIDTH, MaterialTheme.colorScheme.onSurface, CircleShape)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(SWATCH_DOT)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/**
 * The paint palette: DESIGN.md's `stage-tray-rubber-1…5` — the five colours already proven
 * to hold on a light and on a dark stage. Coral first: it is the one a first stroke is in.
 */
internal val PAINT_COLORS: List<Color> = TrayStage.RUBBER_COLORS

private val PAINT_COLOR_NAMES = listOf(
    R.string.demo_finger_drawing_colour_coral,
    R.string.demo_finger_drawing_colour_azure,
    R.string.demo_finger_drawing_colour_amber,
    R.string.demo_finger_drawing_colour_mint,
    R.string.demo_finger_drawing_colour_orchid,
)

private const val STUDIO_FOCAL_LENGTH_MM = 37.0
private const val CAMERA_AZIMUTH_DEG = 24f
private const val CAMERA_ELEVATION_DEG = 18f
private const val HERO_FILL = 0.90f
private const val STARTER_EXTENT_X = 1.02f
private const val STARTER_EXTENT_Y = 0.70f
private const val STARTER_EXTENT_Z = 0.80f
private const val SHADOW_FLOOR_Y = -0.32f
private const val SHADOW_INTENSITY_LIGHT = 0.34f
private const val SHADOW_INTENSITY_DARK = 0.26f

/** The point the camera orbits, and every painting plane goes through. */
private val STAGE_CENTER = Position(0f, 0.03f, 0f)

/** Fallback paint depth when the camera is looking away from the stage centre. */
private const val CAMERA_DISTANCE = 2.4f

/** Closer than this to the camera, the stage centre no longer carries the painting plane. */
private const val MIN_PAINT_DEPTH = 0.5f

/** Screen distance between the two rays that measure one dp on the painting plane. */
internal const val SCALE_PROBE_DP = 100f

private const val MILLIS_PER_SECOND = 1_000f
private const val DRAW_START_SLOP_DP = 5f
private const val PINCH_CANCEL_WINDOW_MS = 220L

// 48 dp touch target, 40 dp ring, 28 dp dot — all from the spacing scale.
private val SWATCH_TOUCH_TARGET = SceneViewTokens.Space.xl + SceneViewTokens.Space.md
private val SWATCH_RING = SceneViewTokens.Space.xl + SceneViewTokens.Space.sm
private val SWATCH_DOT = SceneViewTokens.Space.lg + SceneViewTokens.Space.xs
private val SWATCH_RING_WIDTH = SceneViewTokens.Glass.borderWidth * 2

// ── Android Studio @Preview support ────────────────────────────────────────────

@Preview(name = "Demo (light)", showBackground = true)
@Composable
private fun FingerDrawingDemoPreview_Light() {
    SceneViewDemoTheme(darkTheme = false) {
        FingerDrawingDemo(onBack = {})
    }
}

@Preview(
    name = "Demo (dark)",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun FingerDrawingDemoPreview_Dark() {
    SceneViewDemoTheme(darkTheme = true) {
        FingerDrawingDemo(onBack = {})
    }
}

@Preview(name = "Controls only", showBackground = true)
@Composable
private fun FingerDrawingControlsPreview() {
    SceneViewDemoTheme(darkTheme = false) {
        Column(modifier = Modifier.padding(SceneViewTokens.Space.md)) {
            FingerDrawingControls(
                explainer = "Every stroke is a tube generated in Kotlin.",
                brush = rememberFingerBrush(),
                paint = FingerPaint.Studio,
                canUndo = true,
                onUndo = {},
                onClear = {},
            )
        }
    }
}

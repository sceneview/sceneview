package io.github.sceneview.demo.demos

import android.util.Log
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.sceneview.Aabb
import io.github.sceneview.CameraFit
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParseException
import io.github.sceneview.core.splat.SplatParser
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.LocalSplatWalkQa
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import io.github.sceneview.demo.common.demoStrings
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demoSideScenePadding
import io.github.sceneview.demo.demoStudioBackdrop
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.loadSplatCloud
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.node.SplatNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberSceneCameraState
import io.github.sceneview.sample.ui.LabeledSlider
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A real phone capture, bundled as the very file a scanning app exports: three raccoons on a
 * tree stump, filmed by walking around it, reconstructed as 233 808 coloured points.
 *
 * Source: the `racoonfamily.spz` sample published with Niantic's SPZ format (MIT). The bundled
 * copy is cropped to the subject by `tools/crop-spz.py` — 932 560 splats / 24 MB down to a
 * bundleable 3.1 MB — with every kept splat byte-identical to the capture.
 */
private const val SPLAT_ASSET = "splats/raccoon_family.spz"

/** Radius of the widest point kept, in the scan's meters: 99.4 % of its points are smaller. */
private const val MAX_POINT_RADIUS = 0.01f

/** Turns the three faces to the camera. */
private const val SCAN_TURN_DEGREES = -13f

/** The bundled scan stands on the ground, 1 m wide, round, and this high. */
private const val SCAN_HEIGHT = 0.78f

/**
 * Half the side of the box the camera frames, for a scan 0.5 m in radius. A round scan does not reach
 * the corners of its own box: framed on it, the scan is left with 60 % of the width of a phone.
 */
private const val SCAN_FRAME_RADIUS = 0.46f

/** A little longer than the default 28 mm, which stretches the near side of the scan. */
private const val SCAN_FOCAL_LENGTH_MM = 37.0

private const val TAG = "SplatPreviewDemo"

/**
 * **Open a 3D scan** — the demo answers one question a developer actually has: *what does a
 * capture made with Scaniverse / Polycam / Luma look like in my app, and what does it cost?*
 *
 * Everything on screen comes from the capture: the points it is drawn with, its size on disk, how
 * long it took to open. The single control is how many of those points you draw
 * ([io.github.sceneview.node.SplatNode.splatCount]): fewer are merged into larger ones, softer and
 * lighter, without re-exporting anything. A cheaper phone gets there by itself
 * ([io.github.sceneview.node.SplatNode.adaptiveDetail]).
 *
 * Rendering is [io.github.sceneview.node.SplatNode] (#2646): hardware-instanced oriented
 * gaussian ellipses, re-sorted back-to-front for the scene camera on a background thread whenever
 * it moves, so the translucent points composite correctly from every angle.
 *
 * The bundled scan is cut out by [withoutHaze] and stands in the app: the theme shows behind it and
 * it has a shadow. A scan the user opens can be a whole room or fade out into anything, so it keeps
 * every point and the black view.
 */
@Composable
fun SplatPreviewDemo(onBack: () -> Unit) {
    // Inspection mode (AS @Preview pane, Robolectric tests): bypass the Filament-backed body BEFORE any
    // rememberEngine() call — LayoutLib does not ship the native .so files. See GeometryDemo.
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(
            title = stringResource(R.string.demo_splat_preview_title),
            onBack = onBack,
        )
        return
    }

    val context = LocalContext.current
    val engine = rememberEngine()
    val renderer = rememberRenderer(engine)
    val camera = rememberSceneCameraState()
    val firstFrame = rememberFirstFrameState(engine)
    val walkQa = LocalSplatWalkQa.current

    val opened by rememberSaveable(stateSaver = OpenedModelSaver) {
        val pending = DemoSettings.openedModel?.takeIf { it.isSplat }
        if (pending != null) DemoSettings.openedModel = null
        mutableStateOf(pending)
    }
    // Decode the capture off the main thread (pure CPU, no Filament calls). Null while
    // loading — the SplatNode is only declared once the cloud is ready, mirroring the SDK's
    // "returns null while loading, always handle the null case" resource-loading contract.
    var scan by remember { mutableStateOf<LoadedScan?>(null) }
    var failure by remember { mutableStateOf<Int?>(null) }
    // How many of the captured points are drawn. 0 until the file is open, then the whole scan:
    // set with the scan, so the first frame that carries it carries all of it.
    var drawnPoints by remember { mutableIntStateOf(0) }
    // How many are on screen: fewer than asked on a phone whose GPU cannot draw them all, where
    // the node holds some back. The readout says this one, the slider keeps what was asked.
    var pointsOnScreen by remember { mutableIntStateOf(0) }
    LaunchedEffect(opened) {
        val file = opened
        try {
            val loaded = if (file != null) {
                val source = requireNotNull(file.file())
                val size = withContext(Dispatchers.IO) { source.length() }
                val startedAt = System.nanoTime()
                val cloud = loadSplatCloud(context, source.absolutePath)
                withContext(Dispatchers.Default) {
                    val framing = scanFraming(cloud, requireNotNull(file.format))
                    loadedScan(cloud, size.toInt(), startedAt, framing)
                }
            } else {
                val bytes = withContext(Dispatchers.IO) {
                    context.assets.open(SPLAT_ASSET).use { it.readBytes() }
                }
                withContext(Dispatchers.Default) {
                    val startedAt = System.nanoTime()
                    val cloud = SplatParser.parse(bytes).withoutHaze(MAX_POINT_RADIUS)
                    loadedScan(cloud, bytes.size, startedAt, framing = null)
                }
            }
            drawnPoints = loaded.cloud.count
            scan = loaded
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: OutOfMemoryError) {
            Log.w(TAG, "Insufficient memory for scan", error)
            failure = R.string.demo_splat_preview_large
            firstFrame.reportContentFailed()
        } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
            Log.w(TAG, "Failed to open scan", error)
            failure = if (error is SplatParseException && error.message?.contains("budget") == true) {
                R.string.demo_splat_preview_large
            } else if (file?.displayName?.endsWith(".splat", ignoreCase = true) == true) {
                R.string.demo_splat_preview_invalid
            } else {
                R.string.viewer_file_failed_body
            }
            firstFrame.reportContentFailed()
        }
    }
    val totalPoints = scan?.cloud?.count ?: 0
    // "Scene ready" is the scan on screen, not the empty stage it decodes behind (#4459).
    firstFrame.holdUntil(landed = scan != null, what = "scan")

    // The node sorts its points for the camera on a background thread and starts from the file's
    // own order. Frames presented before that first sort are not the scan's picture yet, so
    // they neither lift the loading cover nor count towards "Scene ready" (#4459).
    val splatNode = remember { arrayOfNulls<SplatNode>(1) }
    val cameraNode = rememberCameraNode(engine) { focalLength = SCAN_FOCAL_LENGTH_MM }
    LaunchedEffect(scan, walkQa) {
        val loaded = scan ?: return@LaunchedEffect
        walkQa?.onScanLoaded(loaded.cloud.count, loaded.decodeMillis)
    }
    LaunchedEffect(drawnPoints, totalPoints, walkQa) {
        walkQa?.onSliderValues(drawnPoints, totalPoints)
    }
    val onFrame = remember(firstFrame, walkQa) {
        { frameTimeNanos: Long ->
            // Read on each frame, written only when it changed: no recomposition per frame.
            splatNode[0]?.drawnSplatCount?.let { if (it != pointsOnScreen) pointsOnScreen = it }
            walkQa?.onFrame(frameTimeNanos, splatNode[0], cameraNode, renderer, firstFrame, drawnPoints)
            val sorting = !firstFrame.sceneReady.value && splatNode[0]?.let {
                awaitsFirstSort(it.drawnSplatCount, it.splatCount, it.isFrameActive)
            } == true
            if (!sorting) firstFrame.onFrame(frameTimeNanos)
        }
    }

    DemoScaffold(
        title = opened?.displayName ?: stringResource(R.string.demo_splat_preview_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        contentFailureLabel = failure?.let { stringResource(it) },
        loadingLabel = stringResource(R.string.demo_splat_preview_loading),
        themedStage = opened == null,
        peekHeader = scan?.let {
            val strings = demoStrings()
            if (opened == null) splatHeader(it.cloud.count, it.fileBytes, strings)
            else stringResource(
                R.string.demo_splat_preview_opened,
                ArDebugFormat.count(it.cloud.count, strings.locale),
                formatMegabytes(it.fileBytes, strings),
            )
        },
        onResetSettings = { drawnPoints = totalPoints },
        dock = listOf(recenterDockItem(camera::recenter)),
        controls = {
            if (failure == null) SplatPreviewControls(
                bundled = opened == null,
                drawnPoints = drawnPoints,
                // Until the node has drawn anything the readout follows the slider.
                pointsOnScreen = if (firstFrame.sceneReady.value) pointsOnScreen else drawnPoints,
                totalPoints = totalPoints,
                fileBytes = scan?.fileBytes ?: 0,
                decodeMillis = scan?.decodeMillis ?: 0,
                onDrawnPointsChange = { drawnPoints = it },
                sliderModifier = if (walkQa != null) {
                    Modifier.onGloballyPositioned { walkQa.onSliderBounds(it.boundsInWindow()) }
                } else Modifier,
            )
        },
    ) {
        // Nothing to draw while the file decodes: the loading cover is the screen until then.
        // A file that could not be opened still gets its stage, under the "could not load" card.
        val loaded = scan
        if (loaded == null && failure == null) return@DemoScaffold

        // The node re-sorts for the scene camera by itself as the orbit moves.
        val showNode: SplatNode.() -> Unit = {
            splatNode[0] = this
            // A screenshot test compares the whole scan, whatever GPU the emulator has: only
            // there does the node draw every point at once.
            adaptiveDetail = !DemoSettings.qaMode
        }
        if (opened == null) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val frame = demoSceneFrame()
                val fit = remember(frame.restingAspect) { bundledScanFit(frame.restingAspect) }
                SceneView(
                    modifier = Modifier.fillMaxSize().demoStudioBackdrop(frame.contentPadding).then(
                        if (walkQa != null) {
                            Modifier.onGloballyPositioned { walkQa.onSceneBounds(it.boundsInWindow()) }
                        } else Modifier
                    ),
                    contentPadding = frame.contentPadding,
                    // Not a SceneStage: its multisampling is paid on every overlapping point, and
                    // a splat's edges are soft already.
                    surfaceType = SurfaceType.TextureSurface,
                    isOpaque = false,
                    engine = engine,
                    renderer = renderer,
                    cameraNode = cameraNode,
                    cameraState = camera,
                    cameraManipulator = rememberCameraManipulator(
                        orbitHomePosition = fit.eye,
                        targetPosition = fit.target,
                    ),
                    autoCenterContent = false,
                    onFrame = onFrame,
                ) {
                    if (loaded != null) {
                        ContactShadow(size = Size(1.6f, 0f, 1.6f), intensity = 0.34f)
                        SplatNode(
                            splatCloud = loaded.cloud,
                            splatCount = drawnPoints,
                            scaleToUnits = 1f,
                            centerOrigin = Position(y = -1f), // stands on the ground
                            rotation = Rotation(y = SCAN_TURN_DEGREES),
                            apply = showNode,
                        )
                    }
                }
            }
        } else {
            // Start at the scan's own eye and target as soon as the file opens.
            val framing = loaded?.framing
            SceneView(
                modifier = Modifier.fillMaxSize(),
                contentPadding = demoSideScenePadding(),
                engine = engine,
                cameraState = camera,
                cameraManipulator = rememberCameraManipulator(
                    orbitHomePosition = framing?.cameraPosition ?: DEFAULT_CAMERA_POSITION,
                    targetPosition = framing?.target ?: Position(0f),
                ),
                onFrame = onFrame,
            ) {
                if (loaded != null && framing != null) SplatNode(
                    splatCloud = loaded.cloud,
                    splatCount = drawnPoints,
                    rotation = framing.rotation,
                    apply = showNode,
                )
            }
        }
    }
}

/**
 * The cloud without its widest points. A capture fills what the phone saw badly, under the ground
 * and behind the subject, with a few very large points. They pass for a dark haze on black, and
 * for a stain on any other background.
 */
internal fun SplatCloud.withoutHaze(maxRadius: Float): SplatCloud {
    fun isSharp(i: Int) = (0..2).all { axis -> scales[i * 3 + axis] <= maxRadius }
    // Counted first: a list would box a quarter of a million indices while both clouds are in memory.
    val kept = IntArray((0 until count).count(::isSharp))
    var next = 0
    for (i in 0 until count) if (isSharp(i)) kept[next++] = i
    fun FloatArray.pick(stride: Int) =
        FloatArray(kept.size * stride) { this[kept[it / stride] * stride + it % stride] }
    return SplatCloud(
        count = kept.size,
        positions = positions.pick(3),
        scales = scales.pick(3),
        rotations = rotations.pick(4),
        colors = colors.pick(3),
        opacities = opacities.pick(1),
    )
}

private fun loadedScan(cloud: SplatCloud, bytes: Int, startedAt: Long, framing: ScanFraming?) =
    LoadedScan(cloud, framing, bytes, (System.nanoTime() - startedAt) / 1_000_000)

/** The decoded capture plus the facts the screen reports about the file it came from. */
private data class LoadedScan(
    val cloud: SplatCloud,
    /** Where to see an opened scan from. `null` for the bundled one, see [bundledScanFit]. */
    val framing: ScanFraming?,
    val fileBytes: Int,
    val decodeMillis: Long,
)

/**
 * Stateless controls panel for [SplatPreviewDemo]. Kept separate so a Robolectric test can
 * capture it in pure JVM (no Filament). See GeometryDemo.
 */
@Composable
internal fun SplatPreviewControls(
    drawnPoints: Int,
    totalPoints: Int,
    fileBytes: Int,
    decodeMillis: Long,
    onDrawnPointsChange: (Int) -> Unit,
    pointsOnScreen: Int = drawnPoints,
    bundled: Boolean = true,
    sliderModifier: Modifier = Modifier,
) {
    val strings = demoStrings()
    if (bundled) {
        Text(
            text = stringResource(R.string.demo_splat_preview_intro),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
    LabeledSlider(
        label = stringResource(R.string.demo_splat_preview_points_label),
        value = drawnPoints.toFloat(),
        onValueChange = { onDrawnPointsChange(it.toInt()) },
        valueRange = 0f..totalPoints.coerceAtLeast(1).toFloat(),
        valueText = stringResource(
            R.string.demo_splat_preview_points_value,
            ArDebugFormat.count(pointsOnScreen, strings.locale),
            ArDebugFormat.count(totalPoints, strings.locale),
        ),
        enabled = totalPoints > 0,
        sliderModifier = sliderModifier,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.demo_splat_preview_points_hint),
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = if (totalPoints > 0) {
            stringResource(
                if (bundled) R.string.demo_splat_preview_file else R.string.demo_splat_preview_timing,
                formatMegabytes(fileBytes, strings),
                decodeMillis.toInt(),
            )
        } else {
            stringResource(if (bundled) R.string.demo_splat_preview_file_loading else R.string.demo_splat_preview_loading)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Whether the scan on screen is still in the file's own order. A node that is [active] with only
 * some of its [asked] splats [drawn] shows a sorted, merged scan that gains detail while the GPU
 * keeps up: ten more seconds on a Galaxy A05s, spent looking at the scan rather than at a cover.
 */
internal fun awaitsFirstSort(drawn: Int, asked: Int, active: Boolean): Boolean =
    active && (drawn == 0 || drawn >= asked)

internal fun splatHeader(points: Int, fileBytes: Int, strings: DemoStrings): String =
    strings.get(R.string.demo_splat_preview_peek, ArDebugFormat.count(points, strings.locale), formatMegabytes(fileBytes, strings))

private fun formatMegabytes(bytes: Int, strings: DemoStrings): String =
    strings.get(R.string.demo_splat_preview_megabytes, bytes / 1024f / 1024f)

// ── Orbit home framing ─────────────────────────────────────────────────────────

/** Orbit home and target for a capture, derived from the cloud itself — no hand-picked numbers. */
internal data class ScanFraming(val target: Position, val cameraPosition: Position, val rotation: Rotation)

/**
 * Frames the bundled scan, seen from a little above, in a free area of [aspect] (width / height): it
 * spans nearly the whole width of a phone held upright, and two thirds of the height of a wide one.
 */
internal fun bundledScanFit(aspect: Float): CameraFit = checkNotNull(
    fitCameraToBounds(
        bounds = Aabb(
            center = Position(y = SCAN_HEIGHT / 2f),
            halfExtent = Position(SCAN_FRAME_RADIUS, SCAN_HEIGHT / 2f, SCAN_FRAME_RADIUS),
        ),
        direction = Direction(y = -0.31f, z = -0.95f),
        verticalFovDegrees = verticalFovDegreesForFocalLength(SCAN_FOCAL_LENGTH_MM),
        aspect = aspect.toDouble(),
        widthFill = 1f,
        heightFill = 0.65f,
    )
) { "the scan has a volume to frame" }

/** Fallback for the empty scene behind the error card when the file could not be opened. */
private val DEFAULT_CAMERA_POSITION = Position(z = 2f)

/**
 * Filament derives its projection from a **35 mm-equivalent focal length against a 24 mm-high
 * sensor** (`CameraNode.focalLength` defaults to 28 mm, applied via `setLensProjection`), so the
 * vertical half-angle is `atan((24 / 2) / focalLength)` and the horizontal one is the vertical
 * scaled by the aspect ratio. In portrait that makes **width the binding constraint**.
 */
private const val SENSOR_HEIGHT_MM = 24.0f
private const val DEFAULT_FOCAL_LENGTH_MM = 28.0f

/** Pixel-class portrait viewport (1080x2400). The SceneView band is shorter, hence wider — using
 *  the full-screen ratio is the conservative choice: any real viewport has more horizontal room. */
private const val PORTRAIT_ASPECT = 9f / 20f

/** Fraction of the frame's half-width the framed radius is allowed to fill — the "small margin". */
private const val FRAME_FILL = 0.95f

/**
 * Fraction of the capture the framing is required to contain. A real capture has no silhouette:
 * it fades out into whatever the phone happened to see — grass, ground, a blurred hedge. Framing
 * on the outermost splat would push the subject into the distance to keep that fringe on screen,
 * so the home shot contains the **median half** of the points and lets the fringe spill off the
 * edges, which is what a photographer would do.
 */
private const val SUBJECT_QUANTILE = 0.5f

/** Elevation of the orbit home above the target (~3.6°), a slightly-above-eye-line look. */
private const val HOME_TILT_RADIANS = 0.06241f

/**
 * Distance at which a sphere of [radius] is fully contained with a [fill] margin, for a
 * vertical-fit perspective camera of [focalLengthMm] at [aspect].
 *
 * The sphere is bounded by the frustum where the view ray is **tangent** to it, so the containing
 * distance is `radius / sin(halfAngle)` — not `radius / tan(halfAngle)`, which frames the flat disc
 * through the centre and still clips a sphere's silhouette. `internal` so the arithmetic is
 * unit-testable without a Filament engine.
 */
internal fun splatFramingDistance(
    radius: Float,
    aspect: Float = PORTRAIT_ASPECT,
    focalLengthMm: Float = DEFAULT_FOCAL_LENGTH_MM,
    fill: Float = FRAME_FILL,
): Float {
    val tanHalfVertical = (SENSOR_HEIGHT_MM / 2f) / focalLengthMm
    // Portrait: aspect < 1, so the horizontal angle is the narrower of the two and binds first.
    val tanHalfHorizontal = aspect * tanHalfVertical
    val sinHalfHorizontal = tanHalfHorizontal / sqrt(1f + tanHalfHorizontal * tanHalfHorizontal)
    return radius / (sinHalfHorizontal * fill)
}

/**
 * Frames [cloud] from its own geometry: the target is the centroid of the points, the distance is
 * [splatFramingDistance] applied to the radius containing [SUBJECT_QUANTILE] of them. Pure math on
 * the decoded arrays — `internal` and Filament-free, so it is unit-tested directly.
 */
internal fun scanFraming(
    cloud: SplatCloud,
    format: ModelFormat = ModelFormat.SPZ,
    aspect: Float = PORTRAIT_ASPECT,
): ScanFraming {
    val count = cloud.count
    var sumX = 0.0
    var sumY = 0.0
    var sumZ = 0.0
    for (i in 0 until count) {
        sumX += cloud.positions[i * 3]
        sumY += cloud.positions[i * 3 + 1]
        sumZ += cloud.positions[i * 3 + 2]
    }
    val center = Position(
        x = (sumX / count).toFloat(),
        y = (sumY / count).toFloat(),
        z = (sumZ / count).toFloat(),
    )

    val radii = FloatArray(count) { i ->
        val dx = cloud.positions[i * 3] - center.x
        val dy = cloud.positions[i * 3 + 1] - center.y
        val dz = cloud.positions[i * 3 + 2] - center.z
        sqrt(dx * dx + dy * dy + dz * dz)
    }
    radii.sort()
    // A single point or coincident centres still have a visible extent. Never put the camera
    // exactly at its target, even for a tiny capture.
    val subjectRadius = radii[((count - 1) * SUBJECT_QUANTILE).toInt()].takeIf { it > 0f }
        ?: 3f * cloud.scales.max()

    val distance = splatFramingDistance(radius = subjectRadius.coerceAtLeast(0.01f), aspect = aspect)
    // INRIA PLY and raw SPLAT keep the trainer's Y-down, Z-forward axes. A half-turn
    // around X preserves every radius, so only the center needs converting to world space.
    val yDown = format == ModelFormat.PLY_SPLAT || format == ModelFormat.SPLAT
    val target = if (yDown) Position(center.x, -center.y, -center.z) else center
    return ScanFraming(
        rotation = Rotation(x = if (yDown) 180f else 0f),
        target = target,
        cameraPosition = Position(
            x = target.x,
            y = target.y + distance * sin(HOME_TILT_RADIANS),
            z = target.z + distance * cos(HOME_TILT_RADIANS),
        ),
    )
}

// ── Android Studio @Preview support ────────────────────────────────────────────

@Preview(name = "Demo (light)", showBackground = true)
@Composable
private fun SplatPreviewDemoPreview_Light() {
    SceneViewDemoTheme(darkTheme = false) {
        SplatPreviewDemo(onBack = {})
    }
}

@Preview(name = "Demo (dark)", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SplatPreviewDemoPreview_Dark() {
    SceneViewDemoTheme(darkTheme = true) {
        SplatPreviewDemo(onBack = {})
    }
}

@Preview(name = "Controls only", showBackground = true)
@Composable
private fun SplatPreviewControlsPreview() {
    SceneViewDemoTheme(darkTheme = false) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(16.dp),
        ) {
            SplatPreviewControls(
                drawnPoints = 233_808,
                totalPoints = 233_808,
                fileBytes = 3_305_000,
                decodeMillis = 420,
                onDrawnPointsChange = {},
            )
        }
    }
}

@file:OptIn(ExperimentalSceneViewApi::class) // DebugStats

package io.github.sceneview.demo.demos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.filament.View.AntiAliasing
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demoSceneFrame
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.DebugOverlayLattice
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.demoAccent
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowFootprint
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.utils.DebugStats
import io.github.sceneview.utils.rememberDebugStats
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * How many nodes this device renders at 60 fps: a block of spheres, a live reading of the frame
 * rate, and a test that grows the block from 1 to 1 000 spheres.
 *
 * What it shows a developer:
 * - **Reading the frame rate costs no frame.** `onFrame` feeds [DebugStats], which holds plain
 *   fields, and [DebugOverlayHud] looks at them four times a second. Compose state written from
 *   `onFrame` would recompose the screen on every frame to show its own frame rate.
 * - **A scene at rest renders nothing.** The reading then says "idle". The card that says it keeps
 *   its height, because the scene is framed in the room the card leaves: see [DebugOverlayHud].
 * - **A see-through scene framed by hand**: `isOpaque = false` over a Compose background,
 *   [fitCameraToBounds] on the box of the block, a `ContactShadow` on its floor. On a screen that
 *   needs no Recenter button, `SceneView(stage = SceneStage.Studio)` does all three.
 */
@Composable
fun DebugOverlayDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_debug_overlay_title), onBack = onBack)
        return
    }

    // The spheres asked for, those already there, and the block they fill.
    var targetCount by rememberSaveable { mutableIntStateOf(DebugOverlayLattice.DEFAULT_NODE_COUNT) }
    var currentCount by remember { mutableIntStateOf(minOf(targetCount, DebugOverlayLattice.DEFAULT_NODE_COUNT)) }
    var capacity by rememberSaveable { mutableIntStateOf(DebugOverlayLattice.DEFAULT_NODE_COUNT) }
    val lattice = remember(capacity) { DebugOverlayLattice(capacity) }
    var stressRunning by remember { mutableStateOf(false) }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val firstFrame = rememberFirstFrameState(engine)
    val stats = rememberDebugStats()
    val recenter = rememberCameraRecenter()

    var firstSlowCount by remember { mutableIntStateOf(0) }
    var stressTested by remember { mutableStateOf(false) }
    var measuredCount by remember { mutableIntStateOf(0) }

    LifecycleAwareLaunchedEffect(stressRunning) {
        if (!stressRunning) return@LifecycleAwareLaunchedEffect
        delay(1_000)
        var slowSamples = 0
        var candidateCount = 0
        while (stressRunning) {
            measuredCount = currentCount
            if (stats.fps > 0f && stats.fps < 55f) {
                if (slowSamples == 0) candidateCount = currentCount
                slowSamples++
                if (slowSamples >= 3 && firstSlowCount == 0) firstSlowCount = candidateCount
            } else {
                slowSamples = 0
            }
            delay(250)
        }
    }

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accentColor = MaterialTheme.demoAccent
    val compactHeight = isDemoCompactHeight()
    val primaryMaterial = rememberMaterialInstance(
        materialLoader, accentColor, metallic = 0.25f, roughness = 0.22f,
    )
    val silverMaterial = rememberMaterialInstance(
        materialLoader,
        if (isDark) SECONDARY_CELL_DARK else SECONDARY_CELL_LIGHT,
        metallic = 0.65f,
        roughness = 0.24f,
    )

    val fpsHistory = remember { FloatArray(FPS_HISTORY_SIZE) }
    val fpsCursor = remember { FpsCursor() }

    LaunchedEffect(targetCount) {
        while (currentCount < targetCount) {
            currentCount = minOf(targetCount, currentCount + SPAWN_BATCH_SIZE)
            delay(SPAWN_FRAME_DELAY_MS)
        }
    }

    val show: (Int) -> Unit = { count ->
        capacity = count
        targetCount = count
        currentCount = minOf(currentCount, count)
    }

    val toggleStressTest: () -> Unit = {
        stressRunning = !stressRunning
        if (stressRunning) {
            // The whole block is framed from the start: the test only ever adds spheres to it.
            capacity = DebugOverlayLattice.STRESS_TARGET
            targetCount = 1
            currentCount = 1
            firstSlowCount = 0
            measuredCount = 0
            stressTested = true
        }
    }

    val resetPreset: () -> Unit = {
        stressRunning = false
        show(DebugOverlayLattice.DEFAULT_NODE_COUNT)
        firstSlowCount = 0
        measuredCount = 0
        stressTested = false
    }

    val status = when {
        firstSlowCount > 0 ->
            pluralStringResource(R.plurals.demo_debug_overlay_threshold, firstSlowCount, firstSlowCount)
        stressRunning -> pluralStringResource(R.plurals.demo_debug_overlay_measuring, currentCount, currentCount)
        stressTested && measuredCount > 0 ->
            pluralStringResource(R.plurals.demo_debug_overlay_no_threshold, measuredCount, measuredCount)
        else -> stringResource(R.string.demo_debug_overlay_prompt)
    }

    DemoScaffold(
        title = stringResource(R.string.demo_debug_overlay_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        themedStage = true,
        onResetSettings = resetPreset,
        dock = listOf(
            DockItem(
                icon = if (stressRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                label = stringResource(
                    if (stressRunning) R.string.demo_debug_overlay_dock_stop
                    else R.string.demo_debug_overlay_dock_start
                ),
                onClick = toggleStressTest,
                enabled = currentCount >= targetCount || stressRunning,
                selected = stressRunning,
            ),
            DockItem(
                icon = Icons.Rounded.Refresh,
                label = stringResource(R.string.demo_debug_overlay_reset),
                onClick = resetPreset,
            ),
            recenterDockItem(recenter),
        ),
        bottomOverlay = if (compactHeight) null else {
            {
                // The count changes ten times a second while the test looks for a dip: only a
                // result is worth interrupting a screen reader for.
                DebugStatusPill(text = status, announce = !stressRunning || firstSlowCount > 0)
            }
        },
        topOverlay = {
            DebugOverlayHud(
                stats = stats,
                fpsHistory = fpsHistory,
                fpsCursor = fpsCursor,
                compact = compactHeight || LocalDensity.current.fontScale > 1f,
                modifier = Modifier
                    .align(Alignment.Start)
                    .padding(horizontal = SceneViewTokens.Space.md)
                    .widthIn(max = if (compactHeight) HUD_COMPACT_WIDTH else HUD_MAX_WIDTH),
            )
        },
        controls = {
            HintText(stringResource(R.string.demo_debug_overlay_explainer))
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))
            // Also here: a phone held sideways has no room for the pill over the scene.
            Text(status, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                Text(
                    stringResource(R.string.demo_debug_overlay_nodes_target, currentCount, targetCount),
                    style = MaterialTheme.typography.labelLarge,
                )

                val spawning = currentCount < targetCount
                if (spawning) {
                    LinearProgressIndicator(
                        progress = {
                            if (targetCount > 0) currentCount.toFloat() / targetCount else 1f
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.demo_debug_overlay_spawning, currentCount, targetCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val controlsEnabled = !spawning && !stressRunning
                    DebugOverlayLattice.PRESETS.forEach { preset ->
                        OutlinedButton(
                            onClick = { show(preset) },
                            enabled = controlsEnabled,
                        ) {
                            Text(stringResource(R.string.demo_debug_overlay_preset, preset))
                        }
                    }
                    OutlinedButton(
                        onClick = resetPreset,
                        enabled = controlsEnabled,
                    ) {
                        Text(stringResource(R.string.demo_debug_overlay_reset))
                    }
                }

                Button(onClick = toggleStressTest, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (stressRunning) {
                            stringResource(R.string.demo_debug_overlay_stop)
                        } else {
                            stringResource(R.string.demo_debug_overlay_start, DebugOverlayLattice.STRESS_TARGET)
                        }
                    )
                }
            }
        },
    ) {
        LaunchedEffect(stressRunning) {
            if (!stressRunning) return@LaunchedEffect
            val start = System.nanoTime()
            while (isActive && stressRunning) {
                val elapsedMs = (System.nanoTime() - start) / 1_000_000L
                val progress = (elapsedMs.toFloat() / STRESS_DURATION_MS).coerceIn(0f, 1f)
                val want = (1 + (DebugOverlayLattice.STRESS_TARGET - 1) * progress).toInt()
                if (want != targetCount) targetCount = want
                if (progress >= 1f) {
                    stressRunning = false
                    break
                }
                delay(STRESS_TICK_MS)
            }
        }

        val ground = LocalStageChrome.current.ground
        val studioBackdrop = remember(isDark, ground) {
            Brush.radialGradient(listOf(if (isDark) Atelier.InkSurfaceHigh else Color.White, ground))
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(studioBackdrop)) {
            val frame = demoSceneFrame()
            val home = remember(lattice, frame.restingAspect) {
                fitCameraToBounds(
                    bounds = lattice.bounds,
                    direction = CAMERA_DIRECTION,
                    verticalFovDegrees = verticalFovDegreesForFocalLength(FOCAL_LENGTH_MM),
                    aspect = frame.restingAspect.toDouble(),
                    widthFill = CAMERA_FILL,
                    heightFill = CAMERA_FILL,
                )
            }
            SceneView(
                modifier = Modifier.fillMaxSize(),
                surfaceType = SurfaceType.TextureSurface,
                isOpaque = false,
                engine = engine,
                view = view,
                materialLoader = materialLoader,
                renderInvalidator = renderInvalidator,
                cameraNode = rememberCameraNode(engine) { focalLength = FOCAL_LENGTH_MM },
                // A new key is a new orbit at the same start: the camera glides back, the scene stays.
                cameraManipulator = rememberCameraManipulator(
                    orbitHomePosition = home?.eye,
                    targetPosition = home?.target,
                    key = recenter.generation,
                ),
                contentPadding = frame.contentPadding,
                autoCenterContent = false,
                onFrame = { frameTimeNanos ->
                    firstFrame.onFrame(frameTimeNanos)
                    stats.onFrame(frameTimeNanos, nodeCount = currentCount)
                    fpsHistory[fpsCursor.head] = stats.fps
                    fpsCursor.advance(fpsHistory.size)
                },
            ) {
                LatticeShadow(lattice, currentCount, if (isDark) SHADOW_ON_DARK else SHADOW_ON_LIGHT)
                repeat(currentCount) { i ->
                    key(i) {
                        SphereNode(
                            radius = DebugOverlayLattice.NODE_RADIUS,
                            position = remember(lattice) { lattice.positionOf(i) },
                            materialInstance = if (lattice.isAccent(i)) primaryMaterial else silverMaterial,
                        )
                    }
                }
            }
            // After SceneView, which writes its own preset first. FXAA would blend the outline of the
            // spheres with the transparent black around them, not with the background behind the view.
            LaunchedEffect(view) {
                view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
                    enabled = true
                    sampleCount = 4
                }
                view.antiAliasing = AntiAliasing.NONE
                renderInvalidator.requestRender()
            }
        }
    }
}

/** A soft pool under the spheres that are there, which grows with them. */
@Composable
private fun SceneScope.LatticeShadow(lattice: DebugOverlayLattice, count: Int, intensity: Float) {
    val whole = lattice.bounds.extents
    val pool = remember(lattice, count) { lattice.footprintOf(count) }
    val half = pool.halfExtent
    val narrow = minOf(half.x, half.z)
    ContactShadow(
        size = Size(x = whole.x * SHADOW_REACH, z = whole.z * SHADOW_REACH),
        position = pool.center,
        intensity = intensity,
        footprint = ContactShadowFootprint(
            halfU = half.x * SHADOW_CORE,
            halfV = half.z * SHADOW_CORE,
            fade = narrow * (SHADOW_REACH - SHADOW_CORE),
            cornerRadius = narrow * SHADOW_CORE,
        ),
    )
}

/** Where the next frame rate goes in the history: plain fields, written on every rendered frame. */
private class FpsCursor {
    var head = 0
        private set
    var size = 0
        private set

    fun advance(capacity: Int) {
        head = (head + 1) % capacity
        if (size < capacity) size++
    }
}

@Composable
private fun DebugStatusPill(text: String, announce: Boolean) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = chrome.onGlass,
        minLines = 2,
        modifier = Modifier
            .widthIn(max = STATUS_MAX_WIDTH)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm)
            .semantics { if (announce) liveRegion = LiveRegionMode.Polite },
    )
}

/** What the card shows, as last read. */
private data class HudReading(
    val fps: Float,
    val frameTimeMs: Float,
    val nodeCount: Int,
    val isIdle: Boolean,
    val historyHead: Int,
    val historySize: Int,
)

/**
 * The live card. It reads [stats] four times a second and is only drawn again when a value changed:
 * over a scene at rest, none does.
 *
 * Its height never depends on what it says: a line per reading, in every language and text size.
 * The scaffold measures the card and the scene is framed in the room it leaves, so a card that took
 * one more line to say "idle" would move the scene, which draws, which ends "idle", without end.
 */
@Composable
private fun DebugOverlayHud(
    stats: DebugStats,
    fpsHistory: FloatArray,
    fpsCursor: FpsCursor,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    fun read() = HudReading(
        stats.fps, stats.frameTimeMs, stats.nodeCount, stats.isIdle(), fpsCursor.head, fpsCursor.size,
    )
    var reading by remember { mutableStateOf(read()) }
    LifecycleAwareLaunchedEffect(Unit) {
        while (true) {
            reading = read()
            delay(250)
        }
    }

    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.md)
    val isIdle = reading.isIdle
    val fps = reading.fps

    Column(
        modifier = modifier
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(SceneViewTokens.Space.sm),
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        val statusColor = when {
            isIdle -> chrome.liveAccent
            fps >= 55f -> chrome.liveAccent
            fps >= 30f -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.error
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            Box(
                modifier = Modifier
                    .size(STATUS_DOT_SIZE)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            HudLine(
                text = when {
                    compact && isIdle -> stringResource(R.string.demo_debug_overlay_fps_idle_compact)
                    compact -> stringResource(R.string.demo_debug_overlay_fps_compact, fps, reading.frameTimeMs)
                    isIdle -> stringResource(R.string.demo_debug_overlay_fps_idle)
                    else -> stringResource(R.string.demo_debug_overlay_fps, fps)
                },
                color = chrome.onGlass,
            )
        }

        val nodes = reading.nodeCount
        val triangles = ArDebugFormat.count(nodes * TRIS_PER_SPHERE, LocalLocale.current.platformLocale)
        if (compact) {
            HudLine(
                text = pluralStringResource(R.plurals.demo_debug_overlay_nodes_compact, nodes, nodes, triangles),
                color = chrome.onGlassMuted,
                lines = if (LocalDensity.current.fontScale > 1.4f) 2 else 1,
            )
        } else {
            HudLine(
                text = if (isIdle) {
                    stringResource(R.string.demo_debug_overlay_frame_idle)
                } else {
                    stringResource(R.string.demo_debug_overlay_frame, reading.frameTimeMs)
                },
                color = chrome.onGlassMuted,
            )
            HudLine(stringResource(R.string.demo_debug_overlay_nodes, nodes), chrome.onGlass)
            HudLine(stringResource(R.string.demo_debug_overlay_triangles, triangles), chrome.onGlassMuted)
            Text(
                stringResource(R.string.demo_debug_overlay_sparkline),
                style = MaterialTheme.typography.labelSmall,
                color = chrome.onGlassMuted,
            )
        }

        val referenceColor = chrome.edgeRing
        val plotColor = chrome.accent
        val referenceWidth = SceneViewTokens.Glass.borderWidth
        val plotWidth = SceneViewTokens.Layout.selectedOutlineWidth
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(SPARKLINE_HEIGHT),
        ) {
            val w = size.width
            val h = size.height
            val refY = h - (60f / 120f) * h
            drawLine(
                color = referenceColor,
                start = Offset(0f, refY),
                end = Offset(w, refY),
                strokeWidth = referenceWidth.toPx(),
            )
            val n = reading.historySize
            if (n <= 1) return@Canvas
            val maxFps = 120f
            val path = Path()
            val capacity = fpsHistory.size
            val start = if (n < capacity) 0 else reading.historyHead
            for (i in 0 until n) {
                val idx = (start + i) % capacity
                val v = fpsHistory[idx].coerceIn(0f, maxFps)
                val x = w * i / (n - 1)
                val y = h - (v / maxFps) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = plotColor,
                style = Stroke(width = plotWidth.toPx()),
            )
        }
    }
}

/** [HUD][DebugOverlayHud] text: [lines] lines, no more and no less, whatever the text. */
@Composable
private fun HudLine(text: String, color: Color, lines: Int = 1) = BasicText(
    text = text,
    style = MaterialTheme.typography.labelSmall.copy(color = color, fontFamily = FontFamily.Monospace),
    minLines = lines,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
)

private const val TRIS_PER_SPHERE = 1152L
private const val SPAWN_BATCH_SIZE = 16
private const val SPAWN_FRAME_DELAY_MS = 16L
private const val FPS_HISTORY_SIZE = 120
private const val STRESS_DURATION_MS = 10_000L
private const val STRESS_TICK_MS = 50L

/** A short telephoto: the default 28 mm stretches the near corner of the block. */
private const val FOCAL_LENGTH_MM = 37.0

/** From the camera to the block: 28° to its right and 18° above. */
private val CAMERA_DIRECTION = Direction(x = -0.4465f, y = -0.3090f, z = -0.8397f)

/** Share of the free room the block spans. */
private const val CAMERA_FILL = 0.72f

/** The shadow is whole up to [SHADOW_CORE] of the footprint and gone at [SHADOW_REACH] of it. */
private const val SHADOW_CORE = 0.55f
private const val SHADOW_REACH = 1.45f
private const val SHADOW_ON_LIGHT = 0.30f
private const val SHADOW_ON_DARK = 0.18f

private val HUD_MAX_WIDTH = 280.dp
private val HUD_COMPACT_WIDTH = 230.dp
private val STATUS_MAX_WIDTH = 340.dp
private val SPARKLINE_HEIGHT = 24.dp
private val STATUS_DOT_SIZE = 8.dp
private val SECONDARY_CELL_LIGHT = Color(0xFFE1E6F0)
private val SECONDARY_CELL_DARK = Color(0xFFB4C0D4)

@Preview(name = "Performance test (light)", showBackground = true)
@Composable
private fun DebugOverlayDemoPreviewLight() {
    SceneViewDemoTheme(darkTheme = false) { DebugOverlayDemo(onBack = {}) }
}

@Preview(
    name = "Performance test (dark)",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DebugOverlayDemoPreviewDark() {
    SceneViewDemoTheme(darkTheme = true) { DebugOverlayDemo(onBack = {}) }
}

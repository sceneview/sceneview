@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.util.Log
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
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
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.utils.DebugStats
import io.github.sceneview.utils.rememberDebugStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Real-time GPU performance benchmark staged on [SceneStage.Studio].
 *
 * Opens with a crisp 3 × 3 × 3 volumetric lattice of dual-finish PBR spheres grounded cleanly by
 * [SceneStage.Studio] so developers immediately evaluate shadow framing, lighting and draw-call
 * headroom before ramping up to 1 000 nodes while monitoring live FPS, frame time, triangle
 * count and rolling frame-delivery sparkline inside a liquid-glass telemetry HUD.
 */
@Composable
fun DebugOverlayDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_debug_overlay_title), onBack = onBack)
        return
    }

    var targetCount by rememberSaveable { mutableIntStateOf(DebugOverlayLattice.DEFAULT_NODE_COUNT) }
    var currentCount by remember { mutableIntStateOf(DebugOverlayLattice.DEFAULT_NODE_COUNT) }
    var stressRunning by remember { mutableStateOf(false) }
    var stressAborted by remember { mutableStateOf(false) }
    var stageResetTick by remember { mutableIntStateOf(0) }

    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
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
        if (currentCount > targetCount) {
            currentCount = targetCount
            stageResetTick++
            return@LaunchedEffect
        }
        try {
            while (currentCount < targetCount) {
                currentCount = minOf(targetCount, currentCount + SPAWN_BATCH_SIZE)
                delay(SPAWN_FRAME_DELAY_MS)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Log.e(TAG, "Spawn aborted at $currentCount / $targetCount", t)
            stressRunning = false
            stressAborted = true
        }
    }

    val toggleStressTest: () -> Unit = {
        stressAborted = false
        stressRunning = !stressRunning
        if (stressRunning) {
            targetCount = 1
            currentCount = 1
            firstSlowCount = 0
            measuredCount = 0
            stressTested = true
            stageResetTick++
        }
    }

    val resetPreset: () -> Unit = {
        stressAborted = false
        stressRunning = false
        targetCount = DebugOverlayLattice.DEFAULT_NODE_COUNT
        currentCount = DebugOverlayLattice.DEFAULT_NODE_COUNT
        firstSlowCount = 0
        measuredCount = 0
        stressTested = false
        stageResetTick++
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
                DebugStatusPill(
                    text = when {
                        stressAborted -> stringResource(R.string.demo_debug_overlay_aborted)
                        firstSlowCount > 0 -> stringResource(R.string.demo_debug_overlay_threshold, firstSlowCount)
                        stressRunning -> stringResource(R.string.demo_debug_overlay_measuring, currentCount)
                        stressTested && measuredCount > 0 ->
                            stringResource(R.string.demo_debug_overlay_no_threshold, measuredCount)
                        else -> stringResource(R.string.demo_debug_overlay_prompt)
                    },
                    isError = stressAborted,
                )
            }
        },
        topOverlay = {
            val narrowHud = compactHeight || LocalDensity.current.fontScale > 1.4f
            DebugOverlayHud(
                stats = stats,
                fpsHistory = fpsHistory,
                fpsCursor = fpsCursor,
                compact = narrowHud,
                modifier = Modifier
                    .align(Alignment.Start)
                    .padding(horizontal = SceneViewTokens.Space.md)
                    .widthIn(max = if (compactHeight) HUD_COMPACT_WIDTH else HUD_MAX_WIDTH),
            )
        },
        controls = {
            HintText(stringResource(R.string.demo_debug_overlay_explainer))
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

                if (stressAborted) {
                    Text(
                        stringResource(R.string.demo_debug_overlay_aborted),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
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
                            onClick = {
                                stressAborted = false
                                targetCount = preset
                            },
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
            key(recenter.generation, stageResetTick) {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = demoSceneFrame().contentPadding,
                    engine = engine,
                    materialLoader = materialLoader,
                    autoCenterContent = false,
                    stage = SceneStage(darkBackground = isDark),
                    onFrame = { frameTimeNanos ->
                        firstFrame.onFrame(frameTimeNanos)
                        stats.onFrame(frameTimeNanos, nodeCount = currentCount)
                        fpsHistory[fpsCursor.head] = stats.fps
                        fpsCursor.advance(fpsHistory.size)
                    },
                ) {
                    repeat(currentCount) { i ->
                        key(i, currentCount) {
                            val pos = remember(i, currentCount) {
                                DebugOverlayLattice.positionOf(i, currentCount)
                            }
                            val cellMaterial = if (DebugOverlayLattice.isAccentCell(i, currentCount)) {
                                primaryMaterial
                            } else {
                                silverMaterial
                            }
                            SphereNode(
                                radius = DebugOverlayLattice.NODE_RADIUS,
                                position = pos,
                                materialInstance = cellMaterial,
                            )
                        }
                    }
                }
            }
        }
    }
}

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
private fun DebugStatusPill(text: String, isError: Boolean) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (isError) MaterialTheme.colorScheme.error else chrome.onGlass,
        modifier = Modifier
            .widthIn(max = STATUS_MAX_WIDTH)
            .overMediaEdge(shape, ring = chrome.edgeRing, halo = chrome.edgeHalo)
            .clip(shape)
            .background(chrome.glass)
            .padding(horizontal = SceneViewTokens.Space.md, vertical = SceneViewTokens.Space.sm),
    )
}

@Composable
private fun DebugOverlayHud(
    stats: DebugStats,
    fpsHistory: FloatArray,
    fpsCursor: FpsCursor,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleAwareLaunchedEffect(Unit) {
        while (true) {
            delay(250)
            tick++
        }
    }
    @Suppress("UNUSED_EXPRESSION") tick

    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.md)
    val isIdle = stats.isIdle()
    val fps = stats.fps
    val fpsHistoryHead = fpsCursor.head
    val fpsHistorySize = fpsCursor.size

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
            BasicText(
                text = when {
                    compact && isIdle -> stringResource(R.string.demo_debug_overlay_fps_idle_compact)
                    compact -> stringResource(R.string.demo_debug_overlay_fps_compact, fps, stats.frameTimeMs)
                    isIdle -> stringResource(R.string.demo_debug_overlay_fps_idle)
                    else -> stringResource(R.string.demo_debug_overlay_fps, fps)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    color = chrome.onGlass,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }

        if (!compact) {
            BasicText(
                text = if (isIdle) {
                    stringResource(R.string.demo_debug_overlay_frame_idle)
                } else {
                    stringResource(R.string.demo_debug_overlay_frame, stats.frameTimeMs)
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    color = chrome.onGlassMuted,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }

        val tris = stats.nodeCount.toLong() * TRIS_PER_SPHERE
        val formattedTris = ArDebugFormat.count(tris, LocalLocale.current.platformLocale)
        if (compact) {
            BasicText(
                text = stringResource(R.string.demo_debug_overlay_nodes_compact, stats.nodeCount, formattedTris),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = chrome.onGlassMuted,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        } else {
            BasicText(
                text = stringResource(R.string.demo_debug_overlay_nodes, stats.nodeCount),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = chrome.onGlass,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            BasicText(
                text = stringResource(R.string.demo_debug_overlay_triangles, formattedTris),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = chrome.onGlassMuted,
                    fontFamily = FontFamily.Monospace,
                ),
            )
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
            if (fpsHistorySize <= 1) return@Canvas
            val maxFps = 120f
            val path = Path()
            val n = fpsHistorySize
            val capacity = fpsHistory.size
            val start = if (n < capacity) 0 else fpsHistoryHead
            for (i in 0 until n) {
                val idx = (start + i) % capacity
                val v = fpsHistory[idx].coerceIn(0f, maxFps)
                val x = if (n == 1) 0f else w * i / (n - 1)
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

private const val TAG = "DebugOverlayDemo"
private const val TRIS_PER_SPHERE = 1152L
private const val SPAWN_BATCH_SIZE = 16
private const val SPAWN_FRAME_DELAY_MS = 16L
private const val FPS_HISTORY_SIZE = 120
private const val STRESS_DURATION_MS = 10_000L
private const val STRESS_TICK_MS = 50L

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

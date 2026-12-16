@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import io.github.sceneview.demo.recenterDockItem
import io.github.sceneview.demo.rememberCameraRecenter
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import android.util.Log
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.sceneview.sample.LifecycleAwareLaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import com.google.android.filament.LightManager
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SceneViewColors
import io.github.sceneview.demo.common.StageSkyFog
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.common.rememberStageSkybox
import io.github.sceneview.demo.common.themedStageSky
import io.github.sceneview.demo.rememberHeroOrbitCameraManipulator
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView
import io.github.sceneview.sample.rememberMaterialInstance
import io.github.sceneview.utils.rememberDebugStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Demonstrates [io.github.sceneview.utils.DebugOverlay] and
 * [io.github.sceneview.utils.rememberDebugStats] — a real-time performance stats overlay
 * showing FPS, frame time, node count, estimated triangles, and a rolling FPS sparkline.
 *
 * The demo doubles as a stress-test:
 *  - Presets spawn 1, 10, 100, 500, or 1000 procedural [SphereNode]s arranged in a
 *    10×10×N grid.
 *  - **Stress test** ramps from 1 → [STRESS_TARGET] over [STRESS_DURATION_MS] so users
 *    can watch the FPS sparkline react in real time. The cap is what keeps the ramp inside
 *    the Java heap: each [SphereNode] builds and keeps its own geometry (24×24 sphere ≈
 *    1 152 tris), vertex and index lists included, and that is what runs out first — see
 *    [STRESS_TARGET] for the measurement.
 *
 * v2 fixes (from Pixel 9 review):
 *  1. **Single-sphere framing** — count=1 was invisible because the auto-fit clamp gave
 *     a distance < the sphere radius. Now: explicit single-sphere distance ([SINGLE_SPHERE_DISTANCE])
 *     and the camera manipulator is re-keyed via `eyePosition` so the home actually
 *     applies (the previous `SideEffect`-only assignment was overridden by the manipulator
 *     each frame).
 *  2. **Smooth dolly between presets** — one manipulator per auto-fit distance, eased into by
 *     the screen's single camera writer ([rememberContinuousCameraManipulator]): the camera
 *     dollies from the pose on screen, along the line of sight the user set.
 *  3. **Stress-test crash hardened** — cap lowered 5 000 → 2 000, then to 1 000 once the
 *     ramp was measured ([STRESS_TARGET]); Logcat tag `DebugOverlayDemo` for debugging.
 *
 * Spawn is **progressive**: nodes are added in batches of [SPAWN_BATCH_SIZE] per frame
 * via a `LaunchedEffect`, with a "Spawning X / N…" progress bar — preset buttons stay
 * disabled until the spawn finishes to avoid double-clicks creating duplicate work.
 */
@Composable
fun DebugOverlayDemo(onBack: () -> Unit) {
    // Total node-count target the user requested. Spawn ramps `currentCount` up to this.
    var targetCount by remember { mutableIntStateOf(1) }
    var currentCount by remember { mutableIntStateOf(0) }
    var stressRunning by remember { mutableStateOf(false) }
    var stressAborted by remember { mutableStateOf(false) }

    val engine = rememberEngine()
    val view = rememberView(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val stats = rememberDebugStats()
    var firstSlowCount by remember { mutableIntStateOf(0) }
    var stressTested by remember { mutableStateOf(false) }
    var measuredCount by remember { mutableIntStateOf(0) }
    LifecycleAwareLaunchedEffect(stressRunning) {
        if (!stressRunning) return@LifecycleAwareLaunchedEffect
        // Ignore warm-up, then require three consecutive samples below the 60 fps target.
        delay(1_000)
        var slowSamples = 0
        var candidateCount = 0
        while (stressRunning) {
            measuredCount = currentCount
            if (stats.fps > 0f && stats.fps < 55f) {
                if (slowSamples == 0) candidateCount = currentCount
                slowSamples++
                if (slowSamples >= 3 && firstSlowCount == 0) firstSlowCount = candidateCount
            } else slowSamples = 0
            delay(250)
        }
    }

    // Shared material for every stress-test sphere — without an explicit material the
    // SphereNode falls back to Filament's default, which rendered black on the black
    // background (no light, no IBL) and made the demo look empty (#1266). A single
    // shared color instance keeps the per-node cost at zero extra material allocations,
    // so the stress test still measures pure geometry + draw-call overhead.
    val sphereMaterial = rememberMaterialInstance(materialLoader, SceneViewColors.Primary)

    // Rolling FPS history — 120 samples (~2 s of real-world data at 60 fps, but the
    // sparkline width matters more than wall-clock time so we just show the most recent
    // 120 frame samples). Updated each frame; bypasses Compose state to avoid one
    // recomposition per frame — the overlay reads it on its own 250 ms tick instead.
    //
    // The cursor is in the same remembered array as the samples, and for the same reason. It
    // used to be two `mutableIntStateOf`, written from `onFrame`: the samples avoided the
    // per-frame recomposition and the two ints handed it straight back, so the comment above
    // was false for as long as it existed. A screen that recomposes once per frame to show its
    // own frame rate is measuring itself, and it is the exact pattern render-on-demand asks
    // applications not to write.
    val fpsHistory = remember { FloatArray(FPS_HISTORY_SIZE) }
    val fpsCursor = remember { FpsCursor() }

    // Auto-fit camera target (the distance we WANT). Recomputed on every targetCount
    // change. The animated distance below tweens toward this.
    val targetDistance = remember(targetCount) { autoFitDistance(targetCount) }

    // The spheres stand on a floor under a themed stage sky (#4083): with nothing but the grid on
    // a black clear colour, the only thing in frame was the grid itself, so the scene read as a
    // flat picture and the overlay's numbers had no 3D to be about.
    val sky = themedStageSky()
    val stageSkybox = rememberStageSkybox(engine, sky, renderInvalidator::requestRender)
    StageSkyFog(view, sky, renderInvalidator::requestRender)
    // "Scene ready" waits for the studio HDR (#4448): until it lands the sphere and the grid are
    // lit by the neutral fallback, and that is not this screen's picture. The render goldens
    // captured it on the faster CI runners, 3.49 % of pixels away from the reference.
    val firstFrame = rememberFirstFrameState(engine)
    val baseEnvironment = rememberModelDemoEnvironment(environmentLoader, firstFrame)
    val environment = remember(baseEnvironment, stageSkybox) {
        baseEnvironment.copy(skybox = stageSkybox)
    }
    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(sky.floor, metallic = 0f, roughness = 0.7f)
    }
    val gridMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(sky.grid, metallic = 0f, roughness = 0.8f)
    }
    LaunchedEffect(floorMaterial, gridMaterial, sky.floor, sky.grid) {
        floorMaterial.setColor(sky.floor)
        gridMaterial.setColor(sky.grid)
        renderInvalidator.requestRender()
    }

    // The grid rests on the floor: lifted by its own half-height, so the bottom row sits just
    // above y = 0 whatever the count, and the camera aims at the grid's centre.
    val gridLift = remember(targetCount) { gridHalfHeight(targetCount) + NODE_RADIUS + FLOOR_GAP }

    // The camera turns around the grid (#4083): a slow turntable that shows the spheres as a
    // volume, with layers sliding past each other, instead of the one head-on view that made
    // 1 000 spheres look like a flat 10 × 10 sheet. A new count is a new framing, which the
    // manipulator eases into rather than cuts.
    //
    // The tour is bounded: it runs for [ORBIT_TOUR_MILLIS] after each new count, then coasts to
    // a stop. A camera that never stops renders every frame, and the overlay's "idle · rendering
    // on demand" state — the point of this screen as much as the frame rate — could never show.
    var touring by remember { mutableStateOf(true) }
    LifecycleAwareLaunchedEffect(targetCount) {
        touring = true
        delay(ORBIT_TOUR_MILLIS)
        touring = false
    }
    val cameraNode = rememberCameraNode(engine)
    val elevation = Math.toRadians(ORBIT_ELEVATION_DEGREES.toDouble())
    val recenter = rememberCameraRecenter()
    val cameraManipulator = rememberHeroOrbitCameraManipulator(
        recenterGeneration = recenter.generation,
        requestRender = renderInvalidator::requestRender,
        trigger = touring,
        radius = targetDistance * cos(elevation).toFloat(),
        yHeight = targetDistance * sin(elevation).toFloat(),
        durationMillis = ORBIT_TURN_MILLIS,
        staticYaw = ORBIT_QA_YAW_DEGREES,
        target = Position(y = gridLift),
        // Keep a drag above the floor (#3794): the eye never drops below the aim point, which
        // itself sits above the floor, so an upward drag cannot carry the camera under it.
        maxPolarDegrees = ORBIT_MAX_POLAR_DEGREES,
    )

    // Progressive spawn: incrementally bring `currentCount` toward `targetCount` so the
    // user sees nodes appear in real time instead of staring at a frozen UI thread.
    // The catch reports what this coroutine itself throws. The spheres are built by the
    // composition, not here, so it is the cap ([STRESS_TARGET]) that keeps the ramp inside
    // the heap, not this catch.
    LaunchedEffect(targetCount) {
        if (currentCount > targetCount) {
            // Shrinking — drop instantly (cheap, no frame-spread needed).
            currentCount = targetCount
            return@LaunchedEffect
        }
        try {
            while (isActive && currentCount < targetCount) {
                val next = (currentCount + SPAWN_BATCH_SIZE).coerceAtMost(targetCount)
                currentCount = next
                // ~16 ms ≈ one frame at 60 Hz. Yields the dispatcher so Filament can
                // render the just-added batch before we add the next one — that's what
                // gives the visible "filling up" effect.
                delay(SPAWN_FRAME_DELAY_MS)
            }
        } catch (e: CancellationException) {
            // A new target restarts this effect, and the stress ramp sets one every tick:
            // that is the effect working, not a failed spawn. Caught as a failure, it
            // stopped every stress test within its first few ticks, at 16 to 39 spheres.
            throw e
        } catch (t: Throwable) {
            // A real failure during the ramp — stop the test and say so, so the user can
            // recover with a preset.
            Log.e(TAG, "Spawn aborted at $currentCount / $targetCount", t)
            stressRunning = false
            stressAborted = true
        }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_debug_overlay_title),
        onBack = onBack,
        firstFrameRendered = firstFrame.rendered,
        sceneReady = firstFrame.sceneReady,
        contentIssue = firstFrame.contentIssue,
        dock = listOf(recenterDockItem(recenter)),
        bottomOverlay = {
            Button(
                    onClick = {
                        stressAborted = false
                        stressRunning = !stressRunning
                        if (stressRunning) {
                            // Start fresh from a small count so the ramp is visible.
                            targetCount = 1
                            currentCount = 1
                            firstSlowCount = 0
                            measuredCount = 0
                            stressTested = true
                        }
                    },
                enabled = currentCount >= targetCount,
            ) {
                Text(if (stressRunning) stringResource(R.string.ui_stop_test) else stringResource(R.string.ui_start_stress_test))
            }

            DemoStatusBanner(
                text = when {
                    stressAborted -> stringResource(R.string.demo_debug_overlay_aborted)
                    firstSlowCount > 0 -> stringResource(R.string.demo_debug_overlay_threshold, firstSlowCount)
                    stressRunning -> stringResource(R.string.demo_debug_overlay_measuring, currentCount)
                    stressTested && measuredCount > 0 ->
                        stringResource(R.string.demo_debug_overlay_no_threshold, measuredCount)
                    else -> stringResource(R.string.demo_debug_overlay_prompt)
                },
                tone = if (stressAborted) DemoStatusTone.Blocked else if (stressRunning) {
                    DemoStatusTone.Progress
                } else DemoStatusTone.Guidance,
            )
        },
        controls = {
            Text(
                stringResource(R.string.demo_debug_overlay_explainer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Without this the caption's last line sits on the first section label and the two read as
            // one paragraph. Same `Space.md` separator as CustomGeometryDemo's caption.
            Spacer(modifier = Modifier.height(SceneViewTokens.Space.md))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)
            ) {
                Text(
                    stringResource(R.string.demo_debug_overlay_nodes_target, currentCount, targetCount),
                    style = MaterialTheme.typography.labelLarge
                )

                // Show a thin progress bar while we ramp up so users have feedback.
                val spawning = currentCount < targetCount
                if (spawning) {
                    LinearProgressIndicator(
                        progress = {
                            if (targetCount > 0) currentCount.toFloat() / targetCount else 1f
                        },
                        modifier = Modifier.fillMaxWidth()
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Disable preset buttons during spawn / stress test so we don't
                    // race ourselves into duplicated targets.
                    val controlsEnabled = !spawning && !stressRunning
                    listOf(1, 10, 100, 500, 1000).forEach { preset ->
                        OutlinedButton(
                            onClick = {
                                stressAborted = false
                                targetCount = preset
                            },
                            enabled = controlsEnabled,
                            contentPadding = PaddingValues(
                                horizontal = SceneViewTokens.Space.sm,
                                vertical = SceneViewTokens.Space.xs,
                            ),
                        ) {
                            Text(
                                stringResource(R.string.demo_debug_overlay_preset, preset),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            stressAborted = false
                            targetCount = 1
                        },
                        enabled = controlsEnabled,
                        contentPadding = PaddingValues(
                            horizontal = SceneViewTokens.Space.sm,
                            vertical = SceneViewTokens.Space.xs,
                        ),
                    ) {
                        Text(
                            stringResource(R.string.demo_debug_overlay_reset),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                // Stress test: ramp 1 → STRESS_TARGET over STRESS_DURATION_MS so the
                // sparkline shows a textbook performance cliff. The button toggles
                // itself off when the ramp completes (see LaunchedEffect below).
                Button(
                    onClick = {
                        stressAborted = false
                        stressRunning = !stressRunning
                        if (stressRunning) {
                            // Start fresh from a small count so the ramp is visible.
                            targetCount = 1
                            currentCount = 1
                            firstSlowCount = 0
                            measuredCount = 0
                            stressTested = true
                        }
                    },
                    contentPadding = PaddingValues(
                        horizontal = SceneViewTokens.Space.md,
                        vertical = SceneViewTokens.Space.sm,
                    ),
                ) {
                    Text(
                        if (stressRunning) {
                            stringResource(R.string.demo_debug_overlay_stop)
                        } else {
                            stringResource(R.string.demo_debug_overlay_start, STRESS_TARGET)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
        topOverlay = {
            DebugOverlay(
                stats = stats,
                fpsHistory = fpsHistory,
                fpsCursor = fpsCursor,
                modifier = Modifier
                    .align(Alignment.Start)
                    .padding(horizontal = SceneViewTokens.Space.sm)
            )
        }
    ) {
        // Drive the stress-test ramp from a coroutine so the UI stays responsive.
        LaunchedEffect(stressRunning) {
            if (!stressRunning) return@LaunchedEffect
            val start = System.nanoTime()
            while (isActive && stressRunning) {
                val elapsedMs = (System.nanoTime() - start) / 1_000_000L
                val progress = (elapsedMs.toFloat() / STRESS_DURATION_MS).coerceIn(0f, 1f)
                // Linear ramp: 1 → STRESS_TARGET.
                val want = (1 + (STRESS_TARGET - 1) * progress).toInt()
                if (want != targetCount) targetCount = want
                if (progress >= 1f) {
                    stressRunning = false
                    break
                }
                delay(STRESS_TICK_MS)
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                view = view,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                environmentLoader = environmentLoader,
                environment = environment,
                renderInvalidator = renderInvalidator,
                cameraNode = cameraNode,
                cameraManipulator = cameraManipulator,
                // The grid is centred by construction; re-centring on its bounds as spheres
                // spawn would slide the whole stage under the camera on every batch.
                autoCenterContent = false,
                onFrame = { frameTimeNanos ->
                    firstFrame.onFrame(frameTimeNanos)
                    stats.onFrame(frameTimeNanos, nodeCount = currentCount)
                    // Push the just-computed FPS into the ring buffer. We read
                    // stats.fps after onFrame() so we get the freshest value.
                    fpsHistory[fpsCursor.head] = stats.fps
                    fpsCursor.advance(fpsHistory.size)
                }
            ) {
                // Key light — without an explicit light the scene was unlit and the
                // spheres rendered black on the black background (invisible, #1266).
                // A single directional light shades every sphere uniformly. `apply` is
                // a NAMED parameter on the LightNode composable, not a trailing lambda.
                LightNode(
                    type = LightManager.Type.DIRECTIONAL,
                    apply = {
                        color(1.0f, 0.95f, 0.9f)
                        intensity(80_000f)
                        direction(0.3f, -1f, -0.5f)
                        castShadows(false)
                    },
                )

                // The floor the grid stands on, ruled at the spheres' own spacing. Neither
                // moves, so a camera turn reads against them even with a single sphere, which
                // looks the same from every side.
                PlaneNode(
                    size = Size(x = FLOOR_SIZE, y = 0f, z = FLOOR_SIZE),
                    normal = Direction(y = 1f),
                    materialInstance = floorMaterial,
                )
                val floorSpan = NODE_SPACING * FLOOR_GRID_HALF_LINES * 2f
                repeat(FLOOR_GRID_HALF_LINES * 2 + 1) { i ->
                    val offset = (i - FLOOR_GRID_HALF_LINES) * NODE_SPACING
                    CubeNode(
                        size = Size(x = FLOOR_GRID_LINE_WIDTH, y = FLOOR_GRID_LINE_HEIGHT, z = floorSpan),
                        position = Position(x = offset, y = FLOOR_GRID_LINE_HEIGHT / 2f),
                        materialInstance = gridMaterial,
                    )
                    CubeNode(
                        size = Size(x = floorSpan, y = FLOOR_GRID_LINE_HEIGHT, z = FLOOR_GRID_LINE_WIDTH),
                        position = Position(y = FLOOR_GRID_LINE_HEIGHT / 2f, z = offset),
                        materialInstance = gridMaterial,
                    )
                }

                // Spawn `currentCount` procedural spheres in a centered 3-axis grid.
                // SphereNode is a built-in SDK primitive (24×24 tessellation ≈ 1152
                // tris each), so the perf cost comes purely from draw calls +
                // transforms + frustum culling — exactly what the stress test
                // exercises.
                //
                // v3 — fix issue #1212: the previous formula `(i % 10) - 5` centered
                // the grid on the *full* 10×10 footprint, so at count=1 the sole
                // sphere landed at (-0.9, -0.9, 0) — outside the camera frustum at
                // the SINGLE_SPHERE_DISTANCE = 0.8 m camera. We now compute the
                // actual occupied half-extents per axis and offset the grid by that
                // amount so the *cluster mean* is always at origin, regardless of
                // count. At count=100..1000 this is a no-op (the grid was already
                // visually centered); at count=1 the sphere sits cleanly at origin.
                val cols = minOf(10, currentCount).coerceAtLeast(1)
                val rows = if (currentCount > 0) {
                    minOf(10, ((currentCount + cols - 1) / cols)).coerceAtLeast(1)
                } else 1
                val layers = if (currentCount > 0) {
                    ((currentCount + cols * rows - 1) / (cols * rows)).coerceAtLeast(1)
                } else 1
                val xOffset = -(cols - 1) / 2f * NODE_SPACING
                // Centred on x and z, standing on the floor on y.
                val yOffset = -(rows - 1) / 2f * NODE_SPACING +
                    gridHalfHeight(currentCount) + NODE_RADIUS + FLOOR_GAP
                val zOffset = (layers - 1) / 2f * NODE_SPACING
                //
                // PERF NOTE: each SphereNode here allocates its own VertexBuffer +
                // IndexBuffer because the SDK's SphereNode constructor builds a fresh
                // Sphere geometry per node. A future optimisation would be to share one
                // Sphere geometry across all nodes (an SDK addition — out of scope for
                // this demo). The `sphereMaterial` instance is shared across every node
                // (created once via `remember`), so it adds no per-node allocation —
                // the perf cost still lives purely in the geometry buffers.
                repeat(currentCount) { i ->
                    key(i) {
                        // currentCount is a key here so re-spawning at a different
                        // count rebuilds the position with the correct centering —
                        // otherwise the `remember(i)` from v2 would freeze each
                        // sphere's position at its first-render count.
                        val pos = remember(i, cols, rows, layers) {
                            val col = i % cols
                            val row = (i / cols) % rows
                            val layer = i / (cols * rows)
                            Position(
                                x = col * NODE_SPACING + xOffset,
                                y = row * NODE_SPACING + yOffset,
                                z = -(layer * NODE_SPACING) + zOffset,
                            )
                        }
                        SphereNode(
                            radius = NODE_RADIUS,
                            position = pos,
                            materialInstance = sphereMaterial,
                        )
                    }
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  Local extended overlay                                                     */
/* -------------------------------------------------------------------------- */

/**
 * Demo-local extended overlay — wraps the SDK's [io.github.sceneview.utils.DebugOverlay]
 * idea but adds:
 *  - a triangle-count estimate (1152 tris × node count for a 24×24 UV-sphere),
 *  - a rolling FPS sparkline (last [FPS_HISTORY_SIZE] samples).
 *
 * Lives in the demo (not the SDK) because the triangle estimate is sphere-specific —
 * the SDK doesn't expose engine-level draw-call/triangle counters yet, so we can't make
 * it accurate for arbitrary scenes.
 */
/**
 * Head and fill level of [fpsHistory], as plain mutable ints.
 *
 * A class rather than two `mutableIntStateOf`: these are written once per rendered frame, and a
 * snapshot write is a recomposition. Read them from a composable that ticks on its own.
 */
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
private fun DebugOverlay(
    stats: io.github.sceneview.utils.DebugStats,
    fpsHistory: FloatArray,
    fpsCursor: FpsCursor,
    modifier: Modifier = Modifier,
) {
    // Periodic recomposition so the text updates even when no other state changes.
    // Wrapped in LifecycleAwareLaunchedEffect so the 250 ms tick doesn't keep
    // recomposing (and re-running the SceneView render pass that reads `tick`)
    // when the app is backgrounded. See #936.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleAwareLaunchedEffect(Unit) {
        while (true) {
            delay(250)
            tick++
        }
    }
    @Suppress("UNUSED_EXPRESSION") tick

    // Read through the tick, never through a subscription: everything below is a plain field.
    val isIdle = stats.isIdle()
    val fpsHistoryHead = fpsCursor.head
    val fpsHistorySize = fpsCursor.size

    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small)
            .padding(SceneViewTokens.Space.sm)
    ) {
        val fps = stats.fps
        val fpsColor = when {
            isIdle -> MaterialTheme.colorScheme.secondary
            fps >= 55f -> MaterialTheme.colorScheme.primary
            fps >= 30f -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.error
        }
        BasicText(
            text = if (isIdle) {
                stringResource(R.string.demo_debug_overlay_fps_idle)
            } else {
                stringResource(R.string.demo_debug_overlay_fps, fps)
            },
            style = MaterialTheme.typography.labelSmall.copy(color = fpsColor, fontFamily = FontFamily.Monospace)
        )
        BasicText(
            text = if (isIdle) {
                stringResource(R.string.demo_debug_overlay_frame_idle)
            } else {
                stringResource(R.string.demo_debug_overlay_frame, stats.frameTimeMs)
            },
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
            ),
        )
        BasicText(
            text = stringResource(R.string.demo_debug_overlay_nodes, stats.nodeCount),
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
            ),
        )
        // Estimated tris: SphereNode default tessellation is 24 stacks × 24 slices,
        // which yields 24*24*2 = 1152 triangles. Format with thousands grouping so a
        // 5760000-tri stress-test reads as "5,760,000" instead of a soup of digits.
        val tris = stats.nodeCount.toLong() * TRIS_PER_SPHERE
        BasicText(
            text = stringResource(R.string.demo_debug_overlay_triangles, formatThousands(tris)),
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
            ),
        )

        // Sparkline. 60-frame ring buffer scaled to 120 fps max so a 60 fps run sits at
        // half height. We don't draw the ring "as is" — we walk from the oldest sample
        // to the newest so the line moves left-to-right naturally.
        Text(
            stringResource(R.string.demo_debug_overlay_sparkline),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val referenceColor = MaterialTheme.colorScheme.outline
        val plotColor = MaterialTheme.colorScheme.primary
        val referenceWidth = SceneViewTokens.Glass.borderWidth
        val plotWidth = SceneViewTokens.Layout.selectedOutlineWidth
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(SceneViewTokens.Space.xl)
                .padding(top = SceneViewTokens.Space.xs),
        ) {
            val w = size.width
            val h = size.height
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
            // 60 fps reference line.
            val refY = h - (60f / maxFps) * h
            drawLine(
                color = referenceColor,
                start = Offset(0f, refY),
                end = Offset(w, refY),
                strokeWidth = referenceWidth.toPx(),
            )
            drawPath(
                path = path,
                color = plotColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = plotWidth.toPx()),
            )
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  Tunables / helpers                                                         */
/* -------------------------------------------------------------------------- */

private const val TAG = "DebugOverlayDemo"

private const val NODE_SPACING = 0.18f
private const val NODE_RADIUS = 0.04f

/** SphereNode default tessellation = 24 stacks × 24 slices → 1152 triangles. */
private const val TRIS_PER_SPHERE = 1152L

/** Spawn ramp tunables — visible "filling up" without dropping the UI thread. */
private const val SPAWN_BATCH_SIZE = 16
private const val SPAWN_FRAME_DELAY_MS = 16L

/** FPS sparkline — 120 samples at 60 fps ≈ 2 s of history. */
private const val FPS_HISTORY_SIZE = 120

/**
 * Stress test: linear ramp 1 → 1 000 over 10 s, the same count as the largest preset.
 *
 * The limit is the Java heap, not the frame rate. Each [SphereNode] keeps its own geometry,
 * vertex and index lists included: about 115 KB of Java heap per 24×24 sphere, measured on
 * the QA emulator (192 MB heap, 2026-10-12). 1 000 spheres settle near 130 MB and peak under
 * 160 MB while spawning, three runs back to back, at 47 to 60 fps. The earlier cap of 2 000
 * was never reached there: past ~1 450 spheres the heap sat at 191 MB of 192, the collector
 * ran back to back, a frame took seconds, and the run stalled near 1 590 or died with an
 * `OutOfMemoryError`. Spawning slower cannot help — at that rate 2 000 spheres hold about
 * 230 MB at rest — so the cap is what changed. Raise it only with a geometry shared across
 * nodes.
 */
private const val STRESS_TARGET = 1_000
private const val STRESS_DURATION_MS = 10_000L
private const val STRESS_TICK_MS = 50L

/** Distance for a single sphere — close enough to fill ~25 % of vertical FOV at 35°. */
private const val SINGLE_SPHERE_DISTANCE = 0.8f

/** Look-down of the orbit: enough to see the grid's top face and the floor around it. */
private const val ORBIT_ELEVATION_DEGREES = 22f

/** One full camera turn around the grid. */
private const val ORBIT_TURN_MILLIS = 24_000

/**
 * How long the camera tours after each new count before it parks: a third of a turn, enough to
 * see the layers slide past each other, then the scene goes back to rendering on demand.
 */
private const val ORBIT_TOUR_MILLIS = 8_000L

/**
 * Drag clamp, in degrees from straight up: short of horizontal, so the eye stays above the grid's
 * centre and therefore above the floor.
 */
private const val ORBIT_MAX_POLAR_DEGREES = 85f

/** Azimuth the orbit is frozen at under `qa_mode`: off-axis, so the layers read in depth. */
private const val ORBIT_QA_YAW_DEGREES = 35f

/** Clearance between the bottom row of spheres and the floor. */
private const val FLOOR_GAP = 0.02f

/** Side of the floor: well past where the stage sky's fog has swallowed it. */
private const val FLOOR_SIZE = 90f

/** Floor grid lines each side of the centre, one per sphere spacing: ±2.7 m, past the widest field. */
private const val FLOOR_GRID_HALF_LINES = 15
private const val FLOOR_GRID_LINE_WIDTH = 0.006f
private const val FLOOR_GRID_LINE_HEIGHT = 0.002f

/** Half the height of the sphere grid's centre lines for [nodeCount] spheres (see [autoFitDistance]). */
internal fun gridHalfHeight(nodeCount: Int): Float {
    if (nodeCount <= 1) return 0f
    val cols = minOf(10, nodeCount)
    val rows = minOf(10, ((nodeCount + cols - 1) / cols)).coerceAtLeast(1)
    return (rows - 1) / 2f * NODE_SPACING
}

/**
 * Camera distance that frames a 10×10×N sphere grid (sphere radius [NODE_RADIUS],
 * spacing [NODE_SPACING]) with ~1.2× padding.
 *
 * v2 changes:
 *  - **Single-sphere case is explicit**: count == 1 returns [SINGLE_SPHERE_DISTANCE]
 *    instead of falling through the bounding-box math (which produced a distance < the
 *    sphere radius, hiding the sphere on Pixel 9).
 *  - **Floor raised**: minimum returned distance is now [SINGLE_SPHERE_DISTANCE] so even
 *    a degenerate count (0, 2, 3) gets a visible framing.
 *
 * Approach for count > 1:
 *  1. Compute the half-extents of the bounding box on each axis from the spawn pattern.
 *  2. Take the bounding-sphere radius via Pythagoras of the three half-extents.
 *  3. Camera distance = radius / tan(fov/2) × 1.2 (padding).
 *
 * Filament's default vertical FOV is ~45°. We use 35° because portrait aspect ratio
 * shrinks the visible cone and we want a comfortable margin around the bounding box.
 */
internal fun autoFitDistance(nodeCount: Int): Float {
    if (nodeCount <= 1) return SINGLE_SPHERE_DISTANCE
    // Grid layout — must match the centering math in the SceneView spawn block
    // above. `cols`, `rows`, `layers` describe the actual occupied footprint:
    //   cols   = min(10, nodeCount)
    //   rows   = min(10, ceil(nodeCount / cols))
    //   layers = ceil(nodeCount / (cols * rows))
    // The grid is *centered on origin* (post-#1212 fix), so the half-extent on
    // each axis is (axisLen - 1) / 2 × NODE_SPACING.
    val cols = minOf(10, nodeCount)
    val rows = minOf(10, ((nodeCount + cols - 1) / cols)).coerceAtLeast(1)
    val layers = ((nodeCount + cols * rows - 1) / (cols * rows)).coerceAtLeast(1)
    val halfX = (cols - 1) / 2f * NODE_SPACING + NODE_RADIUS
    val halfY = (rows - 1) / 2f * NODE_SPACING + NODE_RADIUS
    val halfZ = (layers - 1) / 2f * NODE_SPACING + NODE_RADIUS
    val radius = sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ)
        .coerceAtLeast(NODE_RADIUS * 4f)
    // 35° vertical FOV (radians) → tan(17.5°) ≈ 0.3153.
    val fovRadHalf = Math.toRadians(17.5).toFloat()
    val raw = radius / tan(fovRadHalf) * 1.2f
    return max(SINGLE_SPHERE_DISTANCE, raw)
}

private fun formatThousands(v: Long): String {
    if (v < 1000) return v.toString()
    // Build "1,234,567" without depending on a locale (deterministic across devices).
    val s = v.toString()
    val sb = StringBuilder()
    val first = s.length % 3
    if (first > 0) sb.append(s, 0, first)
    var i = first
    while (i < s.length) {
        if (sb.isNotEmpty()) sb.append(',')
        sb.append(s, i, i + 3)
        i += 3
    }
    return sb.toString()
}

package io.github.sceneview.demo.ar

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.sceneview.ar.replay.ARReplayCheck
import io.github.sceneview.ar.replay.ARReplayCheckResult
import io.github.sceneview.ar.replay.ARReplayMetrics
import io.github.sceneview.ar.replay.ARReplayObservation
import io.github.sceneview.ar.replay.ARReplayProbe
import io.github.sceneview.ar.replay.ScreenRect
import io.github.sceneview.ar.replay.evaluateReplay
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.ReplayCameraProbe
import io.github.sceneview.demo.demoPackage
import io.github.sceneview.demo.demos.internal.RerunCapturePack
import io.github.sceneview.demo.demos.internal.RerunReplayAssets
import io.github.sceneview.demo.demos.internal.RerunSessionSource
import io.github.sceneview.demo.demos.internal.RerunSessionStore
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.mainActivityComponent
import io.github.sceneview.node.ModelNode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/**
 * **AR replay harness**: every session-based AR demo replays a recorded ARCore session on an
 * emulator and is graded on what it shows, not only on surviving the launch (umbrella
 * [#1560](https://github.com/sceneview/sceneview/issues/1560), first slice #1565).
 *
 * ## How every demo replays
 *
 * Each demo is deep-linked with `--es ar_playback_file <path>`. On a debug build that puts an
 * [ARReplayProbe] at the root of the composition ([DemoSettings.arReplayProbe], provided through
 * `LocalARSessionProbe`), and every `ARSceneView` below it replays the recording: one injection
 * point, no per-demo wiring. The same probe counts the frames each demo consumed and measures it.
 *
 * Demos behind an entry button ([ENTRY_TAPS]) are tapped after the new probe arrives, retrying
 * until the button disappears. The dollhouse gets a temporary kept showcase scan, removed after
 * that demo, so it opens AR rather than its empty state.
 *
 * ## What is checked, per demo ([checksFor])
 *
 * - [ARReplayCheck.REPLAYED]: the recording advanced at least five frames (session demos);
 * - `BACKGROUND_TEXTURE`: after fresh camera frames reach the scene, the background has visible
 *   texture outside the model bounds and bars. If it never does, `NO_CAMERA_IMAGE` fails the
 *   attempt and brightness and screenshots are omitted.
 * - [ARReplayCheck.SCENE_BRIGHTNESS]: the middle of the screen is not dark (session demos) — the
 *   "dark render" defect;
 * - [ARReplayCheck.PLANE]: a plane tracked within N frames (plane and placement demos);
 * - [ARReplayCheck.ANCHOR]: an anchor is tracking (placement demos);
 * - [ARReplayCheck.MODEL_COVERAGE]: the visible models' projected bounds cover a sane share of
 *   the screen — neither nothing (hidden, culled, off screen) nor everything (the camera inside
 *   a model scaled far too large: the "giant invisible model" defect);
 * - `MODEL_DRAWN`: on a held camera image, hiding the model changes the picture inside the
 *   model's bounds, and those pixels are not black. Reported but not graded when no frame must
 *   show the model: it stays off screen, or ARCore's own depth puts the room in front of it in
 *   an occlusion demo ([ReplayModelSight.excuse]).
 * - `OVERLAY_PAUSE` (#4493): an additional AR Image replay counts black surface samples under
 *   ten translucent activities and for three seconds after each return. AR Fog now routes to
 *   Lighting. AR Image has no plane overlay and shows no model without its reference marker.
 *
 * The SDK provides the spatial and brightness metrics. The harness's background texture
 * calculation also runs on the JVM.
 *
 * ## Recordings: the real corpus, or the bundled clip
 *
 * Clips found on the device in [DEFAULT_CORPUS_DIR] (`/sdcard/Download/SceneView/ar-corpus/`,
 * override with `-e ar_corpus_dir <dir>`) are each replayed through every demo — that is where a
 * real corpus filmed on a phone goes; it is never committed. With no corpus, the harness falls
 * back to the bundled `bundled-pixel9-sample.mp4` (debug sourceSet).
 *
 * ## Instrumentation arguments
 *
 * - `-e ar_shard_index <i> -e ar_shard_count <n>`: run one shard of the sweep (#2643);
 * - `-e ar_demos id1,id2`: replay only these demo launch ids;
 * - `-e ar_overlay_pause true`: also run the long clip staged by ar-replay-qa.sh on the AR Image shard;
 * - `-e ar_hide_models true`: hide every model — the deliberate failure that must make
 *   [ARReplayCheck.MODEL_COVERAGE] fail on the placement demos;
 * - `-e ar_corpus_dir <dir>`: where to look for real clips.
 *
 * ## Verdicts (`ar-qa-summary.json`, `Download/SceneView/`)
 *
 * - `replayed`: frames advanced and every check of the demo passed;
 * - `flaky-retried`: one tracking-only failure followed by a successful fresh replay; both attempts kept
 *   (also written by `ar-replay-qa.sh` after a stall inside ARCore's native pause, see [ReplayMainThreadWatch]);
 * - `failed`: a check or entry transition failed, including a session that never showed a camera image;
 * - `skipped`: the entry transition failed before a replay could advance five frames;
 * - `alive`: the phone-only reference poses (`ar-xr`, [NO_SESSION_ON_ENTRY]) open no AR session;
 *   the demo survived the launch;
 * - `crashed`: the process died.
 *
 * A downscaled screenshot of each demo, taken at grading time, is saved to
 * `Download/SceneView/ar-replay/<key>.png` so the verdict can be checked by eye. With
 * `-e ar_final_hold_ms <ms>` (CI passes it), the demo keeps replaying that long after grading
 * and its last image is saved as `<key>-final.png`: the counters can say "anchored, one model"
 * while nothing is drawn (an anchor lost right after placement, a model off screen), and only
 * the last image shows the model in the room.
 */
@RunWith(AndroidJUnit4::class)
class ARReplayHarnessTest {

    private lateinit var context: Context
    private lateinit var device: UiDevice

    /** See the class doc: `ar_shard_index` / `ar_shard_count` (#2643). */
    private var shardIndex: Int = 0
    private var shardCount: Int = 1
    private var demoFilter: Set<String>? = null
    private var hideModels: Boolean = false

    /** `-e ar_final_hold_ms`: how long a demo keeps replaying after grading before its last image. */
    private var finalHoldMillis: Long = 0L
    private var corpusDir: String = DEFAULT_CORPUS_DIR

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        resolveArguments()
        // Pre-grant runtime permissions: AGP reinstalls the demo APK before each
        // test class, wiping any prior `pm grant`. Without CAMERA the AR demos
        // block at the permission prompt instead of mounting the ARSceneView.
        device.executeShellCommand("pm grant $demoPackage android.permission.CAMERA")
        // ar-geospatial-anchors asks for location first: without these it sat behind the
        // system dialog and replayed 0 frames (run 46887600248).
        device.executeShellCommand("pm grant $demoPackage android.permission.ACCESS_FINE_LOCATION")
        device.executeShellCommand("pm grant $demoPackage android.permission.ACCESS_COARSE_LOCATION")
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
    }

    @Test
    fun everyArDemo_replaysRecordedSession_andPassesItsChecks() {
        val recordings = resolveRecordings().toMutableList()
        assumeTrue(
            "No ARCore recording: no clip in $corpusDir and the bundled $BUNDLED_RECORDING is " +
                "not in the APK assets. It ships in the `debug` sourceSet " +
                "(samples/android-demo/src/debug/assets/ar-recordings/) — run the test against " +
                "a debug build, or `git sparse-checkout add` that path.",
            recordings.isNotEmpty(),
        )

        val allArDemos = ALL_DEMOS.filter { it.isArDemo }
        assertTrue("Expected at least one Augmented Reality demo in ALL_DEMOS", allArDemos.isNotEmpty())
        // Samples step 0 folded `ar-record-playback` into `ar-rerun` as its Session MP4 mode.
        // The card is listed once, but the sweep launches both modes.
        val launchIds = allArDemos.flatMap { REPLAY_MODE_LAUNCHES[it.id] ?: listOf(it.id) }
            .filter { demoFilter == null || it in demoFilter!! }
        val items = recordings.flatMap { rec -> launchIds.map { ReplayItem(it, rec) } }
            // Round-robin over (recording, demo), so heavy demos spread across shards.
            .filterIndexed { idx, _ -> idx % shardCount == shardIndex }
            .toMutableList()
        if (InstrumentationRegistry.getArguments().getString("ar_overlay_pause").toBoolean() &&
            items.any { it.demoId == "ar-image" }
        ) {
            val clip = File(context.getExternalFilesDir("ar-recordings"), "overlay.mp4")
            val source = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("cat /data/local/tmp/ar-overlay.mp4")
            ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
                clip.outputStream().use { output -> input.copyTo(output) }
            }
            val recording = Recording(clip.name, clip, deployed = true)
            recordings += recording
            items += ReplayItem("ar-image", recording, overlay = true)
        }
        // Written into the summary before the sweep starts: if the process is severed
        // mid-shard, `ar-replay-qa.sh` can still mark the items never reached (#2643).
        val planned = items.map { it.key }

        // Persisted after every demo, not only at the end: the demos run in the
        // instrumentation's own process, so a native crash or an OOM kill takes the test
        // down with it, and the partial summary (with `inProgress`) is all that is left
        // to name the culprit (#2620).
        val results = ArrayList<DemoResult>(items.size)
        val mainThreadWatch = Looper.getMainLooper().let { looper ->
            // Asynchronous: a message held back by a pending layout is not a blocked thread.
            val handler = Handler.createAsync(looper)
            ReplayMainThreadWatch(looper.thread, { handler.post(it) }, { Log.w(ReplayMainThreadWatch.TAG, it) })
        }.start()
        try {
            for (item in items) {
                writeSummary(results, inProgress = item.key, plannedDemos = planned, recordings)
                val first = replayDemo(item)
                results += first
                if (ReplayHarnessPolicy.canRetry(
                        first.verdict, first.observation, first.checks, first.reason,
                        first.runtimeFailure, hideModels,
                    )
                ) {
                    // Persist the failed attempt BEFORE relaunching: a crash during retry must
                    // leave a red verdict, never silently recover the previous summary.
                    results[results.lastIndex] = first.copy(attempts = listOf(first))
                    writeSummary(results, inProgress = item.key, plannedDemos = planned, recordings)
                    device.pressHome()
                    val second = replayDemo(item.copy(attempt = 2))
                    results[results.lastIndex] = second.copy(
                        verdict = if (second.verdict == VERDICT_REPLAYED) VERDICT_FLAKY_RETRIED
                            else if (second.verdict == VERDICT_SKIPPED) VERDICT_FAILED else second.verdict,
                        attempts = listOf(first, second),
                    )
                }
                writeSummary(results, inProgress = null, plannedDemos = planned, recordings)
                // Land on the launcher between demos; each launch creates a fresh activity.
                device.pressHome()
            }
        } finally {
            mainThreadWatch.close()
            recordings.filter { it.deployed }.forEach { it.file.delete() }
        }

        val summaryPath = writeSummary(results, inProgress = null, plannedDemos = planned, recordings)

        val crashed = results.filter { it.verdict == VERDICT_CRASHED }
        assertTrue(
            "AR replay harness: ${crashed.size}/${results.size} demo(s) crashed during replay — " +
                "${crashed.joinToString { it.key }}. Full verdict: $summaryPath",
            crashed.isEmpty(),
        )
        val failed = results.filter { it.verdict == VERDICT_FAILED }
        assertTrue(
            "AR replay harness: ${failed.size}/${results.size} demo(s) failed a check — " +
                failed.joinToString("; ") { r ->
                    r.key + ": " + (r.reason ?: r.checks.filterNot { it.passed }
                        .joinToString { "${it.check} ${it.measured} (want ${it.expected})" })
                } + ". Full verdict: $summaryPath",
            failed.isEmpty(),
        )
        // Honesty gate (#1645): every session demo must advance enough frames to be graded.
        // Missing replay is reported as skipped, with the reason in the summary.
        val skipped = results.filter { it.verdict == VERDICT_SKIPPED }
        assumeTrue(
            "AR replay harness SKIPPED: ${skipped.size}/${results.size} demo(s) replayed fewer than 5 " +
                "frames — $REASON_NO_FRAMES. Full verdict: $summaryPath",
            skipped.isEmpty(),
        )
    }

    // ── Per-demo replay ─────────────────────────────────────────────────────

    private fun replayDemo(item: ReplayItem): DemoResult {
        if (item.demoId != "ar-splat-room") return replayLaunchedDemo(item)
        val store = RerunSessionStore(File(context.filesDir, "rerun/sessions"))
        val capture = RerunCapturePack(
            context.assets.open(RerunReplayAssets.MANIFEST).use { it.readBytes() },
            context.assets.open(RerunReplayAssets.LOG).use { it.readBytes() },
            context.assets.open(RerunReplayAssets.MEDIA).use { it.readBytes() },
        )
        val session = store.save(capture, "AR replay harness showcase", RerunSessionSource.Recorded)
        try {
            return replayLaunchedDemo(item)
        } finally {
            // Delete only the new UUID directory returned by this save, never other kept scans.
            store.directoryOf(session.id).deleteRecursively()
        }
    }

    private fun replayLaunchedDemo(item: ReplayItem): DemoResult {
        val previousProbe = DemoSettings.arReplayProbe
        launchDemo(item.demoId, item.recording.file.absolutePath)
        val cameraProbe = awaitNewProbe(previousProbe)
        val probe = cameraProbe?.replay
        // Taking the intent installs a probe before the Compose scene is mounted. Confirm
        // that this package is actually in front before spending its observation budget.
        val foreground = device.wait(Until.hasObject(By.pkg(demoPackage)), PROBE_WAIT_MILLIS)
        val entryFailure = if (!foreground) "demo did not reach the foreground" else ENTRY_TAPS[item.demoId]?.let { pattern ->
            if (probe == null) REASON_NO_PROBE else tapEntryUntilGone(pattern)
        }
        val checks = checksFor(item.demoId)
        val requiresCamera = item.demoId !in NO_SESSION_ON_ENTRY
        // The recording moves on: freeze it as soon as it must show the placed model, take the
        // two pictures, and let it go on.
        val provesModel = ARReplayCheck.MODEL_COVERAGE in checks && !hideModels && entryFailure == null
        var drawn: ReplayModelDrawn? = null
        var inSightSince = 0L
        if (provesModel && cameraProbe != null) onMain {
            cameraProbe.holdAfterFrames = if (item.demoId in OCCLUSION_DEMOS) SETTLED_DEPTH_FRAMES else 2
            cameraProbe.holdWhen = { sight ->
                val obs = cameraProbe.replay.observe()
                val ready = if (ARReplayCheck.ANCHOR in checks) obs.trackedAnchors > 0 else obs.visibleModels > 0
                val inSight = ready && sight.excuse(item.demoId in OCCLUSION_DEMOS) == null
                val now = SystemClock.uptimeMillis()
                if (inSight && inSightSince == 0L) inSightSince = now
                // A floor ARCore has just found can be too small to tap beside the model.
                inSight && (item.demoId !in SURFACE_TAP_DEMOS || sight.surfaceTapPoints.isNotEmpty() ||
                    now - inSightSince >= TAPPABLE_FLOOR_WAIT_MILLIS)
            }
        }

        // Poll until the demo shows what it is graded on, or the window closes.
        val start = SystemClock.uptimeMillis()
        var observation = probe?.observe() ?: ARReplayObservation(frames = 0)
        var shot: ReplayScreenshot? = null
        var backgroundStdDev: Float? = null
        var nextScreenshotMillis = 0L
        var observationEnd: String
        var surfaceTap: SurfaceTapGrade? = null
        while (true) {
            if (drawn == null && cameraProbe?.held == true) {
                val outcome = proveModelDrawn(item, cameraProbe)
                drawn = outcome.first
                surfaceTap = outcome.second
            }
            val elapsed = SystemClock.uptimeMillis() - start
            val end = if (!requiresCamera && elapsed >= NO_SESSION_WINDOW_MILLIS) {
                "no-session"
            } else ReplayHarnessPolicy.observationEnd(elapsed, observation, checks)
            if (entryFailure != null || !isDemoProcessAlive()) {
                observationEnd = end ?: "entry-or-process-failure"
                break
            }
            if (end != null) {
                if (!requiresCamera) {
                    observationEnd = end
                    shot = takeScreenshot()
                    break
                }
                val timedOut = elapsed >= ReplayHarnessPolicy.MAX_WINDOW_MILLIS
                if ((elapsed >= nextScreenshotMillis || timedOut) &&
                    (cameraProbe?.freshFrames ?: 0) >= MIN_FRESH_CAMERA_FRAMES
                ) {
                    nextScreenshotMillis = elapsed + SCREENSHOT_POLL_MILLIS
                    val candidate = takeScreenshot()
                    if (candidate != null) {
                        backgroundStdDev = ReplayBackgroundTexture.measure(
                            candidate.pixels, candidate.width, candidate.height, observation.coverage?.rect,
                        )
                        // The probe runs before GPU submission. The composited background also
                        // has to show texture, so an advancing session under the cover cannot pass.
                        if (ReplayBackgroundTexture.passes(backgroundStdDev)) {
                            observationEnd = end
                            shot = candidate
                            break
                        }
                        candidate.bitmap.recycle()
                    }
                }
                if (timedOut) {
                    observationEnd = "wall-timeout"
                    break
                }
            }
            SystemClock.sleep(POLL_MILLIS)
            observation = probe?.observe()?.let { ReplayHarnessPolicy.withLastSeenModel(it, observation) } ?: observation
        }

        if (!isDemoProcessAlive()) {
            shot?.bitmap?.recycle()
            return DemoResult(item, VERDICT_CRASHED, observation, emptyList(), "process died")
        }
        // Grade the very image that proved the camera background was visible.
        if (shot != null) {
            lastShot = shot.bitmap
            val (pixels, w, h) = shot
            observation = observation.copy(
                sceneLuminance = ARReplayMetrics.meanLuminance(pixels, w, h, ScreenRect.CENTRE, stride = 2),
            )
        }
        val results = evaluateReplay(observation, if (shot == null) checks - ARReplayCheck.SCENE_BRIGHTNESS else checks)
        val cameraGrade = if (requiresCamera && entryFailure == null) {
            CameraGrade(cameraProbe?.freshFrames ?: 0, backgroundStdDev, shot != null)
        } else {
            null
        }
        val verdict = when {
            cameraGrade?.passed == false -> VERDICT_FAILED
            observation.frames >= MIN_REPLAYED_FRAMES ->
                if (entryFailure == null && results.all { it.passed }) VERDICT_REPLAYED else VERDICT_FAILED
            !requiresCamera -> VERDICT_ALIVE
            else -> VERDICT_SKIPPED
        }
        val reason = when {
            entryFailure != null -> entryFailure
            cameraGrade?.passed == false ->
                "NO_CAMERA_IMAGE: no textured camera background within the observation window"
            verdict == VERDICT_SKIPPED -> if (probe == null) REASON_NO_PROBE else REASON_NO_FRAMES
            verdict == VERDICT_ALIVE -> REASON_NO_SESSION
            else -> null
        }
        val observationMillis = SystemClock.uptimeMillis() - start
        // Start while playback is live. Keep the ordinary demo's final hold and captures intact.
        val overlay = if (item.overlay && verdict == VERDICT_REPLAYED && cameraProbe != null) {
            ReplayOverlayCheck(cameraProbe).run()
        } else null
        if (drawn == null && verdict == VERDICT_REPLAYED && provesModel && cameraProbe != null) {
            val outcome = proveModelDrawn(item, cameraProbe)
            drawn = outcome.first
            surfaceTap = outcome.second
        }
        onMain { cameraProbe?.holdWhen = null }
        val final = if (!item.overlay && finalHoldMillis > 0 && shot != null && verdict != VERDICT_SKIPPED) {
            captureFinalImage(item.key, item.captureKey, probe)
        } else {
            null
        }
        // Never confuse guest boot kills with an app exception. Each CI shard has its own
        // app process; using all logs from that PID is conservative across corpus entries.
        val log = device.executeShellCommand("logcat -d --pid=${android.os.Process.myPid()} -v brief")
        val runtimeFailure = ReplayHarnessPolicy.hasRuntimeFailure(log)
        val requiresStrictProof = item.demoId in SURFACE_TAP_DEMOS && provesModel && verdict == VERDICT_REPLAYED
        val drawnFailed = drawn?.failed == true || (requiresStrictProof && drawn?.graded != true)
        val effectiveSurfaceTap = if (requiresStrictProof) {
            surfaceTap ?: SurfaceTapGrade(
                passed = false,
                measured = drawn?.let { "skipped (${it.measured})" } ?: "skipped (no held frame)",
            )
        } else {
            surfaceTap
        }
        // A crash during the final hold is still a crash, never a tracking-only retry.
        return DemoResult(
            item, when {
                !isDemoProcessAlive() -> VERDICT_CRASHED
                overlay?.failure != null || drawnFailed || effectiveSurfaceTap?.passed == false -> VERDICT_FAILED
                else -> verdict
            },
            observation, results,
            overlay?.failure
                ?: drawn?.takeIf { it.failed }?.let { "MODEL_DRAWN: ${it.measured}" }
                ?: drawn?.takeIf { requiresStrictProof && !it.graded }?.let { "MODEL_DRAWN: not graded (${it.measured})" }
                ?: effectiveSurfaceTap?.takeIf { !it.passed }?.let { "SURFACE_TAP: ${it.measured}" }
                ?: reason,
            final,
            overlay = overlay,
            drawn = drawn,
            surfaceTap = effectiveSurfaceTap,
            observationEnd = observationEnd,
            observationMillis = observationMillis,
            runtimeFailure = runtimeFailure,
            cameraGrade = cameraGrade,
            hasCapture = shot != null,
        )
    }

    /** A disabled CTA still has text; only its disappearance confirms the transition to AR. */
    private fun tapEntryUntilGone(pattern: Pattern): String? {
        val selector = By.text(pattern)
        val deadline = SystemClock.uptimeMillis() + ENTRY_TAP_WAIT_MILLIS
        var found = false
        while (SystemClock.uptimeMillis() < deadline && isDemoProcessAlive()) {
            val remaining = deadline - SystemClock.uptimeMillis()
            if (remaining <= 0) break
            val button = device.wait(Until.findObject(selector), minOf(ENTRY_TAP_RETRY_MILLIS, remaining))
            if (button == null) {
                if (found) return null
                continue
            }
            found = true
            try {
                button.click()
                val wait = minOf(ENTRY_TAP_RETRY_MILLIS, deadline - SystemClock.uptimeMillis())
                if (wait > 0 && device.wait(Until.gone(selector), wait)) return null
            } catch (_: StaleObjectException) {
                // The chooser recomposed: find the current button and try again.
            }
        }
        return if (found) "entry button matching '$pattern' never went away within 30 s"
        else "entry button matching '$pattern' never appeared within 30 s"
    }

    /** Lets the demo run [finalHoldMillis] more, then saves its last image as `<key>-final.png`. */
    private fun captureFinalImage(key: String, captureKey: String, probe: ARReplayProbe?): ARReplayObservation? {
        val end = SystemClock.uptimeMillis() + finalHoldMillis
        while (SystemClock.uptimeMillis() < end && isDemoProcessAlive()) SystemClock.sleep(POLL_MILLIS)
        if (!isDemoProcessAlive()) return null
        // Observed with the image, so the board can say whether a missing model is a lost anchor
        // (as ARMV#447) or a model that tracks but does not draw.
        val final = probe?.observe()
        val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: return final
        val w = FINAL_SHOT_WIDTH
        val h = (full.height.toFloat() / full.width * w).toInt().coerceAtLeast(1)
        val shot = Bitmap.createScaledBitmap(full, w, h, true)
        full.recycle()
        saveScreenshot("$captureKey-final", shot.copy(Bitmap.Config.ARGB_8888, false))
        saveScreenshot("$key-final", shot)
        return final
    }

    /**
     * On the held camera image, compares the screen with the model and without it, then (for
     * [SURFACE_TAP_DEMOS]) taps the contoured floor beside the model to verify overlays never
     * swallow surface taps, then lets the recording go on.
     */
    private fun proveModelDrawn(item: ReplayItem, probe: ReplayCameraProbe): Pair<ReplayModelDrawn, SurfaceTapGrade?> {
        try {
            val deadline = SystemClock.uptimeMillis() + MODEL_IN_SIGHT_WAIT_MILLIS
            while (!probe.held) {
                if (SystemClock.uptimeMillis() >= deadline || !isDemoProcessAlive()) {
                    val sight = probe.modelSight
                        ?: return ReplayModelDrawn.ungraded("no tracked model") to null
                    val excuse = sight.excuse(item.demoId in OCCLUSION_DEMOS)
                    return ReplayModelDrawn.ungraded(excuse ?: "the model was in sight too briefly", sight) to null
                }
                SystemClock.sleep(POLL_MILLIS)
            }
            val model = probe.modelSight?.model ?: return ReplayModelDrawn.ungraded("no tracked model") to null
            val heldFrames = probe.freshFrames
            val without = pictureOnceDrawn(model, visible = false)
            val with = pictureOnceDrawn(model, visible = true)
            // The bounds of the picture just taken: `ar-plane-node` moves its lantern back into view.
            var sight: ReplayModelSight? = null
            onMain { sight = probe.readHeldSight() }
            if (with == null || without == null) return ReplayModelDrawn.ungraded("no screenshot", sight) to null
            val seen = sight?.takeIf { it.rect != null }
                ?: return ReplayModelDrawn.ungraded("the model moved out of sight", sight) to null
            val drawn = if (probe.freshFrames != heldFrames) null else {
                ReplayModelDrawn.grade(seen, with.pixels, without.pixels, with.width, with.height)
            }
            saveScreenshot("${item.captureKey}-with-model", with.bitmap)
            saveScreenshot("${item.captureKey}-without-model", without.bitmap)
            val result = drawn ?: ReplayModelDrawn.ungraded("the camera image moved between the pictures", seen)
            val tapGrade = if (item.demoId in SURFACE_TAP_DEMOS && result.graded && !result.failed) {
                proveSurfaceTapMovesModel(item, model, seen)
            } else {
                null
            }
            return result to tapGrade
        } finally {
            // At once: ARCore loses the placement of a session left without updates for long.
            onMain { probe.holdWhen = null }
        }
    }

    /**
     * While the AR frame is held (so auto-placement cannot move the model on its own), taps
     * interior points projected from the tracked host plane's polygon (falling back to offsets
     * beside [model]'s base) and verifies [model]'s world position actually shifts. Catches
     * non-interactive overlays (like plane contour ribbons) intercepting surface taps.
     */
    private fun proveSurfaceTapMovesModel(
        item: ReplayItem,
        model: ModelNode,
        sight: ReplayModelSight,
    ): SurfaceTapGrade {
        val rect = requireNotNull(sight.rect) { "model rect required for surface tap" }
        var beforeX = 0f
        var beforeZ = 0f
        onMain {
            if (!model.isDestroyed && !model.isModelDestroyed) {
                val p = model.worldPosition
                beforeX = p.x
                beforeZ = p.z
            }
        }
        val fallback = run {
            val centerX = ((rect.left + rect.right) * 0.5f).coerceIn(0.20f, 0.80f)
            val leftX = (rect.left - 0.14f).coerceIn(0.16f, 0.78f)
            val rightX = (rect.right + 0.14f).coerceIn(0.22f, 0.84f)
            val forwardY = (rect.bottom + 0.08f).coerceIn(0.42f, 0.66f)
            val closerY = (rect.bottom + 0.12f).coerceIn(0.46f, 0.68f)
            if (rect.left >= 1f - rect.right) {
                listOf(leftX to forwardY, centerX to closerY, rightX to forwardY)
            } else {
                listOf(rightX to forwardY, centerX to closerY, leftX to forwardY)
            }
        }
        val candidates = sight.surfaceTapPoints.ifEmpty { fallback }
        val sourceLabel = if (sight.surfaceTapPoints.isNotEmpty()) "projected host polygon" else "fallback offsets"
        var maxMoved = 0f
        for ((nx, ny) in candidates) {
            val px = (nx * device.displayWidth).toInt().coerceIn(1, device.displayWidth - 2)
            val py = (ny * device.displayHeight).toInt().coerceIn(1, device.displayHeight - 2)
            device.click(px, py)
            val tapDeadline = SystemClock.uptimeMillis() + SURFACE_TAP_WAIT_MILLIS
            while (SystemClock.uptimeMillis() < tapDeadline && isDemoProcessAlive()) {
                SystemClock.sleep(POLL_MILLIS)
                var moved = 0f
                onMain {
                    if (!model.isDestroyed && !model.isModelDestroyed) {
                        val p = model.worldPosition
                        moved = kotlin.math.hypot(p.x - beforeX, p.z - beforeZ)
                    }
                }
                if (moved > maxMoved) maxMoved = moved
                if (moved >= MIN_SURFACE_TAP_MOVE_METERS) {
                    val measured = "moved model ${String.format(java.util.Locale.ROOT, "%.2f", moved)} m ($sourceLabel)"
                    Log.i("ARReplayHarnessTest", "${item.key}: SURFACE_TAP $measured")
                    awaitRenderer(model)
                    takeScreenshot()?.let { saveScreenshot("${item.captureKey}-after-tap", it.bitmap) }
                    return SurfaceTapGrade(passed = true, measured = measured)
                }
            }
        }
        return SurfaceTapGrade(
            passed = false,
            measured = "moved ${String.format(java.util.Locale.ROOT, "%.3f", maxMoved)} m across ${candidates.size} tap(s) ($sourceLabel)",
        )
    }

    /**
     * The screen once [model] is [visible]. Compiling the model's shaders stalls Filament's
     * render thread for seconds on the CI emulator, and the screen then shows older frames: wait
     * for the queue, let the AR loop submit the changed scene, and wait for that frame too.
     */
    private fun pictureOnceDrawn(model: ModelNode, visible: Boolean): ReplayScreenshot? {
        onMain { if (!model.isDestroyed && !model.isModelDestroyed) model.isVisible = visible }
        repeat(2) {
            if (!awaitRenderer(model)) return null
            SystemClock.sleep(HELD_SETTLE_MILLIS)
        }
        return takeScreenshot()
    }

    /** In short waits: one long one on the main thread is an ANR (#3799). */
    private fun awaitRenderer(model: ModelNode): Boolean {
        val deadline = SystemClock.uptimeMillis() + RENDERER_WAIT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            var idle = false
            onMain { idle = !model.isDestroyed && model.engine.flushAndWait(RENDERER_POLL_NANOS) }
            if (idle) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return false
    }

    private fun onMain(action: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

    /**
     * The probe the new launch installed — the app's own marker that it took the intent — or
     * `null` if none arrived within [PROBE_WAIT_MILLIS] (release build, rejected path, process
     * gone). A cold start of the debug demo on a slow device can take well over 5 s, so the
     * wait returns as soon as the marker appears rather than after a fixed delay.
     */
    private fun awaitNewProbe(previous: ARReplayProbe?): ReplayCameraProbe? {
        val deadline = SystemClock.uptimeMillis() + PROBE_WAIT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            val current = DemoSettings.arSessionProbe as? ReplayCameraProbe
            if (current != null && current.replay !== previous) return current
            if (!isDemoProcessAlive()) return null
            SystemClock.sleep(POLL_MILLIS)
        }
        return null
    }

    private fun isDemoProcessAlive(): Boolean =
        device.executeShellCommand("pidof $demoPackage").trim().isNotEmpty()

    private data class ReplayScreenshot(
        val pixels: IntArray,
        val width: Int,
        val height: Int,
        val bitmap: Bitmap,
    )

    /** The downscaled screen. Only a screenshot used for grading is saved for the reviewer. */
    private fun takeScreenshot(): ReplayScreenshot? {
        val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: return null
        val w = SHOT_WIDTH
        val h = (full.height.toFloat() / full.width * w).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(full, w, h, true)
        val small = scaled.copy(Bitmap.Config.ARGB_8888, false)
        if (scaled !== full) scaled.recycle()
        full.recycle()
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        return ReplayScreenshot(pixels, w, h, small)
    }

    private var lastShot: Bitmap? = null

    // ── Recordings ──────────────────────────────────────────────────────────

    private data class Recording(val name: String, val file: File, val deployed: Boolean)

    private data class ReplayItem(
        val demoId: String, val recording: Recording, val attempt: Int = 1, val overlay: Boolean = false,
    ) {
        val captureKey: String get() = "$key-attempt$attempt"
        /** The demo id for the bundled clip, `id@clip` for a corpus clip. */
        val key: String
            get() = if (recording.name == BUNDLED_RECORDING) demoId else "$demoId@${recording.name}"
    }

    /**
     * The clips to replay: every `.mp4` of [corpusDir] on the device, copied into the app's
     * `ar-recordings/` (the only place `ar_playback_file` is accepted from); the bundled clip
     * when there is none.
     */
    private fun resolveRecordings(): List<Recording> {
        val targetDir = context.getExternalFilesDir("ar-recordings")!!.apply { mkdirs() }
        val corpus = device.executeShellCommand("ls $corpusDir").lines()
            .map { it.trim() }
            .filter { it.endsWith(".mp4", ignoreCase = true) && !it.contains(' ') }
        val fromCorpus = corpus.mapNotNull { name ->
            val target = File(targetDir, "corpus-$name")
            device.executeShellCommand("cp $corpusDir/$name ${target.absolutePath}")
            target.takeIf { it.isFile && it.length() > 0 }?.let { Recording(name, it, deployed = true) }
        }
        if (fromCorpus.isNotEmpty()) return fromCorpus

        val bundled = runCatching {
            context.assets.list("ar-recordings")?.firstOrNull { it == BUNDLED_RECORDING }
        }.getOrNull() ?: return emptyList()
        val target = File(targetDir, bundled)
        context.assets.open("ar-recordings/$bundled").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return listOf(Recording(bundled, target, deployed = true))
    }

    private fun launchDemo(demoSlug: String, playbackFile: String) {
        device.executeShellCommand(
            "am start -n $mainActivityComponent " +
                "-f 0x10008000 " + // NEW_TASK | CLEAR_TASK: fresh composition/session, even retrying the same demo
                "--es demo $demoSlug " +
                "--es ar_playback_file $playbackFile" +
                if (hideModels) " --ez ar_qa_hide_models true" else "",
        )
    }

    private fun resolveArguments() {
        val arguments = InstrumentationRegistry.getArguments()
        val count = arguments.getString("ar_shard_count")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val index = (arguments.getString("ar_shard_index")?.toIntOrNull() ?: 0).coerceIn(0, count - 1)
        shardCount = count
        shardIndex = index
        demoFilter = arguments.getString("ar_demos")
            ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            ?.takeIf { it.isNotEmpty() }
        hideModels = arguments.getString("ar_hide_models") == "true"
        finalHoldMillis = arguments.getString("ar_final_hold_ms")?.toLongOrNull()?.coerceIn(0L, 60_000L) ?: 0L
        corpusDir = arguments.getString("ar_corpus_dir")?.takeIf { it.isNotBlank() } ?: DEFAULT_CORPUS_DIR
    }

    // ── Machine-readable summary ────────────────────────────────────────────

    private data class CameraGrade(
        val freshFrames: Int,
        val backgroundStdDev: Float?,
        val passed: Boolean,
    )

    private data class SurfaceTapGrade(
        val passed: Boolean,
        val measured: String,
        val expected: String = "tapping contoured floor moves model >= $MIN_SURFACE_TAP_MOVE_METERS m",
    )

    private data class DemoResult(
        val item: ReplayItem,
        val verdict: String,
        val observation: ARReplayObservation,
        val checks: List<ARReplayCheckResult>,
        val reason: String? = null,
        /** The probe again when the last image is taken: did the anchor and the model last? */
        val final: ARReplayObservation? = null,
        val observationEnd: String? = null,
        val observationMillis: Long = 0L,
        val attempts: List<DemoResult> = emptyList(),
        val runtimeFailure: Boolean = false,
        val cameraGrade: CameraGrade? = null,
        val overlay: ReplayOverlayCheck? = null,
        val drawn: ReplayModelDrawn? = null,
        val surfaceTap: SurfaceTapGrade? = null,
        val hasCapture: Boolean = false,
    ) {
        val key: String get() = item.key
    }

    /**
     * Writes `Download/SceneView/ar-qa-summary.json` through MediaStore — the one shared
     * location a permission-less app can publish to and `adb pull` can read after the app is
     * gone (#2643). Shape: `{ harness, passed, skipped, failed, total, plannedDemos,
     * inProgress?, demos: [{ id, key, recording, verdict, replayedFrames, reason?, metrics,
     * checks }] }`. `passed` counts `replayed` and `alive`; `failed` counts `crashed` and
     * `failed`.
     */
    private fun writeSummary(
        results: List<DemoResult>,
        inProgress: String?,
        plannedDemos: List<String>,
        recordings: List<Recording>,
    ): String {
        fun resultJson(r: DemoResult): JSONObject {
            val o = r.observation
            val metrics = JSONObject()
                .put("firstPlaneFrame", o.firstPlaneFrame ?: JSONObject.NULL)
                .put("trackedAnchors", o.trackedAnchors)
                .put("visibleModels", o.visibleModels)
                .put("coverage", o.coverage?.fraction?.toDouble() ?: JSONObject.NULL)
                .put("cameraInsideModel", o.coverage?.cameraInside ?: false)
                .put("sceneLuminance", o.sceneLuminance?.toDouble() ?: JSONObject.NULL)
            val checks = JSONArray()
            r.checks.forEach { c ->
                checks.put(
                    JSONObject().put("check", c.check.name).put("passed", c.passed)
                        .put("measured", c.measured).put("expected", c.expected),
                )
            }
            r.cameraGrade?.let { camera ->
                metrics.put("freshCameraFrames", camera.freshFrames)
                    .put("backgroundLumaStdDev", camera.backgroundStdDev?.toDouble() ?: JSONObject.NULL)
                if (!camera.passed) {
                    checks.put(
                        JSONObject().put("check", "NO_CAMERA_IMAGE").put("passed", false)
                            .put("measured", "${camera.freshFrames} fresh frames, no textured camera background")
                            .put("expected", "visible camera image within the observation window"),
                    )
                }
                checks.put(
                    JSONObject().put("check", "BACKGROUND_TEXTURE").put("passed", camera.passed)
                        .put("measured", camera.backgroundStdDev?.let {
                            String.format(java.util.Locale.ROOT, "luma stddev %.4f", it)
                        } ?: "no background sample")
                        .put("expected", ">= ${ReplayBackgroundTexture.MIN_LUMA_STD_DEV}"),
                )
            }
            val obj = JSONObject()
                .put("id", r.item.demoId)
                .put("key", r.key)
                .put("recording", r.item.recording.name)
                .put("verdict", r.verdict)
                .put("replayedFrames", o.frames)
                .put("attempt", r.item.attempt)
                .put("runtimeFailure", r.runtimeFailure)
                .put("observationEnd", r.observationEnd ?: JSONObject.NULL)
                .put("observationMillis", r.observationMillis)
                .put("capture", if (r.hasCapture) "${r.item.captureKey}.png" else JSONObject.NULL)
                .put("metrics", metrics)
                .put("checks", checks)
            if (r.reason != null) obj.put("reason", r.reason)
            r.overlay?.let {
                obj.put("overlayPause", it.json())
                checks.put(
                    JSONObject().put("check", "OVERLAY_PAUSE").put("passed", it.failure == null)
                        .put("measured", it.measured).put("expected", it.expected),
                )
            }
            r.drawn?.let {
                val drawn = JSONObject().put("graded", it.graded).put("measured", it.measured)
                it.sight?.let { sight ->
                    drawn.put("modelNearMeters", sight.nearMeters.toDouble())
                        .put("modelFarMeters", sight.farMeters.toDouble())
                        .put("roomMeters", sight.medianRealMeters?.toDouble() ?: JSONObject.NULL)
                        .put("clearShare", sight.clearShare.toDouble())
                        .put("personSamples", sight.person.count { it })
                }
                obj.put("modelDrawn", drawn)
                val strictDrawn = r.item.demoId in SURFACE_TAP_DEMOS
                if (it.graded || strictDrawn) checks.put(
                    JSONObject().put("check", "MODEL_DRAWN")
                        .put("passed", it.graded && !it.failed)
                        .put("measured", if (it.graded) it.measured else "not graded: ${it.measured}")
                        .put("expected", ReplayModelDrawn.EXPECTED),
                )
            } ?: if (r.surfaceTap != null) {
                checks.put(
                    JSONObject().put("check", "MODEL_DRAWN")
                        .put("passed", false)
                        .put("measured", "not graded: no held frame")
                        .put("expected", ReplayModelDrawn.EXPECTED),
                )
            } else Unit
            r.surfaceTap?.let { tap ->
                checks.put(
                    JSONObject().put("check", "SURFACE_TAP").put("passed", tap.passed)
                        .put("measured", tap.measured).put("expected", tap.expected),
                )
            }
            r.final?.let { f ->
                obj.put(
                    "final",
                    JSONObject()
                        .put("frames", f.frames)
                        .put("trackedAnchors", f.trackedAnchors)
                        .put("visibleModels", f.visibleModels)
                        .put("coverage", f.coverage?.fraction?.toDouble() ?: JSONObject.NULL),
                )
            }
            if (r.attempts.isNotEmpty()) obj.put("attempts", JSONArray().also { attempts ->
                r.attempts.forEach { attempts.put(resultJson(it)) }
            })
            return obj
        }
        val demos = JSONArray().also { array -> results.forEach { array.put(resultJson(it)) } }
        // Save the screenshot of the demo just graded next to the summary.
        results.lastOrNull()?.let { r -> lastShot?.let {
            // Keep the existing board filename as well as immutable per-attempt evidence.
            saveScreenshot(r.item.captureKey, it.copy(Bitmap.Config.ARGB_8888, false))
            saveScreenshot(r.key, it)
        } }
        lastShot = null

        val root = JSONObject()
            .put("harness", "ar-replay")
            .put("recording", recordings.joinToString(",") { it.name })
            .put("hideModels", hideModels)
            .put("passed", results.count { it.verdict in setOf(VERDICT_REPLAYED, VERDICT_FLAKY_RETRIED, VERDICT_ALIVE) })
            .put("replayed", results.count { it.verdict in setOf(VERDICT_REPLAYED, VERDICT_FLAKY_RETRIED) })
            .put("flakyRetried", results.count { it.attempts.isNotEmpty() })
            .put("skipped", results.count { it.verdict == VERDICT_SKIPPED })
            .put("failed", results.count { it.verdict == VERDICT_CRASHED || it.verdict == VERDICT_FAILED })
            .put("total", results.size)
            .put("shardIndex", shardIndex)
            .put("shardCount", shardCount)
            .put("plannedDemos", JSONArray(plannedDemos))
        if (inProgress != null) root.put("inProgress", inProgress)
        root.put("demos", demos)
        return publish("Download/SceneView/", "ar-qa-summary.json", "application/json") { out ->
            out.write(root.toString(2).toByteArray())
        }
    }

    private fun saveScreenshot(key: String, bitmap: Bitmap) {
        val safe = key.replace(Regex("[^A-Za-z0-9._@-]"), "_")
        runCatching {
            publish("Download/SceneView/ar-replay/", "$safe.png", "image/png") { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        bitmap.recycle()
    }

    /** Delete-then-insert through MediaStore, so incremental rewrites stay idempotent. */
    private fun publish(
        relativePath: String,
        displayName: String,
        mime: String,
        write: (java.io.OutputStream) -> Unit,
    ): String {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.Downloads.RELATIVE_PATH}=? AND ${MediaStore.Downloads.DISPLAY_NAME}=?"
        resolver.query(
            collection, arrayOf(MediaStore.Downloads._ID), selection,
            arrayOf(relativePath, displayName), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                resolver.delete(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)), null, null)
            }
        }
        val pending = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, pending) ?: error("MediaStore insert returned null for $displayName")
        resolver.openOutputStream(uri)?.use(write) ?: error("MediaStore openOutputStream returned null for $displayName")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return "/sdcard/$relativePath$displayName"
    }

    private companion object {
        const val BUNDLED_RECORDING = "bundled-pixel9-sample.mp4"
        const val DEFAULT_CORPUS_DIR = "/sdcard/Download/SceneView/ar-corpus"

        const val POLL_MILLIS = 250L
        const val SCREENSHOT_POLL_MILLIS = 1_000L
        const val MIN_FRESH_CAMERA_FRAMES = 3
        /** Preserve the original survival window for reference demos that open no session. */
        const val NO_SESSION_WINDOW_MILLIS = 25_000L
        /** Cap on waiting for the app to take the launch intent (see [awaitNewProbe]). */
        const val PROBE_WAIT_MILLIS = 120_000L
        const val SHOT_WIDTH = 360
        const val FINAL_SHOT_WIDTH = 540
        const val MIN_REPLAYED_FRAMES = 5

        const val VERDICT_REPLAYED = "replayed"
        const val VERDICT_FLAKY_RETRIED = "flaky-retried"
        const val VERDICT_FAILED = "failed"
        const val VERDICT_ALIVE = "alive"
        const val VERDICT_SKIPPED = "skipped"
        const val VERDICT_CRASHED = "crashed"

        /** Session MP4 mode of `ar-rerun`, reached through this retired deep-link alias. */
        const val REPLAY_DEMO_ID = "ar-record-playback"

        val REPLAY_MODE_LAUNCHES: Map<String, List<String>> =
            mapOf("ar-rerun" to listOf("ar-rerun", REPLAY_DEMO_ID))

        /**
         * Phone reference poses never open a camera or an AR session, so only survival is graded.
         * Meshy Voyage opens in a dark orbit and reaches AR only after its warp, so its first
         * screen is graded on survival too.
         */
        val NO_SESSION_ON_ENTRY = setOf("ar-xr", "meshy-voyage")

        /**
         * Demos that start AR from a chooser or preview: after the launch probe arrives, retry
         * the CTA until it disappears, including while ARCore availability keeps it disabled.
         */
        val ENTRY_TAPS: Map<String, Pattern> = mapOf(
            "spatial-answer" to Pattern.compile(Pattern.quote("View in your space")),
            // The model name is required: a bare "Place in AR" is also Home's section chip, and
            // the first tap could land there before the chooser is composed.
            "ar-placement" to Pattern.compile("Place .+ in AR"),
        )
        private const val ENTRY_TAP_WAIT_MILLIS = 30_000L
        private const val ENTRY_TAP_RETRY_MILLIS = 3_000L

        private val BASE = setOf(ARReplayCheck.REPLAYED, ARReplayCheck.SCENE_BRIGHTNESS)
        private val PLANES = BASE + ARReplayCheck.PLANE
        private val PLACEMENT = PLANES + setOf(
            ARReplayCheck.ANCHOR, ARReplayCheck.MODEL_COVERAGE,
        )

        /** The demos that hide their model behind real surfaces (and people). */
        private val OCCLUSION_DEMOS = setOf("ar-depth-occlusion", "ar-people-occlusion")
        /** Demos where tapping a contoured surface must move the plane-hosted model. */
        private val SURFACE_TAP_DEMOS = setOf("ar-plane-node")
        private const val SURFACE_TAP_WAIT_MILLIS = 1_600L
        /** How long the recording may go on for the floor to grow past the model. */
        private const val TAPPABLE_FLOOR_WAIT_MILLIS = 5_000L
        private const val MIN_SURFACE_TAP_MOVE_METERS = 0.05f
        /** `DepthOcclusionFilter` keeps an old depth for up to four images. */
        private const val SETTLED_DEPTH_FRAMES = 5
        /** With the 7 s of observation, longer than the 18 s recording. */
        private const val MODEL_IN_SIGHT_WAIT_MILLIS = 20_000L
        /** A tick of the AR loop on a loaded CI emulator. */
        private const val HELD_SETTLE_MILLIS = 1_000L
        private const val RENDERER_WAIT_MILLIS = 20_000L
        private const val RENDERER_POLL_NANOS = 250_000_000L

        /**
         * Grade plane detection independently of automatic placement. AutoPlacementScene
         * can place on an estimated floor before ARCore detects a plane. Every demo records
         * every metric, even when only a subset contributes to the verdict.
         */
        val CHECKS: Map<String, Set<ARReplayCheck>> = buildMap {
            listOf(
                "ar-placement", "ar-depth-occlusion", "ar-people-occlusion", "ar-image-stabilization",
            ).forEach { put(it, PLACEMENT) }
            // Hosting needs ARCORE_API_KEY, which CI builds do not carry: the demo shows "Cloud
            // Anchors not configured" and places nothing (run 46887600248). Graded on the plane.
            put("ar-cloud-anchor", PLANES)
            // The pool and dollhouse use custom geometry, not a ModelNode: model coverage may
            // not see them, so they are graded on the anchor they place.
            listOf("ar-pool", "ar-splat-room").forEach { put(it, PLANES + ARReplayCheck.ANCHOR) }
            // Room surfaces hosts its Lantern on a PlaneNode (no ARCore anchor) and also
            // verifies that tapping the contoured floor moves the Lantern (`SURFACE_TAP`).
            put("ar-plane-node", PLANES + ARReplayCheck.MODEL_COVERAGE)
            put("ar-measure", PLANES)
        }

        fun checksFor(demoId: String): Set<ARReplayCheck> = CHECKS[demoId] ?: BASE

        const val REASON_NO_FRAMES =
            "ARCore dataset playback advanced fewer than 5 frames; replay was not proven " +
                "(possibly unsupported emulator playback, #1645, #2620), not graded a pass"
        const val REASON_NO_PROBE =
            "no replay probe reached the app (release build, or the recording path was rejected)"
        const val REASON_NO_SESSION = "opens no AR session on its first screen; survived the launch"
    }
}

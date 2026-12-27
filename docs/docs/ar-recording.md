---
title: AR Recording & Playback — SceneView Android
description: "Record an ARCore session to an MP4 and replay it with SceneView. Debug AR code at the desk, share repros with teammates, build CI fixtures."
---

# AR Recording & Playback

Record an ARCore session to an MP4 (the camera video and sensor data such as the IMU) and replay it from your desk. Planes, anchors and light estimation are not stored: ARCore computes them again during playback. SceneView wraps this with `ARRecorder` for recording and a `playbackDataset` parameter on `ARSceneView` for replay.

ARCore replays the recording in real time and runs tracking on it again, so the number of planes, when they are detected and the anchor poses can differ slightly from the live session and from one replay to the next.

!!! tip "Why this matters"
    Record an outdoor session once and iterate against it without leaving your desk. Share the MP4 with a teammate to reproduce a bug. Bundle a recording as a CI fixture and assert with tolerances (a range of plane counts, pose deltas) rather than exact planes and anchors.

---

## Quick overview

| API | Purpose |
|---|---|
| `ARRecorder` | Lifecycle-aware wrapper around `Session.startRecording`. State: `IDLE`, `RECORDING`, `ERROR`, or `IO_ERROR`. |
| `rememberARRecorder()` | Composable factory that auto-stops on dispose. |
| `ARSceneView(playbackDataset = file)` | Replay an MP4 captured by `ARRecorder`. Snapshotted at session creation. |

---

## Recipe — record a session

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.recording.rememberARRecorder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun ARRecord() {
    val recorder = rememberARRecorder()
    val context = LocalContext.current
    val outputDir = remember { context.getExternalFilesDir("ar-recordings")!! }

    Column {
        Button(onClick = {
            val name = "ar-${SimpleDateFormat("yyyyMMdd-HHmmss").format(Date())}.mp4"
            recorder.start(File(outputDir, name))
        }) { Text("Record") }
        Button(onClick = { recorder.stop() }) { Text("Stop") }
        Text("State: ${recorder.state}")
    }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        // Wire recordFrame() through onSessionUpdated. The recorder keeps the latest
        // Session and polls Session.recordingStatus for IO_ERROR while recording.
        // onSessionUpdated fires on a new Session too (key() remount, navigation away
        // and back): no need to also wire onSessionCreated.
        onSessionUpdated = { session, _ -> recorder.recordFrame(session) }
    )
}
```

`ARRecorder.state`, `recorder.errorMessage`, and `recorder.recordingFile` are `MutableState`-backed; reading them in a `@Composable` triggers recomposition and `LaunchedEffect` re-keying when they change. The composable auto-stops on dispose, so leaving the screen mid-recording flushes the MP4 cleanly. After `stop()`, `recorder.recordingFile` keeps pointing at the last MP4 so the caller can list / share / replay it.

!!! note "The app is paused while recording"
    ARCore ends the file when its session pauses (Home, a phone call, the screen turned off), and does not go on when the session resumes. The state stays `RECORDING` until you call `stop()`, which returns the file, so a Stop button that saves what `stop()` returns needs nothing more. ARCore does not report a failure to close that file: check `file.length() > 0` before you offer it. To save the take as the user leaves instead, call `stop()` from `ARSceneView(onSessionPaused = { … })`.

!!! warning "Emulator: recording does not work"
    ARCore Recording requires a real camera and IMU. The emulator surfaces a `RecordingFailedException` (routed to `recorder.errorMessage` and `state = ERROR`). Capture on a real device, then replay anywhere — replay works fine on the emulator.

!!! note "Where to store recordings"
    `context.getExternalFilesDir("ar-recordings")` is app-private external storage. No runtime permission is required, files are wiped on uninstall, and the directory is reachable via `adb pull` for sharing.

---

## Recipe — replay a session

```kotlin
@Composable
fun ARReplay(file: File) {
    // playbackDataset MUST be set before the session resumes — switching at runtime
    // requires a full ARSceneView remount, hence the key().
    key(file) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            playbackDataset = file
        )
    }
}
```

ARCore replays at the original capture rate. The session behaves like a live one, within the differences above: planes appear, anchors lock, depth occlusion works, gestures still hit-test. The playback parameter is a plain `java.io.File` — no FileProvider, no scoped-storage gymnastics.

!!! warning "`key()` is mandatory"
    Switching live ↔ playback requires a full `ARSceneView` recreation. Wrap the composable in `key(playbackDataset) { ARSceneView(...) }` so Compose discards and rebuilds the session. Mutating the parameter after first composition is silently ignored — the value is snapshotted at session creation.

!!! note "Camera permission still required"
    ARCore opens the camera even when replaying a dataset. The user sees no live preview, but the runtime permission gate still fires. Run your normal permission flow.

---

## API reference

- `io.github.sceneview.ar.recording.ARRecorder` — full KDoc in the [arsceneview source](https://github.com/sceneview/sceneview/tree/main/arsceneview/src/main/java/io/github/sceneview/ar/recording).
- `ARSceneView(playbackDataset: File? = null, …)` — see [API Cheatsheet](cheatsheet.md) for the complete `ARSceneView` signature.

---

## Pair with Rerun

The same MP4 can be replayed with the Rerun debug bridge attached, giving you a frame-accurate 3D scrub-and-replay view of the session. Mount `ARSceneView` in playback mode and wire `rememberRerunBridge` against `onSessionUpdated`. See [API Cheatsheet](cheatsheet.md#ar-debug-rerunio) for the bridge setup and the [hosted Rerun viewer](https://sceneview.dev/rerun/) for inspecting sessions in the browser.

---

## Limits and caveats

- **Camera permission still required for playback.** ARCore opens the camera even when replaying a dataset; users see no live preview but the permission gate fires regardless.
- **Emulator: playback works, recording does not.** ARCore Recording requires a real camera + IMU.
- **Same device class.** Playback works best on the device that recorded it, or a similar one. Heavily different sensor sets (e.g. phone → tablet) may degrade tracking.
- **MP4 file size.** Tens of MB per minute depending on resolution. Store under `getExternalFilesDir("ar-recordings")` (no permission required, app-private).
- **Recording resolution.** ARCore writes the CPU image stream into the MP4; its default config is the device's *lowest* resolution (often 640×480 on Pixels). `ARSceneView` now defaults `sessionCameraConfig` to `highestResolutionCameraConfig`, so recordings capture at the full back-camera resolution out of the box. To force a specific size, pass `recorder.start(file, recordingResolution = Size(1920, 1080))` — the recorder picks the closest supported 30 FPS config of the camera in use, back or front. That pauses and resumes the camera at `start()` and `stop()`: close acquired camera images and detach anchors first, because ARCore warns that the change can leave tracking paused for good on some devices when anchors are in place.
- **Switching live ↔ playback** requires a full `ARSceneView` recreation — wrap in `key(playbackDataset) { ARSceneView(...) }`.
- **Recording while in playback mode is rejected.** `ARRecorder.start()` returns `false` and surfaces an error message if the session is currently bound to a playback dataset.

!!! note "A recording does not continue in another session"
    A full ARSceneView disposal (`key()` remount, navigating away and back) creates a new `Session`, and the file ends with the old one. The state stays `RECORDING` until `stop()`, which returns that file.

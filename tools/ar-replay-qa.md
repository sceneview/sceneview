# AR emulator replay: timing and retry policy

## Why frames and a plane could coexist with zero anchors

There are two independent wall-clock races in the original bench:

1. `ARFeatureComparison` and `RoomDollhouseScreen` call `AutoPlacementState.cameraFailed()`
   after the live-camera startup timeout (8 seconds). `TapToPlaceStatusOverlays` does so
   after 9 seconds. `AutoPlacementState.onFrame()` returns `NONE` while in `CAMERA_ERROR`.
   A first frame arriving after the timer, but after the last `onSessionResumed` callback,
   cannot release that state. The independent `ARReplayProbe` still counts frames and planes.
   `ReplayCameraStartupTest` reproduces this with 105 tracked, usable-surface frames and
   zero anchor commits. Replay now leaves startup grading to the harness; real camera
   launches retain their existing timeout and real session failure callbacks still run.
   Since #6074 a late frame also releases `CAMERA_ERROR` on a live camera, and the test pins
   one anchor commit instead of zero.
2. `ARReplayHarnessTest` graded at 25 seconds even when placement had not happened. It then
   waited another 25 seconds for a *post-verdict* image. At about one frame per second this
   could reject a demo after only 22 frames while claiming to allow a plane by frame 300.
   More observation time alone cannot fix the latched camera-error state above.

Placement itself is automatic, without a dwell or a simulated placement tap:

- In `ARFeatureComparison`, `AutoPlacementScene` requests placement once the
  model is loaded and support is confirmed. Depth and people occlusion wait for
  a detected surface. Stabilization can use an estimated floor after 600 ms of
  tracked search without a usable plane.
- For AR Placement, the harness waits for the chooser CTA to disappear.
  `TapToPlaceArSession` uses the same estimated fallback as stabilization.
- Dollhouse (`ar-splat-room`): the harness seeds a temporary saved scan;
  `RoomDollhouseScreen` builds it asynchronously and uses `AutoPlacementScene`.
  Its reset hold is zero on initial entry.

An arbitrary tracked plane does not necessarily qualify for placement:
`findAutoPlacementSurface`/`UsableSurfacePolicy` require the right orientation, a pose
inside the polygon, 0.25–3 m distance, and a visible candidate. No policy is weakened here.
The original log excerpts are consistent with both races; without full timing traces,
they do not establish which timer fired in each historical failure.

## Observation and retries

Each launch uses a fresh activity/task, new probe and session, including a retry of the same
demo. The harness confirms the package is in the foreground and performs any entry CTA
before observing. It exits early after 7 seconds when its spatial checks pass, otherwise
allows the existing 300-frame plane deadline plus 30 frames to commit/render placement.
For a demo that places a model, the last coverage measured while the model was on screen
counts: the recording decides where the camera looks next. As soon as several frames in a row must
show the model, the camera image freezes for the two `MODEL_DRAWN` pictures, then goes on. See
[AR_TESTING.md](../samples/android-demo/AR_TESTING.md).
A 360-second wall limit bounds stalled/very slow playback. `observationEnd` and
`observationMillis` expose which limit ended each attempt. The 25-second final-image hold
remains separate from grading. All SDK grading thresholds are unchanged.

One fresh retry is allowed for **only the failed demo/recording**, with at least 30 observed
frames, a live process, no entry failure, no app exception/fatal log, and failing checks
limited to `PLANE`, `ANCHOR`, or missing `MODEL_COVERAGE`. Incorrect
scale/coverage, scene brightness, a model that is not drawn, zero/insufficient frames, deliberate hidden-model controls, and crashes never qualify.
The 30-frame floor establishes sustained
replay; it does not replace the five-frame liveness threshold.

The first failed result and its screenshot are persisted before retry. A successful retry
is `flaky-retried`; a second failure remains red. JSON retains both attempts, measurements,
check results and capture names. The CI table shows the aggregate and both attempt rows.
Per-attempt grading and final screenshots remain in the artifact, alongside the usual
latest-image filenames used by the contact sheet. The board marks a recovered flake amber.

### The app stops answering

Android ends an instrumented process at its first 5-second input timeout, without a trace.
`ReplayMainThreadWatch` therefore logs the main thread's stack (`ARReplayStall` in
`ar-logcat.txt`) after 2.5 seconds without an answer, then every second.

`ar-replay-stall.py` reads it and allows **one** replay of the shard, only when every stack of the
block was inside ARCore's native `Session.pause()` and the demos already graded in that shard
replayed cleanly. On a Pixel 4a that call returned within 66 ms in 48 replays, with the CPU
saturated in 12 of them. The CI guest often needs 0.5 to 2 seconds, and needed more than 5 in run
50609847611.

`ar-emulator-ci.sh` stays red after a block in SceneView, Filament or Compose, a crash, a stack
that was not captured, a second timeout, or a replay that itself needed the tracking retry. Every
timeout raises a workflow warning that names the blocked call. The stalled attempt stays in the
table as `not-responding`, and its images in `ar-replay-stalled-<shard>/`. If the warning becomes
frequent, look at the call: the replay contains the problem, it does not fix it.

Guest `apexd`/zygote kills alone do not prove an application OOM. PID-scoped app logs gate
retry eligibility, the existing streamed logcat retains system kill evidence, and
`guest-memory-before.txt`/`guest-memory-after.txt` capture guest memory for the next CI run.
The emulator RAM allocation is unchanged pending measurements.

Only the exact BillingClient unbind warning/exception and ARCore's `requiredDisplayCategory`
reflection exception observed in run 48195453439 are excluded from the runtime-failure
classifier. Other exceptions, fatal messages, callback failures and logcat errors still
block retry, including when emitted under those same tags.

## PEOPLE occlusion

`ar-people-occlusion` used to place its anchor and then lose it (`RECOVERY_FAILED`). The two
policy bugs above prevented the automatic retry from running at all: a broad exception
keyword classifier, and an unmeasured model-brightness veto. Both are fixed without changing
`evaluateReplay` or any threshold. A failed attempt still grades red. A successful second
attempt is explicitly amber (`flaky-retried`). This is containment, **not proof that PEOPLE
is stable**. No automatic reset or re-anchoring is added, because it could move a user's model
and hide the underlying lifetime defect. If it recurs, trace the anchor's tracking state
before changing placement code.

## Verification

```sh
./gradlew :samples:android-demo:testDebugUnitTest --tests 'io.github.sceneview.demo.ar.*'
python3 -m unittest discover -s tools -p 'test_ar_replay_reporting.py' -v
gh workflow run nightly-ci.yml --ref <branch> -f part=ar
```

Three consecutive full guest-GPU sweeps (all five shards) were green on 2026-12-09. A green
run recovered by a retry proves containment, not that the race is gone.

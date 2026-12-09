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
2. `ARReplayHarnessTest` graded at 25 seconds even when placement had not happened. It then
   waited another 25 seconds for a *post-verdict* image. At about one frame per second this
   could reject a demo after only 22 frames while claiming to allow a plane by frame 300.
   More observation time alone cannot fix the latched camera-error state above.

Placement itself is automatic, without a dwell or a simulated placement tap:

- Depth/people/stabilization: `ARFeatureComparison` loads its model, then
  `FeaturePlacementScene` requests placement when the asset and capability are ready.
- Placement: the harness waits for the chooser CTA to disappear;
  `TapToPlaceArSession` commits the loaded model on the first usable surface.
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
A 360-second wall limit bounds stalled/very slow playback. `observationEnd` and
`observationMillis` expose which limit ended each attempt. The 25-second final-image hold
remains separate from grading. All SDK grading thresholds are unchanged.

One fresh retry is allowed for **only the failed demo/recording**, with at least 30 observed
frames, a live process, no entry failure, no app exception/fatal log, and failing checks
limited to `PLANE`, `ANCHOR`, or missing `MODEL_COVERAGE`. An unmeasured `MODEL_BRIGHTNESS`
may accompany missing placement only when there are zero visible models: no rectangle exists
to sample, so it remains a failed check but does not veto the fresh attempt. Incorrect
scale/coverage, scene brightness, measured model darkness, missing brightness with a visible
model, zero/insufficient frames, deliberate hidden-model controls, and crashes never qualify.
The 30-frame floor establishes sustained
replay; it does not replace the five-frame liveness threshold.

The first failed result and its screenshot are persisted before retry. A successful retry
is `flaky-retried`; a second failure remains red. JSON retains both attempts, measurements,
check results and capture names. The CI table shows the aggregate and both attempt rows.
Per-attempt grading and final screenshots remain in the artifact, alongside the usual
latest-image filenames used by the contact sheet. The board marks a recovered flake amber.

Guest `apexd`/zygote kills alone do not prove an application OOM. PID-scoped app logs gate
retry eligibility, the existing streamed logcat retains system kill evidence, and
`guest-memory-before.txt`/`guest-memory-after.txt` capture guest memory for the next CI run.
The emulator RAM allocation is unchanged pending measurements.

Only the exact BillingClient unbind warning/exception and ARCore's `requiredDisplayCategory`
reflection exception observed in run 48195453439 are excluded from the runtime-failure
classifier. Other exceptions, fatal messages, callback failures and logcat errors still
block retry, including when emitted under those same tags.

## PEOPLE investigation, second pass (2026-12-09)

Run 48195453439 on f5e06c7d failed PEOPLE at 334 frames (plane at frame 9), with zero
**currently tracking** anchors and zero visible models. The final observation at 1,846
frames was also empty. These are not cumulative counts of successful placement commits.
The grading PNG shows **"Couldn't recover this placement"**, not a startup error. The video
shows "Point back at your object" before that card, while the camera feed keeps moving.

Evidence in shard 3/5's `ar-logcat.txt` (PID 7290):

- 00:35:12.695: session resume succeeded (line 13521).
- 00:35:13.464: a camera frame is already delivered, state PAUSED (line 13594).
- 00:35:15.831: camera TRACKING (line 13892). No subsequent camera tracking loss or session
  pause/resume until teardown at 00:37:11.023 (line 16310).
- The runtime classifier matches five BillingClient unbind warnings, their five
  `IllegalArgumentException: Service not registered` lines, and seven ARCore
  `NoSuchFieldException: No field requiredDisplayCategory` lines before grading. These
  are also emitted during passing demos. The app does not crash.

`AutoPlacementState.followAnchor` can reach RECOVERY_FAILED only after `place()` has set
`hasPlacement = true` and consumed the request. A nontracking anchor starts recovery;
the existing 10 s recovery timeout then shows the card. `hasPlacement` remains true and
`wantsSurface` remains false: this intentionally waits for that anchor or an explicit reset,
even if more usable planes arrive. `ReplayCameraStartupTest` now reproduces this sequence
under both the live and replay timeout policies. Thus the failure is **lost placement**,
not an automatic placement that never ran.

Hypotheses (a)/(b) do not explain this run: `playback` is the unchanged root probe's dataset;
adding it as an effect key neither resets placement nor keys the scene. The first frame
sets `cameraReady`, cancelling the 8 s startup effect, and `cameraFailed()` itself is a no-op
once a frame arrived. `peopleLive` only controls the status card; session semantics is
configured independently. The placement adapter is byte-for-byte identical before/after
373c5f4e95b, and f5e06c7d changes only the outer CI time budget. This loss path already
exists in main's code. **The artifacts do not establish whether the anchor was PAUSED or
STOPPED, or whether native tracking or node disposal invalidated it.** They also do not
prove that a longer observation window made an otherwise successful run fail: recovery
is already visible near startup. A main run passing at 25–35 frames is not a trace of
this run's first 25–35 frames.

Two independent policy bugs prevented the promised automatic targeted retry: the broad
exception keyword classifier and the unmeasured model-brightness veto. Both are fixed
without changing `evaluateReplay` or any threshold. The same failed attempt still grades
red; a successful second attempt is explicitly amber (`flaky-retried`). This is containment,
**not proof that PEOPLE is stable**. No speculative automatic reset/reanchor is added:
that could move a user's model and conceal the original lifetime defect.

Replay launches of `FeaturePlacementScene` now log `ReplayPlacement` transitions: asset
readiness, placement request, phase, placements created, camera state, the actual anchor
tracking state, successful anchor creation, content mount/disposal and app detach sites.
Sampling occurs on every callback but logging only on transitions, and is off without a
playback dataset. This should distinguish a retained stopped anchor, transient tracking
loss and content disposal in the next run. The smallest placement fix depends on that
distinction: repair ownership if the model subtree detached the anchor, or repair recovery
of a genuinely lost anchor; do not lower grading thresholds or disable semantics.

The manual targeted workflow from the first-pass plan was documented as **after the parent
push**. The first-pass record reports only local compilation/tests, not a workflow dispatch.
There is no execution/denial record here establishing why that parent-side follow-up was
omitted. It should not be attributed to missing user authorization. The current handoff is
explicitly a parent push/PR followed by Thomas's CI replay; this worktree does not push.

Next CI measurement after the parent pushes:

```sh
gh workflow run ar-emulator.yml --ref codex/ar-replay-flaky -f demos=ar-people-occlusion,ar-depth-occlusion,ar-image-stabilization
```

Retain logcat, both attempts' PNGs/final PNGs and videos. Check `ReplayPlacement` before
claiming a native cause or a placement fix. A full sweep remains required afterwards.

Second-pass local checks (no Gradle, adb, emulator or SDK API edits):

- Cached Kotlin 2.4.21 compiler, JDK 22, compiler heap capped at 384 MB: current policy,
  metrics, startup helper and both test sources compiled successfully. JUnit 4.13.2:
  `OK (13 tests)`. State tests used the unchanged cached Android SDK classes and Compose's
  JVM runtime. An initial run with Android's Compose runtime could not load `android/os/Parcelable`;
  rerunning with the JVM runtime passed. This does not compile or exercise the Android UI.
- Regression check with HEAD's policy and the new tests: `Tests run: 13, Failures: 2`
  (the two new retry-policy cases); with the fixed policy: `OK (13 tests)`.
- Reporting: `Ran 5 tests in 0.353s` / `OK`.
- Android compilation and the replay-only transition logger still need CI verification.
- Commit attempt was blocked by the shared worktree Git index:
  `index.lock: Operation not permitted`. The required escalation failed with
  `Rejected("approval request failed")`. The six changed files remain uncommitted for
  the parent to commit before push/PR; this pass did not dispatch CI or touch a device.

## Verification

Offline checks (no adb or local emulator):

```sh
./gradlew :samples:android-demo:compileDebugAndroidTestKotlin
./gradlew :samples:android-demo:testDebugUnitTest --tests 'io.github.sceneview.demo.ar.*'
python3 -m unittest discover -s tools -p 'test_ar_replay_reporting.py' -v
```

After the parent script pushes the commit:

```sh
gh workflow run ar-emulator.yml --ref codex/ar-replay-flaky
```

Use **10 consecutive full guest-GPU sweeps** (all five shards) as the acceptance target,
with every session demo replayed, no lost/infra-skipped shard, and no `flaky-retried` result. A green run recovered by retry proves containment,
not elimination of the race. Inspect attempt timings, brightness and the contact sheets;
the first targeted run can use `-f demos=ar-depth-occlusion,ar-placement,ar-splat-room`.
This target provides repeated evidence, not a statistical guarantee that flakes are gone.

## Local verification record (2026-12-09)

- Instrumentation compilation and the targeted JVM suites completed with
  `BUILD SUCCESSFUL in 6m 15s`: 69 tests, zero failures/errors/skips (10 new policy/startup
  cases, plus 59 existing placement controller/interaction cases).
- Reporting tests: `Ran 5 tests` followed by `OK`.
- Both changed workflows parsed with Ruby Psych; `git diff --check` passed.
- The first compile caught a cross-module nullable smart cast, corrected with a local
  snapshot. A subsequent run hit a sandbox cache-directory deletion failure. The passing
  build used a temporary Gradle init script to set only the demo's build directory to
  `/tmp/sceneview-ar-replay-qa-build`, JDK 21, the isolated `.gradle-codex` user home,
  two workers and in-process Kotlin compilation with a 3 GB heap. No daemon was stopped.
- No adb command or local emulator was used. Runtime replay and memory-pressure evidence
  remain for GitHub CI after commit/push. No SDK public API or grading threshold changed.
- No changelog fragment was added: the CI “Changelog fragment format” job lints added or
  modified fragments; it does not require one for these internal bench paths.

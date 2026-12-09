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
limited to `PLANE`, `ANCHOR`, or missing `MODEL_COVERAGE`. Incorrect scale/coverage, scene
or model brightness (including unmeasured brightness), zero/insufficient frames, deliberate
hidden-model controls, and crashes never qualify. The 30-frame floor establishes sustained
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

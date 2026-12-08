# Launch 11a — red cases only (#5486)

Production baseline: `ee35bb4db7d`. Only tests, their standalone runner and this
report changed. No `src/main` file changed. Section 11b has not been started.

## Files

- `java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev10Test.kt`:
  18 deterministic reviewer replays. Model Viewer and home share the authored
  source/controller wiring; both labels retain every chip and key frame. Eye
  displacement and actual transform gaze are measured independently. The native
  input has no elevation/floor clamp. The drag lasts 120 frames at 60 Hz (2 s);
  separate cases inspect every gesture frame and the 10 release frames.
- `java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapMatrixTest.kt`:
  2 `11-slider-flight-live-framing` replays (Animation and Explore). The slider
  writes during F's 450 ms glide, 8 frames after the refit. The existing
  `11-slider-flight` close-up flight tests remain intact and still run.
- `java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapCameraTest.kt`:
  removed the single `land(camera)` before the double tap in
  `recenter starts from the displayed orbit and content reset keeps the instance`.
  Its original exact arrival assertion now fails rather than hiding F's lag.
- `tools/fixtures/HomeEntranceTest.kt`: 2 standalone-only tests of the home
  progress reader and bounds/recenter effect. They live outside the normal
  Gradle test source root because their production fixture is extracted by the runner.
- `tools/run_viewer_matrix.py`: adds those suites and compiles the **verbatim**
  production home progress lambda and bounds/recenter effect. Recording doubles
  replace Compose scheduling, render invalidation and progress animation. No
  controller or camera implementation is replaced by a corrected test version.

## Real baseline failures

Run from the worktree, using only cached JVM dependencies:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py --production-revision ee35bb4
```

Exit code: **1**, expected for this test-only launch. Compilation succeeded with
one existing warning about the boxed `java.lang.Float` compatibility assertion.
There are **90 camera/matrix tests** (the previous 68 plus 22 new red cases),
then **138 regression tests**, with one newly exposed red case after removal
of the pre-tap wait. Each added case failed individually on the specified baseline:

| Case | Actual first failure from JUnit |
| --- | --- |
| `replayMatrixCase[Animation/11-slider-flight-live-framing]` | `slider k uses live framing expected:<0.8> but was:<0.93157464>` |
| `replayMatrixCase[Explore/11-slider-flight-live-framing]` | `slider k uses live framing expected:<0.8> but was:<0.9315747>` |
| `replayReviewerCase[model-close-small]` | `model-close-small frame=74 gaze turn=19.145764734165272 deg > 0.1 rad` |
| `replayReviewerCase[model-close-large]` | `model-close-large frame=74 gaze turn=34.36876399779005 deg > 0.1 rad` |
| `replayReviewerCase[home-close-small]` | `home-close-small frame=74 gaze turn=19.145764734165272 deg > 0.1 rad` |
| `replayReviewerCase[home-close-large]` | `home-close-large frame=74 gaze turn=34.36876399779005 deg > 0.1 rad` |
| `replayReviewerCase[model-pan]` | `model-pan frame=30 gaze turn=11.309946322084034 deg > 0.1 rad` |
| `replayReviewerCase[home-pan]` | `home-pan frame=30 gaze turn=11.309946322084034 deg > 0.1 rad` |
| `replayReviewerCase[floor-during-drag]` | `floor-during-drag frame=11 elevation=7.8132176 < 8 deg; eye.y=0.5639634` |
| `replayReviewerCase[floor-after-release]` | `floor-after-release frame=0 elevation=-66.580696 < 8 deg; eye.y=-3.806744` |
| `replayReviewerCase[explore-drag-2]` | `explore-drag-2 idle eye drift=14.766999` |
| `replayReviewerCase[explore-drag-8]` | `explore-drag-8 idle eye drift=2.0158951` |
| `replayReviewerCase[explore-tap-2]` | `close-up / live fit expected:<0.5> but was:<0.71523196>` |
| `replayReviewerCase[explore-tap-8]` | `close-up / live fit expected:<0.5> but was:<0.56004983>` |
| `replayReviewerCase[close-min-k]` | `close-up k=0.21728078 < 0.25` |
| `replayReviewerCase[close-first-pinch]` | `1px pinch step=0.1505849 radii` |
| `replayReviewerCase[slider-home-radius]` | `Home flight slider radius expected:<3.318795> but was:<4.148494>` |
| `replayReviewerCase[slider-home-state]` | `edited Home destination belongs to user expected:<[Fre]e> but was:<[AtHom]e>` |
| `replayReviewerCase[deep-link-late-fit]` | `camera_distance survives measured fit and null -> instance expected:<3.0> but was:<5.421047>` |
| `replayReviewerCase[deep-link-instance-key]` | `camera_distance survives measured fit and null -> instance expected:<3.0> but was:<5.197313>` |
| `resetDoesNotRestartHomeSettle` | `Reset must not restart home settle: writes=[0.0, 1.0]` |
| `coldHomeNeverStartsAnEntrance` | `cold home source progress before bounds effect expected:<1.0> but was:<0.0>` |
| `recenter starts from the displayed orbit and content reset keeps the instance` | `expected:<4.0> but was:<8.0>` |

Actual suite summaries:

```text
FAILURES!!!
Tests run: 90,  Failures: 22

FAILURES!!!
Tests run: 138,  Failures: 1

Standalone production camera/controller tests, cached dependencies; no Gradle or app build.
```

All 22 newly added cases are red; the remaining 68 first-suite cases and 137
second-suite cases passed. No assertion threshold was relaxed. The ordinary
frame budget remains 6 starting radii/s (10% per 60 Hz frame); the gaze check
uses its angular equivalent, 0.1 rad/frame. Near-hit pinch checks use the same
10% budget relative to the pre-pinch radius. Arrival/drift tolerances are
0.0002 times the fit, with a 0.001 degree numerical tolerance for the 8 degree
floor test. Existing matrix flight budgets remain unchanged.

## Fixture choices and limits for 11b

The early Explore drags use the actual opening/continuity source, measured
radius 11 and look-at height 2.2, with no post-release camera input. They expose
14.767 and 2.016 units of drift after release at loading delays of 2 and 8 frames.

The early Explore double taps isolate **Presenting at its live home framing**:
the source opening progress is 1 and its continuity history is cleared when
bounds arrive, while the controller's F is left untouched. The double tap
starts 2 or 8 frames after loading, with the normal inter-tap frames retained.
There is no `land()` before the tap. Each case verifies `Flying(CloseUp)` before
asserting a 0.5 live-fit arrival and then no idle drift. This choice matters:
a source still outside the 10% home band legitimately chooses a Home flight,
so demanding a close-up of that different starting pose would contradict
`shouldCloseUp` and conceal the specific F-lag problem.

The pre-load distance fixture starts with fallback fit 1.4, requests 3.0, then
commits measured bounds `(0, 0.8, 2.4)` after the rendered picture. One case
keeps the key unchanged to isolate refit scaling; the second commits a new
instance from a null key and executes the same reset SideEffect as the viewer.
Both must eventually hold 3.0 in Free and publish 3.0. Slider/key values reach
the controller one composition later, matching the existing reviewer probes.
These are controller wiring tests, not Android deep-link intent parsing tests.

The home tests execute the extracted production bodies with deterministic
recording doubles. They verify the actual progress value and whether Reset
writes 0 to fitProgress; they do not prove Compose lifecycle scheduling or
native device rendering. The source extraction deliberately fails loudly if
the relevant production declarations cannot be located.

No Gradle build, emulator, JNI rendering or device verification was run, as
required by the brief. No SDK, lighting, background, site, iOS demo,
`MaterialsDemo.kt`, `DemoHelpers.kt` or `HeroOrbitResumeTest.kt` change was made.
No device action occurred: no install, uninstall, launch, start or stop on
Pixel 4a, Pixel 9, or any other device. No push or PR creation was attempted;
the parent script owns publication of the committed branch.

# Viewer camera matrix (#5486)

The launch 10a report below supersedes the historical launch 8a counts and results.

Run without Gradle, an emulator, a device or network downloads:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py
```

The runner uses cached Kotlin 2.4.21, SceneView 4.79.0, kotlin-math 1.8.0,
Compose 1.13.0 and JUnit 4.13.2 dependencies, and the Android 36 API stub.
`GRADLE_USER_HOME` and `ANDROID_HOME` override the local cache/SDK defaults.
It prints the temporary generated-source directory, runs the matrix and then
the existing controller regression tests, and exits nonzero if either suite fails.

## Historical launch 8a coverage

`ViewerDoubleTapMatrixTest` has 37 named cases:

| Brief sequence | Surfaces |
| --- | --- |
| 1: single tap, Lighting; single tap, fullscreen | Model Viewer, Home |
| 2: orbit, Lighting | Model Viewer, Home |
| 3: two consecutive double-tap round trips | All five |
| 4: close-up, Recenter, close-up | All five |
| 5: Tracking, return, round trip, Hero, rotating plateau | Animation |
| 6: close-up, Reset; close-up, release/recreate on tab return | Home |
| 7: round trip, second off-center detail, hold | All five |
| 8: pinch to both slider bounds and back; pitch limit, pinch, return | All five |
| 9: focus, moved subject, Recenter, close-up | Camera and gestures (Studio) |
| 10: gesture, new model, continuous refit retaining user angle | Animation, Explore |

Each replay advances at 60 fps, reads the presented transform once per frame,
and records eye and pivot. Every frame checks continuity and finite coordinates;
every pinch frame checks slider bounds. Arrivals check eye and pivot, so a return
also checks the original angle. Each resting arrival checks all 30 subsequent
frames. Hero is explicitly selected motion: it must follow the rotating source
continuously, rather than remain parked at the previously held home.

Flight step limits come from intended endpoints: maximum radius times angular
and logarithmic radial travel, plus pivot travel, multiplied by the production
easing's peak slope and divided by 450 ms. The allowance adds 0.5 starting radii
per second. Non-flight transitions have a fixed 8 starting radii per second
budget. Neither limit depends on the observed camera steps.

## Production sources and limits

The runner extracts unchanged declarations from `DemoHelpers.kt`,
`ViewerDoubleTap.kt`, `ViewerOpeningMove.kt`, `ContinuousCameraManipulator.kt`,
`ModelViewerDemo.kt` and `AnimationPhysicsDemo.kt`. It compiles the remaining
math, rig and policy files directly. The real theme easing/duration declarations
are extracted too. Compose factories and unrelated screen UI are omitted;
no alternate implementation of a production controller is compiled.

The matrix uses the real Entrance manipulator for Model Viewer/Home, the real
script and Continuous manipulator for Animation, the real Hero orbit, Continuous
and OpeningMove chain for Explore, and Studio directly for Camera and gestures.
Private framing/script classes are accessed reflectively without widening the
production API. Framing uses the real `EasedFraming` and production easing curves.

Only the native Filament input leaf is injected: orbit uses Studio, dolly uses
the SDK pinch formula. This verifies the shared controller's response to input,
not JNI/native manipulator internals, Android event recognition, Compose effects,
actual view measurement, graphics, or lifecycle scheduling on a device.
Tab release/restoration and screen callbacks are replayed explicitly.

The follow-up repair must keep these cases, arrival tolerances and speed limits.
No production fix belongs in launch 8a.

## Baseline: `15bde4d7ca7`

The production files are unchanged from this commit. Actual standalone output:

```text
Tests run: 37,  Failures: 4
OK (138 tests)
```

Thus 33 matrix cases and 138 existing tests pass (171 total); four matrix
cases intentionally remain red. The runner exits with status 1.

| Failing matrix case | Exact assertion message |
| --- | --- |
| `ModelViewer/02-orbit-lighting` | `live framing preserves orbit and refits radius eye expected=Float3(x=-0.7511279, y=2.275, z=4.943259) actual=Float3(x=-0.6009023, y=2.0, z=3.954607)` |
| `Home/02-orbit-lighting` | `live framing preserves orbit and refits radius eye expected=Float3(x=-0.7511279, y=2.275, z=4.943259) actual=Float3(x=-0.6009023, y=2.0, z=3.954607)` |
| `Animation/10-model-change` | `new model preserves user angle eye expected=Float3(x=-0.8994602, y=1.6465342, z=5.9194508) actual=Float3(x=0.0, y=1.6, z=6.0)` |
| `Explore/10-model-change` | `model change frame=51 eye jump=4.1123934 > budget=0.55313253` |

The first two cases translate the pivot but retain the old radius after the
fit distance grows. Animation lands on the new authored angle instead of
retaining the user's. Explore cuts when the controller resets while the new
model restarts its opening move.

No device actions, full Gradle build or emulator run were performed. The SDK,
`src/main`, `DemoHelpers.kt`, `HeroOrbitResumeTest.kt`, iOS, materials, lighting,
backgrounds and website are unchanged.


## Launch 10a: red cases before the state machine

Production baseline: `ad51afebd2f`. This launch changes tests only. All 49
pre-existing cases remain; Explore adds one parameterized case and the reviewer
probe suite adds ten tests (60 camera cases total). The other 138 regression
tests are unchanged. Expected sealed-state assertions belong to launch 10b.

`ViewerDoubleTapMatrixTest.kt` reaches Unsafe exclusively through reflection,
so Kotlin does not resolve a JDK-only type against Android's compile classpath.
The standalone runner also uses `-no-jdk`, making `android.jar` supply the Java
API at compile time. A scan of `src/test` found no remaining direct imports
from Unsafe, JDK internals, AWT, ImageIO or desktop management packages; the
existing desktop image/management helpers already use reflection. The complete
Gradle test source set still needs its Gradle compilation result.

The original replay now publishes distance into live state and copies that
state to the controller after the rendered frame. External framing/key changes
are queued after that frame too. The new fixtures retain the rev9 Scen.kt and
Ver.kt ordering: Entrance reads live slider state; the wrapper reads the composed
value; model effects and keys run after the frame. Framing starts on the next
frame. Input intentions stay synchronous. No newly added test clears history or
exempts an event frame. The old model-change cases now retain their history too;
the new visible-model-change test also checks the previously erased frame.

The non-flight eye/pivot limit remains `initialFit * 6 / 60`, i.e. 10% of the
initial fit per frame. Existing endpoint-derived flight limits and arrival
thresholds are unchanged. The new look-direction test additionally limits the
first 2px input to 0.1 radians and then checks eye/pivot against the same budget.
The source fixture uses the showroom's 8-degree elevation floor to exercise a
pose inherited outside the gesture band. Animation checks both fit and angle;
the untouched-slider case also checks that the authored opening stops owning
the angle after the slider takes control.

Reproduce against the exact pre-fix production code:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py --production-revision ad51afe
```

Added cases and actual failures on `ad51afe` (distances in scene units):

| Added case | Actual failing observation |
| --- | --- |
| `modelViewerFirstTouchAfterSheetCloses` | First 2px drag: eye step `4.1523485 > 0.4148494` |
| `homeFirstTouchAfterSheetCloses` | First 2px drag: eye step `4.1523485 > 0.4148494` |
| `modelViewerFirstTouchAfterFullscreen` | First 2px drag: eye step `3.3218796 > 0.4148494` |
| `untouchedHomeResetAfterSliderKeepsTapFrame` | Reset tap: eye step `4.148494 > 0.4148494` |
| `animationRoundTripThenModelChip` | Model C radius `3.0918407`, expected fit `6.5959272` |
| `animationModelChipDuringTwoFingerReturn` | Model C radius `3.0918407`, expected fit `6.5959272` |
| `interruptedFlightThenOnePercentSliderHasNoLargeStep` | 1% slider input: eye step `1.6457902 > 0.4148494` |
| `untouchedAuthoredEntranceSliderAppliesOnFirstComposedFrame` | Radius applies, but opening still rotates: direction drift `0.007018308 > 0.0002` |
| `lookDirectionAndPivotRemainContinuousOnTakeover` | First 2px drag: direction turn `0.13748765 > 0.1` radians |
| `modelViewerModelChangeRetainsFirstVisibleFrame` | First new-model frame: eye step `7.506957 > 0.4148494` |
| `Explore/13-recenter-same-home` | Recenter eye `(3.84098, 1.1, -1.1166345)` differs from double-tap return `(0, 1.1, 4)` |

No production repair or state-machine implementation is included. No device,
package installation, launch, start, stop, uninstall or adb-server action was
performed. No emulator or full Gradle build was run.


Actual final standalone output with `-no-jdk` and baseline production:

```text
Production revision: ad51afe
Tests run: 60,  Failures: 13
OK (138 tests)
```

Exit status is intentionally 1. All eleven added cases fail. Keeping the
previously erased first model frame also exposes two preserved cases:

| Preserved case, now checking the model-change frame | Actual failure |
| --- | --- |
| `ModelViewer/10-model-change` | Frame 51 eye step `7.216095 > 0.4148494` |
| `Home/10-model-change` | Frame 51 eye step `7.216095 > 0.4148494` |

The other 47 preserved matrix cases and all 138 regression tests pass. No case
was removed, ignored or converted into an expected-failure pass. Final
`git diff --check -- samples/android-demo/src/test` exited 0 with no output.

Gradle verification was attempted with the targeted task
`:samples:android-demo:compileDebugUnitTestKotlin`, offline, first with two
workers/1536 MiB, then with one worker/2 GiB and Kotlin in-process. Both commands
were interrupted (exit 130) before the unit-test compilation: the first was
still at `:sceneview:compileDebugKotlin`, the second in project configuration.
There is no Gradle pass to report. CI/the Pro machine must run that target and
the filtered matrix; its new red cases should fail assertions, not compilation.
The standalone Android-only compile is verified independently.

Handoff limitation: `git add` could not create the worktree's `index.lock`
(`Operation not permitted`). The escalation request was rejected with
`approval request failed`. No commit or PR was created here; the parent must
commit the four changed files before its push/PR script runs.

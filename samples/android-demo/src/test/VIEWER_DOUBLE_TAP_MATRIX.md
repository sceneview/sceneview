# Viewer camera matrix (#5486, launch 8a)

Run without Gradle, an emulator, a device or network downloads:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py
```

The runner uses cached Kotlin 2.4.21, SceneView 4.79.0, kotlin-math 1.8.0,
Compose 1.13.0 and JUnit 4.13.2 dependencies, and the Android 36 API stub.
`GRADLE_USER_HOME` and `ANDROID_HOME` override the local cache/SDK defaults.
It prints the temporary generated-source directory, runs the matrix and then
the existing controller regression tests, and exits nonzero if either suite fails.

## Coverage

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

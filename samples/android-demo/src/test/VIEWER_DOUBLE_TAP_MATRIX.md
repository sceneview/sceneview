# Viewer camera matrix (#5486)

Launch 11a adds red-only coverage; see [the per-case baseline report](VIEWER_DOUBLE_TAP_11A.md).
The launch 10b section below records the previous implementation; earlier sections are historical results.

Run without Gradle, an emulator, a device or network downloads:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py
```

The runner uses cached Kotlin 2.4.21, SceneView 4.79.0, kotlin-math 1.8.0,
Compose 1.13.0 and JUnit 4.13.2 dependencies, and the Android 36 API stub.
`GRADLE_USER_HOME` and `ANDROID_HOME` override the local cache/SDK defaults.
It prints the temporary generated-source directory, runs the matrix and then
the existing controller regression tests, and exits nonzero if either suite fails.


## Launch 11b: corrections and remaining specification conflicts

The current runner executes **90 matrix/reviewer cases** and **146 regression
checks**, including six Recenter coverage checks and two new controller
regressions (cold home loading and source-flight slider ownership): **236 total, 231 passing, five failing**. All **22 cases added in
11a pass**. See [the 11b report](VIEWER_DOUBLE_TAP_11B.md) for the actual output,
file/line mapping and the five unchanged expectations that contradict the required
`Flying(ToSource)` entrance. The run is not green; no failure is ignored.

`AtHome` now owns its canonical home pose; `Free` owns its previous native input
and any pre-load absolute distance; `Flying` owns its edited destination and
content-wait phase. Authored model intent holds `Flying(ToSource)` until loaded
content can begin its 450 ms transfer, then enters `Presenting`. Presenting reads
F directly from the live framing. An edited Home destination lands in Free.

The roof close-up destination is **bounded**, including its canonical zoom factor.
Only the pose inherited on entry to Free is left unbounded for continuity.
A sustained native drag accumulates on the previously bounded pose each frame.

The sections below record earlier launches and their historical counts/results.

## Launch 10b: explicit state machine

The suite has **68 camera cases**: 50 parameterized replays and 18 reviewer,
restoration and compatibility tests. The other **138** regression tests remain
in the second suite. No case is removed or skipped. The eye/pivot arrival
threshold remains `0.0002 * initialFit`, the ordinary frame budget remains
`initialFit * 6 / 60`, and endpoint-derived flight budgets are unchanged.

Each viewer frame checks an independent event oracle against the controller's
internal sealed state. The oracle advances its own 450 ms clock, including the
frame on which a delayed external slider value restarts a flight. DOWN/UP,
framing, loading and KeepAngle events preserve the expected state. Studio
continues to exercise its separate production rig directly and checks the
expected flight/idle state after each frame. DOWN and UP also assert state
preservation synchronously.

| Event | Expected transition |
| --- | --- |
| Initial presentation | Presenting |
| DOWN / UP / stop inertia | Same state |
| Recognized drag / pinch | Presenting, AtHome or Flying → Free; Free → Free |
| Double tap near home | Any → Flying(CloseUp) → Free |
| Double tap away from home; two-finger tap; Recenter; home Reset | Any → Flying(Home) → AtHome |
| Animation shot chip | Any → Flying(ToSource) → Presenting |
| External distance differing from publication | Presenting or AtHome → Free; Free → Free; Flying keeps its kind and restarts from shown with the edited destination radius |
| Publication echo | Same state |
| Live framing; KeepAngle model chip; late bounds | Same state; canonical pose retained while F glides |
| AuthoredEntrance model chip / key | Any → Presenting; source receives the rendered eye and holds it until its entrance starts |
| Tab return | Saved sealed state, canonical coordinates, flight phase, framing glide and publication bookkeeping restored |

| Case family | Expected state path |
| --- | --- |
| Single tap + Lighting / fullscreen | Presenting throughout |
| Orbit + framing; pitch; pinch bounds | Presenting → Free, then Free throughout framing/pinch |
| Repeated round trips; off-center hit | Flying(CloseUp) → Free → Flying(Home) → AtHome, repeated |
| Close-up + Recenter / home Reset | Free → Flying(Home) → AtHome → Flying(CloseUp) → Free |
| Tracking + round trip + Hero | Presenting → Flying(Home) → AtHome → round trip → Flying(ToSource) → Presenting |
| Authored model replacement | Free → Presenting; first replacement frame retained and checked |
| Animation / Explore model and delayed-fit cases | Free stays Free; Home flight stays Home; explicit shot flight stays ToSource |
| Distance during flight | Flying(CloseUp) stays Flying(CloseUp) with the edited destination, then Free |
| Explore Recenter vs double-tap home | Both land AtHome on the same eye and pivot |
| Interrupted flight + 1% distance | Flying(CloseUp) → Free, then Free |
| Untouched entrance + distance | Presenting → Free on the first composed external value |
| First small gesture after max distance / framing | Free throughout; inherited pose is not clamped on takeover |
| KeepAngle at home | AtHome retains its exact canonical direction across different model framing |
| Authored chip before its effect | Free → Presenting; three pre-effect frames hold the rendered eye |
| Tab restoration probes | Presenting (including its source seed), Free, AtHome, Flying(CloseUp), Flying(Home) each restored exactly, then compared with an uninterrupted reference for 60 frames |

The native test leaves now expose their canonical eye/pivot pair, so pinch and
pan are measured directly rather than inferred from eye translation. Fake
inputs in the old controller unit tests use canonical units too. Assertions
about abrupt framing now check the same exact arrival after the required glide;
the roof close-up checks the bounded programmed destination; only the pose
inherited on entry to Free remains unbounded. Allocation-count checks remain.

The prior `11-slider-flight` case now starts a genuine close-up flight after F
has settled: content refits no longer create camera flights. Its slider intent
is queued for the next composition and its exact 9-unit arrival and angle checks
remain. The original framing and delayed-bound sequences still run separately.

The sample uses reflection for three existing private fields: the SDK's exact
`orbitDistance` and Entrance's `flightStartEye` / `recenterHoldProgress`. This
avoids changing the frozen SDK or DemoHelpers and avoids dolly inference. A
compatibility case checks all three field types. The demo already keeps
`io.github.sceneview.**` members in its shrinker rules. Native JNI behavior and
Compose screen execution still require CI/device verification.

Actual final standalone output (exit 0):

```text
JUnit version 4.13.2
Time: 3,12
OK (68 tests)

JUnit version 4.13.2
Time: 0,405
OK (138 tests)

Standalone production camera/controller tests, cached dependencies; no Gradle or app build.
```

The compiler reports one Kotlin style warning for the boxed `java.lang.Float`
class literal in the compatibility assertion; there are no compilation errors.
`check-changelog-fragments.sh` reports `58 changelog.d fragment(s) well-formed.`
`git diff --check` passes. DemoHelpers and HeroOrbitResumeTest have an empty diff
against `origin/main`. No full Gradle build, emulator, or device action was run.

## Launch 10b implementation report

All controller references below are under
`samples/android-demo/src/main/java/io/github/sceneview/demo/ui/viewer/`.
The state declaration is at ViewerDoubleTap.kt:58.

| State | Rendered pose / owner | Implementation |
| --- | --- | --- |
| Presenting | Screen source, unchanged transform | ViewerDoubleTap.kt:236 |
| AtHome | F.target + F.fit * homeDirC, looking at F.target | ViewerDoubleTap.kt:242 |
| Free | Canonical native eye/pivot through F; inherited pose is retained | ViewerDoubleTap.kt:243 |
| Flying | Canonical orbit-framing interpolation, 450 ms, production easing | ViewerDoubleTap.kt:273 |

| Event | Implemented transition | Implementation |
| --- | --- | --- |
| DOWN / UP | Unchanged; DOWN stops inertia and calls onInteraction | ViewerDoubleTap.kt:108 |
| Recognized drag or pinch | Presenting / AtHome / Flying → Free; Free remains Free | ViewerDoubleTap.kt:149 |
| Double tap | Decision uses shown distance and pivot; Flying(CloseUp) or Flying(Home) | ViewerDoubleTap.kt:155 |
| Two-finger tap | Flying(Home) | ViewerDoubleTap.kt:155 |
| Recenter / home Reset | Flying(Home), synchronously | ViewerDoubleTap.kt:129 |
| Animation shot chip | Flying(ToSource), synchronously; destination reread each frame | ViewerDoubleTap.kt:124 |
| Flight arrival | CloseUp → Free; Home → AtHome; ToSource → Presenting | ViewerDoubleTap.kt:139 |
| External distance | Presenting / AtHome → Free; Free radius edited immediately; Flying destination edited from shown | ViewerDoubleTap.kt:206 |
| Distance echo | Ignored when equal to the last publication | ViewerDoubleTap.kt:209 |
| Framing / KeepAngle | No camera-state transition; F retargets from its current value | ViewerDoubleTap.kt:188 |
| AuthoredEntrance | Presenting; source seeded from shown and held until its progress restarts | ViewerDoubleTap.kt:115 |
| Tab return | Saved state, canonical pose, home direction, flight phase, F glide and source seed restored | ViewerDoubleTap.kt:177 |

The canonical native adapter is at ViewerDoubleTap.kt:315.
Publication is at ViewerDoubleTap.kt:91; the single key SideEffect is at ViewerDoubleTap.kt:393.
It applies only AuthoredEntrance. Recenter generations no longer select camera states.

Changed files:

| File (under `samples/android-demo/` unless specified) | Change |
| --- | --- |
| `src/main/.../ui/viewer/ViewerDoubleTap.kt` | Four sealed states; canonical native input; sliding F; exact distance publication/echo handling; source handoff; complete camera snapshot |
| `src/main/.../demos/ModelViewerDemo.kt` | Synchronous Recenter/Reset and model intent; AuthoredEntrance; source hold; already-eased framing adapter; home source progress and camera restoration |
| `src/main/.../demos/HomeModelViewerState.kt` | Camera snapshot and entrance/settle progress retained without native resources |
| `src/main/.../demos/AnimationPhysicsDemo.kt` | KeepAngle; synchronous model and shot chips; DOWN stops the script through onInteraction |
| `src/main/.../ui/explore/GalleryModelViewerScreen.kt` | KeepAngle; direct Recenter callback plus render wake-up; one canonical home; touch stops spin |
| `src/test/.../ui/viewer/ViewerDoubleTapMatrixTest.kt` | Event/state oracle, Studio flight-state checks, canonical input leaf, explicit shot-vs-content replay wiring |
| `src/test/.../ui/viewer/ViewerDoubleTapRev9Test.kt` | Canonical input; state assertions; five restoration states; pre-effect authored chip; private-field compatibility; AtHome angle retention |
| `src/test/.../ui/viewer/ViewerDoubleTapCameraTest.kt` | Canonical fake units; synchronous DOWN/UP assertions; exact arrivals after the required framing glide; gesture-only bound semantics |
| `src/test/.../EntranceCameraManipulatorRecenterTest.kt` | Existing exact framing assertion checked after the required glide |
| `src/test/tools/run_viewer_matrix.py` | Production key extraction accepts explicit model policy |
| `src/test/VIEWER_DOUBLE_TAP_MATRIX.md` | Counts, state tables, real output and this report |
| `changelog.d/5486-viewers-demo-coherence.md` (repository root) | User-visible behavior for Model Viewer, home, Animation, Explore and Camera & Gestures |

Implementation details relative to the design:

- No behavioral exception to the transition table is intended. KeepAngle also retains the canonical home direction while AtHome; initial Presenting can still learn the measured starting direction.
- Frozen SDK/DemoHelpers expose neither an exact native orbit-radius getter nor an explicit source seed setter. The sample-local compatibility bridge accesses their three existing private fields, with a field-type regression test. The existing demo shrinker rules keep those members. This is a coupling to those implementations, not a public SDK change.
- Screen floor constraints still accept world-space heights. The controller maps the native canonical pair through F for that callback and maps the constrained result back before limiting correction to the gesture delta. Uniform translation/scale preserves the canonical elevation bound and inherited pose.
- Native allocation is lazy until a recognized gesture. A distance edit of an existing native orbit uses the SDK pinch algebra rather than rebuilding the native input. Snapshot restoration retains geometry and flight phase; no native handles are retained across tab resource release.
- The scripted source replay announces a model-induced script cut with `ContinuousCameraManipulator.easeNextCut()`, matching Animation's existing mode driver. F itself never changes the camera state or resets the flight clock.

Verification limits: the standalone runner compiles the real controller and source
camera bodies against cached Android dependencies with `-no-jdk`. It does not
compile full Compose screens, execute native JNI, or exercise the Android lifecycle.
The brief explicitly excludes a full Gradle build and emulator; those were not run.
No device, package, install, uninstall, launch, start, stop, or adb-server action occurred.
`DemoHelpers.kt` and `HeroOrbitResumeTest.kt` have an empty diff against `origin/main`;
SDK, iOS, Materials, lighting, backgrounds and website files are untouched in 10b.

Commit handoff is blocked by the harness. `git add` returned:

```text
fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-viewers-demo-coherence/index.lock': Operation not permitted
```

The required escalation retry returned `Rejected("approval request failed")`.
No commit, push or PR update was possible from this session. The parent must
stage and commit these 12 files on `codex/viewers-demo-coherence`, then run its
normal push/PR script. No Git configuration, remote, tag or worktree was changed.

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

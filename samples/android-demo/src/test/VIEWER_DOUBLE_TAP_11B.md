# Launch 11b report — sceneview#5486

Scope: section 11b only, on `codex/viewers-demo-coherence`, starting at
`b459ad36144` (the committed 11a tests). No push or PR creation: the parent script
publishes the committed branch.

## Result

**231 / 236 pass. All 22 new 11a cases pass. The full run still fails five old
expectations that explicitly contradict the updated authored-entrance design.**
Those assertions remain unchanged. This is not a zero-failure or CI-green claim.
The brief says to report an expectation that appears wrong; silently changing
these expectations or branching production behavior for a test would violate it.

## Corrections and passing cases

Paths in the table are relative to `samples/android-demo/`.

| File:line | Correction | Passing evidence |
| --- | --- | --- |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:115` | Authored intent enters Flying(ToSource) from the rendered eye **and pivot**. Its content-wait phase lives in Flying, so a load longer than 450 ms cannot hand back to Presenting before the new pivot arrives. The key SideEffect starts the transfer after loading. Reselecting the same bundled model does not enter a wait for a key change that will never occur (`ModelViewerDemo.kt:1928`). | Rev10 `model-close-small`, `model-close-large`, `home-close-small`, `home-close-large`, `model-pan`, `home-pan`, including eye and gaze budgets on every retained frame. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:208` | F follows live framing immediately in Presenting, and follows EasedFraming without an extra glide. | Rev10 `explore-drag-2`, `explore-drag-8`, `explore-tap-2`, `explore-tap-8`; idle drift and 0.5 live-fit arrival unchanged. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:261` | Apply each native orbit/pan/radius delta to the previous bounded canonical pose, then constrain it. An inherited out-of-band pose is kept at takeover and approaches the bound only in the gesture's direction. | Rev10 `floor-during-drag`, `floor-after-release`; Rev9 `lookDirectionAndPivotRemainContinuousOnTakeover`; existing pitch/pinch and restoration tests. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:145` | Bound programmed destination k and eye; the disabled-animation path uses the bounded destination too. | Rev10 `close-min-k`, `close-first-pinch`; bounded roof close-up regression. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:229` | A slider edits the destination of every flight, including Home. Home uses that stored destination and lands in Free after an edit. Native slider input keeps the existing native leaf and allocation count. | Rev10 `slider-home-radius`, `slider-home-state`; both `11-slider-flight` and `11-slider-flight-live-framing` cases for Animation/Explore; existing slider/pinch allocation assertion. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:62` and `:248` | Free owns a pending absolute distance until real content and its framing arrive. A loading key reset cannot erase it. Readiness is supplied by the screen. | Rev10 `deep-link-late-fit`, `deep-link-instance-key`: final radius and publication are 3.0, in Free. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:61` | AtHome owns its canonical home pose, Free owns previousNative, Flying owns its flight-specific flags. Remove the controller-level previousNative and homeDirC fields. Snapshot/restore preserves the exact sealed state; stale native samples are inert until a fresh leaf is seeded. | All five Rev9 tab restoration cases, including panned Free and KeepAngle at home. State-pattern test edits accommodate the value-bearing AtHome type; pose/direction assertions remain intact. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:123` | The first null-to-loaded key keeps Presenting when there is no prior user/authored flight, avoiding a cold home wrapper flight. Explicit model intent still enters ToSource. | `first loaded subject keeps the resting source without a wrapper entrance` passes. |
| `src/main/java/io/github/sceneview/demo/demos/ModelViewerDemo.kt:1144` and `:1571` | Home progress stays 1 before and after the bounds effect; home Reset never writes zero to fitProgress. | `HomeEntranceTest.coldHomeNeverStartsAnEntrance`, `resetDoesNotRestartHomeSettle` (extracted actual production bodies). |
| `src/main/java/io/github/sceneview/demo/demos/ModelViewerDemo.kt:1576` and `:1599` | Remove the slider/publication hook from EntranceCameraManipulator. The controller alone owns it. A publication cannot overwrite a newer live slider intent before the remembered value catches up. Real readiness requires both an instance and measured framing. | The Rev9/Rev10 model replay source and callback wiring now mirror these production changes, with every assertion retained. In particular the Home-flight slider intent is no longer overwritten before its composed value arrives. |
| `src/test/java/io/github/sceneview/demo/RecenterCoverageTest.kt:33` and `:64` | Pin the Recenter onClick invocation, callback registration, controller recenter call and render request. Keep the generation-based coverage for the other screens. | All six RecenterCoverageTest cases pass in the standalone runner. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:327` and `src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev9Test.kt:129`, `:224` | Expand the semicolon-packed conditional statements. Cached detekt 2 reports EmptyElseBlock on those one-line forms despite no written else block. | Cached detekt, repository config and defaults, exits 0 on both required files. |
| `src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapCameraTest.kt:428` | Additional regression for a slider during ToSource: edited radius persists on landing and subsequent frames. | `distance edited during source flight remains user owned on landing` passes. |
| `src/test/tools/run_viewer_matrix.py:114` | Compile the actual CameraRecenter state class and include RecenterCoverageTest in the existing standalone regression suite. | Android-only Kotlin compile succeeds; the second suite now executes 146 checks. |
| `src/test/VIEWER_DOUBLE_TAP_MATRIX.md` and `changelog.d/5486-viewers-demo-coherence.md` | Correct the roof description, current case counts and user-facing change record. | `git diff --check` passes. |

## Actual final test output

Command:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py
```

The compilation uses cached dependencies and `-no-jdk`, as in 11a. It succeeds
with one retained boxed-Float reflection warning in Rev9, not a compilation error.
Real suite summaries (exit **1**):

```text
JUnit version 4.13.2
Time: 6,042
There were 4 failures:
FAILURES!!!
Tests run: 90,  Failures: 4

JUnit version 4.13.2
Time: 25,932
There was 1 failure:
FAILURES!!!
Tests run: 146,  Failures: 1

Standalone production camera/controller tests, cached dependencies; no Gradle or app build.
```

The five failures, with their actual messages:

| Unchanged test | Actual failure | Conflict |
| --- | --- | --- |
| Rev9 `modelViewerModelChangeRetainsFirstVisibleFrame` (`:328–330`) | `state after  frame=46 expected:<[Presenting]> but was:<[Flying(ToSource)]>` | The oracle calls `present()` immediately after resetContent. The updated design explicitly forbids that transition. |
| Rev9 `authoredModelIntentHoldsRenderedEyeBeforeProgressRestart` (`:350–352`) | `state after  frame=45 expected:<[Presenting]> but was:<[Flying(ToSource)]>` | Same obsolete immediate-Presenting expectation before loaded content. |
| Matrix `ModelViewer/10-model-change` (`:487`) | `new model delegates to authored entrance, no wrapper dolly` | assertFalse(camera.isFlying) directly forbids the required ToSource flight. Later per-frame equality to the source during that flight also conflicts with interpolation from shown. |
| Matrix `Home/10-model-change` (`:487`) | `new model delegates to authored entrance, no wrapper dolly` | Same assertion and subsequent source-equality expectation. |
| CameraTest `recenter starts from the displayed orbit and content reset keeps the instance` (`:223`) | `expected:<8.0> but was:<4.0>` | Requires an immediate 4-to-8 cut after resetContent, while the design requires a flight starting at shown. |

No numerical threshold was relaxed, case removed, failure ignored or expected-failure
wrapper added. In particular, the four old authored assertions were **not** changed
to make the new implementation appear green. The owner must resolve this explicit
conflict before declaring the PR green.

Cached detekt command: `python3 /tmp/run-viewer-detekt.py`, resolving the CLI
and its runtime dependencies from cached Maven POMs. Each invocation uses
`dev.detekt.cli.Main --build-upon-default-config --config
buildSrc/config/detekt/detekt.yml --input <file>` with detekt 2.0.0-alpha.7.
Final actual output (exit 0):

```text
Checking samples/android-demo/src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt
detekt exit: 0
Checking samples/android-demo/src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev9Test.kt
detekt exit: 0
Checking samples/android-demo/src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev10Test.kt
detekt exit: 0
```

The final UI-only change (ignoring same-model reselection as a new loading
intent) was parsed with the same cached CLI after the matrix run; the runner's
extracted production camera declarations were unchanged. Actual output:

```text
Checking samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ModelViewerDemo.kt
detekt exit: 0
```

## Interpretation and deviation requiring lead review

- **ToSource with an edited distance lands in Free.** The table explicitly says
  an edited Home flight ends in Free but still lists ToSource ending in Presenting.
  Returning to the unmodified source after editing its destination would cut back
  to the source radius on the next frame and discard the slider. The implementation
  extends user ownership to edited ToSource, with a new passing regression. An
  unedited ToSource still ends in Presenting. This is an intentional deviation
  from the literal finish table and should be confirmed by the lead.
- **Slider normalization during an F glide uses live home fit.** The new
  `11-slider-flight-live-framing` assertions require final k=0.8 against live fit.
  Using the still-gliding F.fit produces approximately 0.9316 after landing.
  The implementation follows that supplied regression; while F is catching up,
  the rendered absolute distance follows F rather than jumping to the slider's
  absolute value. This differs from a literal reading of “k posed immediately”
  against the current smoothed F, and needs explicit design agreement.
- **Authored content wait lives inside Flying.** A model chip precedes loading;
  its flight clock waits at zero until the loaded-key reset, so the first frame
  with new bounds cannot cut the look direction after an earlier flight has
  already ended. The actual transfer still uses the required 450 ms easing.
- **Readiness is explicit.** The first absolute value remains owned by Free as
  pendingDistance through fallback framing, then becomes ordinary canonical k
  after real content arrives and its framing finishes settling. A loading key
  reset preserves it; a deliberate model chip clears it.

## Verification limits and devices

No full Gradle build, emulator, Compose lifecycle execution or JNI/device rendering
was run, as required by the brief. detekt is a parser/static check, not an Android
app compile. The standalone runner checks the actual controller/source bodies and
extracted home bodies; its recording doubles do not prove Android lifecycle behavior.
SDK modules, lighting/background, website, iOS demo and MaterialsDemo are untouched.
DemoHelpers.kt and HeroOrbitResumeTest.kt are identical to main (verified with
`git diff --quiet main --` on those paths); neither was edited in this launch. SVDoubleTap trace shape is unchanged.

**Device actions: none.** No adb command; no install, uninstall, launch, start or
stop on Pixel 4a (09291JEC223501), Pixel 9 (192.168.1.177:*), or another device.
No device package changed; no adb server was stopped.

## Commit handoff blocker

The requested commit could not be created. `git add` failed with:

```text
fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-viewers-demo-coherence/index.lock': Operation not permitted
```

The required escalated retry was rejected by the approval mechanism:
`Rejected("approval request failed")`. No further reason was supplied. No index,
commit, push or PR was created. All 11b files remain in the assigned worktree;
the parent must stage and commit them before its push/PR script runs. No alternate
write path or credential was used to bypass that rejection.

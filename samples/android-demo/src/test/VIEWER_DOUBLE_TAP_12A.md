# Viewer camera regression report — section 12a (2026-12-08)

Baseline: `313da285a53` on `codex/viewers-demo-coherence`.
Only tests, their standalone runner, and this report changed. Section 12b is not implemented.

## Files

- `java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev12Replay.kt`: the
  reviewer's rev11 `R11lib.kt` replay, renamed and trimmed, with recorded nullable
  keys. It retains the actual `SingleModelSection` order: loaded framing, factory
  key effect calling `contentChanged(previousKey)`, screen seed effect, entrance
  owner/effect. Home source progress is **always 1**, including Reset. QA progress
  snaps to 1. External distance publication is consumed one picture later.
- `java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev12Test.kt`: eleven
  regression cases using the production camera declarations and native input double.
- `tools/run_viewer_matrix.py`: includes the new suite in the default run;
  `--rev12-only` compiles/runs only its test files. The existing suites are unchanged.

Subjects reproduce rev11's fitted catalogue scales: watch 6.2, car 4.36,
shoe 0.3, plant 0.84, with fit/size 2.4 and their authored home pitches.
All tolerances assert the intended design; no production fix, old test removal,
expectation reversal, or threshold relaxation was made.

## Actual failures against 313da28

Every row is a JUnit assertion failure on behavior, after its fixture preconditions.
Numbers below come from the run reproduced in full at the end of this report.

| Test | Expected | Actual baseline failure |
|---|---|---|
| `homeColdOpenWithConstantProgressReachesHome` | Home eye at constant progress 1 | Eye `(0, 0, 1.4)`, k `0.2400407`, elevation `-66.92358°`, still frozen after 200 frames |
| `homeResetThenWatchDoesNotHoldShoeEyeForever` | Reset on shoe, choose watch, reach watch home | Shoe eye retained: k `0.2056092`, elevation `-76.69158°`, after 300 frames |
| `homeResetThenShoeDoesNotHoldPreviousEyeForever` | Reverse direction: reset watch, choose shoe, reach shoe home | Watch eye retained: k `22.392984`, home eye error `15.434438` |
| `standaloneQaConstantProgressReachesHome` | Standalone QA source at home, progress 1 | k `0.23852445`, eye error `14.273466` after 200 frames |
| `maxZoomCarToShoeHasNoCutWhenSourceTakesOver` | Source handoff within 6 radii/s | Radius `2.8800013 -> 4.673102`, eye step `0.6226042` radii in one frame |
| `nullableKeyAfterLongLoadKeepsGazeContinuous` | No gaze cut through a real null key | `94.242062°` turn, `Presenting -> Presenting`, frame 244; shoe -> null -> car, load delayed 90 frames (1.5 s, greater than 0.45 s) |
| `standaloneColdOpenPlaysAuthoredDistanceAndYaw` | First eye from `ViewerOpeningMove.eye(home, target, 0)` (1.65x, 24° swing) | Actual `(0.883, 0.477, 1.982)`, expected `(1.243, 1.782, 2.792)`, error `1.577585` before cover lift |
| `firstHorizontalDragOutsideMaxKeepsInheritedRadius` | First 3 px horizontal gesture retains inherited distance outside max | In `Presenting` just after the source handoff: k `5.816612 -> 3.9999998`, radius `4.1879606 -> 2.8799999` |
| `deepLinkDistanceAlsoUsesAuthoredStartingView` | Radius 3 plus final authored home ray | Radius assertion **passes** at 3; final eye `(1.192, 1.090, 2.677)` instead of `(0, 1.069, 2.934)`, error `1.2194585` |
| `exploreGestureBeforeFirstRealFramingResetsProvisionalZoom` | Preserve gesture angle but reset provisional k to 1 when real fit arrives | Provisional k `1.6068895` is retained after real framing |
| `exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom` | First real model framing discards provisional zoom | k `0.23447205`, pivot still `(0, 0, 0)` instead of the real target at y=1.7 |

## Explore: reproduced camera path and integration limit

The rev11 replay only touched the model **after** real framing had rendered.
Two new orderings expose the missing first-real-framing handling:

1. Gesture while the camera still uses the provisional 2.2 fit, followed by real
   framing: the provisional opening's k survives instead of resetting to 1.
2. Eight seconds of parked wall time, load/real-framing update while Presenting,
   then a horizontal gesture **before the first new `getTransform()`**. The controller
   canonicalizes its last provisional picture against the new fit. This produces
   a near, displaced camera (k=0.23447 and the old target), matching the geometric
   symptom in the tour14 board. The actual opening, continuity and orbit bodies
   are used, not a replacement source pose.

These are controller-level scheduling regressions, not a device reproduction of
why the screen stayed black. The fixture retains provisional camera pictures while
no model is loaded. `GalleryModelViewerScreen` mounts SceneView only when its
instance exists; this JVM replay does not establish that the real render loop
actually consumes such provisional pictures, or dispatches input between update
and transform retrieval. **The black-screen wakeup cause and that integration
ordering remain unverified.** Section 12b should investigate readiness/render
scheduling before treating the parked-loop hypothesis as a confirmed device cause.
No SDK, lighting, background, site, iOS, Materials, DemoHelpers or
HeroOrbitResumeTest changes were made.

## Verification

Command (exit 1, intentionally red):

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py --production-revision 313da28
```

New suite: **11 tests, 11 failures**. Existing matrix/reviewer/home suites:
**90 tests pass**. Other camera/controller suites: **146 tests pass**.
The only compiler warning is the pre-existing Java Float warning in Rev9Test.
`git diff --check -- samples/android-demo/src/test` also passed (no output).
No Gradle build, emulator, or device run; no detekt run for this tests-only red phase.

Device actions: **none** (no install/uninstall/launch/start/stop; neither phone touched).
Commit handoff is blocked: `git add` failed with
`Unable to create .../.git/worktrees/codex-viewers-demo-coherence/index.lock: Operation not permitted`.
The required escalated retry returned `Rejected("approval request failed")`, without
an additional reason. The four files remain in the worktree, uncommitted; the
parent must stage/commit them before its push/PR script can run.

## Captured output

```text
Production revision: 313da28
samples/android-demo/src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev9Test.kt:397:45: warning: this class is not recommended for use in Kotlin. Use 'kotlin.Float' instead.
        assertEquals(java.lang.Float::class.java, EntranceCameraManipulator::class.java
                                            ^^^^

Generated JVM sources: /var/folders/s6/fy3jq9t945x75jfcznxly5vw0000gn/T/viewer-matrix-ugxu18se
JUnit version 4.13.2
.E.E.E.E.E.E.E.E.E.E.E
Time: 0,148
There were 11 failures:
1) exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: stale provisional picture must not seed the real watch zoom; k=0.23447205, pivot=(0,000, 0,000, 0,000) expected:<1.0> but was:<0.23447205>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom(ViewerDoubleTapRev12Test.kt:162)
2) exploreGestureBeforeFirstRealFramingResetsProvisionalZoom(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: first real fit must discard provisional k; actual=1.6068895 expected:<1.0> but was:<1.6068895>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.exploreGestureBeforeFirstRealFramingResetsProvisionalZoom(ViewerDoubleTapRev12Test.kt:143)
3) standaloneColdOpenPlaysAuthoredDistanceAndYaw(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: first authored eye (1.65x, 24 degree swing); actual=(0,883, 0,477, 1,982), expected=(1,243, 1,782, 2,792) expected:<0.0> but was:<1.577585>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.standaloneColdOpenPlaysAuthoredDistanceAndYaw(ViewerDoubleTapRev12Test.kt:97)
4) homeResetThenWatchDoesNotHoldShoeEyeForever(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: eye must reach live home; eye=(0,000, 0,309, 0,704), k=0.2056092, elevation=-76.69158 expected:<0.0> but was:<15.434438>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.assertHome(ViewerDoubleTapRev12Test.kt:21)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.homeResetThenWatchDoesNotHoldShoeEyeForever(ViewerDoubleTapRev12Test.kt:49)
5) homeResetThenShoeDoesNotHoldPreviousEyeForever(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: eye must reach live home; eye=(0,000, 7,884, 14,152), k=22.392984, elevation=28.629341 expected:<0.0> but was:<15.434438>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.assertHome(ViewerDoubleTapRev12Test.kt:21)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.homeResetThenShoeDoesNotHoldPreviousEyeForever(ViewerDoubleTapRev12Test.kt:41)
6) deepLinkDistanceAlsoUsesAuthoredStartingView(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: camera_distance must finish on home ray after authored entrance; eye=(1,192, 1,090, 2,677), expected=(0,000, 1,069, 2,934) expected:<0.0> but was:<1.2194585>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.deepLinkDistanceAlsoUsesAuthoredStartingView(ViewerDoubleTapRev12Test.kt:128)
7) firstHorizontalDragOutsideMaxKeepsInheritedRadius(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: 3px horizontal drag must retain inherited k: 5.816612 -> 3.9999998 expected:<4.1879606> but was:<2.8799999>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.firstHorizontalDragOutsideMaxKeepsInheritedRadius(ViewerDoubleTapRev12Test.kt:118)
8) nullableKeyAfterLongLoadKeepsGazeContinuous(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: null -> loaded gaze 94.24206224324384 deg at frame=244 Presenting->Presenting
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.assertTrue(Assert.java:42)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.nullableKeyAfterLongLoadKeepsGazeContinuous(ViewerDoubleTapRev12Test.kt:88)
9) homeColdOpenWithConstantProgressReachesHome(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: eye must reach live home; eye=(0,000, 0,000, 1,400), k=0.2400407, elevation=-66.92358 expected:<0.0> but was:<14.992217>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.assertHome(ViewerDoubleTapRev12Test.kt:21)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.homeColdOpenWithConstantProgressReachesHome(ViewerDoubleTapRev12Test.kt:30)
10) maxZoomCarToShoeHasNoCutWhenSourceTakesOver(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: source handoff radius 2.8800013 -> 4.673102; eye step=0.6226042 radii
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.assertTrue(Assert.java:42)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.maxZoomCarToShoeHasNoCutWhenSourceTakesOver(ViewerDoubleTapRev12Test.kt:75)
11) standaloneQaConstantProgressReachesHome(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: eye must reach live home; eye=(0,883, 0,477, 1,982), k=0.23852445, elevation=-52.309353 expected:<0.0> but was:<14.273466>
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.failNotEquals(Assert.java:835)
	at org.junit.Assert.assertEquals(Assert.java:577)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.assertHome(ViewerDoubleTapRev12Test.kt:21)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.standaloneQaConstantProgressReachesHome(ViewerDoubleTapRev12Test.kt:55)

FAILURES!!!
Tests run: 11,  Failures: 11


JUnit version 4.13.2
..........................................................................................
Time: 0,926

OK (90 tests)


JUnit version 4.13.2
..................................................................................................................................................
Time: 4,375

OK (146 tests)


Standalone production camera/controller tests, cached dependencies; no Gradle or app build.

```

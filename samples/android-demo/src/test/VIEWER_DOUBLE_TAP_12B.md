# Launch 12b report — sceneview#5486 (2026-12-08)

Scope: section 12b only, on `codex/viewers-demo-coherence`, starting at
`be77c9c1b58` (12a). The parent script pushes the committed branch and creates
its PR. No test case, assertion, expected state, or tolerance was removed or
relaxed. Test edits are limited to the requested matrix comment and expressing an intentional
empty replay callback as `= Unit` for detekt; no test behavior changed.

## Corrections and evidence

Paths below are relative to `samples/android-demo/` unless stated otherwise.

| File:line | Correction | Cases / evidence |
| --- | --- | --- |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:125` | Distinguish provisional pictures from pictures shown with a model. Cold key arrival clears the provisional departure and keeps Presenting. A real null key retains the last model picture inside Flying(ToSource) until content returns. Snapshot/restore includes this history (`:216`). | Rev12 `standaloneColdOpenPlaysAuthoredDistanceAndYaw`, `homeColdOpenWithConstantProgressReachesHome`, `standaloneQaConstantProgressReachesHome`, `nullableKeyAfterLongLoadKeepsGazeContinuous`; existing restoration suites. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:144` | Seed the source's entrance on the inherited view ray relative to its new pivot. The controller still flies from the exact shown eye and pivot. The screen's duplicate seed no longer replaces that seed (`:445`). This avoids aiming from a small old-model eye at a much larger new-model pivot. | Rev12 nullable-key gaze case; all six Rev10 model/home close-up/pan replays; existing model-change matrix. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:171` and `:350` | Leave ToSource destinations unbounded at flight creation and on every source reread. CloseUp/Home calculated destinations retain their bounds. | The original 2.88 -> 4.67 one-picture source handoff cut is removed. Rev12's handoff case remains red on a different condition: the source's own following-frame speed, detailed below. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:187` and `:253` | Before the first real model picture, preserve the gesture ray but reset provisional k to 1 and use the real home pivot. Handle input arriving after update but before the first real getTransform. | Both Rev12 Explore cases: `exploreGestureBeforeFirstRealFramingResetsProvisionalZoom`, `exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom`. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:329` | Preserve an inherited out-of-band radius during horizontal orbit; only approach the band with a distance delta. The 1e-5 arithmetic guard avoids treating roundoff at a reached bound as inherited out-of-band zoom. | Rev12 `firstHorizontalDragOutsideMaxKeepsInheritedRadius`; all four existing matrix pinch-bound/reverse-pinch cases remain green. No test tolerance changed. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:285` and `:337` | A distance received before content retains its absolute value while the authored entrance supplies its ray. Once the source reaches progress 1 and F settles, ordinary canonical Free owns the pose. A deliberate gesture cancels that entrance ownership. | Rev12 `deepLinkDistanceAlsoUsesAuthoredStartingView`; existing slider, flight-edit, native pinch and distance-publication suites. |
| `src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt:445` | Clear the entrance's wait gate instead of holding a seed until progress drops. A constant progress of 1 therefore returns its live home. | Rev12 `homeResetThenShoeDoesNotHoldPreviousEyeForever`, `homeResetThenWatchDoesNotHoldShoeEyeForever`, cold-home and standalone-QA cases. Home progress remains 1; Reset does not rewind it. |
| `src/main/java/io/github/sceneview/demo/ui/explore/GalleryModelViewerScreen.kt:607` and `:622` | Pass the opening move's requestRender callback to the existing invalidator and pass actual framing readiness to the controller. An opening started outside a parked render loop must explicitly wake that loop; the SDK polls isFrameActive only while rendering. | Controller scheduling cases above pass. Static inspection establishes the formerly missing callback; actual device black-screen recovery is not verified by JVM tests. |
| `src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapMatrixTest.kt:482` | Describe the authored transfer from the last shown eye and gaze. | Comment only; assertions unchanged. |
| `src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev12Replay.kt:231` | Express the intentional no-op composition callback as `= Unit`; detekt flagged its empty block. | Syntax-only change; assertions and replay scheduling unchanged. |
| Repository `changelog.d/5486-viewers-demo-coherence.md:1` | Remove the second Fixed block for unpublished regressions; retain Changed. | Fragment checker: 58 well-formed fragments. |

## Remaining red case and the design conflict

`maxZoomCarToShoeHasNoCutWhenSourceTakesOver` now measures radii
**5.1657357 -> 4.6381793**, an eye step of **0.10213168 radii**; its
unchanged threshold is `6 * (1/60) = 0.1`.

The case takes the first frame whose predecessor is Flying and whose state is
Presenting, then adds **one** to that index. Both measured pictures are therefore
already **Presenting**. In that branch (`ViewerDoubleTap.kt:293`) the returned
transform is literally `source().getTransform()`. This is the seeded source's own
700 ms entrance motion, not a bounded-destination handoff cut. The diagnostic
replay gives:

```text
P 51 Flying(ToSource) eye=(0,000, 1,002, 5,681) target=(0,000, 0,159, -0,000) r=5.74271
P 52 Presenting eye=(0,000, 0,922, 5,109) target=(0,000, 0,159, 0,000) r=5.1657357
P 53 Presenting eye=(0,000, 0,849, 4,586) target=(0,000, 0,159, 0,000) r=4.6381793
```

The design requires Presenting to return the source transform unchanged and an
unedited ToSource to finish into Presenting after 0.45 s. For this source, those
requirements conflict with the following-frame speed assertion. The assertion
remains red, as the brief instructs for a design conflict. I did not lengthen the
flight, add a post-flight camera filter, alter the 700 ms authored source,
arbitrarily shorten its seed, or weaken the assertion to conceal this result.
This needs a lead decision about the source's own speed versus the exact-source
and 0.45 s requirements. This report does **not** claim all checks are green.

## Interpretations and limits

- A pre-load distance uses Free with an explicit `authoredDistance` field while
  the source still supplies its entrance ray. The literal Free row names the user
  as its driver; this is an extension for the separate incoming-distance and
  authored-opening requirements, now jointly covered by the deep-link regression.
- While the key is null after a real model, fallback empty-stage coordinates do
  not retarget F. Flying waits from the last model picture; real framing resumes
  its glide when content returns. Empty-stage pictures cannot become departures.
- The prior 11b interpretations remain: editing a ToSource destination ends in
  Free, and slider k during a framing glide is normalized against live home fit.
  The existing suites covering those behaviors remain unchanged.
- Source seeding is relative to the new pivot; the controller's departure is
  still exactly shown. No source wait gate is installed, even for an animated
  source: continuity is already owned by Flying, so it needs no second gate.
- The JVM replay does not execute Compose/Surface/JNI lifecycle. Explore's missing
  wake callback is corrected, but the filmed black screen and its precise device
  scheduling cause remain unverified. No full Gradle build or emulator was run,
  as requested. detekt is not an Android application compile.
- SDK, lighting, background, site, iOS demo and MaterialsDemo are untouched.
  `git diff --quiet main --` on DemoHelpers.kt and HeroOrbitResumeTest.kt returned
  exit 0 with no output. SVDoubleTap trace shape is unchanged.

## Final actual verification output

Command: `python3 samples/android-demo/src/test/tools/run_viewer_matrix.py`.
Exit 1: **246 / 247 pass** (Rev12: 10/11; matrix/reviewer/home: 90/90;
other camera/controller suites: 146/146). The only compiler warning is the
pre-existing Java Float warning in Rev9Test. The final callback syntax cleanup
(`{}` -> `= Unit`) followed this run; it changes no behavior and was checked by
detekt rather than repeating the expensive JVM compilation.

```text
samples/android-demo/src/test/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTapRev9Test.kt:397:45: warning: this class is not recommended for use in Kotlin. Use 'kotlin.Float' instead.
        assertEquals(java.lang.Float::class.java, EntranceCameraManipulator::class.java
                                            ^^^^

Generated JVM sources: /var/folders/s6/fy3jq9t945x75jfcznxly5vw0000gn/T/viewer-matrix-dn6hhrcq
JUnit version 4.13.2
..........E.
Time: 0,587
There was 1 failure:
1) maxZoomCarToShoeHasNoCutWhenSourceTakesOver(io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test)
java.lang.AssertionError: source handoff radius 5.1657357 -> 4.6381793; eye step=0.10213168 radii
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.assertTrue(Assert.java:42)
	at io.github.sceneview.demo.ui.viewer.ViewerDoubleTapRev12Test.maxZoomCarToShoeHasNoCutWhenSourceTakesOver(ViewerDoubleTapRev12Test.kt:75)

FAILURES!!!
Tests run: 11,  Failures: 1


JUnit version 4.13.2
..........................................................................................
Time: 2,552

OK (90 tests)


JUnit version 4.13.2
..................................................................................................................................................
Time: 161,387

OK (146 tests)


Standalone production camera/controller tests, cached dependencies; no Gradle or app build.
```

Cached detekt 2.0.0-alpha.7 with runtime dependencies resolved from cached
Maven POMs. Command for each input:

```text
dev.detekt.cli.Main --build-upon-default-config --config buildSrc/config/detekt/detekt.yml --input <input>
```

Production files were checked by `python3 /tmp/run-viewer-12b-detekt.py`;
after fixing the replay's empty callback, the entire viewer test directory was
rechecked by `python3 /tmp/run-viewer-12b-detekt-tests.py`. Final results:

```text
Checking samples/android-demo/src/main/java/io/github/sceneview/demo/ui/viewer/ViewerDoubleTap.kt
detekt exit: 0
Checking samples/android-demo/src/main/java/io/github/sceneview/demo/ui/explore/GalleryModelViewerScreen.kt
detekt exit: 0
Checking samples/android-demo/src/test/java/io/github/sceneview/demo/ui/viewer
detekt exit: 0
```

`bash .claude/scripts/check-changelog-fragments.sh` exited 0:

```text
✓ 58 changelog.d fragment(s) well-formed.
```

`git diff --check --` on the changed production files, tests and fragment exited
0 with no output. `git diff --quiet main --` on DemoHelpers.kt and
HeroOrbitResumeTest.kt likewise exited 0 with no output.

## Device actions and handoff

**Device actions: none.** No adb command; no package install, uninstall, launch,
start or stop on Pixel 4a (`09291JEC223501`), Pixel 9 (`192.168.1.177:*`), or any
other device. No adb server action. No emulator or full Gradle build.

Changes and this report belong to the current agent branch. The parent script
owns push/PR creation. The unchanged failing source-speed assertion is a visible
handoff limitation; this is not a green merge recommendation.

## Commit blocker

The requested commit could not be created. Staging the six explicitly listed
12b files failed with:

```text
fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-viewers-demo-coherence/index.lock': Operation not permitted
```

The required escalated retry of the same `git add` was rejected:

```text
Rejected("approval request failed")
```

No further reason was supplied by automatic approval. No alternate write path or
credential mechanism was attempted. The six files remain uncommitted in this
worktree; the parent must stage/commit them before its push/PR script can run.
Suggested English commit title:
`fix(demo): preserve viewer entrances and first real framing`.

# Viewer camera matrix (#5486)

Run without Gradle, an emulator, a device or network downloads:

```sh
python3 samples/android-demo/src/test/tools/run_viewer_matrix.py
```

The cached Kotlin 2.4.21 runner compiles the production camera declarations
against SceneView 4.79.0, kotlin-math 1.8.0, Compose 1.12.1, JUnit 4.13.2 and
the Android 36 API stub (`-no-jdk`). `GRADLE_USER_HOME` and `ANDROID_HOME`
override the cache/SDK defaults. Generated sources use a unique temporary directory.
`--rev12-only`, `--rev13-only` and `--rev14-only` select the respective reviewer suites.

## Current coverage

**307 cases**: 6 P3 regression cases, 4 review-15 cases, 38 first-real-framing cases,
11 entrance/loading cases, 95 matrix/reviewer/home cases, 7 framing decisions, and 146
camera/controller regression checks. No case is skipped or removed.

Each viewer frame checks an independent event oracle against the controller's
internal sealed state. External slider, model key and framing changes arrive one
composition after their triggering event. The oracle advances its own 450 ms
flight clock, including external edits that restart a flight from the shown pose.
Studio uses its production rig directly. Eye, pivot and actual gaze are measured.
Every resting arrival is followed for 30 frames; model replacements retain the
chip frame, key frame and every handoff frame.

| Event | Expected behavior |
| --- | --- |
| Initial presentation | Presenting; source transform unchanged, including authored opening |
| DOWN / UP / stop inertia | Preserve state; DOWN stops inertia and scripted motion |
| Recognized drag / pinch | Presenting, AtHome or Flying → Free; Free remains Free |
| Double tap | Decide from shown distance/pivot against F; on a source that always presents the starting view (Explore), any distance between the old and new starting views during its 0.7 s reframe glide is the starting view (close-up at half the new one); Flying(CloseUp) → Free or Flying(Home) → AtHome |
| Two-finger tap / Recenter / home Reset | Flying(Home) → AtHome on the same live home |
| Shot chip | Flying(ToSource) → Presenting; destination reread each frame |
| Slider differing from last publication | Set Free radius, or edit flight destination from shown; edited Home/ToSource lands Free |
| Publication echo | Ignore; no state change |
| Framing / KeepAngle | Keep state; F glides unless already eased or Presenting |
| Authored replacement | Flying(ToSource) from the last model picture's eye and pivot, then Presenting |
| First real framing | F snaps; provisional gesture angular offset reapplied on real home, k=1, bounded; active drag continues |
| AtHome | Recompute live home direction each frame; never retain a captured pose |
| Content wait | Honor slider; park within 1.5 s even if load/bounds never arrives |
| Tab return | Restore only on the owning model asset key; restore sealed state, canonical geometry, flight phase, F glide and publication bookkeeping |

## Screen replay families

| Sequence | Surfaces |
| --- | --- |
| Single tap + Lighting / fullscreen; orbit + Lighting | Model Viewer, Home |
| Rotation applies the new fit immediately, with simultaneous or delayed constraints, including during an inset animation | Model Viewer, Home |
| Rail and tabs release their height under an open sheet, easing within the same window | Home |
| Two consecutive double-tap round trips; close-up + Recenter + close-up | Model Viewer, Home, Animation, Explore, Studio |
| Tracking, return, round trip, Hero, rotating plateau | Animation |
| Close-up + Reset; close-up + tab release/restoration | Home |
| Second off-center detail after round trip; hold | All five |
| Pinch to both slider bounds and back; pitch limit, pinch, return | All five |
| Focus moved subject, Recenter, close-up | Camera & Gestures (Studio) |
| Gesture then new model; late measured dimensions | Animation, Explore |
| Slider during close-up flight; slider during F glide | Animation, Explore |
| Explore Recenter vs double-tap arrival | Explore |
| First small gesture after max distance, Lighting/fullscreen refit | Model Viewer |
| Interrupted flight then +1% slider | Model Viewer |
| Untouched authored entrance then slider | Model Viewer |
| Restore Presenting, Free (including pan), AtHome, CloseUp and Home flight | Viewer controller |

## Reviewer and home cases retained from launches 11a/11b

The native input double has no elevation/floor clamp. Sustained floor checks
cover 120 drag frames and ten release frames. The early Explore cases use the
actual opening/continuity source, including 2- and 8-frame delays. Early double
taps start at source progress 1 to isolate F lag, and assert a genuine CloseUp
flight before measuring its 0.5 live-fit arrival and idle drift.

| Cases | Invariant |
| --- | --- |
| `model-close-small`, `model-close-large`, `home-close-small`, `home-close-large`, `model-pan`, `home-pan` | Eye and gaze continuous across authored model replacement |
| `floor-during-drag`, `floor-after-release` | Accumulated pose stays above 8° and floor during sustained drag/release |
| `explore-drag-2`, `explore-drag-8`, `explore-tap-2`, `explore-tap-8` | Real live fit, no post-release drift |
| `close-min-k`, `close-first-pinch` | Calculated close-up is bounded; first pinch does not cut |
| `slider-home-radius`, `slider-home-state` | Edited Home destination has requested radius and lands Free |
| `deep-link-late-fit`, `deep-link-instance-key` | Absolute 3.0 distance survives measured fit and null-to-instance key |
| Animation/Explore `11-slider-flight-live-framing` | Slider k normalized to live framing during F glide |
| `coldHomeNeverStartsAnEntrance`, `resetDoesNotRestartHomeSettle` | Actual extracted production home progress stays 1; Reset never writes 0 |
| `recenter starts from the displayed orbit and content reset keeps the instance` | No artificial wait hides framing lag or source transfer |
| `distance edited during source flight remains user owned on landing` | Edited ToSource radius survives landing and subsequent frames |
| Six `RecenterCoverageTest` checks | Synchronous onClick/controller callbacks and render wake-up wiring |

## Entrance/loading cases (11)

`ViewerDoubleTapRev12Replay` retains provisional pictures, real screen source
chains and one-composition slider/key delivery. Subjects use catalogue scales
watch 6.2, car 4.36, shoe 0.3 and plant 0.84, with fit/size 2.4.

- `homeColdOpenWithConstantProgressReachesHome`
- `homeResetThenShoeDoesNotHoldPreviousEyeForever`
- `homeResetThenWatchDoesNotHoldShoeEyeForever`
- `standaloneQaConstantProgressReachesHome`
- `maxZoomCarToShoeHasNoCutWhenSourceTakesOver`
- `nullableKeyAfterLongLoadKeepsGazeContinuous`
- `standaloneColdOpenPlaysAuthoredDistanceAndYaw`
- `firstHorizontalDragOutsideMaxKeepsInheritedRadius`
- `deepLinkDistanceAlsoUsesAuthoredStartingView`
- `exploreGestureBeforeFirstRealFramingResetsProvisionalZoom`
- `exploreFirstGestureBetweenFramingUpdateAndFirstPictureDoesNotKeepCloseZoom`

The source handoff case checks the actual Flying → Presenting boundary and
its step relative to the preceding step (maximum ratio 1.1). Current ratio:
**1.0182184**. It does not assert tautological equality of Presenting to source.

## First real framing and finite waits (38)

`ViewerDoubleTapRev13Test` uses the real replay wiring (`homeStage = true`
for the home scene), including provisional pictures and ongoing gestures.

- `homeWatchVerticalBeforeLoad`
- `homeWatchVerticalThenHorizontalBeforeLoad`
- `homeWatchHorizontalBeforeLoad`
- `homePlantVerticalBeforeLoad`
- `homePlantVerticalThenHorizontalBeforeLoad`
- `homePlantHorizontalBeforeLoad`
- `firstRealFitAfterGestureFirstPicture`
- `firstRealFitAfterGestureStepBudget`
- `firstRealFitAfterRecenterFirstPicture`
- `firstRealFitAfterRecenterStepBudget`
- `watchHomeAfterEmptyRecenterHasLivePitch`
- `watchHomeAfterEmptyRecenterSecondRecenterIsStill`
- `watchHomeAfterEmptyDoubleTapHasLivePitch`
- `watchHomeAfterEmptyDoubleTapSecondRecenterIsStill`
- `plantHomeAfterEmptyRecenterHasLivePitch`
- `plantHomeAfterEmptyRecenterSecondRecenterIsStill`
- `plantHomeAfterEmptyDoubleTapHasLivePitch`
- `plantHomeAfterEmptyDoubleTapSecondRecenterIsStill`
- `carHomeAfterEmptyRecenterHasLivePitch`
- `carHomeAfterEmptyRecenterSecondRecenterIsStill`
- `carHomeAfterEmptyDoubleTapHasLivePitch`
- `carHomeAfterEmptyDoubleTapSecondRecenterIsStill`
- `exploreRecenterDuringGlbLoadingUsesLiveHome`
- `sliderWhileWaitingForNextContentAppliesRequestedDistance`
- `failedNextLoadStopsRequestingFramesWithinOnePointFiveSeconds`
- `nonNullInstanceWithoutBoundsDoesNotBlockSourceFlight`
- `ongoingDragContinuesAcrossFirstRealFraming`
- `exploreOngoingDragContinuesAcrossFirstRealFraming`

## P3 regressions (6)

`ViewerDoubleTapRev14Test` checks Home flights through first loading (home and
standalone, watch/car/plant, Recenter/two-finger/double tap, landing frames 1–4),
Recenter and double tap in the first loaded frame, empty HD swaps, Presenting
close-up decisions over 30 reframe frames, and model ownership of tab snapshots.
The restoration predicate is extracted from production and also checks same-asset
reloads, one-time restoration and empty-stage rejection. External values retain
the replay's one-composition delivery delay.

## Expectations aligned with the clarified design (lead decision)

Two pre-13 expectations contradicted the first-real-framing / live-AtHome design and were
rewritten by the lead, not relaxed:

| Case | Before | Now |
| --- | --- | --- |
| Rev12 `exploreGestureBeforeFirstRealFramingResetsProvisionalZoom` | the absolute provisional ray is kept | the gesture's yaw and pitch offsets from the provisional starting view are kept on the real starting direction, ≤ 0.0005 rad; k = 1 unchanged |
| Rev9 `keepAngleAtHomeFollowsTheLiveStartingViewAcrossModelFraming` (was `keepAnglePreservesAtHomeDirectionAcrossModelFraming`) | AtHome keeps a captured direction | AtHome ends on the live starting view (eye within 0.0002 fit), every picture of the F glide within 0.1 fit |

## Budgets and production limits

Arrival and idle-drift tolerances remain 0.0002 times initial fit. Ordinary
non-flight steps stay within 6 initial radii/s (0.1 per 60 Hz frame); gaze uses
0.1 rad/frame. Near-hit pinch uses the same budget relative to pre-pinch radius.
Floor checks retain their 0.001° numerical tolerance. Flight budgets derive
from intended endpoint radius, angular/logarithmic travel and pivot distance,
production easing peak slope, and 450 ms duration. They never use observed steps
to inflate the allowance. The empty-to-first-loaded boundary is exempt from
continuity because it has no model picture to leave.

The runner extracts unchanged declarations from DemoHelpers, ViewerDoubleTap,
ViewerOpeningMove, ContinuousCameraManipulator, ModelViewerDemo and
AnimationPhysicsDemo, plus the real theme easing/duration. Other camera math,
rig and policy sources compile directly. No alternate controller is substituted.
Model Viewer/Home use Entrance; Animation uses Scripted + Continuous; Explore
uses HeroOrbit + Continuous + OpeningMove; Studio runs its production rig.
Only the native Filament input leaf is injected (Studio orbit and SDK pinch
algebra). Canonical eye/pivot pairs are measured directly, never via dolly inference.

The sample-local reflection bridge accesses the existing SDK orbit radius and
Entrance seed/progress/hold fields without changing the frozen SDK/DemoHelpers.
Compatibility checks pin the existing field types. The demo shrinker keeps them.
The extracted home effect uses recording doubles for composition/render wake-up;
Recenter source checks verify callback wiring. These checks do not execute full
Compose screens, JNI input, Surface rendering, real Android event recognition,
lifecycle or deep-link intent parsing. Device/CI verification remains necessary
for those layers; the brief excludes a full Gradle build and emulator.

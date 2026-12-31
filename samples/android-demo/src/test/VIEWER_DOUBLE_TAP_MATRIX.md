# Viewer camera matrix (#5486)

The `ViewerDoubleTap*Test` suites of `:samples:android-demo:testDebugUnitTest` replay these rules.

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


# Meshy Voyage

Open **Play & feel → Meshy Voyage**, or `sceneview://demo/meshy-voyage`.
The three models are generated with the Meshy API ([meshy.ai](https://meshy.ai)).
The demo downloads the fixed `guide-media-2026-12` release into
`cacheDir/meshy-voyage/guide-media-2026-12`; complete cached GLBs work offline.
A failed download or glTF load uses the shared demo error card. Reset retries.
The catalogue artwork is a **solid dark placeholder**, awaiting an actual device capture.

## Capture

With a CI-built demo installed and camera permission granted, open
`sceneview://demo/meshy-voyage?capture=1&captureFrame=0.045-0.725`.
Use the centred 9:16 crop by omitting `captureFrame`. The two fractions are the
top and bottom of the edge-to-edge window. On a 1080 × 2340 recording, this link
uses x 92 to 987 and y 105 to 1696, with exclusive right and bottom edges.
The orbit camera, landing ray and captions use that same rectangle.

`--ez capture true` also works with the demo's `--es demo meshy-voyage` launcher.
The capture mode hides system bars and scaffold chrome. Its captions sit at 78%
of the crop height.
The AR caption reads “Real-scale AR on Android.”

In a debug build, `--es ar_playback_file <absolute-path>` replays a room recording.
It accepts the app's external-files path or an MP4 staged in the app's private
`files/ar-recordings/` directory. The first tracking log identifies replay or live camera.

The orbit has two 3 s macro glides and a 2.5 s wide shot, followed by a 4 s warp.
In replay capture, the camera starts behind the loading cover and keeps updating
under the opaque orbit and warp. The orbit waits for the models and the replay
position that puts the planned reveal at or after 11.5 s. With the current 12.5 s
lead-in, the first replay image already satisfies the time requirement.

At warp end the replay aims through the rendered camera at 42% of crop width and
68% of crop height, on the parquet in front of the plant pot in the supplied room.
It prefers a usable horizontal plane within 1.6 m. The fallback requests Instant
Placement at 1.5 m and anchors the estimate in world space. If ARCore supplies no
usable instant point at that depth, the same rendered ray supplies the 1.5 m
estimate. This keeps instant depth refinement from pulling the explorer back across
the room.

The v3 recording's camera tilts downward at the cut. Its ring moves from about
(0.54, 0.52) at the first visible frame toward (0.44, 0.35) as playback ends.
Capture keeps the first accepted anchor for the whole take. Replay checks the
landing and explorer framing before creating it and rechecks them against the
latest rendered camera under the warp. The first landing pose and ring are ready on
the cut. If tracking or framing still prevents the cut 3 s after warp, the capture
closes with the end card. The `MeshyVoyage` log gives replay time at orbit start, warp start
and reveal, crop fractions and camera distance at reveal, and median and p95
intervals between submitted orbit frames. A reveal past 16 s logs a warning.

Live camera capture starts the camera under the warp. It tests the main ray and
nearby rays, then enables Instant Placement after 1 s of tracked camera time.
It can hold the final stars for up to 6 s after the warp before falling back to
the end card. Once the replay cuts to AR, the explorer stays anchored as the camera moves.

The explorer walks 12 cm, waves, then the beacon appears 30 cm away on screen-right.
Replay placement checks the explorer's jump and walk with an 8% crop margin and
clearance above the caption. Capture placement checks the beacon's bounds with the
same crop margin and restages it against the rendered camera at the beacon cue.
The final card comes 1.5 s after that cue, holds for
2 s, and fades to black in 0.35 s. The release clips give a 26.55 s take when the
camera is ready at the cut. The replay performance finishes over the last camera
image and tracked pose when the dataset ends. Live tracking interruptions pause
the performance.

Interactive mode still lets viewers focus a model, restart Voyage, or tap to land
after Place in AR. A second tap places the beacon. The Demo settings sheet carries
the Meshy credit.

## Validation handoff

The local checks are source, resource and numerical projection checks. CI builds the
sample and runs `MeshyVoyageTest`, `MeshyCaptureFrameTest` and
`MeshyCaptureRoutingTest`. On hardware, check the instant and plane cuts, first camera
frame, crop and caption, the replay and live fallback timings, beacon placement on
the recorded floor, fade, and the orbit frame-time log.

HTTP range inspection of the supplied release confirmed the animation order, with
`Jumping_Down` lasting 3.267 s and `Big_Wave_Hello` 5.333 s. The beacon's mesh bounds
are 0.30 m high; the rover's largest axis is approximately 2.072 m and the studio parent
fits it to 0.40 m, behind the two foreground subjects. The macro paths keep their subjects
whole; the wide shot separates their projected envelopes on narrow and wide screens.
The orbit uses an opaque target like Cosmos, with the same additive sprite/ribbon packages
and explicit depth-write disabling. This avoids composing their opaque-alpha quad skirts
over a separate Compose gradient. Camera warm-up still uses stacked texture surfaces.
Capture re-hides system bars on window focus, permission changes and the AR cut.
These metadata and source checks do not substitute for visual review.

First-device-take correction checks (no Kotlin compilation or device action):

- Contact sheet reviewed at 2–42 s, plus local GLB accessor bounds and clip durations.
- Python projection audit of the camera table: `Framing audit: 6025 projected subject envelopes passed; minimum wide-shot gap 0.0048 NDC.`
- Source material audit: `Material audit: both reused Cosmos materials use additive blending and disable depth writes.`
- `git diff --check -- samples/android-demo`: no output, exit 0.
- Pure `MeshyVoyageTest` updated for late placement, captions, clip-dependent card duration,
  metre-scale motion and whole-subject/separated framing across five aspect ratios.
  JVM tests and APK/replay validation remain for CI; they were not run on this Mac.

The black-quad diagnosis is based on the additive shaders' alpha output and the original
transparent target. Verify its removal, placement on the recorded room, full clip sequence,
bar persistence after permission/focus changes, and actual frame rate on the next CI take.

Initial implementation checks (before the first real-device take):

- `collate-demos.sh --kt-only`: `Regenerated ...GeneratedDemos.kt from 47 fragment(s).`
- `git diff --check`: no output, exit 0.
- Static source/resource checks: `47 unique ids/orders, six contiguous sections, Meshy route/resources present.`
- XML, PNG and Play notes checks passed: 800 × 640 PNG, 433 UTF-16 code units.
- The new parity row and section/header counts agree: 44 ledger rows, 29 working / 15 android-only.
- `PARITY_SKIP_IOS_COLLATE=1 bash .claude/scripts/check-demo-id-parity.sh`: advisory exit 0,
  `iOS generated registry not found`. The complete cross-platform check was not run;
  no iOS files were generated outside this task's scope. Local Python also lacks PyYAML.

No device actions: no install, uninstall, launch, start, stop, adb connection or server change.

## Changed files

Paths below are relative to `samples/android-demo/` unless marked as repository-root files.
Java/Kotlin paths share `src/main/java/io/github/sceneview/demo/`.

| File | Change |
| --- | --- |
| `demos/MeshyVoyageDemo.kt` | Readiness, phase transition, lifecycle/content clock, capture HUD and permission gate |
| `demos/MeshyOrbitScene.kt` | Studio IBL, key/rim, Cosmos camera and warp, floating PBR subjects |
| `demos/MeshyFloorScene.kt` | Real plane placement, clip-local posing, walk, contact shadows, ring and beacon |
| `demos/MeshyChrome.kt` | Three-tier controls, caption safe area and closing card |
| `demos/internal/MeshyVoyage.kt` | Pure act schedule, camera table, captions and scale/motion maths |
| `demos/internal/MeshyGlow.kt` | Cosmos geometry/material reuse and main-thread GPU upload |
| `demos/internal/MeshyAssets.kt` | Cancellable, atomic, validated GLB cache |
| `fragments/MeshyVoyageFragment.kt` | Catalogue and generated route registration |
| `DemoRegistry.kt` | AR-capable voyage with a camera-free entry screen |
| `DeepLinkRouter.kt`, `DemoSettings.kt`, `MainActivity.kt` | Public capture flag, URI/extra ingress, reset on each intent |
| `DemoScaffold.kt` | Controls remain reachable in the overflow menu when the dock is minimal |
| `DemoPreviews.kt` | Preview registration |
| `src/main/res/values/strings_demo_meshy_voyage.xml` | Catalogue copy |
| `DemoPreviews.kt` | Explicit `Preview.Missing` until the 9:16 reel provides a real capture |
| `src/test/java/io/github/sceneview/demo/demos/internal/MeshyVoyageTest.kt` | Pure timeline, camera, caption, motion and scale tests |
| `src/test/java/io/github/sceneview/demo/MeshyCaptureRoutingTest.kt` | Capture ingress and camera-gate contract |
| `src/test/java/io/github/sceneview/demo/DemoRegistryIntegrityTest.kt` | Catalogue order and deferred camera-permission expectations |
| `src/test/java/io/github/sceneview/demo/DemoPreviewsTest.kt` | Placeholder decode through the existing bitmap cache |
| `whatsnew/unreleased/en-US.txt` | User-facing release note |
| `MESHY_VOYAGE.md` | Capture command, implementation map and validation handoff |
| Root `changelog.d/0000-meshy-voyage.md` | Release fragment; rename the placeholder number for the PR |
| Root `parity-manifest.yml` | Android-only entry and matching ledger counts |

Meshy Voyage takes editorial order 17, right after Cosmos (16), once Product page (#5706)
has taken order 0. Every existing fragment from order 17 on moves down by one; only the
`order` field changes in those files.

Implementation files stay separate: the screen owns readiness and the lifecycle clock;
`MeshyOrbitScene` and `MeshyFloorScene` own rendering; `MeshyChrome` owns the HUD;
`internal/MeshyVoyage` owns pure scheduling and the Cosmos camera table;
`internal/MeshyGlow` reuses Cosmos meshes/materials; `internal/MeshyAssets` owns the cache.

# Meshy Voyage

Open **Play & feel → Meshy Voyage**, or `sceneview://demo/meshy-voyage`.
The three models are generated with the Meshy API ([meshy.ai](https://meshy.ai)).
The demo downloads the fixed `guide-media-2026-12` release into
`cacheDir/meshy-voyage/guide-media-2026-12`; complete cached GLBs work offline.
A failed download or glTF load uses the shared demo error card. Reset retries.
The catalogue artwork is a **solid dark placeholder**, awaiting an actual device capture.

## Capture

With a CI-built demo installed and camera permission already granted:

```sh
adb -s 09291JEC223501 shell am start -W -a android.intent.action.VIEW \
  -d 'sceneview://demo/meshy-voyage?capture=1' io.github.sceneview.demo
```

`--ez capture true` also works with the demo's `--es demo meshy-voyage` launcher.
Use the installed build's application ID if it has a suffix. The capture flag is public,
not QA-only, and resets on the next launch intent without it. It hides system bars and
all scaffold chrome. The final card replaces the caption, keeping just one text line.

The camera warms underneath the space scene during the four-second warp. Separate orbit
and AR model instances are loaded before the take, avoiding glTF parsing at the cut.
The orbit content clock starts after models, textures, glow geometry and studio IBL
have loaded. It pauses on backgrounding, at the AR cut while the camera starts / places
an anchor, and on tracking loss. Placement records its own start instant: the
landing, walk, wave, ring, beacon and card all use elapsed content time from that instant.
Searching never consumes the performance. The capture caption stays on
“Jumping into your room…” until placement, or switches to the end card on placement timeout.
Bones and translation share this clock, so a tracking interruption consumes neither a clip
nor the walk. The advertised frame rate is a capture target and must be measured on hardware.

Interactive: the selector focuses a model and pauses the orbit. Voyage restarts the take;
Place in AR starts the warp. Tap to land, then tap to add the beacon.
Capture mode uses the shared `findAutoPlacementSurface` / `AutoPlacementState` path:
centre ray first, then visible tracked plane centres, with the unmodified horizontal,
polygon, tracking and 0.25–3 m policy. There is no dwell and no placement during the warp.
Interactive taps first try a horizontal hit satisfying `UsableSurfacePolicy`.
Only MeshyFloorScene enables ARCore Instant Placement (`LOCAL_Y_UP`). If the shared search
finds no usable plane after 2.5 s of accumulated TRACKING camera time in capture mode,
or a tap has no usable plane in interactive mode, it tries `hitTestInstantPlacement` at
50% of viewport width / 68% of height with an approximate distance of 1.1 m.
The first successful anchor is retained, including when its InstantPlacementPoint refines
to FULL_TRACKING or a plane appears later. The shadow and ring remain on the anchor's
local floor, independent of the explorer's scale and landing animation.
If no anchor is created within 8 s of foreground AR wait, capture shows and holds the
closing card anyway, even when the camera never tracks or supplies no frames. One
`MeshyVoyage` warning records `camera_not_tracking`, `insufficient_tracking_time`, or
`instant_placement_no_anchor`. This wait clock starts only once the floor is active and
assets are ready; it excludes the warp and background time. Interactive mode has no timeout.
The beacon appears 0.4 s after the wave ends. The card starts after at least 12 s of AR
performance and at least 1 s with the beacon visible, then holds for 3 s. For the release
clips this means beacon at 12 s, card at 13 s and capture freeze at 16 s after placement
(about 32 s of content including orbit/warp, plus loading, surface waits and tracking pauses).
Longer replacement clips extend the AR act automatically. Interactive Idle keeps looping.
The overflow menu's Demo settings sheet contains the Meshy credit, leaving just the
two requested actions in the dock.

## Validation handoff

No Gradle, compiler, emulator or device run was performed for this change, as requested.
CI should run `MeshyVoyageTest`, `MeshyCaptureRoutingTest` and
`DemoRegistryIntegrityTest`, plus `DemoPreviewsTest`, with the sample's normal unit-test task.
Then verify on a shared bench with a distinct package: model release availability,
animation names and durations, visor / crystal highlights without armor smear,
chest and headlight sprite alignment, AR foot contact and measured 25 / 20 cm height,
tracking recovery, offline cached launch, caption safe area and system-bar restoration.
Replace the placeholder artwork only with a real frame.

Second-device-take correction (Instant Placement fallback):

- Pure `MeshyVoyageTest` covers the 2,499 / 2,500 ms tracking boundary, interrupted
  tracking accumulation, interactive taps, the 7,999 / 8,000 ms foreground deadline,
  a camera that never tracks, and suppression of both fallback and timeout after anchoring.
- CI must run these JVM tests and build the sample; neither is run locally.
- Replay the bundled 18 s Pixel 9 room on the Pixel 4a: verify the explorer lands without
  a detected plane, the full landing/walk/wave/beacon sequence plays, the anchor is not
  replaced by a later plane, and the ring/shadow stay at the local floor. Also verify the
  end card after 8 s with no tracking, and immediate interactive tap fallback.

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

To make room at editorial order 16 without changing later sections, existing orders 1–16
move down by one. Only the `order` field changes in these existing fragment files:
`ModelViewerFragment.kt`, `AnimationPhysicsFragment.kt`, `CameraPathFragment.kt`,
`CameraAndGesturesFragment.kt`, `PickingAndCollisionFragment.kt`, `SplatPreviewFragment.kt`,
`MaterialsFragment.kt`, `LightingFragment.kt`, `ContactShadowPreviewFragment.kt`,
`CustomGeometryFragment.kt`, `GeometryFragment.kt`, `LinesPathsFragment.kt`,
`SpatialAudioFragment.kt`, `TwoDInThreeDFragment.kt`, `FeelFragment.kt`, `CosmosFragment.kt`.
`GeneratedDemos.kt` is regenerated locally and ignored by Git; no generated documentation
or SDK module is changed.

Implementation files stay separate: the screen owns readiness and the lifecycle clock;
`MeshyOrbitScene` and `MeshyFloorScene` own rendering; `MeshyChrome` owns the HUD;
`internal/MeshyVoyage` owns pure scheduling and the Cosmos camera table;
`internal/MeshyGlow` reuses Cosmos meshes/materials; `internal/MeshyAssets` owns the cache.

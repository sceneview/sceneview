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
The 35-second content clock starts after models, textures, glow geometry and studio IBL
have loaded. It pauses on backgrounding, at the AR cut while the camera starts / finds
a horizontal floor, and on tracking loss. The AR sequence therefore needs a textured,
lit floor in view; a cold AR session may make the wall-clock take longer than 35 seconds.
Bones and translation share this clock, so a tracking interruption consumes neither a clip
nor the walk. The advertised frame rate is a capture target and must be measured on hardware.

Interactive: the selector focuses a model and pauses the orbit. Voyage restarts the take;
Place in AR starts the warp. Tap a tracked floor to land, then tap to add the beacon.
Capture mode places automatically, then adds the beacon four seconds after the wave ends.
Capture holds its final frame at 35 s; interactive mode keeps the Idle loop running.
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

HTTP range inspection of the supplied release confirmed the animation order, with
`Jumping_Down` lasting 3.267 s and `Big_Wave_Hello` 5.333 s. The beacon's mesh bounds
are 0.30 m high; the rover's largest axis is approximately 2.072 m and the studio parent
fits it to 1.3 m. These metadata checks do not substitute for visual review.

Local checks actually run:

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

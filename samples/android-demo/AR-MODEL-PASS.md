# AR model pass — 29 November 2026

Branch: `demo/ar-real-models`, based on `demo/real-interior-models` at `97721a53911`
(the #5363 furniture pass). This branch changes the AR subjects and animation demo;
it does not change Measure your space, the shared theme/HDRIs, the interior demos,
Catch the flyers, Ask in AR or What's new.

| Demo | Subject | Licence | Longest side in metres |
| --- | --- | --- | --- |
| ar-depth-occlusion | Rivet Aiden armchair | CC-BY-4.0 | 0.93 |
| ar-people-occlusion | Rivet Aiden armchair | CC-BY-4.0 | 0.93 |
| ar-image-stabilization | Rivet Aiden armchair | CC-BY-4.0 | 0.93 |
| ar-image | Rivet Aiden armchair; reference print belongs on the floor | CC-BY-4.0 | 0.93 |
| ar-placement / Quick place | Rivet Aiden armchair | CC-BY-4.0 | 0.93 |
| ar-depth-of-field | Dyson Hot+Cool desktop fan; tap a horizontal desk surface to anchor it | CC-BY-4.0 | 0.60 |
| ar-placement / Free pose | Dyson Hot+Cool desktop fan | CC-BY-4.0 | 0.60 |
| ar-cloud-anchor | Rivet arc floor lamp | CC-BY-4.0 | 1.80 |
| ar-rerun (ARCore record/playback) | Poly Haven Metal Stool 02 | CC0-1.0 | 0.45 |
| AR debug anchors, including scan replay/export identity | Poly Haven Metal Stool 02 | CC0-1.0 | 0.45 |
| Geospatial terrain | Poly Haven Metal Stool 02 | CC0-1.0 | 0.45 |
| Geospatial rooftop | Rivet arc floor lamp | CC-BY-4.0 | 1.80 |
| animation-physics / Product animation | Dyson Hot+Cool desktop fan / DJI Mavic 3 | CC-BY-4.0 | 0.60 / 0.35 |

Geospatial locator pins may enlarge on rooftops, but their furniture no longer
inherits that multiplier. Placed stools and the portrait fan are bottom-aligned.
The armchair's real scale is shared by live AR and its 3D comparison preview.

Animation uses the permitted procedural alternative. The inspected
[Kenney](https://kenney.nl/assets/animated-characters-protagonists) and
[Quaternius](https://quaternius.com/packs/universalbasecharacters.html) CC0 packs
are character assets; the chosen subjects keep this demo focused on real products.
The fan has broad and gentle sweeps of its column/head with a stationary foot.
The drone has hover and inspection-flight motions with counter-rotating propeller
groups. Both retain play/pause, speed, looping, scrubbing and blending; motion is
deterministic and the drone's camera target includes its hover height.

## Credits and hosting

All five products already existed in `assets/catalog.json`. The Android
`CREDITS.md` was regenerated with `.claude/scripts/generate-credits.py`.

- [Rivet Aiden armchair](https://amazon-berkeley-objects.s3.amazonaws.com/3dmodels/original/7/B075X2WN27.glb) and [Rivet arc floor lamp](https://amazon-berkeley-objects.s3.amazonaws.com/3dmodels/original/1/B073772DH1.glb): Amazon.com, CC-BY-4.0.
- [Dyson Hot+Cool fan](https://sketchfab.com/3d-models/dyson-hotcool-fan-f31f9a62d4f64d2293d3e3969a30737e): Mr. Max, CC-BY-4.0.
- [DJI Mavic 3 Cine](https://sketchfab.com/3d-models/mavic-3-cine-60d4a042a6eb4a1e944b1af2d4e9368b): aurumjuda747, CC-BY-4.0.
- [Metal Stool 02](https://polyhaven.com/a/metal_stool_02): Ulan Cabanilla, CC0-1.0.

The two new Android bundle paths reuse the existing website product blobs in
`assets/manifest.json`, byte for byte. They use the existing
`https://github.com/sceneview/sceneview/releases/download/assets-v1/<sha256>`
pattern and `tools/fetch-assets.sh`. No new blob upload is required. SHA-256 and
PNG/JPEG texture formats were checked for all five models; no external texture
URLs or required compression extensions were found.

## Verification and remaining work

- Direct JVM JUnit run with the cached Kotlin 2.4.21 compiler: **OK (13 tests)**
  across `ForbiddenDemoModelsTest`, `ProductMotionTest` and `PortraitFocusTest`.
- Kotlin PSI parsing: 19 changed/new Kotlin files, no syntax errors. This does
  not replace Android type checking or Compose compilation.
- Credits generator `--check`, changed XML parsing and `git diff --check`: pass.
- `ForbiddenDemoModelsTest.PENDING`: **10 → 1**. Only `SampleAssets.kt` remains;
  that shared Sketchfab fallback registry is outside this pass. No ban was relaxed.
- Gradle unit suite/build and device visual QA remain unrun. Disk initially had
  2.9 GiB free, briefly recovered to 9.3 GiB, then fell below the required 8 GiB
  while this command was still waiting for the global build lock. The owned
  waiting process was stopped; Gradle never started. Command attempted:
  `/usr/bin/lockf -k /tmp/mac-build.lock ./gradlew :samples:android-demo:testDebugUnitTest :samples:android-demo:assembleDebug --no-daemon --max-workers=2 -PdemoApplicationIdSuffix=.codexarreal`.
  The permitted Gradle cache was prepared at `~/.gradle-codex/caches` using APFS
  clones of the existing cache; the original cache and private Gradle properties
  were not changed. The asset cache is `/tmp/sceneview-ar-assets-cache`.
  Once disk and the lock permit, run the command with `GRADLE_USER_HOME` pointing
  at that permitted home, then review real-device captures. In particular, check
  fan articulation, drone propellers/framing, image tracking and portrait desk
  placement. The renderer has not been visually verified.
- Push attempted to `https://github.com/sceneview/sceneview.git`, branch
  `demo/ar-real-models`. It failed because Git's GitHub credential helper could
  not read the sandbox-denied GitHub CLI configuration; no username could be
  obtained with terminal prompts disabled. No push credential is available in
  the permitted GitHub CLI configuration either. Commits remain local; a Git
  bundle is provided at `/tmp/sceneview-ar-real-models-20261129.bundle` for handoff.
- No device action was taken: no install, uninstall, launch, start or stop on the
  Pixel 4a, Pixel 9 or emulator; the ADB server was not touched.

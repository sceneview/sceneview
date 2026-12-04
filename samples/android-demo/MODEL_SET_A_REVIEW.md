# Android model set A — review and capture handoff

Open: the commit could not be created. Git staging/commit both fail creating the worktree index.lock with “Operation not permitted”; the alternate repository tool requires approval while this session uses policy never. The parent must commit these files, then use its normal push/PR script. No branch, index, tag, remote or worktree configuration was changed.

Open before merge: CI must compile the complete Android app and run its full unit/render suites; the parent must capture the changed screens on the Pixel 4a. No device or APK action was taken in this session. iOS, TV, Web and the site are outside this PR.

Two limitations need explicit review. First, the app-only quantization correction calls the frozen SDK’s internal `RestPoseBounds` cache through `ShowcaseSdkBounds.java`; this is an isolated, temporary dependency on the current SDK ABI. Its Java/Kotlin bridge was compiled against the real cached SceneView 4.79.0, Filament 1.77.3 and Compose artifacts, but GPU output still needs device proof. Second, ModelSnapshot deliberately rejects quantized POSITION bounds. Car and Plant thumbnail cells therefore use its existing Failed/no-image state; the SDK remains untouched.

The global generated credits and the APK’s historical HD-pack appendix still retain attribution for seats referenced by the shared HD metadata or other platforms. Android filters those HD rows, and its visible Credits sheet reads only generated bundled model rows plus the filtered live HD list. Removing the shared source entries would cross the allowed scope and lose other-platform attribution. Barn Lamp had no Android manifest entry. No store assets were edited.

## Screen mapping

Paths below are relative to `src/main/java/io/github/sceneview/demo/`.

| Screen | Before | After | File and line |
|---|---|---|---|
| Home hero | Night Circuit, red car | Graphite Car Concept; old poster hidden | `ui/home/HomeHeroScene.kt:85` |
| Model Viewer default, Models and Surprise me | Leather/velvet/lounge chairs, Rivet furniture and external surprise pool | Car, Sunglasses, Shoe, Plant, Watch, Phoenix (in this order); local surprise pool | `demos/ModelViewerDemo.kt:266` |
| Model Viewer multi-model scene | Oaks, bench, lamp, fern | Car, Sunglasses, Shoe and Plant in the existing four slots | `demos/ModelViewerDemo.kt:2292` |
| Lighting | Green velvet chair, two probe balls and three source markers | Graphite Car Concept only; existing lighting rigs retained | `demos/internal/LightingStage.kt:42` |
| Camera Path | Mid-century lounge chair | Graphite Car Concept | `demos/CameraPathDemo.kt:445` |
| Materials / Variants | No variants mode in this checkout | Shoe (3 variants), then Car (graphite and pearl only); mode appended after existing indices | `demos/MaterialsDemo.kt:1664` |
| Materials / Transmission | Procedural glass sphere | Plant in gallery; authored Plant in Inspect, embedded lights disabled | `demos/MaterialsDemo.kt:282` |
| Iridescence | No dedicated iridescence screen | Sunglasses in the six-model viewer/catalogue; no new screen | `demos/ModelViewerDemo.kt:268` |
| Materials / Occlusion | Rivet Aiden armchair | Graphite Car Concept | `demos/MaterialsDemo.kt:1544` |
| Secondary Camera | Rivet Aiden armchair | Graphite Car Concept, distinct shared-resource instances for the two views | `demos/SecondaryCameraDemo.kt:94` |
| Camera Gestures | Rivet sofa, armchair and arc lamp living-room set | One grounded, one-metre concept car | `demos/internal/CameraRig.kt:121` |
| Animation | Dyson fan, DJI drone with procedural motion | Phoenix, then Plant; native authored clips drive play/scrub/blend | `demos/AnimationPhysicsDemo.kt:146` |
| AR Placement | Furniture picker plus streamed household rows | Approved six-model picker; car first, one-metre preview (not labelled actual size) | `common/placement/PlacementModelPicker.kt:134` |
| Quick Place | Rivet Aiden armchair, 0.93 m | Graphite Car Concept, 1 m | `demos/PlacementSceneDemo.kt:194` |
| Depth Occlusion, People Occlusion, Image Stabilization | Rivet Aiden armchair, 0.93 m | Graphite Car Concept, 1 m, existing grounded placement flow | `common/placement/ARFeatureComparison.kt:87` |
| AR Collaborative | Rivet sofa/armchair/lamp, metal stool | Only the one-metre Car; legacy peer keys resolve to Car | `demos/ARCollaborativeDemo.kt:119` |
| Point & Ask / Drop 3D | Wishbone chair, Rivet armchair/lamp | Only the one-metre Car | `demos/PointAndAskDemo.kt:191` |
| Model Thumbnails | Furniture grid, lounge chair first | Same approved six; explicit existing no-image state for quantized Car/Plant | `demos/ModelThumbnailsDemo.kt:81` |
| AR Surfaces | IKEA Nockeby sofa | One-metre Car | `demos/ARSurfacesDemo.kt:100` |
| Cloud Anchors | Rivet arc lamp, 1.8 m | One-metre Car | `demos/ARCloudAnchorDemo.kt:269` |
| Geospatial Anchors | Stool and Rivet arc lamp | One-metre Car in both existing anchor modes | `demos/ARGeospatialAnchorsDemo.kt:551` |
| Record/Playback and scan debug placement | Metal stool | One-metre Car; exports reference the replacement filename | `demos/ARRecordPlaybackDemo.kt:770` |
| Contact Shadows | Metal stool and wall clock | Car comparison at the existing 0.473 m extent; wall clock retained | `demos/ContactShadowPreviewDemo.kt:696` |
| Ask in AR answer props | Rivet sofa mesh in a measured footprint | Measured footprint only; sofa mesh removed | `demos/AskProps.kt:38` |
| Spatial Answer legacy asset link | Wishbone chair | Old asset key resolves to Car; geometry/dimensions normalized to 1 m | `demos/internal/spatial/SpatialAnswerSpec.kt:51` |
| Catalogue and What’s New images | Seat cutouts and old previews | Canonical Missing state; seat HD entries filtered from Android catalogue | `DemoPreviews.kt:46` |
| Credits | Old bundled seat attributions; shared full catalogue | Generated bundled Car/Plant attribution and existing Watch/Shoe/Sunglasses metadata; reachable offline in Credits | `ui/CreditsSheet.kt:92` |

## Removed Android GLBs

- `khronos_glam_velvet_sofa.glb`
- `khronos_sheen_chair.glb`
- `polyhaven_green_chair_01.glb`
- `polyhaven_metal_stool_02.glb`
- `polyhaven_mid_century_lounge_chair.glb`
- `polyhaven_modern_arm_chair_01.glb`
- `rivet_aiden_armchair.glb`
- `rivet_arc_floor_lamp.glb`
- `rivet_sloane_sofa.glb`
- `wishbone_chair.glb`
- `night_circuit.glb`

Only Android entries were removed. All non-Android manifest entries and scope definitions compare unchanged against the starting commit. Assets-v1 was not modified. The five added files were re-registered with `bash tools/fetch-assets.sh --register` after their catalogue metadata was set; their hashes did not change.

## Images to replace

All paths in this table are under `src/main/res/drawable-nodpi/`. No image was generated or edited. The current DemoPreviews mapping, model-thumbnail lookup and home poster no longer expose the obsolete images. What’s New consumes the same canonical DemoPreviews state.

| File(s) | Demo/surface | Existing subject | Treatment |
|---|---|---|---|
| `model_thumb_polyhaven_modern_arm_chair_01.webp` | Model Viewer, catalogue, What's New | Leather armchair | Missing preview; lookup removed |
| `model_thumb_polyhaven_green_chair_01.webp` | Lighting, catalogue, What's New | Green velvet armchair | Missing preview; lookup removed |
| `model_thumb_polyhaven_mid_century_lounge_chair.webp` | Camera Path, Model Thumbnails, catalogue, What's New | Lounge chair | Missing preview; lookup removed |
| `model_thumb_hd_rivet_aiden_armchair.webp` | AR Placement, Image Stabilization, catalogue | Rivet armchair | Missing preview; lookup removed |
| `model_thumb_hd_rivet_sloane_sofa.webp` | Camera Gestures, catalogue | Rivet sofa | Missing preview; lookup removed |
| `model_thumb_hd_rivet_arc_floor_lamp.webp` | Cloud Anchors, catalogue | Rivet arc floor lamp | Missing preview; lookup removed |
| `model_thumb_hd_wishbone_chair.webp` | Catalogue, placement | Wishbone dining chair | Lookup removed |
| `model_thumb_hd_ikea_nockeby_sofa.webp` | AR Surfaces, catalogue | IKEA sofa | Missing preview; lookup removed |
| `model_thumb_hd_stone_beam_dalton_sofa.webp` | Catalogue | Stone & Beam sofa | Lookup removed |
| `model_thumb_polyhaven_metal_stool_02.webp` | Geospatial Anchors, catalogue | Metal stool | Missing preview; lookup removed |
| `model_thumb_khronos_sheen_chair.webp` | Legacy catalogue | Sheen Chair | Already unreferenced; remains unreferenced |
| `model_thumb_khronos_glam_velvet_sofa.webp` | Legacy catalogue | Velvet sofa | Already unreferenced; remains unreferenced |
| `preview_ask_ar_light.webp`, `preview_ask_ar_dark.webp` | Ask in AR, What's New | Sofa over a 2 m dimension | Now Missing |
| `preview_ar_surfaces_light.webp`, `preview_ar_surfaces_dark.webp` | Legacy AR Surfaces preview | Blue armchair in a room | Already unmapped; replacement still Missing |
| `home_hero_still.webp` | Home poster | Red Car Concept on the night circuit | Poster withheld; existing home content remains |
| `preview_model_viewer_light.webp`, `preview_model_viewer_dark.webp` | Legacy Model Viewer cover | Flight Helmet | Already unmapped; replacement still Missing |
| `preview_camera_gestures_light.webp`, `preview_camera_gestures_dark.webp` | Legacy Camera Gestures preview | Helmet, lantern, Toy Car | Already unmapped; replacement still Missing |
| `preview_lighting_light.webp`, `preview_lighting_dark.webp` | Legacy Lighting preview | Helmet and two probe balls | Already unmapped; replacement still Missing |
| `preview_materials_light.webp`, `preview_materials_dark.webp` | Materials | Nine material spheres, including former transmission sphere | Now Missing after Plant replacement |
| `preview_animation_physics_light.webp`, `preview_animation_physics_dark.webp` | Legacy Animation preview | Fox | Already unmapped; current fan cutout mapping removed |
| `model_thumb_hd_dyson_hot_cool_fan.webp` | Animation’s previous preview | Dyson fan | Removed only for Animation; still correct for Depth of Field |
| `preview_ar_placement_light.webp`, `preview_ar_placement_dark.webp` | Legacy AR Placement preview | Toy Car on draped cloth, sofa in background | Already unmapped; remains Missing |
| `preview_ar_depth_occlusion_light.webp`, `preview_ar_depth_occlusion_dark.webp` | Legacy Depth preview | Helmet hidden by furniture leg | Already unmapped; remains Missing |
| `preview_ar_people_occlusion_light.webp`, `preview_ar_people_occlusion_dark.webp` | Legacy People preview | Helmet, person, sofa in background | Already unmapped; remains Missing |
| `preview_ar_image_stabilization_light.webp`, `preview_ar_image_stabilization_dark.webp` | Legacy Stabilization preview | Lantern | Already unmapped; replacement still Missing |
| `preview_ar_cloud_anchor_light.webp`, `preview_ar_cloud_anchor_dark.webp` | Legacy Cloud Anchor preview | Lantern in living room | Already unmapped; replacement still Missing |
| `preview_ar_geospatial_anchors_light.webp`, `preview_ar_geospatial_anchors_dark.webp` | Legacy Geospatial preview | Fox | Already unmapped; replacement still Missing |
| `preview_point_and_ask_light.webp`, `preview_point_and_ask_dark.webp` | Legacy Point & Ask preview | Shiba and a question card | Already unmapped; remains Missing |
| `preview_contact_shadow_preview_light.webp`, `preview_contact_shadow_preview_dark.webp` | Legacy Contact Shadow preview | Two cubes and wall picture | Already unmapped; remains Missing |

`distribution/play-store/en-US/graphics/phone-screenshot-1.png` still shows the leather chair in AR. Store graphics are left for the parent’s real replacement capture; no store publication or image change belongs to this PR.

## Loader verification

- `sceneview/.../loaders/ModelLoader.kt:161,164,349` delegates binary parsing to gltfio `AssetLoader.createAsset`, then `ResourceLoader(engine, true)`; there is no app/loader extension allow-list rejecting meshopt or quantization. Its async path explicitly treats failed meshopt decoding as a load failure.
- Filament 1.77.3 `ResourceLoader.cpp` includes meshoptimizer and decodes meshopt buffer views; `AssetLoader.cpp` accepts normalized vertex attributes. Both real assets require `EXT_meshopt_compression` and `KHR_mesh_quantization`, and contain PNG/JPEG textures, not WebP.
- Quantized normalized POSITION min/max are corrected in the app before any fit/scale calculation, including multi-instance loads. The correction handles scene hierarchy, quaternion rotation, TRS/matrix transforms and signed normalization. It does not rewrite assets or decode vertices. `ShowcaseBoundsTest` exercises synthetic transforms and both real GLBs.
- `ModelNode.kt:205` creates light children from an instance's punctual-light entities. `prepareShowcaseModel` sets all embedded Plant light intensities to zero on Main before presentation. The app’s own scene lights remain in charge. The Plant snapshot cell is withheld, so ModelSnapshot never adds its authored lights to the snapshot rig.
- The 25 Car primitive mappings for graphite exactly match their baked default materials. Only `Pearly Swirly` and `Torched Graphite` remain in the GLB. The Variants mode filters and orders these explicitly.

Primary references: [Filament 1.77.3 AssetLoader](https://github.com/google/filament/blob/v1.77.3/libs/gltfio/src/AssetLoader.cpp), [ResourceLoader](https://github.com/google/filament/blob/v1.77.3/libs/gltfio/src/ResourceLoader.cpp), [CarConcept attribution](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/CarConcept), [Plant attribution](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/DiffuseTransmissionPlant).

## Verification and tests

Executed without Gradle:

- Direct Kotlin/JUnit run: `OK (23 tests)` — `ForbiddenDemoModelsTest`, `ShowcaseBoundsTest`, existing `SampleAssetsTest` and `BundledModelCreditsTest`.
- Direct camera/lighting math run: `OK (37 tests)` — current `CameraRigTest` and existing `LightingStageTest`, with the orbit-limit constant extracted unchanged from `DemoHelpers.kt`.
- `python3 -m unittest discover -s samples/android-demo/src/test/python -v`: `Ran 8 tests ... OK` — release hashes/metadata, retired manifest content, graphite primitive mappings, required geometry extensions, texture types, Shoe variants, Plant lights/animation, seat-free preview references.
- Kotlin parser check of all changed Kotlin files: no syntax errors.
- Isolated Java/Kotlin compile of `ShowcaseSdkBounds`, `ShowcaseBounds`, `ShowcaseModels` against cached real SDK/Filament/Compose artifacts: exit 0.
- `python3 .claude/scripts/generate-credits.py --check`: all seven outputs in sync, including unchanged iOS/Web/site outputs.
- `git diff --check`: only generator-owned Markdown hard breaks; `git -c core.whitespace=-blank-at-eol diff --check` passes.
- `bash tools/fetch-assets.sh --scope android --check`: failed because this sparse worktree lacks the older HDR/model/splat blobs (31 missing; only the six showcase models are materialized locally). The six showcase models now match their registered hashes. No upload was performed.

Updated for CI (not run as Android/Compose suites here; pure CameraRig tests were run separately): `DemoModelVarietyTest`, `DemoMathTest`, `CameraRigTest`, `PlacementCatalogueCoverageTest`, `CollaborativePieceTest`, `ContactShadowStagingTest`, `DemoPreviewsTest`. The forbidden-model test preserves the old helmet/Shiba/Quaternius and nonapproved Khronos exclusions while allowing only the five new Khronos files. The bounds and generated-credit tests compile/run on the standalone JVM through a small test-only org.json dependency.

No Gradle command ran: the required disk probe returned 10 GiB free, below the 12 GiB floor. No SDK, navigation/Back policy, telemetry `sample_open`, demo IDs, version/versionCode, image binary or non-Android module changed.

## Parent capture checklist

Capture each item in light and dark after the CI APK is installed on the bench, with a matching scene-ready signal:

- Home live hero and its poster/no-image fallback; Model Viewer default, six-model sheet, local Surprise; multi-model scene.
- Lighting in Image/Studio/Sun (no sphere markers), Camera Path, Camera Gestures.
- Materials gallery/Plant transmission, Shoe's three variants, Car graphite/pearl, Occlusion.
- Animation Phoenix and Plant, including pause/scrub; Secondary Camera.
- Model Thumbnails (Car/Plant no-image cells), catalogue/discovery and What's New, Credits.
- Quick Place, AR Placement, Depth Occlusion, People Occlusion, Image Stabilization, AR Collaborative, Point & Ask.
- Additional seat-removal paths: AR Surfaces, Cloud Anchors, Geospatial Anchors, Record/Playback, scan debug placement, Contact Shadows, Ask in AR footprint, legacy Spatial Answer asset link.

At minimum, attach real AR proof for AR Placement and Depth Occlusion on the Pixel 4a, showing the one-metre car grounded on the floor; also verify the people comparison on a supported session. Validate clearcoat, transmission, iridescence and the Plant’s neutralized lights on Filament, not from reference browser renders.

Device action ledger: Pixel 4a `09291JEC223501` — none; Pixel 9 wireless — none; emulator-5554 — none. No package install, uninstall, launch, start or stop; no adb/emulator/server action.

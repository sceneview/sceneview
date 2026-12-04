# Demo images — migration inventory and capture handoff

Outstanding: commit (sandbox denies Git index writes), 14 real-phone captures, Android compilation, Robolectric/render checks and light/dark phone evidence. The code migration covers all 46 registry entries (32 images, 14 explicit Missing entries). No SDK code changes.

## Inventory before changes

Baseline: `35d8428fb58`. Line references in this section refer to that baseline, before this migration. All resource names are files under `src/main/res/drawable-nodpi/` with a `.webp` extension unless stated otherwise.

Shared display sites (relative to `src/main/java/io/github/sceneview/demo/`):

- **L**: 3D catalogue/search/Featured banners, `ui/home/HomeListRow.kt:88` (image lookup), `:99` (icon fallback). AR demos appear here through search, while their normal catalogue is A.
- **A**: AR grid **and Featured**, `ui/ArViewTab.kt:727` → existing `ui/home/DemoMediaCard.kt:120`, fallback `:205`. Same preview lookup as L.
- **H**: home carousel, `ui/home/HomeFeatured.kt:169-174`: Model Viewer is a live stage window; Cosmos, Photographic 3D and Rolling balls request the dark preview.
- **N**: What's new release history **and** since-last-test sheet, `whatsnew/WhatsNewFeatureCard.kt:98-107`. If a headline resolves to this demo, N uses the shared preview except for the collages/live scene listed below. `ui/home/HomeListRow.kt:171` also uses the chosen leading demo's preview for the What's new entry row.
- **X**: Explore’s “Try a sample” carousel, `ui/explore/ExploreTabScreen.kt:601` → `ui/home/DemoMediaCard.kt:120`. Its six ids come from `ui/RootScreen.kt:523`: Model Viewer, Geometry, Lighting, Place a model, Materials and Product animation. It inherits the canonical images without another override.
- **P**: `DemoPreviews.kt`; P line numbers below identify the old image mapping (light/dark pairs). L/A/N chose light or dark according to theme; H chose dark.
- **Push**: `telemetry/DemoPushNotifier.kt:60-65`: notification glyph `ic_notification`, text only, **no demo picture** for any row. This remains unchanged.
- **Home-only stage**: `ui/home/HomeHeroScene.kt:269` uses `home_hero_still` for its unregistered circuit scene. It is not a registry demo poster, and the scene is outside this migration. It remains unchanged; the carousel page now draws its canonical poster over it.
- **Other**: Panels' framed Geometry image, `demos/TwoDInThreeDDemo.kt:424`, directly used `preview_geometry_light`. It now reads the same canonical table.

N is conditional on headline matching; an image being listed does not mean every release contains that demo. A dash in H means the demo is not in the carousel. AR routing is determined by `DemoEntry.isArDemo`, including AR diagnostics outside the AR sections.

| Demo id | Images before, at each display site (file:line via the key above) | Actual opening subject (implementation read) | Retained image | Missing |
|---|---|---|---|---|
| `animation-physics` | L: `preview_animation_physics_light/preview_animation_physics_dark` (P:49); X: same preview (X:601); H: —; N: same preview (N:103) | Dyson Hot+Cool fan; first subject, turntable camera (`demos/AnimationPhysicsDemo.kt:151`) | `model_thumb_hd_dyson_hot_cool_fan.webp` | — |
| `ar-body-tracker` | A; L in search: `preview_ar_body_tracker_light/preview_ar_body_tracker_dark` (P:51); H: —; N: same preview (N:103) | Front camera with a live MediaPipe body-pose skeleton; no GLB (`demos/ARBodyTrackerDemo.kt:77`) | neutral card background + existing name | **missing** |
| `ar-cloud-anchor` | A; L in search: `preview_ar_cloud_anchor_light/preview_ar_cloud_anchor_dark` (P:52); H: —; N: same preview (N:103) | Rivet arc floor lamp to host/resolve in the room (`demos/ARCloudAnchorDemo.kt:269`) | `model_thumb_hd_rivet_arc_floor_lamp.webp` | — |
| `ar-depth-occlusion` | A; L in search: `preview_ar_depth_occlusion_light/preview_ar_depth_occlusion_dark` (P:53); H: —; N: same preview (N:103) | Rivet Aiden armchair, with the depth comparison (`demos/../common/placement/ARFeatureComparison.kt:86; internal/DemoMath.kt:213`) | `model_thumb_hd_rivet_aiden_armchair.webp` | — |
| `ar-depth-of-field` | A; L in search: `preview_ar_depth_of_field_light/preview_ar_depth_of_field_dark` (P:54); H: —; N: same preview (N:103) | Dyson Hot+Cool fan, subject-focus mode (`demos/ARDepthOfFieldDemo.kt:379`) | `model_thumb_hd_dyson_hot_cool_fan.webp` | — |
| `ar-depth-visualization` | A; L in search: `preview_ar_depth_visualization_light/preview_ar_depth_visualization_dark` (P:55); H: —; N: same preview (N:103) | Camera depth map, not an illustrated cutaway room (`demos/ARDepthVisualizationDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-face` | A; L in search: `preview_ar_face_light/preview_ar_face_dark` (P:56); H: —; N: same preview (N:103) | Front-camera tracked face mesh; no GLB (`demos/ARFaceDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-geospatial-anchors` | A; L in search: `preview_ar_geospatial_anchors_light/preview_ar_geospatial_anchors_dark` (P:57); H: —; N: same preview (N:103) | Terrain mode: metal stool; rooftop mode later uses an arc lamp (`demos/ARGeospatialAnchorsDemo.kt:183,551`) | `model_thumb_polyhaven_metal_stool_02.webp` | — |
| `ar-image` | A; L in search: `preview_ar_image_light/preview_ar_image_dark` (P:60); H: —; N: same preview (N:103) | Tracked printed picture with procedural/cobalt-butterfly.glb (`demos/ARImageDemo.kt:503,550`) | neutral card background + existing name | **missing** |
| `ar-image-stabilization` | A; L in search: `preview_ar_image_stabilization_light/preview_ar_image_stabilization_dark` (P:61); H: —; N: same preview (N:103) | Rivet Aiden armchair, stabilization comparison (`demos/ARImageStabilizationDemo.kt:10; ../common/placement/ARFeatureComparison.kt:86`) | `model_thumb_hd_rivet_aiden_armchair.webp` | — |
| `ar-measure` | A; L in search: `preview_ar_measure_light/preview_ar_measure_dark` (P:62); H: —; N: same preview (N:103) | Camera, then two tapped endpoints and a dimension; no default GLB (`demos/ARMeasureDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-ml-object-label` | A; L in search: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Camera with ML Kit object labels; no default GLB (`demos/ARMLObjectLabelDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-orbital` | A; L in search: `preview_ar_orbital_light/preview_ar_orbital_dark` (P:64); H: —; N: separate animated butterfly scene (N:100,224) | Garden of procedural cobalt butterflies (`demos/OrbitalARDemo.kt:606`) | `preview_ar_orbital_light.webp` | — |
| `ar-people-occlusion` | A; L in search: `preview_ar_people_occlusion_light/preview_ar_people_occlusion_dark` (P:67); H: —; N: same preview (N:103) | Rivet Aiden armchair, with the people comparison (`demos/ARPeopleOcclusionDemo.kt:10; ../common/placement/ARFeatureComparison.kt:86`) | `model_thumb_hd_rivet_aiden_armchair.webp` | — |
| `ar-placement` | A; L in search: `preview_ar_placement_light/preview_ar_placement_dark` (P:68); X: same preview (X:601); H: —; N: room + Sloane sofa collage (N:154) | Model chooser, initially Rivet Aiden armchair; camera only after choosing AR (`demos/ARPlacementDemo.kt:185; ../common/placement/PlacementModelPicker.kt:162`) | `model_thumb_hd_rivet_aiden_armchair.webp` | — |
| `ar-plane-node` | A; L in search: `preview_ar_plane_node_light/preview_ar_plane_node_dark` (P:69); H: —; N: same preview (N:103) | Camera with one cube marker per detected plane (`demos/ARPlaneNodeDemo.kt:249`) | neutral card background + existing name | **missing** |
| `ar-point-cloud` | A; L in search: `preview_ar_point_cloud_light/preview_ar_point_cloud_dark` (P:71); H: —; N: same preview (N:103) | Live camera feature points; no GLB (`demos/ARPointCloudDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-pool` | A; L in search: `preview_ar_pool_light/preview_ar_pool_dark` (P:73); H: —; N: same preview (N:103) | Procedural Family pool, Garden scale (8 × 4 m), white liner (`demos/ARPoolDemo.kt:213`) | `preview_ar_pool_light.webp` | — |
| `ar-raw-depth-point-cloud` | A; L in search: `preview_ar_raw_depth_point_cloud_light/preview_ar_raw_depth_point_cloud_dark` (P:74); H: —; N: same preview (N:103) | Camera raw-depth reconstruction as points; no GLB (`demos/ARRawDepthPointCloudDemo.kt:371`) | neutral card background + existing name | **missing** |
| `ar-rerun` | A; L in search: `preview_ar_rerun_light/preview_ar_rerun_dark` (P:75); H: —; N: same preview (N:103) | Scan landing page; bundled session replay available without camera (`demos/ARRerunDemo.kt; ../DemoRegistry.kt:229`) | `preview_ar_rerun_light.webp` | — |
| `ar-scene-semantics` | A; L in search: `preview_ar_scene_semantics_light/preview_ar_scene_semantics_dark` (P:76); H: —; N: same preview (N:103) | Camera semantic labels and outdoor legend; no GLB (`demos/ARSceneSemanticsDemo.kt:121`) | neutral card background + existing name | **missing** |
| `ar-splat-room` | A; L in search: `preview_ar_splat_room_light/preview_ar_splat_room_dark` (P:77); H: —; N: same preview (N:103) | Rerun room-dollhouse mode; user recording or empty state (`demos/ARRerunDemo.kt; ../fragments/ArSplatRoomFragment.kt`) | `preview_ar_splat_room_light.webp` | — |
| `ar-surfaces` | A; L in search: `preview_ar_surfaces_light/preview_ar_surfaces_dark` (P:70); H: —; N: same preview (N:103) | Detected surface marks, then IKEA Nockeby sofa (`demos/ARSurfacesDemo.kt:100`) | `model_thumb_hd_ikea_nockeby_sofa.webp` | — |
| `ar-xr` | A; L in search: `preview_ar_hand_tracking_light/preview_ar_hand_tracking_dark` (P:59); H: —; N: same preview (N:103) | Default Hands mode: static reference hand skeleton on phones (`demos/ARHandTrackingDemo.kt:45; ../fragments/ArXrFragment.kt`) | neutral card background + existing name | **missing** |
| `ask-ar` | A; L in search: `preview_ask_ar_light/preview_ask_ar_dark` (P:66); H: —; N: room + drawn dimension collage (N:157) | Camera question flow; answer may place and dimension a sofa or another requested object (`demos/AskInArDemo.kt`) | `preview_ask_ar_light.webp` | — |
| `camera-gestures` | L: `preview_camera_gestures_light/preview_camera_gestures_dark` (P:78); H: —; N: same preview (N:103) | Rivet Sloane sofa, Aiden armchair and arc lamp; camera first targets the sofa (`demos/internal/CameraRig.kt:120,135,145,161`) | `model_thumb_hd_rivet_sloane_sofa.webp` | — |
| `camera-path` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: street + Peugeot 2008 collage (N:155) | Poly Haven mid-century lounge chair (`demos/CameraPathDemo.kt:445`) | `model_thumb_polyhaven_mid_century_lounge_chair.webp` | — |
| `contact-shadow-preview` | L: `preview_contact_shadow_preview_light/preview_contact_shadow_preview_dark` (P:79); H: —; N: table + SMEG toaster collage (N:156) | Wall context initially: Poly Haven wall clock; Floor/Table use metal stools (`demos/ContactShadowPreviewDemo.kt:248,702,806`) | `model_thumb_polyhaven_wall_clock.webp` | — |
| `cosmos` | L: `preview_cosmos_light/preview_cosmos_dark` (P:46); H: same subject, dark preview (H:174); N: same preview (N:103) | Procedural galaxy; automatic voyage unless QA/spacetime mode (`demos/CosmosDemo.kt:179`) | `preview_cosmos_light.webp` | — |
| `custom-geometry` | L: `preview_custom_geometry_light/preview_custom_geometry_dark` (P:80); H: —; N: same preview (N:103) | Procedural torus ribbon knot, generated vertices (`demos/CustomGeometryDemo.kt:66`) | `demo_image_custom_geometry.webp` | — |
| `debug-overlay` | L: `preview_debug_overlay_light/preview_debug_overlay_dark` (P:81); H: —; N: same preview (N:103) | One procedural sphere initially; stress test adds a sphere grid (`demos/DebugOverlayDemo.kt:146`) | `preview_debug_overlay_light.webp` | — |
| `matter` | L: `preview_matter_light/preview_matter_dark` (P:48); H: —; N: same preview (N:103) | Procedural memory-foam block, deformed by touch (`demos/FeelDemo.kt:332`) | `preview_matter_light.webp` | — |
| `finger-drawing` | L: `preview_finger_drawing_light/preview_finger_drawing_dark` (P:82); H: —; N: same preview (N:103) | Empty procedural drawing stage, then user-drawn tubes (`demos/FingerDrawingDemo.kt`) | `preview_finger_drawing_light.webp` | — |
| `geometry` | L: `preview_geometry_light/preview_geometry_dark` (P:86); X: same preview (X:601); H: —; N: same preview (N:103) | Seven procedural shapes (`demos/GeometryDemo.kt`) | `preview_geometry_light.webp` | — |
| `lighting` | L: `preview_lighting_light/preview_lighting_dark` (P:87); X: same preview (X:601); H: —; N: same preview (N:103) | Poly Haven green velvet armchair and two probe spheres; Image rig (`demos/internal/LightingStage.kt:57; LightingDemo.kt:170`) | `model_thumb_polyhaven_green_chair_01.webp` | — |
| `lines-paths` | L: `preview_lines_paths_light/preview_lines_paths_dark` (P:88); H: —; N: same preview (N:103) | Procedural eight-point smooth loop, marker, trail and dashed ground track (`demos/LinesPathsDemo.kt:301`) | `demo_image_lines_paths.webp` | — |
| `materials` | L: `preview_materials_light/preview_materials_dark` (P:89); X: same preview (X:601); H: —; N: same preview (N:103) | Gallery wall of nine material spheres; no GLB in the initial mode (`demos/MaterialsDemo.kt:195,1069`) | `preview_materials_light.webp` | — |
| `model-thumbnails` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Thumbnail grid, first model Poly Haven mid-century lounge chair (`demos/ModelThumbnailsDemo.kt:82`) | `model_thumb_polyhaven_mid_century_lounge_chair.webp` | — |
| `model-viewer` | L: `preview_model_viewer_light/preview_model_viewer_dark` (P:90); X: same preview (X:601); H: live stage (H:169); N: same preview (N:103) | Poly Haven modern leather armchair, first bundled viewer entry (`demos/ModelViewerDemo.kt:288`) | `model_thumb_polyhaven_modern_arm_chair_01.webp` | — |
| `picking-collision` | L: `preview_picking_collision_light/preview_picking_collision_dark` (P:91); H: —; N: same preview (N:103) | Five procedural shapes (three cubes, two spheres) and a live Compose card (`demos/PickingAndCollisionDemo.kt:282,411`) | `demo_image_picking_collision.webp` | — |
| `point-and-ask` | A; L in search: `preview_point_and_ask_light/preview_point_and_ask_dark` (P:92); H: —; N: same preview (N:103) | Camera question flow; Drop 3D later defaults to wishbone_chair.glb; may show device-unavailable state (`demos/PointAndAskDemo.kt:192,422`) | neutral card background + existing name | **missing** |
| `rolling-balls` | L: `preview_rolling_balls_light/preview_rolling_balls_dark` (P:50); H: same subject, dark preview (H:174); N: same preview (N:103) | Procedural wooden board and rubber/glass/steel balls; Rubber selected (`demos/RollingBallsDemo.kt:206`) | `preview_rolling_balls_light.webp` | — |
| `spatial-answer` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Procedural desk, 80 × 40 cm and 75 cm high, from the initial sentence (`demos/SpatialAnswerDemo.kt:52; strings.xml:400`) | neutral card background + existing name | **missing** |
| `spatial-audio` | L: `preview_spatial_audio_light/preview_spatial_audio_dark` (P:93); H: —; N: same preview (N:103) | Procedural moving emitter sphere, orbit and translucent wave shells (`demos/SpatialAudioDemo.kt:319`) | neutral card background + existing name | **missing** |
| `splat-preview` | L: `preview_splat_preview_light/preview_splat_preview_dark` (P:94); H: same subject, dark preview (H:174); N: same preview (N:103) | Niantic raccoon_family.spz, cropped to the stump (`demos/SplatPreviewDemo.kt:56`) | `preview_splat_preview_light.webp` | — |
| `two-d-in-three-d` | L: `preview_two_d_in_three_d_light/preview_two_d_in_three_d_dark` (P:95); H: —; N: same preview (N:103) | Procedural rocket, selectable parts and live Compose panels (`demos/TwoDInThreeDDemo.kt:141`) | `preview_two_d_in_three_d_light.webp` | — |

## Image provenance and decisions

The table is `DemoPreviews.previews`: one `Preview.Image(resource)` or `Preview.Missing(captureInstructions)` per registry id. `resourceFor(id)` has no theme/surface argument. Existing `previewPainter(dark)` uses dark only for its loading background. The image itself is identical everywhere and in both themes.

- `model_thumb_*` posters are renders of the actual GLBs; the existing provenance is documented in `tools/demo-previews/README.md`, “Model thumbnails”. First-model posters also represent the chooser/grid demos. Camera & object controls uses its opening sofa's poster; the full three-piece stage is described in the inventory. Surfaces uses **IKEA Nockeby**, not the unrelated Rivet sofa.
- Retained real captures: Cosmos, Matter and Catch the flyers (existing Pixel/CI captures); Geometry, Panels, Draw in 3D, Materials, Performance test, Rolling balls, Photographic 3D, Rerun replay and room dollhouse (capture provenance in `tools/demo-previews/README.md` and the old table comments). Ask in AR keeps the existing real Pixel 4a sofa-with-dimension capture. User-created/result states are intentionally allowed for drawing, scanning, measurements and stress tests; these demos have no fixed opening object to render as a poster.
- `preview_ar_pool_light` is a real emulator capture of the demo's `pool_preview` QA state, not a real-camera AR capture. It renders the same procedural Family pool. A real-phone capture can replace this entry later if preferred.
- `demo_image_custom_geometry.webp` is a byte-for-byte copy of `tools/demo-previews/refs/torus_knot.webp`, a non-AI offline render of the real generator's vertices.
- `demo_image_lines_paths.webp` is a byte-for-byte copy of `tools/demo-previews/refs/lines_paths_route.webp`, a non-AI offline render of the real path/control points.
- `demo_image_picking_collision.webp` is a crop of the existing real `src/androidTest/assets/render-goldens/pickingcollision_default.png`: rectangle `(0, 540, 1080, 1620)`, resized to 800 × 800, WebP quality 90. No scene alteration, generated content or new device capture.
- Old generated/recomposed previews are no longer reachable through any demo display. No AI image was generated. Older unused preview resources are retained to avoid changing other workflows; the three now-unused `news_place_*` collage backdrops were removed. The deleted fallback glyphs were Material vectors in Kotlin, not dedicated drawable/gradient resources.

## User-visible changes by location

| Location | Result |
|---|---|
| 3D catalogue, search and Featured banners | Canonical first-model poster or real capture; a missing entry leaves the existing neutral card background and text. Browse online models is navigation, not a registry demo; its globe tile is also replaced by the neutral row background (U20). |
| AR cards and Featured | Same canonical image via the existing DemoMediaCard; misleading generated-room imagery and missing-image glyphs disappear. |
| Explore “Try a sample” | Same six demo images via the shared DemoMediaCard; no separate artwork. |
| Home carousel | Every demo page, including Model Viewer, draws the canonical image. The existing live stage remains underneath the home header; scene behavior, controls and navigation are unchanged. Scrims remain over real pictures for text contrast. |
| What's new entry row and both sheets | Same canonical image. Product collages and the independent live butterfly thumbnail are removed; copy, matching, title, category and tap destination are unchanged. Missing images have a flat neutral surface and theme ink. The non-demo app-update empty state is unchanged. |
| Push notifications | Text and notification glyph only; no demo image to migrate. |
| Panels framed Geometry picture | Also reads Geometry's canonical image, instead of a direct drawable reference. |

## Missing images — real-phone capture handoff

Each row is an explicit `Preview.Missing`, not a generated substitute. Prefer a landscape-compatible 5:4 crop with the result in the centre and enough margin for square list crops; keep the phone frame and unrelated UI out of the media. Capture the full phone screen as evidence as well.

| Demo | State to capture | Framing |
|---|---|---|
| `ar-body-tracker` | Capture the live front-camera pose skeleton over a person. | Whole visible torso/limbs and skeleton together; front camera, consented subject. |
| `ar-depth-visualization` | Capture the real depth overlay on a room with near and far surfaces. | Near furniture edge and far wall in the same frame; overlay clearly visible. |
| `ar-face` | Capture the tracked front-camera face mesh. | Face mesh fully in frame, with face/mesh alignment readable. |
| `ar-image` | Capture the cobalt butterfly rising from the tracked picture. | Printed target and at least one full butterfly above it. |
| `ar-measure` | Capture two measured points and their dimension in a real room. | Both endpoints and the complete dimension, with real surface context. |
| `ar-ml-object-label` | Capture a detected real object with its ML Kit label. | One everyday object and its actual ML Kit label together. |
| `ar-plane-node` | Capture the cube markers on detected real planes. | Floor and table planes with their cube markers; avoid an empty scan. |
| `ar-point-cloud` | Capture the live feature points over the camera feed. | Tracked room corner with feature points visible against camera context. |
| `ar-raw-depth-point-cloud` | Capture the reconstructed raw-depth points in a real room. | Reconstructed room/furniture edge with near and far depth in view. |
| `ar-scene-semantics` | Capture the semantic overlay and legend in a real outdoor scene. | Outdoor ground/building/sky boundaries with real semantic overlay and legend. |
| `ar-xr` | Capture the default static reference hand skeleton on the phone. | Full reference hand and every fingertip; default Hands mode, no fake room backdrop. |
| `point-and-ask` | Capture a real camera question and its supported on-device answer. | Supported phone after a real question, object and answer visible; do not capture only the unavailable dialog. |
| `spatial-answer` | Capture the default 80 by 40 cm desk, 75 cm high, with dimensions. | Full default desk and all three readable dimensions, centred with margin. |
| `spatial-audio` | Capture the procedural emitter sphere, orbit and sound-wave shells. | Emitter, orbit and at least one wave shell fully in view, after the first stable frame. |

## Files and validation handoff

- `DemoRegistry.kt`: clarifies that legacy icon metadata is not a missing-image fallback.
- `DemoPreviews.kt`: canonical 46-entry image/missing table; shared asynchronous cache remains.
- `ui/home/{HomeListRow,DemoMediaCard,HomeFeatured,HomeScreen}.kt`: shared lookup, neutral missing media, carousel override removal.
- `whatsnew/WhatsNewFeatureCard.kt`: removes per-demo collages/live thumbnail while preserving all text.
- `demos/TwoDInThreeDDemo.kt`: canonical Geometry image for the existing framed exhibit.
- Three `demo_image_*` resources copied/cropped from existing real sources; three obsolete `news_place_*` resources deleted.
- `DemoImagePolicyTest.java`: source-level JVM coverage, drawable ownership, resource existence, single-image API, and no demo-icon/bespoke artwork fallbacks. The separate model-picker poster dictionary is intentionally exempt: it depicts individual models, not demos.
- `DemoPreviewsTest.kt`, `ui/home/WhatsNewRowTest.kt`: existing tests follow the canonical images; theme change must reuse the same picture. `whatsnew/WhatsNewInPlaceTest.kt` is removed because it required the deleted collages.
- This inventory and `changelog.d/coherence-demo-images.md` document the migration.

Disk preflight: `df -g / | awk 'NR==2{print $4}'` returned **10**. No Gradle command, Android build, emulator or device command was run. No demo `build/` directory was created.

Direct JDK source-file execution (no Android/Gradle build) of `DemoImagePolicyTest.java` against the cached JUnit 4.13.2/Hamcrest 1.3: **`DemoImagePolicyTest: 4 tests, 0 failures`**. Two isolated mutation checks also passed: **`Mutation check: missing registry image entry rejected`** and **`Mutation check: direct demo-surface drawable rejected`**. All 32 chosen image resources decoded successfully; the two copied geometry/path sources match byte for byte. `git diff --check -- samples/android-demo changelog.d` exited 0 with no output. Kotlin/Compose compilation and Robolectric rendering were not run. Parent should build the APK with `build-apks.yml`, run the updated Robolectric tests, then attach light/dark captures of catalogue/search, carousel, AR grid/Featured and both What's new sheets. The 14 missing real-phone captures above remain for the parent.

Device actions: **none** (no install, uninstall, launch, start or stop on any device/package). No push or PR creation; the parent script owns both.

Commit handoff: `git add -- samples/android-demo changelog.d/coherence-demo-images.md` failed with `fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-coherence-demo-images/index.lock': Operation not permitted`. No changes were staged or committed. The permission policy disallows escalation in this session. The files remain in the current `codex/coherence-demo-images` worktree. Parent can stage those paths and commit with the suggested message `Unify Android demo images across discovery surfaces`, then let the existing script push and open the PR. No Git configuration, remote, branch or worktree settings were changed.

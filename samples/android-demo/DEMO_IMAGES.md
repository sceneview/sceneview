# Demo images — migration inventory and capture handoff

Current catalogue: **47 demos: 47 images and 0 explicit missing entries**. Casting inventory updated **2026-12-17** from `demos/internal/DemoSubjects.kt` (#5759 & #5758 wave 2). Earlier capture dates and verification reports below preserve historical sessions.

## Historical set A captures — 2026-12-04

Source for all ten pairs: **Pixel 4a**, **CI APK of `main` at `0e5c2b9`**, captured **2026-12-04** by the parent session, without UI and cropped to **800 × 640**. The supplied files remain unchanged, except `ar-placement` and `ar-surfaces` (replaced on 2026-12-07, see below), under `src/main/res/drawable-nodpi/`, named `preview_<id>_{light,dark}.webp` (hyphens become underscores).

- **Full-screen 3D, distinct light/dark captures:** `model-viewer`, `lighting`, `camera-gestures`, `camera-path`, `model-thumbnails`, `animation-physics`, `contact-shadow-preview`.
- **ARCore replay of `bundled-pixel9-sample.mp4`, identical camera image in both themes:** `ar-placement`, `ar-surfaces` (both replaced on 2026-12-07: an office chair was in frame).
- **Camera stabilization:** Capture on a real floor: the ARCore replay leaves the car floating without a shadow.
- **Cloud Anchor:** replay leaves the car floating without a shadow; capture a real hosted session.
- **Geospatial:** Pixel 4a reports “This phone doesn't support Geospatial anchors”; capture outdoors on a compatible device.

The inventory below describes the current subjects and media; its “Images before” column records the original migration baseline. Later sections labelled historical preserve the earlier migration report, not this session's verification.

## Historical correction of #5441 — review points 1–8

1. **Missing means no media node.** Catalogue/search rows and Featured banners accept nullable media; their text uses the full width. AR/Explore grid cards put badges, title and description at the top of the existing card. Only an illustrated peer can impose a matching total grid height. What's new omits its image node; carousel entries use a centered text-only variant. Browse online models also uses the text-only row.
2. **One subject, with theme variants.** `Preview.Image(resource, darkResource = resource, cutout = false)` owns theme selection. Every genuine existing light/dark pair is restored, including Room model, Rerun, Draw, Panels, Rolling balls and Performance test. Transparent posters draw onto their card, without a black edge sampled from transparent pixels. The old Select objects, Custom geometry and Lines & curves pairs were generated/altered by AI; their actual scene sources are now transparent cutouts instead of restoring those generated pairs.
3. **Framing.** A shared painter fits every cutout into 76% of its allocated rectangle, centered; no crop or dissolve applies to the isolated subject. It preserves the fan top and chair feet. Select objects uses the five real selectable shapes from `(0, 1080, 1080, 1550)` of `pickingcollision_default.png`, excluding the floating UI entirely. The carousel puts a cutout above its caption so the text does not cover it.
4. **Fan contrast.** Both fan demos use `secondaryContainer` in every discovery surface. What's new uses theme ink below the picture; no black backdrop, sampled alpha edge or dark scrim is added to the cutout.
5. **Truthful subject.** Depth occlusion, people occlusion and Contact shadows are now Missing. The old occlusion and Contact shadows thumbnails are AI outputs (recorded in `tools/demo-previews/README.md`), while a plain chair/clock poster cannot show the comparison. The replacement audit below records every changed subject; no generated image is newly referenced or produced.
6. **Carousel rounding.** All pages use the same `RoundedCornerShape`; the flagship has no rectangular window exception. Indicators use the matching theme ink on cutout/text-only pages.
7. **CI filename.** The fragment is now `changelog.d/5441-demo-images.md`.
8. **Tests and guard.** The source-level JVM guard permits theme pairs of the same subject and rejects reserved media slots. Compose tests cover Missing on catalogue, Featured banner, grid, both What's new entry/card surfaces, carousel and Browse, in light/dark configurations. Painter tests cover theme resource selection and transparent cutout margins. These Compose tests await CI execution.

## Catalogue inventory — current media and baseline sources

Baseline: `35d8428fb58`. Line references in this section refer to that baseline, before this migration. All resource names are files under `src/main/res/drawable-nodpi/` with a `.webp` extension unless stated otherwise.

Shared display sites (relative to `src/main/java/io/github/sceneview/demo/`):

- **L**: 3D catalogue/search/Featured banners, `ui/home/HomeListRow.kt:88` (image lookup), `:99` (icon fallback). AR demos appear here through search, while their normal catalogue is A.
- **A**: AR grid **and Featured**, `ui/ArViewTab.kt:727` → existing `ui/home/DemoMediaCard.kt:120`, fallback `:205`. Same preview lookup as L.
- **H**: home carousel, `ui/home/HomeFeatured.kt:169-174`: Model Viewer is a live stage window; Cosmos, Photographic 3D and Rolling balls request the dark preview.
- **N**: What's new release history **and** since-last-test sheet, `whatsnew/WhatsNewFeatureCard.kt:98-107`. If a headline resolves to this demo, N uses the shared preview except for the collages/live scene listed below. `ui/home/HomeListRow.kt:171` also uses the chosen leading demo's preview for the What's new entry row.
- **X**: Explore’s “Try a sample” carousel, `ui/explore/ExploreTabScreen.kt:601` → `ui/home/DemoMediaCard.kt:120`. Its six ids come from `ui/RootScreen.kt:523`: Model Viewer, Geometry, Lighting, Place a model, Product page and Animation. It inherits the canonical images without another override.
- **P**: `DemoPreviews.kt`; P line numbers below identify the old image mapping (light/dark pairs). L/A/N chose light or dark according to theme; H chose dark.
- **Push**: `telemetry/DemoPushNotifier.kt:60-65`: notification glyph `ic_notification`, text only, **no demo picture** for any row. This remains unchanged.
- **Home-only stage**: `HomeModelViewerState` opens on `phoenix_bird.glb` (animated emerald/gold/crimson Phoenix, CC-BY-4.0), while standalone `Model Viewer` keeps `DemoSubjects.modelViewer` (Gothic Statue, #5758). `home_scene_poster_*` images match the Phoenix showroom in light and dark.
- **Other**: Panels' framed Geometry image, `demos/TwoDInThreeDDemo.kt:424`, directly used `preview_geometry_light`. It now reads the same canonical table.

N is conditional on headline matching; an image being listed does not mean every release contains that demo. A dash in H means the demo is not in the carousel. AR routing is determined by `DemoEntry.isArDemo`, including AR diagnostics outside the AR sections.

| Demo id | Images before, at each display site (file:line via the key above) | Actual opening subject (implementation read) | Retained image | Missing |
|---|---|---|---|---|
| `animation-physics` | L: `preview_animation_physics_light/preview_animation_physics_dark` (P:49); X: same preview (X:601); H: —; N: same preview (N:103) | Phoenix, then the animated Plant on the Atelier studio stage with live DPCF `ShadowGround` | `preview_animation_physics_light.webp` / `preview_animation_physics_dark.webp` | **captured — 2026-12-26, emulator (1080×2400, 420 dpi), light & dark captures (`isOpaque = false` + `ShadowGround`), 800×640 WebP q85** |
| `ar-body-tracker` | A; L in search: `preview_ar_body_tracker_light/preview_ar_body_tracker_dark` (P:51); H: —; N: same preview (N:103) | Front camera with a live MediaPipe body-pose skeleton; no GLB (`demos/ARBodyTrackerDemo.kt:77`) | neutral card background + existing name | **missing** |
| `ar-cloud-anchor` | A; L in search: `preview_ar_cloud_anchor_light/preview_ar_cloud_anchor_dark` (P:52); H: —; N: same preview (N:103) | Lantern (0.5 m) | Existing no-image state | **missing — real hosted session required; replay floats without a shadow** |
| `ar-depth-occlusion` | A; L in search: `preview_ar_depth_occlusion_light/preview_ar_depth_occlusion_dark` (P:53); H: —; N: same preview (N:103) | Air Jordan 1 with depth comparison (`DemoSubjects.arPlacement`) | Existing no-image state | **missing — set A capture pending** |
| `ar-depth-of-field` | A; L in search: `preview_ar_depth_of_field_light/preview_ar_depth_of_field_dark` (P:54); H: —; N: same preview (N:103) | Dyson Hot+Cool fan, subject-focus mode (`demos/ARDepthOfFieldDemo.kt:379`) | `model_thumb_hd_dyson_hot_cool_fan.webp` | — |
| `ar-depth-visualization` | A; L in search: `preview_ar_depth_visualization_light/preview_ar_depth_visualization_dark` (P:55); H: —; N: same preview (N:103) | Camera depth map, not an illustrated cutaway room (`demos/ARDepthVisualizationDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-face` | A; L in search: `preview_ar_face_light/preview_ar_face_dark` (P:56); H: —; N: same preview (N:103) | Front-camera tracked face mesh; no GLB (`demos/ARFaceDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-geospatial-anchors` | A; L in search: `preview_ar_geospatial_anchors_light/preview_ar_geospatial_anchors_dark` (P:57); H: —; N: same preview (N:103) | Vespa ET3 (1.8 m) in terrain and rooftop modes | Existing no-image state | **missing — Pixel 4a unsupported; compatible device outdoors required** |
| `ar-image` | A; L: no image (the old car card was removed 08/12); H: —; N: no image | Tracked printed picture with procedural/cobalt-butterfly.glb (`demos/ARImageDemo.kt:503,550`) | neutral card background + existing name | **missing** |
| `ar-image-stabilization` | A; L in search: no image; H: —; N: no image | Air Jordan 1 with stabilization comparison (`DemoSubjects.arPlacement`) | Existing no-image state | **missing — capture Air Jordan 1 grounded on a real floor with a contact shadow** |
| `ar-measure` | A; L in search: `preview_ar_measure_light/preview_ar_measure_dark` (P:62); H: —; N: same preview (N:103) | Camera, then two tapped endpoints and a dimension; no default GLB (`demos/ARMeasureDemo.kt`) | `preview_ar_measure_light.webp` / `preview_ar_measure_dark.webp` | **captured — 2026-12-07, Pixel 4a (floor replay)** |
| `ar-ml-object-label` | A; L in search: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Camera with ML Kit object labels; no default GLB (`demos/ARMLObjectLabelDemo.kt`) | neutral card background + existing name | **missing** |
| `ar-orbital` | A; L in search: `preview_ar_orbital_light/preview_ar_orbital_dark` (P:64); H: —; N: separate animated butterfly scene (N:100,224) | Garden of procedural cobalt butterflies (`demos/OrbitalARDemo.kt:606`) | `preview_ar_orbital_light.webp` / `preview_ar_orbital_dark.webp` | **recaptured — 2026-12-07, Pixel 4a (floor replay, no chair)** |
| `ar-people-occlusion` | A; L in search: `preview_ar_people_occlusion_light/preview_ar_people_occlusion_dark` (P:67); H: —; N: same preview (N:103) | Air Jordan 1 with people comparison (`DemoSubjects.arPlacement`) | Existing no-image state | **missing — set A capture pending** |
| `ar-placement` | A; L in search: `preview_ar_placement_light/preview_ar_placement_dark` (P:68); X: same preview (X:601); H: —; N: room + Sloane sofa collage (N:154) | Air Jordan 1 (0.3 m) first; registry-backed AR picker | `preview_ar_placement_light.webp` / `preview_ar_placement_dark.webp` | **recapture 08/12, sujet Air Jordan 1** |
| `ar-plane-node` | A; L in search: `preview_ar_plane_node` (P:60); H: —; N: same preview (N:103) | SDK surface marks (`PlaneRenderer`) paired with growing floor, table, and wall perimeter outlines (`PlaneNode`) and one grounded Lantern (`demos/ARPlaneNodeDemo.kt`, absorbs `ar-surfaces`) | `preview_ar_plane_node.webp` | **generated 2026-12-26 (Room surfaces redesign, #3959): one image for both themes, 800 × 640** |
| `ar-point-cloud` | A; L in search: `preview_ar_point_cloud_light/preview_ar_point_cloud_dark` (P:71); H: —; N: same preview (N:103) | Live camera feature points; no GLB (`demos/ARPointCloudDemo.kt`) | neutral card background + existing name | **captured — 2026-12-12, AR replay on the CI emulator (recorded room session, run 48958849211, merge of #5725), one image for both themes, 800 × 640** |
| `ar-pool` | A; L in search: `preview_ar_pool_light/preview_ar_pool_dark` (P:73); H: —; N: same preview (N:103) | Procedural Family pool, Garden scale (8 × 4 m), white liner (`demos/ARPoolDemo.kt:213`) | `preview_ar_pool_light.webp` / `preview_ar_pool_dark.webp` | — |
| `ar-raw-depth-point-cloud` | A; L in search: `preview_ar_raw_depth_point_cloud_light/preview_ar_raw_depth_point_cloud_dark` (P:74); H: —; N: same preview (N:103) | Camera raw-depth reconstruction as points; no GLB (`demos/ARRawDepthPointCloudDemo.kt:371`) | neutral card background + existing name | **captured — 2026-12-12, AR replay on the CI emulator (recorded room session, run 48958849211, merge of #5725), one image for both themes, 800 × 640** |
| `ar-rerun` | A; L in search: `preview_ar_rerun_light/preview_ar_rerun_dark` (P:75); H: —; N: same preview (N:103) | Scan landing page; bundled session replay available without camera (`demos/ARRerunDemo.kt; ../DemoRegistry.kt:229`) | `preview_ar_rerun_light.webp` / `preview_ar_rerun_dark.webp` | — |
| `ar-scene-semantics` | A; L in search: `preview_ar_scene_semantics_light/preview_ar_scene_semantics_dark` (P:76); H: —; N: same preview (N:103) | Camera semantic labels and outdoor legend; no GLB (`demos/ARSceneSemanticsDemo.kt:121`) | neutral card background + existing name | **missing** |
| `ar-splat-room` | A; L in search: `preview_ar_splat_room_light/preview_ar_splat_room_dark` (P:77); H: —; N: same preview (N:103) | Rerun room-dollhouse mode; user recording or empty state (`demos/ARRerunDemo.kt; ../fragments/ArSplatRoomFragment.kt`) | `preview_ar_splat_room_light.webp` / `preview_ar_splat_room_dark.webp` | — |
| `ar-xr` | A; L in search: `preview_ar_hand_tracking_light/preview_ar_hand_tracking_dark` (P:59); H: —; N: same preview (N:103) | Default Hands mode: static reference hand skeleton on phones (`demos/ARHandTrackingDemo.kt:45; ../fragments/ArXrFragment.kt`) | neutral card background + existing name | **missing** |
| `ask-ar` | A; L in search: `preview_ask_ar_light/preview_ask_ar_dark` (P:66); H: —; N: room + drawn dimension collage (N:157) | A suggested question and its answer handwritten in the room; no sofa mesh | `preview_ask_ar_light.webp` / `preview_ask_ar_dark.webp` | **captured — 2026-12-07, Pixel 4a (floor replay)** |
| `camera-gestures` | L: `preview_camera_gestures_light/preview_camera_gestures_dark` (P:78); H: —; N: same preview (N:103) | Canon AT-1 (0.15 m) | `preview_camera_gestures_light.webp` / `preview_camera_gestures_dark.webp` | **captured — 2026-12-27, emulator, light & dark: 5:4 crops of the opening shot, the camera seen from the front** |
| `camera-path` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: street + Peugeot 2008 collage (N:155) | Mavic 3 (0.35 m) | `preview_camera_path_light.webp` / `preview_camera_path_dark.webp` | **recapture 08/12, sujet Mavic 3** |
| `contact-shadow-preview` | L: `preview_contact_shadow_preview_light` / `preview_contact_shadow_preview_dark`; studio ceramic vessel pair | Twin antique ceramic vases (`0.44 m`, CC0) side-by-side on a seamless studio cyclorama (left anchored by a ring-free 2-layer ContactShadow, right unshadowed), native 5:4 Light & Dark pair anchored on `preview.yml` | `preview_contact_shadow_preview_light.webp` / `preview_contact_shadow_preview_dark.webp` | **done (unbranded ceramic vessel studio card light + dark)** |
| `meshy-voyage` | L in search: none yet; H: —; N: same entry | Meshy-generated explorer, beacon and rover; orbit then AR landing (`demos/MeshyVoyageDemo.kt`) | `preview_meshy_voyage.webp` (one image for both themes: ARCore replay camera) | **captured 12/12 on the Pixel 4a**: frame 32.8 s of the reel v4 AR take, explorer landed beside the glowing beacon, potted plant for scale, no UI, 800 × 640 |
| `cosmos` | L: `preview_cosmos_light/preview_cosmos_dark` (P:46); H: same subject, dark preview (H:174); N: same preview (N:103) | Procedural galaxy; automatic voyage unless QA/spacetime mode (`demos/CosmosDemo.kt:179`) | `preview_cosmos_light.webp` / `preview_cosmos_dark.webp` | — |
| `custom-geometry` | L: `preview_custom_geometry_light/preview_custom_geometry_dark` (P:80); H: —; N: same preview (N:103) | Procedural torus ribbon knot, generated vertices (`demos/CustomGeometryDemo.kt:66`) | `preview_custom_geometry_light.webp` / `preview_custom_geometry_dark.webp` | **generated 2026-12-17 (#5759, from `torus_knot.webp`)** |
| `debug-overlay` | L: `preview_debug_overlay_light/preview_debug_overlay_dark` (P:81); H: —; N: same preview (N:103) | Block of 27 spheres in two finishes over a contact shadow; the stress test grows it to 1,000 (`demos/DebugOverlayDemo.kt`) | `preview_debug_overlay_light.webp` / `preview_debug_overlay_dark.webp` | **captured — 2026-12-26, emulator (1080×2400, 420 dpi), light & dark captures: 1000×800 crop at (40, 880) scaled to 800×640, WebP q85** |
| `matter` | L: `preview_matter_light/preview_matter_dark` (P:48); H: —; N: same preview (N:103) | Procedural memory-foam block, deformed by touch (`demos/FeelDemo.kt:332`) | `preview_matter_light.webp` / `preview_matter_dark.webp` | — |
| `finger-drawing` | L: `preview_finger_drawing_light/preview_finger_drawing_dark` (P:82); H: —; N: same preview (N:103) | Three pre-sculpted interwoven 3D enamel strokes casting a live `ShadowGround` shadow (`demos/FingerDrawingDemo.kt`) | `preview_finger_drawing_light.webp` / `preview_finger_drawing_dark.webp` | **captured — 2026-12-26, emulator (1080×2400, 420 dpi), light & dark captures (`isOpaque = false` + `ShadowGround`): 1000×800 crop at (40, 640) scaled to 800×640, WebP q85** |
| `geometry` | L: `preview_geometry_light/preview_geometry_dark` (P:86); X: same preview (X:601); H: —; N: same preview (N:103) | Seven procedural shapes in studio finishes on a turning stand (`demos/GeometryDemo.kt`) | `preview_geometry_light.webp` / `preview_geometry_dark.webp` | **captured — 2026-12-27, emulator, light & dark: 5:4 crops of the stand** |
| `lighting` | L: `preview_lighting_light/preview_lighting_dark` (P:87); X: same preview (X:601); H: —; N: same preview (N:103) | Chronograph Watch (0.05 m physical size, enlarged to a one-unit lighting subject) on the transparent Atelier studio backdrop (`isOpaque = false`) with `ContactShadow` in Image mode and `ShadowGround` in Studio/Sun (`demos/LightingDemo.kt`) | `preview_lighting_light.webp` / `preview_lighting_dark.webp` | **captured — 2026-12-26, emulator (1080×2400, 420 dpi), light & dark seamless captures (`isOpaque = false`): 1000×800 crop at (40, 620) scaled to 800×640, WebP q85** |
| `lines-paths` | generated 2026-12-12 | Glowing loop through eight control points, marker and dashed ground track (no longer a cutout) |
| `model-thumbnails` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Bundled viewer grid, starting with Gothic Statue; registry-backed Surprise subjects follow the original picker entries | `preview_model_thumbnails_light.webp` / `preview_model_thumbnails_dark.webp` | **recapture 17/12, sujet Gothic Statue (viewer grid, #5758)** |
| `model-viewer` | L: `preview_model_viewer_light/preview_model_viewer_dark` (P:90); X: same preview (X:601); H: live stage (H:169); N: same preview (N:103) | Gothic Statue (1.7 m) first; bundled picker (watch still selectable) and twelve-subject Surprise | `preview_model_viewer_light.webp` / `preview_model_viewer_dark.webp` | **recapture 17/12, sujet Gothic Statue (#5758 — follow-up card delegation)** |
| `picking-collision` | L: `preview_picking_collision_light/preview_picking_collision_dark` (P:91); H: —; N: same preview (N:103) | Procedural CC0 Atelier Totem ceramic-and-brass sculpture (`demos/PickingAndCollisionDemo.kt`) | `preview_picking_collision_light.webp` / `preview_picking_collision_dark.webp` | **captured — 2026-12-26, emulator (`@tablet` 1600×2000 window in 1080×2400 frame), APK of `e065669b95`, real Atelier Totem showroom in each theme (self-tinted Cobalt arch glow): 1080×864 crop at (0, 755) scaled to 800×640, WebP q88** |
| `point-and-ask` | A; L in search: `preview_point_and_ask_light/preview_point_and_ask_dark` (P:92); H: —; N: same preview (N:103) | Camera question flow; Drop 3D defaults to Canon AT-1 (0.15 m), with KitchenAid Stand Mixer and SMEG Toaster options | `preview_point_and_ask_light.webp` / `preview_point_and_ask_dark.webp` | **wired 2026-12-17 (#5759, ready card from wave 1)** |
| `product-configurator` | Canonical preview shared by Samples and search | Chronograph Watch customized in interactive Product Configurator stage | `preview_product_configurator_light.webp` / `preview_product_configurator_dark.webp` | **captured — 2026-12-26, emulator (1080×2400, 420 dpi), APK of `adb0142385d`, real Product Configurator stage (Brushed Titanium Case + Polished Cobalt Carbon Weave + Brushed Cobalt Pushers) in each theme: a 1000×800 crop at (40, 460) scaled to 800×640, WebP q85** |
| `product-page` | Canonical preview shared by Samples and search | Materials Variants Shoe (0.3 m) in a scroll-driven product page | `preview_product_page_light.webp` / `preview_product_page_dark.webp` | **captured — 2026-12-23, emulator (1080×2400, 420 dpi), APK of `0e73160432f`, real Product Page stage in each theme: a 1025×820 crop at (55, 475) scaled to 800×640, nothing added. WebP q85** |
| `rolling-balls` | L: `preview_rolling_balls_light/preview_rolling_balls_dark` (P:50); H: same subject, dark preview (H:174); N: same preview (N:103) | Walnut and maple board with rubber, chrome, brass and glass balls on the studio backdrop; Rubber selected (`demos/RollingBallsDemo.kt`) | `preview_rolling_balls_light.webp` / `preview_rolling_balls_dark.webp` | **captured — 2026-12-26, emulator, light & dark: 800×640 crops of the board** |
| `spatial-answer` | L: no image (L:99, A:205, N:107 icon fallback); H: —; N: app icon/orbit on gradient (N:107) | Procedural desk by default; Antique Ceramic Vase (0.4 m) for asset payloads (`DemoSubjects.spatialAnswer`) | neutral card background + existing name | **captured — 2026-12-12, Pixel 4a (CI APK of `d02c4620d66`, default state, 800 × 640)** |
| `spatial-audio` | L: `preview_spatial_audio_light/preview_spatial_audio_dark` (P:93); H: —; N: same preview (N:103) | Acoustic speaker with wave rings on the floor, on its path around the listener, a figure with headphones (`demos/SpatialAudioDemo.kt`) | `preview_spatial_audio_light.webp` / `preview_spatial_audio_dark.webp` | **captured — 2026-12-27, emulator (1080×2400, 420 dpi), light & dark captures: 920×736 crop at (0, 750) scaled to 800×640, WebP q85** |
| `splat-preview` | L: `preview_splat_preview_light/preview_splat_preview_dark` (P:94); H: same subject, dark preview (H:174); N: same preview (N:103) | Niantic raccoon_family.spz, cropped to the stump (`demos/SplatPreviewDemo.kt:56`) | `preview_splat_preview_light.webp` / `preview_splat_preview_dark.webp` | **captured — 2026-12-27, emulator, light & dark: 5:4 crops of the scan on the themed stage** |
| `two-d-in-three-d` | L: `preview_two_d_in_three_d_light/preview_two_d_in_three_d_dark` (P:95); H: —; N: same preview (N:103) | Procedural rocket, selectable parts and live Compose panels (`demos/TwoDInThreeDDemo.kt:141`) | `preview_two_d_in_three_d_light.webp` / `preview_two_d_in_three_d_dark.webp` | — |

### Home poster recapture — 08/12

The card ids above use hyphens; their `preview_*` drawable names use underscores. Both theme variants need a new capture for every marked card. Keep the whole subject in frame, including the Lighting dial and Contact Shadows' floor pool.

| Images | Subject and capture handoff |
|---|---|
| `home_scene_poster_*` (light and dark, 1080×1828) | **captured — 2026-12-23, emulator (1080×2400, 420 dpi)**, `phoenix_bird.glb`, APK of `05cea5bf98e` with `qa_mode` + `qa_clean_home_frame`. Cropped to the whole `home-scene-viewport` (it starts under the status bar), so the first live frame lands on the poster. The 136 px under the status bar are the backdrop below them, mirrored: the capture has the clock there. WebP q85. On a scene of another height, `HomeScenePoster` moves it so that the Phoenix stays where the live one is drawn: a capture on another window needs another `HOME_STILL_MODEL_OFFSET` |
| `drawable-land-nodpi/home_scene_poster_*` (light and dark, 2264×807) | **captured — 2026-12-23, emulator (2400×1080, 420 dpi)**, `phoenix_bird.glb`, APK of `0e73160432f` with `qa_mode` + `qa_clean_home_frame`, phone held sideways. The upright poster, cropped to a sideways window, showed a Phoenix eight times larger than the live one. Same crop as above; the 74 px under the status bar are the 40 px of backdrop below them, mirrored and stretched, so the wing tips are not repeated. WebP q85 |

## Image provenance and decisions

The source of truth is `DemoPreviews.previews`. `resourceFor(id, dark)` selects the subject's matching capture; `isCutout(id)` selects centered, whole-subject fitting. `backgroundFor(id)` gives transparent posters the host surface (a tinted surface for the white fan). Missing always returns null, before any decode or layout reservation.

- Model posters render the actual opening GLBs; provenance: `tools/demo-previews/README.md`, “Model thumbnails”.
- Rerun: `preview_ar_rerun_light.webp` and `preview_ar_rerun_dark.webp` are cropped to 520×640 from the original 800×640 captures, without the camera inset. The source scene is unchanged.
- Genuine captures retained with their theme pairs: Cosmos, Matter, Catch the flyers, Geometry, Panels, Draw in 3D, Performance test, Rolling balls, Photographic 3D, Rerun and Room model. Identical pixels in a pair are allowed when the scene itself does not change theme.
- Ask in AR remains Missing: capture its current camera answer and measured footprint without a sofa mesh. Pool uses the real emulator `pool_preview` captures, not a real-camera AR photo.
- `tools/prepare_demo_images.py` within this module reproducibly crops and removes only matching uniform backdrop pixels from the real Custom geometry/Lines & curves offline generator renders and Select objects golden. No AI, relighting or invented geometry. The output has alpha, lossless WebP encoding and a shared display margin. The Select objects crop contains all five shapes and no piece of the UI panel.
- Unused old generated preview resources remain in the repository for other workflows; the canonical table does not reference them. No image generation tool was used.

### Current replacement decisions after set A

| Changed demo(s) | Decision after comparing the old images, implementation and real sources |
|---|---|
| Model Viewer; Camera paths; Camera & object controls; Lighting | Recapture both themes with Gothic Statue, Mavic 3, Canon AT-1 and Chronograph Watch respectively; see the 08/12 markers above. |
| Model thumbnails; Animation | Recapture the current viewer grid starting with Gothic Statue. Phoenix/Plant animation subjects are unchanged. |
| AR depth of field | Keep the fan cutout and tinted theme surface. |
| Select objects | Keep the actual five-shape golden, now scene-only, instead of the old generated many-sphere composition or the cropped panel. |
| Custom geometry; Lines & curves | Use the actual generator renders with transparent background; the old light/dark pictures were AI relighting/recompositions. |
| Place a model; AR surfaces; image stabilization | Recapture Place a model with Air Jordan 1. AR surfaces now places Diffuse Transmission Plant; stabilization compares Air Jordan 1. Earlier car captures no longer represent these subjects. |
| Cloud anchor; geospatial anchors | Missing until a real hosted session / compatible outdoor device is available. |
| Contact shadows | Recapture the two Lanterns and wall clock in both themes, including the dark showroom floor and readable contact shadow. |
| Depth occlusion; people occlusion | Missing until a real capture demonstrates occlusion of Air Jordan 1. |
| All other Missing entries | Keep explicit Missing instead of unrelated/generated illustrations or an icon tile. |
| All unchanged real captures | Keep the original subject and restore its true light/dark pair. |

## User-visible changes by location

| Location | Result |
|---|---|
| 3D catalogue, search and Featured banners | Canonical first-model poster or real capture; a missing entry uses the full-width text-only variant, with no media node. Browse online models is navigation, not a registry demo; its globe tile is also replaced by the neutral row background (U20). |
| AR cards and Featured | Same canonical image via the existing DemoMediaCard; misleading generated-room imagery and missing-image glyphs disappear. |
| Explore “Try a sample” | Same six demo images via the shared DemoMediaCard; no separate artwork. |
| Home carousel | Every demo page, including Model Viewer, draws the canonical image. The existing live stage remains underneath the home header; scene behavior, controls and navigation are unchanged. Scrims remain over real pictures for text contrast. |
| What's new entry row and both sheets | Same canonical image. Product collages and the independent live butterfly thumbnail are removed; copy, matching, title, category and tap destination are unchanged. Missing entries have no media node and use theme surface/ink. The non-demo app-update empty state is unchanged. |
| Push notifications | Text and notification glyph only; no demo image to migrate. |
| Panels framed Geometry picture | Also reads Geometry's canonical image, instead of a direct drawable reference. |

## Floor replay captures — 2026-12-07

Source for five pairs: **Pixel 4a**, debug build `io.github.sceneview.demo.retour3d` (4.79.0-qa), ARCore replay of a new hand-held recording of a parquet floor (`ar-session-20261207-122832.mp4`, 32 s, no furniture seat in any frame), captured **2026-12-07**, without UI (Full screen where the demo has it) and cropped to **800 × 640**. The camera image is identical in both themes, as for the set A replays.

- **`ar-measure`:** first point tapped during the replay, second on its last frame; both endpoints and the 3 ft 5 in dimension in frame.
- **`ask-ar`:** the “How far is that wall?” suggestion; the handwritten answer and its arrow in the room. No sofa mesh.
- **`ar-orbital`, `ar-surfaces`, `ar-placement`:** recaptured because the 2026-12-04 pictures showed an office chair (wheel base, armrest) in the room. Same subjects: four butterflies; the detected-floor dots and reticle; the Car Concept on the floor.
- The replay still has no contact shadow under a placed model; Cloud Anchor and Camera stabilization use the generated cards below for that reason.

## AI-generated 3D cards (2026-12-12)

Eight 3D demos showed a flat procedural capture or a small cutout. Each card keeps the demo's real subject (same shapes, materials and idea) restaged as a studio hero shot in the app palette (`#1346D1`, `#7D9BFF`, ink `#1B1A17`, paper `#F2EFE8`). Light and dark use the same picture.

| Demo | Source | Subject |
|---|---|---|
| `debug-overlay` | generated 2026-12-12 | Grid of glossy spheres with a few wireframe bounds |
| `lines-paths` | generated 2026-12-12 | Glowing loop through eight control points, marker and dashed ground track (no longer a cutout) |
| `matter` | generated 2026-12-12 | Memory-foam block dented by a steel ball |
| `picking-collision` | captured 2026-12-26 | Atelier Totem ceramic-and-brass stacking sculpture with Cobalt arch popped forward and illuminated (real emulator light/dark capture replacing 2026-12-12 cubes/spheres) |
| `rolling-balls` | generated 2026-12-12 | Oak board with rubber, glass and steel balls |
| `spatial-answer` | generated 2026-12-12 | Desk with real-scale dimension lines and a ceramic vase |
| `spatial-audio` | generated 2026-12-12 | Emitter sphere on its orbit with sound-wave shells |
| `ask-ar` | generated 2026-12-12 | Living room with a handwritten answer floating above the floor |

## AI-generated AR cards (2026-12-12)

Twelve AR demos had no card, and six more showed a replay capture with an office chair in frame or a bare cutout, because a real capture needs a camera scene the Pixel 4a bench cannot replay: a face, a body, a passer-by, a hand, outdoors, a printed target. On 2026-12-12 the maintainer chose generated pictures over empty cards for them. Each one is a photoreal illustration of what the demo does, generated by the Codex image tool from the brief and prompts kept with the source PNGs (`demos-privees/sceneview-demo-2026-12/vignettes-ar/`, outside the repository), centre-cropped from 1536 × 1024 to 5:4 and saved at 800 × 640, WebP q82. Light and dark are the same pixels, as for the replayed AR cards. Shoes carry no brand mark; overlays and labels use the app palette (`#1346D1`, `#7D9BFF`, ink `#1B1A17`, paper `#F2EFE8`). Replace any of them with a real capture when one exists.

| Demo | Status | Subject |
|---|---|---|
| `ar-body-tracker` | generated 2026-12-12 | Person in a living room with a full pose skeleton: head, hands, limbs |
| `ar-cloud-anchor` | generated 2026-12-12 | Brass lantern on a wooden floor, cobalt anchor ring |
| `ar-depth-occlusion` | generated 2026-12-12 | Design lounge chair partly hidden by a table leg and a plant pot |
| `ar-depth-visualization` | generated 2026-12-12 | Living room under a turbo depth-map overlay |
| `ar-face` | generated 2026-12-12 | Front-camera selfie with a tracked face mesh |
| `ar-geospatial-anchors` | generated 2026-12-12 | Mint electric scooter on a rooftop terrace, cobalt pin and anchor chip |
| `ar-image` | generated 2026-12-12 | Cobalt butterflies rising from a printed picture |
| `ar-image-stabilization` | generated 2026-12-12 | White robot held steady: anchor ring, floor grid, ghosts of the corrected shake |
| `ar-ml-object-label` | generated 2026-12-12 | Cup, plant and laptop with ink labels and cobalt boxes |
| `ar-people-occlusion` | generated 2026-12-12 | A passer-by's legs hiding part of an orange armchair |
| `ar-scene-semantics` | generated 2026-12-12 | Street under a semantic segmentation overlay |
| `ar-xr` | generated 2026-12-12 | Open hand with a hand-tracking skeleton |
| `ar-placement` | generated 2026-12-12 | Sneaker pair on a bright floor with a cobalt placement ring (replaces the replay capture with an office chair) |
| `ar-plane-node` | generated 2026-12-26 (#3959) | Sunlit minimalist living room with oak floor dots, a luminous sky-blue baseboard perimeter and one grounded unbranded brass lantern, cobalt vertical wall dashes inside an amber wall outline, and white dots inside a teal tabletop outline |
| `ar-point-cloud` | generated 2026-12-12 | Feature points clinging to a living room |
| `ar-raw-depth-point-cloud` | generated 2026-12-12 | Room reconstructed as a coloured depth point cloud |
| `ar-rerun` | generated 2026-12-12 | Scanned room as a floating dollhouse with a camera path |
| `ar-depth-of-field` | generated 2026-12-12 | Bladeless fan sharp against a blurred room (no longer a cutout) |
| `point-and-ask` | generated 2026-12-12 (wired 2026-12-17, #5759) | Unbranded 1970s film camera (`DemoSubjects.pointAndAsk`) on a wooden table with cobalt tap dot and "Film camera, 1970s" pill |

## AI-generated second-wave & Model Viewer cards (2026-12-17, #5759 & #5758)

Ten light/dark pairs (`800 × 640`, WebP q82) generated image-to-image from the real references in `tools/demo-previews/refs/` using Gemini image generation (`GEMINI_API_KEY` was not configured for `gen.py`; raw files archived in `demos-privees/_5759-images/` outside the repository). Every subject stays faithful to what the demo actually loads.

| Demo | Status | Ref & subject |
|---|---|---|
| `cosmos` | generated 2026-12-17 (light & dark pair) | `cosmos_galaxy.webp` — Refined observatory view of the real procedural 60,000-star spiral galaxy (warm ivory core, icy silver-blue star arms, velvety obsidian space, no planet and no purple neon) |
| `ar-rerun` | generated 2026-12-17 (light & dark pair) | `ar_rerun_dollhouse.webp` — Floating scanned living-room dollhouse with cobalt orbit ring, sliced by a diagonal emerald scan wave revealing the triangulated wireframe mesh |
| `animation-physics` | generated 2026-12-17 (light & dark pair) | `phoenix_animation.webp` — Exact `phoenix_bird.glb` mid-wingbeat with two subtle translucent chronophotographic motion-echo trails |
| `camera-path` | generated 2026-12-23, recaptured 2026-12-30 (light & dark pair) | Unbranded folding quadcopter banking through a red-rock sandstone river gorge toward a luminous cobalt checkpoint gate and 3D flight spline above a turquoise river without stone arches (emulator capture `52731924780` at 0.75 s cropped 5:4 to 800 × 640 in daylight and dusk, matching the current Canyon Flight scene) |
| `matter` | generated 2026-12-17 (light & dark pair) | `matter_foam.webp` — Macro raking-light study of six satin charcoal lead shot pellets sinking into a pale warm-ivory cellular memory-foam block |
| `ar-face` | generated 2026-12-17 (light & dark pair) | `ar_face_mesh.webp` — Preserves the exact generic synthetic face already merged on `main` (PR #5753, `4b0a1ecd`, 2026-12-12 Codex synthetic generation — no real person photographed), upgraded with a sculpted translucent emerald-jade filigree AR mask and tracked 3D mesh; promoted to full-width spotlight at the top of Featured / AR |
| `contact-shadow-preview` | generated 2026-12-26 (light & dark pair) | Native 5:4 studio renders strictly anchored on real `preview.yml` Filament+Compose captures of twin unbranded `polyhaven_antique_ceramic_vase.glb` vessels on a seamless `ShowroomStage` cyclorama (left anchored by a velvety ring-free `ContactShadowFootprint`, right 100% unshadowed with SSAO disabled) |
| `custom-geometry` | generated 2026-12-17 (light & dark pair) | `torus_knot.webp` — Exact faceted `(2, 3)` `TorusKnot.vertices()` ribbon in brushed cobalt-blue anodized aluminum on a clean studio floor (no longer a cutout) |
| `model-thumbnails` | generated 2026-12-17 (light & dark pair) | `model_thumbnails_grid.webp` — Floating 2×2 perspective swatch grid of the four real unbranded models (watch without dial text, sunglasses, blue sneaker, terracotta potted plant), zero text labels |
| `model-viewer` | generated 2026-12-17 (light & dark pair, #5758) | `gothic_statue.webp` — Full-body Poly Haven CC0 Gothic Statue (crown to bare foot and sculpted stone base, with floor margin) framed in front of a translucent frosted emerald-green glass panel carrying the exact three-face separated SceneView cube logo from `branding/logo.svg` |

`product-page` (`preview_product_page_{light,dark}.webp`, 2026-12-23) is **not generated**: each card is a plain crop of the stage of the real Product Page screen in that theme (emulator, APK of `0e73160432f`), without the top bar, the "Scroll to spin" hint or the text. It replaces the tilted Pixel 4a collage of 2026-12-17 (#5759), whose screen no longer exists.

## Missing images — real-phone capture handoff

All 47 registered demos now carry a canonical image (`0 explicit Missing entries`). Automated tests cover the text-only `Missing` UI state using a synthetic fixture (`synthetic-missing-demo`) in `MissingDemoMediaTest`, `DemoPreviewsTest` and `DemoCardSurfaceTest`.

## Remaining sofa references — set A audit

The obsolete Surfaces variable, strings and KDoc now say car. The unreferenced `demo_model_desc_velvet_sofa` resource was removed; Camera path's XML comment and subject KDoc, CameraRig's former three-piece-stage comments, the legacy fallback registry comment and AskProps' furniture-mesh claim were corrected. The following references remain deliberately:

| Area / files (relative to `src/main/`) | Meaning and assessment |
|---|---|
| `res/values/strings_demo_ar_rerun.xml`; `java/io/github/sceneview/demo/demos/QaReplayTapNames.kt`, `QaRecognizedLabels.kt`; `demos/internal/semantic/{SceneLabel,SceneInventory,SceneRecognitionAndroid}.kt` | Real-room sofa recognition, labels and replay QA: valid; retain. |
| `res/values/strings_demo_ask_ar.xml`, `strings_whats_new_visual.xml`; `DemoPreviews.kt`; `demos/AskInArDemo.kt`, `AskProps.kt`; `demos/internal/{AskAnswers,AskDrawing}.kt` | “Will a 2 m sofa fit here?” question, dimensions, measured footprint and the explicit `PropKind.Sofa -> Unit` (no furniture mesh): retain. |
| `res/values/strings_hd_pack.xml`; `hdpack/HdPackManifest.kt`; `common/CatalogueProduct.kt` | HD sofa catalogue identities and dimensions, independent of the approved demo opening subjects: retain. |
| `res/values/strings_demo_ar_collaborative.xml`; `demos/ARCollaborativeDemo.kt` | Collaborative legacy resource/key names; old `sofa`/`armchair`/`lamp`/`stool` keys map to Car for compatibility. `sofaKey` is an existing peer-node key variable: retain as requested. |
| `ui/viewer/{ShowroomStage,ViewerBackdrop}.kt`; `common/DemoEnvironment.kt`; `demos/internal/{CameraRig,room/WallLines,PlaneBake,ScanGround,ObjectStay,ReplayTap,ScanObject,LiveCoverageGround,PlaneOcclusion,WallRules,model/PhotoTexturing,model/ModelAssembly}.kt` | Generic material, lighting, real-room geometry and scanning examples: valid references to real furniture, not a retired showcase model; retain. |
| `demos/internal/RerunSyntheticRoom.kt` | Procedural sofa geometry in a synthetic room fixture: still exists; retain. |
| Tests and historical documentation / asset licences | Recognition and fit fixtures, banned-path checks, HD names and historical records: retain; they do not select an obsolete opening model. |

Abbreviated Java/Kotlin paths in the table are relative to `java/io/github/sceneview/demo/`. `SampleAssets.kt` still has legacy non-sofa fallback paths already tracked by `ForbiddenDemoModelsTest.PENDING`; this change only corrects its false picker comment and leaves that separate migration in place.

## Set A verification — this session

- Direct Java/JUnit: `DemoImagePolicyTest: 12 tests, 0 failures` (includes capture-pair and inventory/handoff checks).
- Direct Kotlin compiler + JUnit using `~/.gradle-codex` jars: `OK (19 tests)` for `ForbiddenDemoModelsTest`, `ARSurfacesSessionContractTest` and `SurfaceShowcaseTest`.
- Kotlin PSI syntax with the cached 2.2.21 parser: `8 files, 0 parse errors (not type checking)`; the 2.4.21 standalone PSI bootstrap was unavailable.
- XML parsing: `3 files, 0 errors`.
- Supplied WebP headers and SHA-256 fingerprints: `20 unchanged`, all `800 x 640`; `8 distinct 3D pairs`, `2 identical AR camera pairs`.
- Compose/Robolectric tests (`DemoPreviewsTest`, `MissingDemoMediaTest`), Android compilation and rendered catalogue review await CI; no Gradle or device command was run.
- Device actions: none on Pixel 4a, Pixel 9 or emulator-5554; no package install, uninstall, launch, start or stop.
- No Git writes; the parent must commit on `codex/coherence-demo-cartes`, push and create the PR, then rename `changelog.d/0000-demo-set-a-cards.md`.

## Historical migration files and validation handoff (#5441)

- `DemoPreviews.kt`: theme-aware table, cutout fitting and shared card background roles.
- `ui/home/HomeListRow.kt`: nullable media variants for catalogue, Featured, Browse and What's new entry; cutouts do not sample an opaque black edge.
- `ui/home/DemoMediaCard.kt`: AR/Explore text-only variant, inline badges, matching peer height when needed, no cutout blur overlay.
- `ui/home/HomeFeatured.kt`: one rounded shape for every page, theme-aware media and text-only pages, caption below cutouts.
- `whatsnew/WhatsNewFeatureCard.kt`: media omitted for Missing; poster and caption separate for whole-subject framing and theme contrast. Existing copy, matching and destinations unchanged.
- Three `demo_image_*` resources plus `tools/prepare_demo_images.py`: reproducible real-source cutouts.
- `DemoImagePolicyTest.java`, `DemoPreviewsTest.kt`, `ui/home/MissingDemoMediaTest.kt`: updated source guard and Compose/painter regressions.
- This inventory and `changelog.d/5441-demo-images.md`.

Verification in this correction session:

- Read the complete blind review; visually inspected all 48 before/after screenshots in four contact sheets, plus the real source images and derived cutouts. These are inspection artifacts, not new APK proof.
- Disk: `df -g /` reported **8 GiB available**. **No Gradle command** or Android compilation was attempted.
- Kotlin PSI syntax-only check: **`Kotlin PSI syntax: 7 files, 0 parse errors (not type checking)`**. This does not substitute for compilation.
- Direct Java/JUnit source execution: **`DemoImagePolicyTest: 5 tests, 0 failures`**.
- Isolated mutations: **missing registry entry**, **direct surface drawable**, **reserved media spacer**, **different subject in theme variant** were all rejected.
- **40 canonical drawable files decoded; every cutout source has alpha**. Registry count: **46 entries, 29 Image, 17 Missing**.
- `git diff --check -- samples/android-demo changelog.d`: exit 0, no output.
- `node website-static/tools/check-coherence.mjs`: **`Website coherence OK (40 public pages, 39 stylesheets).`** This checks the repository's website rules; it does not validate Android rendering.
- Pending for parent/CI: Kotlin/Compose compilation, the updated Robolectric tests, a rebuilt APK, new light/dark captures of every changed surface, and blind visual review. The previous captures show the rejected APK, not these corrections.

Device actions: **none**. No install, uninstall, launch, start or stop on Pixel 4a, Pixel 9, emulator-5554 or any package. No push; the parent script pushes the commit and updates PR #5441.

Commit attempt: staging and committing failed with `fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-coherence-demo-images/index.lock': Operation not permitted`. No changes were staged or committed. This session cannot request escalation. The parent must commit these corrections on the existing branch before its push/PR update step:

```sh
git add -- samples/android-demo changelog.d/coherence-demo-images.md changelog.d/5441-demo-images.md
git -c user.email=thomas.gorisse@gmail.com commit -m "Fix demo image framing, theme variants and text-only cards"
```

A complete binary patch (including the three new files) is also saved at `/private/tmp/sceneview-5441-corrections.patch` as a backup. Apply it only to an unmodified copy of the previous agent commit (`ae59b69e1dd`); the current worktree already contains all its changes.

## Model set A replacement capture inventory

See [MODEL_SET_A_REVIEW.md](MODEL_SET_A_REVIEW.md) for the screen mapping, each obsolete image, loader limits and the complete light/dark capture checklist. No replacement images have been fabricated.

## Park scene availability

The Models sheet offers Park in every build through the public Sketchfab proxy;
its sole preview is `model_picker_park_streamed.webp`. The app needs no Sketchfab
API token. The `multi-model` alias and explicit viewer tab 1 open Multi; a normal
catalogue launch opens Single. Existing bundled `SampleAssets` remain the fallback
when streaming fails, including offline or rate-limited requests.

The preview represents the streamed scene. Check the asset-source indicator when
capturing Park: a proxy failure can still produce a fully rendered bundled scene
with different models. See `tools/sketchfab-proxy/README.md` for deployment and
`tools/demo-previews/README.md` for the historical capture inventory.

# SceneViewSwift recipes — pointers to verified demos

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

**Do not improvise.** Every pattern below has a matching SwiftUI demo file in
`samples/ios-demo/SceneViewDemo/Views/Demos/`. Read that file before writing
code — the demo is the authoritative recipe.

## 1. Model viewer (3D, USDZ/GLB)
[`ModelViewerDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ModelViewerDemo.swift)
— `ModelNode.load(...)` in `.task { }`, stored in `@State`, added to the
`SceneView` root.

## 2. All built-in shapes
[`AllShapesDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/AllShapesDemo.swift)
— `GeometryNode.cube / .sphere / .cylinder / .plane / .cone / .torus / .capsule`.

## 3. Camera controls (orbit / pan / native Apple modes)
[`CameraControlsDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/CameraControlsDemo.swift)
— `.cameraControls(.orbit)` modifier; native Apple modes (`.none`, `.tilt`, `.dolly`) available on iOS 18+ via `realityViewCameraControls(_:)`, unavailable on visionOS.

## 4. Auto-rotate turntable
[`MultiModelDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/MultiModelDemo.swift)
— `.autoRotate(speed:)` modifier.

## 5. Light types
[`LightTypesDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/LightTypesDemo.swift)
— `LightNode.directional / .point / .spot`.

## 6. Studio light rig
[`LightTypesDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/LightTypesDemo.swift) (Studio rig)
— key, fill and rim `LightNode`s with live angle, intensity and colour.

## 7. Materials (PBR)
[`MaterialsDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/MaterialsDemo.swift)
— `material: .pbr(color:metallic:roughness:)` / `.textured(...)` on geometry.

## 8. Animation
[`AnimationDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/AnimationDemo.swift)
— `model.playAllAnimations()` / `playAnimation(at:)`.

## 9. Multi-model scene
[`MultiModelDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/MultiModelDemo.swift)
— several `ModelNode`s in one `SceneView`.

## 10. 3D text
[`TextDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/TextDemo.swift)
— `TextNode(text:fontSize:color:depth:)`.

## 11. Billboard
[`BillboardDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/BillboardDemo.swift)
— `BillboardNode` always faces the camera.

## 12. Lines and paths
[`LinesPathsDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/LinesPathsDemo.swift)
— `TubeNode`: solid tubes through `SIMD3<Float>` points, rebuilt in place.

## 13. Custom mesh
[`CustomMeshDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/CustomMeshDemo.swift)
— `MeshNode.fromVertices(positions:normals:uvs:…)`, rebuilt live.

## 14. Physics
[`ArDepthColliderScene.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/Scenes/ArDepthColliderScene.swift)
— `PhysicsNode.dynamic / .static`.
[`RollingBallsDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/RollingBallsDemo.swift)
and [`DoublePendulumDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/DoublePendulumDemo.swift)
— a fixed-step simulation that moves plain entities every frame, for a result that is identical on Android.

## 15. Dynamic sky
[`LightTypesDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/LightTypesDemo.swift) (Sun rig)
— `DynamicSkyNode`: the hour drives the sun's colour and angle.

## 16. Image plane
[`ImagePlaneDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ImagePlaneDemo.swift)
— `ImageNode.load("img.png")`.

## AR recipes (iOS only)

## 17. AR tap-to-place
[`ARPlacementDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARPlacementDemo.swift)
— `ARSceneView(planeDetection:onTapOnPlane:)` + `AnchorNode.world(position:)`.

## 18. AR instant placement
[`ARPlacementController.swift`](https://github.com/sceneview/sceneview/blob/main/SceneViewSwift/Sources/SceneViewSwift/ARPlacementController.swift)
— estimated-plane raycasts for immediate placement.

## 19. AR lighting
[`ARLightingDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARLightingDemo.swift)
— `.mainLight(_:)` / `.fillLight(_:)` on `ARSceneView`.

## 20. AR recorder (record-only)
[`DemoScreenRecording.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Components/DemoScreenRecording.swift)
(the Record action of every demo's sheet) — `ARRecorder` via ReplayKit. `startRecording()` / `stopRecording()`,
`ARRecorder.saveToPhotoLibrary(_:)`. No deterministic playback on iOS.

## 21. AR debugging (Rerun)
[`RerunLiveCaptureView.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/Rerun/RerunLiveCaptureView.swift)
— record AR frame data via `ARSceneView.onFrame`, replay it in 3D and export
it to `.rrd` ([`RerunShowcaseDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/Rerun/RerunShowcaseDemo.swift)).

## 22. Collision & hit testing
[`CollisionHitTestDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/CollisionHitTestDemo.swift)
— `.onEntityTapped { entity in }`, highlight on tap.

## 23. Gesture editing
[`GestureEditingDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/GestureEditingDemo.swift)
— drag, scale, and rotate entities with multi-touch gestures.

## 24. Shape extrude
[`ShapeExtrudeDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ShapeExtrudeDemo.swift)
— `ShapeNode` — extrude a 2D path into a 3D solid.

## 25. Reflection probes
[`ReflectionProbeNode.swift`](https://github.com/sceneview/sceneview/blob/main/SceneViewSwift/Sources/SceneViewSwift/Nodes/ReflectionProbeNode.swift)
— `ReflectionProbeNode.box / .sphere` — local cubemap reflections.

## 26. Occlusion material
[`OcclusionMaterialDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/OcclusionMaterialDemo.swift)
— an invisible occluder plane hides entities behind virtual geometry.

## 27. Material presets
[`MaterialsDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/MaterialsDemo.swift)
— swap `PhysicallyBasedMaterial` presets at runtime — no geometry rebuild.

## 28. Debug overlay (live FPS)
[`DebugOverlayDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/DebugOverlayDemo.swift)
— a frame counter of its own + sphere stress test.

## AR recipes (continued)

## 29. AR image tracking
[`ARImageTrackingDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARImageTrackingDemo.swift)
— `ARSceneView(imageTrackingDatabase:onImageDetected:)` — track printed reference images.

## 30. Augmented Faces
[`ARAugmentedFacesDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARAugmentedFacesDemo.swift)
— `ARSceneView(faceTracking: true)` — front-camera face tracking.

## 31. AR depth occlusion
[`ARDepthOcclusionDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARDepthOcclusionDemo.swift)
— LiDAR depth occlusion (A14+ devices).

## 32. AR people occlusion
[`ARPeopleOcclusionDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARPeopleOcclusionDemo.swift)
— `ARConfiguration.FrameSemantics.personSegmentationWithDepth` — hide AR content behind real people.

## 33. AR body tracker
[`ARBodyTrackerDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARBodyTrackerDemo.swift)
— `ARBodyTrackingConfiguration` — full-body skeleton tracking.

## 34. AR scene mesh
[`ARSceneMeshDemo.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Views/Demos/ARSceneMeshDemo.swift)
— LiDAR scene reconstruction mesh (`SceneReconstructionNode`).

## 35. Multi-source Explore tab (demo-app pattern)
[`ModelSource.swift`](https://github.com/sceneview/sceneview/blob/main/samples/ios-demo/SceneViewDemo/Services/ModelSource.swift)
— source-agnostic catalog protocol behind the demo's Explore tab
(Sketchfab | Icosa Gallery | Poly Haven), mirroring the Android `ModelSource`
port (#2685 → #2700): bounded streaming JSON reads, per-feed resilience,
persisted source selection (`GallerySourcesRegistry`). The demo downloads
USDZ from Sketchfab and USD from Poly Haven. It hides Icosa because that
catalog's download method throws `renderNotSupported`.

## Cross-platform parity

Android (`sceneview` skill) and Web (`sceneview-web` skill) expose the same
node concepts but with platform-idiomatic shapes. **Don't copy-paste between
platforms.** The Android↔Apple mapping table is in
[`cheatsheet-ios.md` at the last release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md).

<!-- category: Added -->
- **Demo app: In-app Jetpack Compose recipe sheet.** Demos backed by a SceneView recipe now offer a one-tap code sheet with syntax-highlighted Jetpack Compose code, Gradle dependency copy, AI coding prompt copy, and direct links to the recipe docs on `sceneview.dev`.

<!-- category: Changed -->
- **Demo app: Live animated Home showcase, canyon drone cards, and rail polish.** Home now launches directly into a live, gently orbiting animated Phoenix (`phoenix_bird.glb`) with matching light/dark showroom posters, a real-time `Live 3D` telemetry badge, a one-tap `Code` recipe pill and `SceneView { ModelNode(phoenix) }` lockup, active dock controls (`Animate`/`Spin`, and `Surprise` on non-AR devices), and a streamlined rail leading with the red-rock canyon FPV drone chase (with doubled gate ring resolution, `GATE_POINTS = 96`).

<!-- category: Fixed -->
- **Demo app: Samples ↔ About transitions and launch extras ([#5810](https://github.com/sceneview/sceneview/issues/5810)).** Added an opaque surface backdrop behind non-Home tabs so the parked Home scene never shows through mid-transition, and ensured one-shot launch extras (`cameraDistance`, `arPendingPlaybackFile`, `qaMode`) are not re-applied on activity recreation or Recents relaunch.
- **Demo app: Product page AR availability.** Disabled "See it in your room" with an explanation on devices where ARCore reports AR as unsupported.

<!-- category: Performance -->
- **Demo app: Narrow Home palette-switch recomposition ([#5867](https://github.com/sceneview/sceneview/issues/5867)).** Scoped `HomeStudioTheme` chrome updates to the rail, navigation bar, and Home overlay controls so light/dark switches no longer recompose `HomeScene`, `ModelViewerDemo`, or hidden tabs.

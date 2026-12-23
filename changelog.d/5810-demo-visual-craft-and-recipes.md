<!-- category: Added -->
- **Demo app: In-app Jetpack Compose recipe sheet.** Demos backed by a SceneView recipe now offer a one-tap code sheet with syntax-highlighted Jetpack Compose code, Gradle dependency copy, AI coding prompt copy, and direct links to the recipe docs on `sceneview.dev`. In a demo with several modes, the sheet shows the recipe of the scene on screen, and a mode without a recipe links its source file instead.

<!-- category: Changed -->
- **Demo app: Live animated Home showcase, canyon drone cards, and rail polish.** Home now launches directly into a live, gently orbiting animated Phoenix (`phoenix_bird.glb`) with matching light/dark showroom posters, a real-time `Live 3D` telemetry badge, a one-tap `Code` recipe pill and `SceneView { ModelNode(phoenix) }` lockup, active dock controls (`Animate`/`Spin`, and `Surprise` on non-AR devices), and a streamlined rail leading with the red-rock canyon FPV drone chase (with doubled gate ring resolution, `GATE_POINTS = 96`).
- **Demo app: Home and the product page read better.** One pill opens the code on Home. The code sheet shows the whole Gradle line, and long lines fade where they scroll on. The product page opens on the sneaker's front three quarters, larger.

<!-- category: Fixed -->
- **Demo app: The Home scene no longer shows through between Samples and About ([#5810](https://github.com/sceneview/sceneview/issues/5810)).** Every other tab now has an opaque ground.
- **Android demo activity: one-shot launch extras stay one-shot.** Ensured one-shot launch extras (`cameraDistance`, `arPendingPlaybackFile`, `qaMode`) are not re-applied on activity recreation or Recents relaunch.
- **`CinematicHero` follows a new `contentRadius` or `profile` when its turntable stands still.** With system animations off, the camera kept the distance it had before the model loaded, so the model stayed too small or too large until the first scroll.
- **Demo app: Product page AR availability.** Disabled "See it in your room" with an explanation on devices where ARCore reports AR as unsupported.

<!-- category: Performance -->
- **Demo app: Home does less work on a light or dark switch, and at rest ([#5867](https://github.com/sceneview/sceneview/issues/5867)).** Only the rail, the navigation bar and the controls follow the new palette, and the turning model no longer refreshes the screen around it.

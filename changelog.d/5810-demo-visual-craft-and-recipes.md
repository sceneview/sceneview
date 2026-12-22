<!-- category: Added -->
- **Demo app: In-app Jetpack Compose recipe sheet.** Demos backed by a SceneView recipe now offer a one-tap code sheet with syntax-highlighted Jetpack Compose code, Gradle dependency copy, AI coding prompt copy, and direct links to the recipe docs on `sceneview.dev`.

<!-- category: Changed -->
- **Demo app: Canyon drone preview cards, smoother FPV gates, and Home rail polish.** Updated the Camera paths light and dark cards to match the red-rock river gorge drone chase, doubled FPV gate ring resolution (`GATE_POINTS = 96`), added Camera paths to the Home rail, refined rail card framing, and aligned discovery previews with the active Compose theme.

<!-- category: Fixed -->
- **Demo app: Samples ↔ About transitions and launch extras ([#5810](https://github.com/sceneview/sceneview/issues/5810)).** Added an opaque surface backdrop behind non-Home tabs so the parked Home scene never shows through mid-transition, and ensured one-shot launch extras (`cameraDistance`, `arPendingPlaybackFile`, `qaMode`) are not re-applied on activity recreation or Recents relaunch.
- **Demo app: Product page AR availability.** Disabled "See it in your room" with an explanation on devices where ARCore reports AR as unsupported.

<!-- category: Performance -->
- **Demo app: Narrow Home palette-switch recomposition ([#5867](https://github.com/sceneview/sceneview/issues/5867)).** Scoped `HomeStudioTheme` chrome updates to the rail, navigation bar, and Home overlay controls so light/dark switches no longer recompose `HomeScene`, `ModelViewerDemo`, or hidden tabs.

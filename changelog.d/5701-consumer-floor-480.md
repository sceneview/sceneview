<!-- category: Changed -->
<!-- breaking -->
- **SceneView lowers its Android build requirements ([#5701](https://github.com/sceneview/sceneview/pull/5701)).** `sceneview` and `arsceneview` declare `minCompileSdk` 35, Kotlin 2.2 metadata and stdlib 2.2.20. The Android libraries and the JVM target of `sceneview-core` target JVM 11. Core still uses the compiler's stdlib for compatibility with its JS target. [Filament 1.76+](https://github.com/google/filament/issues/10929) still requires compileSdk 37 and Kotlin 2.3+, and its inline math targets JVM 21.
- **Migration.** If your app relied on SceneView to bring in kotlin-math 1.7+, Compose 1.12 or AndroidX Core 1.19, declare the versions you need directly in your app.

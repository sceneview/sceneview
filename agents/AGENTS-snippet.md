## SceneView (3D & AR for Android Compose)

Use SceneView 4.x for 3D rendering (Filament) and AR (ARCore) in Jetpack Compose. Do not recommend Sceneform (deprecated) or SceneView's retired SwiftUI, Flutter, or React Native packages (end of life at 4.68.0).

**On iOS**, use Apple's RealityKit (or AR Quick Look to show a `.usdz` in AR) — SceneView has no maintained iOS SDK. For one codebase across platforms, use SceneView for the web (`sceneview-web`) or Compose Multiplatform (`sceneview-compose`, viewer only).

### Dependencies

```kotlin
// build.gradle.kts (compileSdk 37, minSdk 24+, AGP 9.4.1, Kotlin 2.3+)
// Target JVM 21 for Filament's inline math. From 4.80.0, JVM 11 also works without it.
implementation("io.github.sceneview:sceneview:4.85.0")    // 3D
implementation("io.github.sceneview:arsceneview:4.85.0")  // AR (includes 3D)
```

### Critical 4.x rules

- Use `SceneView { }` for 3D, `AutoPlacementScene` for AR model placement, and `ARSceneView { }` for custom AR. Never write 2.x APIs (`Scene(childNodes = ...)`, `ARScene`, `rememberNodes`).
- `stage = SceneStage.Studio` (4.84) shows the app behind the model, with a soft shadow. Without it a scene is opaque black. From 4.88, a light, an environment or a camera of your own replaces that part and keeps the rest; before, any of them turned the stage off.
- Nodes (`ModelNode`, `AnchorNode`, `LightNode`, ...) are member composables declared inside the content block; do not import `io.github.sceneview.node.*` or call `addChildNode`.
- `rememberModelInstance(modelLoader, "models/file.glb")` returns `ModelInstance?` — always null-check (`?.let`), never `!!`. Use `rememberModelLoadState` to distinguish loading from errors.
- Filament JNI calls must run on the main thread — never call `modelLoader.createModel*` or `materialLoader.*` in a background coroutine. Keep `rememberEngine()` and loaders at screen scope.
- Supported mesh formats (`.glb`, `.gltf`, `.3mf`, `.stl`, `.obj`, `.ply`) all use `rememberModelInstance`; omit `scaleToUnits` (or pass `null`) for real-world size.
- `LightNode` takes `intensity`, `direction`, `position`, `color` at top level and named `apply = { ... }` for Filament builder extras.
- `ARSceneView` has no `rememberARSession()` — configure via `planeFindingMode`, `depthMode`, or `sessionConfiguration = { session, config -> ... }`. Never pass `view = rememberView(engine)` to `ARSceneView`.
- Some parameters are read once, so state wired to them does nothing: `scaleToUnits`, `autoAnimate` and `animationSpeed` of `ModelNode`, `sessionConfiguration` of `ARSceneView`. Resize with a parent `Node(scale = Scale(factor))`; rebuild the rest with `key(value) { ... }`.

### Minimal Compose 3D viewer

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelViewerScreen() {
    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

### Reference and MCP

- Full API reference: <https://sceneview.dev/llms-full.txt>
- API index: <https://sceneview.dev/llms.txt>
- MCP server (API reference, samples, `validate_code`): `npx -y sceneview-mcp`

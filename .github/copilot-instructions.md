# SceneView: rules for GitHub Copilot

SceneView is an open-source (Apache 2.0) 3D and AR SDK.

| Target | Artifact | State |
|---|---|---|
| Android 3D, Jetpack Compose on Filament | `io.github.sceneview:sceneview:4.82.1` | stable |
| Android AR, on ARCore, includes the 3D module | `io.github.sceneview:arsceneview:4.82.1` | stable |
| Web, Filament.js | `sceneview-web` on npm | alpha |
| Compose Multiplatform viewer, Android and desktop | `io.github.sceneview:sceneview-compose:4.82.1` | alpha |
| iOS, macOS and visionOS (SceneViewSwift), Flutter, React Native | 4.68.0 | end of life, no new release |

An existing Apple app keeps the last release: `https://github.com/sceneview/sceneview.git`, `exact: "4.68.0"`.

SceneView has no scene editor, no physics authoring and no animation state machine: a game needs an
engine. To show one model without any UI of your own, Android's Scene Viewer or `<model-viewer>` on
the web is enough. For custom render passes, use Filament itself.

## Rules of the Android API

1. `SceneView { }` is for 3D, `AutoPlacementScene { }` for AR placement, `ARSceneView { }` for custom AR.
   `Scene`, `ARScene`, `rememberNodes` and `childNodes` belong to 2.x and 3.x.
2. Nodes are composables of the content block. They need no import.
3. `rememberModelInstance(modelLoader, path)` returns `null` while the model loads, and if it fails.
   `rememberModelLoadState` tells the two apart.
4. Filament calls run on the main thread. `rememberModelInstance` takes care of it;
   `modelLoader.createModel*` and `materialLoader.*` in a background coroutine crash.
5. `apply = { … }` is a named parameter. The trailing block of a node declares its children.
6. `scaleToUnits`, `autoAnimate` and `animationSpeed` of `ModelNode` are read once, when the node is
   created. To resize, change the scale of a parent: `Node(scale = Scale(factor)) { … }`.
7. `SceneView` stops drawing when nothing moves. After a value written by hand in a material or an
   animator, call `node.requestRender()`.
8. Wrap an anchor that can change in a key: `key(anchor) { AnchorNode(anchor = anchor) { … } }`.

## 3D

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelViewerScreen() {
    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

The model is hosted on sceneview.dev (CC0). A file of the app goes in `src/main/assets/models/`,
with the path `"models/<name>.glb"`.

## AR

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```

## Reference

- API of this checkout, with every signature: `llms.txt`. On the web: https://sceneview.dev/llms-full.txt
- MCP server, with the API and a code validator: `npx -y sceneview-mcp`
- To change SceneView itself: `AGENTS.md`

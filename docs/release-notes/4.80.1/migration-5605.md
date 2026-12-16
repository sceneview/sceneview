### AR plane marks, depth and shadows (#5605)

On Android, discovery marks keep their size in meters and stay inside tracked plane polygons. The renderer removes paused and subsumed planes immediately. The marks have no dark border, surface fill or built-in shadow receiver.

**Depth and hit tests.** With no `depthMode` or `sessionConfiguration`, `ARSceneView` and the deprecated `ARScene` alias request `AUTOMATIC` depth on supported devices while marks are enabled. Hiding them with `planeRenderer = false` or `SceneUnderstanding.planeVisualization = false` releases the implicit request. Depth adds compute and battery cost, and switching modes can briefly interrupt tracking. Explicit depth stays configured across visibility changes.

- To keep the previous depth-free session with visible marks, pass `planeDepthOcclusion = false`. To keep explicit depth for other features while skipping the marks’ depth test, pass that flag alongside your usual `depthMode`.
- ARCore exposes depth to the whole session. Raw `frame.hitTest(x, y)` results can now include `DepthPoint`. If you place only on planes, select a tracked plane inside its polygon. The default drag handler ignores implicit depth hits.
- A `sessionConfiguration` callback receives the typed mode or `DISABLED`. Even if your callback only changes another option, explicitly request depth there or via `depthMode` to hide marks behind real objects.
- Implicit depth never supplies model occlusion, including with `SceneUnderstanding()`, `SceneUnderstanding.Full` or a camera stream whose occlusion flag is already on. To hide models behind real objects, enable both settings.

```kotlin
ARSceneView(
    depthMode = Config.DepthMode.AUTOMATIC,
    sceneUnderstanding = SceneUnderstanding(occlusion = true),
) { /* Model nodes */ }
```

`PlacementScene` and surface `AutoPlacementScene` follow the visible guide by default. Wall placement still requests depth for wall hit tests. In `PlacementScene`, set `config.depthMode = Config.DepthMode.DISABLED` in `sessionConfiguration` to keep depth off.

**Shadows.** In a plain `ARSceneView`, restore light-driven shadows with one `ShadowReceiverPlane` per detected plane and a shadow-casting directional light. The receiver can stay mounted when discovery marks fade.

```kotlin
var arSession by remember { mutableStateOf<Session?>(null) }
ARSceneView(onSessionCreated = { arSession = it }) {
    val planes by rememberDetectedPlanes(session = arSession)
    planes.forEach { plane ->
        key(plane) { ShadowReceiverPlane(plane = plane) }
    }
    // Place your shadow-casting models here.
}
```

Import `com.google.ar.core.Session` and `io.github.sceneview.ar.arcore.rememberDetectedPlanes`. Both placement scenes already supply receivers with `groundShadows = true`. Adding a second one can double-darken the shadow. To restore the separate soft pool under floor or tabletop models, set `showsContactShadow = true` on the `AutoPlacementState` passed to `AutoPlacementModel`.

**Placement guides.** By default the marks fade after placement and return during dragging. In `PlacementScene`, `fadePlaneOnFirstPlacement = false` keeps them visible without interrupting shadows. The center reticle hides within 15 cm of a visible `AnchorNode` after placement and returns when aimed elsewhere. The distance follows the anchor node, so a custom model offset can shift the visible object. Set `showReticle = false` for a custom cursor.

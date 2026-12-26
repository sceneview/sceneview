---
# Generated from samples/recipes/ar-plane-node.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-plane-node.md
title: "AR Plane Node & Room Surfaces"
description: "Detect floors, tables, and walls with live growing boundaries and a 3D model anchored onto them. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# AR Plane Node & Room Surfaces

Detect floors, tables, and walls with live growing boundaries and a 3D model anchored onto them.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Room surfaces](https://sceneview.dev/open/?demo=ar-plane-node) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose with ARSceneView and PlaneNode that detects horizontal and vertical surfaces, traces each plane's growing polygon with distinct floor vs wall colors, and anchors a 3D model with a size label onto the detected floor.

## Android (Kotlin + Jetpack Compose)

The lantern (`Lantern.glb`, Khronos Group, CC0) loads from the SceneView CDN.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.math.Position
import io.github.sceneview.math.Position2
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import java.util.Locale

@Composable
fun RoomSurfacesAR() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val lantern = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Lantern.glb")
    val floorTint = remember(materialLoader) { materialLoader.createUnlitColorInstance(Color(0x2B4F8CF6)) }
    val wallTint = remember(materialLoader) { materialLoader.createUnlitColorInstance(Color(0x2BFF8C42)) }

    var arSession by remember { mutableStateOf<Session?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val planes by rememberDetectedPlanes(session = arSession, onUpdated = { revision++ })
    val floorHost = planes.firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraNode = cameraNode,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        planeRenderer = true,
        depthMode = Config.DepthMode.AUTOMATIC,
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
        onSessionCreated = { arSession = it },
    ) {
        planes.forEach { plane ->
            val isWall = plane.type == Plane.Type.VERTICAL
            key(plane) {
                PlaneNode(plane = plane) {
                    val footprint = remember(plane, revision) {
                        val buf = plane.polygon
                        List(buf.limit() / 2) { i -> Position2(buf.get(i * 2), buf.get(i * 2 + 1)) }
                    }
                    if (footprint.size >= 3) {
                        ShapeNode(
                            polygonPath = footprint,
                            materialInstance = if (isWall) wallTint else floorTint,
                            rotation = Rotation(x = 90f),
                            position = Position(y = 0.002f),
                        )
                    }
                    if (plane == floorHost && lantern != null) {
                        ModelNode(modelInstance = lantern, scaleToUnits = 0.45f, centerOrigin = Position(y = -1f))
                        TextNode(
                            text = String.format(Locale.US, "Floor · %.1f × %.1f m", plane.extentX, plane.extentZ),
                            position = Position(y = 0.54f),
                            cameraPositionProvider = { cameraNode.worldPosition },
                        )
                    }
                }
            }
        }
    }
}
```

## Key concepts

| Concept | Android |
|---|---|
| Live plane list | `rememberDetectedPlanes(session, onUpdated = { ... })` |
| Plane-following node | `PlaneNode(plane = plane) { ... }` |
| Surface marks & depth | `planeRenderer = true`, `Config.DepthMode.AUTOMATIC` |
| Growing local footprint | `plane.polygon` XZ vertices inside `PlaneNode` |
| Horizontal & vertical | `Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL` |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-plane-node.md)

---
# Generated from samples/recipes/ar-plane-node.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-plane-node.md
title: "AR Plane Node & Room Surfaces"
description: "Detect floors, tables, and walls with growing outlines and objects anchored onto them. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# AR Plane Node & Room Surfaces

Detect floors, tables, and walls with growing outlines and objects anchored onto them.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Room surfaces](https://sceneview.dev/open/?demo=ar-plane-node) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose with ARSceneView and PlaneNode that detects horizontal and vertical surfaces, renders distinct floor vs wall footprints as their polygons grow, labels them, and keeps a 3D model anchored on a detected surface.

## Android (Kotlin + Jetpack Compose)

The lantern asset (`Lantern.glb`, Khronos Group, CC0) is loaded from the SceneView CDN.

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
import io.github.sceneview.ar.createARCameraStream
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.ar.rememberARCameraStream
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
    val cameraStream = rememberARCameraStream(materialLoader) {
        createARCameraStream(materialLoader).apply { isDepthOcclusionEnabled = true }
    }
    val lantern = rememberModelInstance(modelLoader, LANTERN_URL)

    val floorFill = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(Color(0x2B1F8BFF))
    }
    val wallFill = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(Color(0x2BFF7A1A))
    }

    var arSession by remember { mutableStateOf<Session?>(null) }
    var polygonRevision by remember { mutableIntStateOf(0) }
    val planes by rememberDetectedPlanes(
        session = arSession,
        onUpdated = { polygonRevision++ },
    )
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
        cameraStream = cameraStream,
        onSessionCreated = { session -> arSession = session },
    ) {
        planes.forEach { plane ->
            val isWall = plane.type == Plane.Type.VERTICAL
            val badge = String.format(
                Locale.US,
                "%s · %.1f×%.1f m",
                if (isWall) "Wall" else "Floor",
                maxOf(plane.extentX, plane.extentZ),
                minOf(plane.extentX, plane.extentZ),
            )
            key(plane) {
                PlaneNode(plane = plane) {
                    val footprint = remember(plane, polygonRevision) {
                        val buffer = plane.polygon
                        val count = buffer.limit() / 2
                        List(count) { i -> Position2(buffer.get(i * 2), buffer.get(i * 2 + 1)) }
                    }
                    if (footprint.size >= 3) {
                        ShapeNode(
                            polygonPath = footprint,
                            materialInstance = if (isWall) wallFill else floorFill,
                            rotation = Rotation(x = 90f),
                            position = Position(y = 0.002f),
                        )
                    }
                    TextNode(
                        text = badge,
                        fontSize = 36f,
                        widthMeters = 0.42f,
                        heightMeters = 0.10f,
                        position = Position(y = if (plane == floorHost) 0.56f else 0.07f),
                        cameraPositionProvider = { cameraNode.worldPosition },
                    )
                    if (plane == floorHost && lantern != null) {
                        ModelNode(
                            modelInstance = lantern,
                            scaleToUnits = 0.45f,
                            centerOrigin = Position(y = -1f),
                            autoAnimate = false,
                        )
                    }
                }
            }
        }
    }
}

private const val LANTERN_URL = "https://sceneview.dev/models/platforms/Lantern.glb"
```

## Key concepts

| Concept | Android |
| --- | --- |
| Live plane list | `rememberDetectedPlanes(session, onUpdated = { ... })` |
| Plane-following node | `PlaneNode(plane = plane) { ... }` |
| Surface marks & depth | `planeRenderer = true`, `DepthMode.AUTOMATIC`, `isDepthOcclusionEnabled = true` |
| Growing local footprint | `plane.polygon` normalized XZ vertices inside `PlaneNode` |
| Horizontal & vertical | `Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL` |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-plane-node.md)

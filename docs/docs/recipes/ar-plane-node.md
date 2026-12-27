---
# Generated from samples/recipes/ar-plane-node.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/ar-plane-node.md
title: "AR Plane Node & Room Surfaces"
description: "Detect floors, tables, and walls with live growing outlines and a 3D model anchored onto them. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Plane Node & Room Surfaces

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Detect floors, tables, and walls with live growing outlines and a 3D model anchored onto them.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Room surfaces](https://sceneview.dev/open/?demo=ar-plane-node) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose with ARSceneView and PlaneNode that detects horizontal and vertical surfaces, traces each plane's growing polygon perimeter with distinct floor vs wall colors without blocking taps, and anchors a 3D model with a size label onto the detected floor.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![A street lamp on the wood floor of a real room, with a blue outline around the floor and a label that gives its size](../assets/images/recipes/ar-plane-node.webp){ width=640 height=604 }

From the Room surfaces screen of the Android app: the outline grows as ARCore sees more of the floor.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

The lantern (`Lantern.glb`, Khronos Group, CC0) loads from the SceneView CDN.

```kotlin
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.math.Position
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
    val floorEdge = remember(materialLoader) { materialLoader.createUnlitColorInstance(Color(0xD64F8CF6)) }
    val wallEdge = remember(materialLoader) { materialLoader.createUnlitColorInstance(Color(0xC7FF8C42)) }

    var arSession by remember { mutableStateOf<Session?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var lastSampleMs by remember { mutableLongStateOf(0L) }
    val planes by rememberDetectedPlanes(session = arSession)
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
        onSessionUpdated = { _, frame ->
            val now = SystemClock.elapsedRealtime()
            if (frame.camera.trackingState == TrackingState.TRACKING && now - lastSampleMs >= 300L) {
                lastSampleMs = now
                revision++
            }
        },
    ) {
        planes.forEach { plane ->
            val isWall = plane.type == Plane.Type.VERTICAL
            key(plane) {
                PlaneNode(plane = plane) {
                    val outline = remember(plane, revision) {
                        val buf = plane.polygon.duplicate()
                        List(buf.limit() / 2) { i -> Position(buf.get(i * 2), 0.004f, buf.get(i * 2 + 1)) }
                    }
                    if (outline.size >= 3) {
                        TubeNode(
                            points = outline,
                            radius = 0.006f,
                            closed = true,
                            materialInstance = if (isWall) wallEdge else floorEdge,
                            apply = { isTouchable = false; isHittable = false; isShadowCaster = false },
                        )
                    }
                    if (plane == floorHost && lantern != null) {
                        ModelNode(modelInstance = lantern, scaleToUnits = 0.45f, centerOrigin = Position(y = -1f))
                        TextNode(
                            text = String.format(Locale.US, "Floor · %.1f × %.1f m", plane.extentX, plane.extentZ),
                            fontSize = 40f,
                            widthMeters = 0.32f,
                            heightMeters = 0.08f,
                            position = Position(y = 0.54f),
                            cameraPositionProvider = { cameraNode.worldPosition },
                            apply = { isTouchable = false; isHittable = false },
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
| Live plane list | `rememberDetectedPlanes(session)` |
| Live growing boundary | Throttled `revision++` in `onSessionUpdated` + `plane.polygon.duplicate()` |
| Non-blocking outline | `TubeNode(points = outline, closed = true, apply = { isTouchable = false; isHittable = false })` |
| Plane-following node | `PlaneNode(plane = plane) { ... }` |
| Surface marks & depth | `planeRenderer = true`, `Config.DepthMode.AUTOMATIC`, `HORIZONTAL_AND_VERTICAL` |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-plane-node.md)

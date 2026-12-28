# Recipe: 3D Text Labels

**Intent:** "Add floating text labels in a 3D scene"

**Prompt:** "Place camera-facing 3D text pills, custom bitmap billboards, and scene-anchored floor text in a Jetpack Compose 3D scene."

**Demo:** `lines-paths`

## Android (Kotlin + Jetpack Compose)

```kotlin
import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine

@Composable
fun TextLabels(markerBitmap: Bitmap) {
    val engine = rememberEngine()
    val cameraNode = rememberCameraNode(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraNode = cameraNode,
        // Your screen shows behind the labels, and they cast no shadow.
        stage = SceneStage(groundShadow = false),
    ) {
        // 1. Camera-facing TextNode pill (keep widthMeters / heightMeters at 4:1)
        TextNode(
            text = "Spline · 4.23 m",
            fontSize = 56f,
            textColor = android.graphics.Color.WHITE,
            backgroundColor = 0xED121722.toInt(),
            widthMeters = 0.76f,
            heightMeters = 0.19f,
            position = Position(y = 0.41f),
            cameraPositionProvider = { cameraNode.worldPosition },
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
            },
        )
        // 2. Scene-placed flat TextNode: no cameraPositionProvider, anchored to the floor
        Node(position = Position(z = 0.66f), rotation = Rotation(x = -90f)) {
            TextNode(
                text = "Ground track · 3.80 m",
                fontSize = 48f,
                textColor = 0xFF6477A0.toInt(), // readable on a light and on a dark screen
                backgroundColor = android.graphics.Color.TRANSPARENT,
                typeface = Typeface.DEFAULT_BOLD,
                widthMeters = 0.80f,
                heightMeters = 0.20f,
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = false
                },
            )
        }
        // 3. Custom vector-drawn BillboardNode (e.g. rounded capsule + status dot + pointer)
        BillboardNode(
            bitmap = markerBitmap,
            widthMeters = 0.50f,
            heightMeters = 0.1875f,
            position = Position(y = 0.15f),
            cameraPositionProvider = { cameraNode.worldPosition },
            apply = {
                isShadowCaster = false
                isShadowReceiver = false
            },
        )
    }
}
```

## iOS (Swift + SwiftUI)

```swift
struct TextLabels: View {
    var body: some View {
        SceneView { root in
            // Static text label
            let label = TextNode(
                text: "Hello 3D!",
                fontSize: 0.1,
                color: .white
            )
            .position(.init(x: 0, y: 1, z: -2))
            root.addChild(label.entity)

            // Billboard text (always faces camera)
            let billboard = BillboardNode(
                child: TextNode(text: "SceneView", fontSize: 0.08).entity
            )
            .position(.init(x: 0, y: 2, z: -2))
            root.addChild(billboard.entity)
        }
        .cameraControls(.orbit)
    }
}
```

## Key concepts

| Concept | Android | iOS |
|---|---|---|
| Text node | `TextNode(text = "...", fontSize = 48f)` | `TextNode(text: "...", fontSize: 0.1)` |
| Text color | `textColor = android.graphics.Color.WHITE` | `color: .white` |
| Typeface | `typeface = Typeface.create("serif", Typeface.ITALIC)` | N/A |
| Facing the camera | `cameraPositionProvider = { cameraNode.worldPosition }` | wrap the label in a `BillboardNode` |
| Parallel to the screen, for labels off to the side | `cameraPositionProvider = { cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }` | N/A |
| Scene-placed text | `cameraPositionProvider = null` + `Rotation(...)` | add `TextNode` without `BillboardNode` |
| Custom shapes/pins | `BillboardNode(bitmap = customBitmap)` | compose custom entity tree |
| Background | `backgroundColor = 0xCC000000.toInt()` (or `TRANSPARENT`) | N/A (transparent by default) |
| Size (meters) | `widthMeters`, `heightMeters` (`4:1` matches `TextNode`'s bitmap) | Derived from font size |
| Text rendering | Canvas → texture quad | `MeshResource.generateText` |

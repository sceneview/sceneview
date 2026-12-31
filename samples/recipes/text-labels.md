# Recipe: 3D Text Labels

**Intent:** "Add floating text labels in a 3D scene"

**Prompt:** "Place camera-facing 3D text pills, custom bitmap billboards, and scene-anchored floor text in a Jetpack Compose 3D scene."

**Demo:** `lines-paths`

## Android (Kotlin + Jetpack Compose)

```kotlin
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        // 1. This label follows the camera automatically.
        TextNode("Spline · 4.23 m", height = 0.12f, position = Position(y = 0.41f))

        // 2. This caption lies on the floor and fits in 80 cm even in translation.
        TextNode(
            text = "Ground track · 3.80 m",
            color = Color(0xFF6477A0),
            backgroundColor = Color.Transparent,
            height = 0.12f,
            maxWidth = 0.80f,
            position = Position(z = 0.66f),
            rotation = Rotation(x = -90f),
        )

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
| Text node | `TextNode("Hello")` (Android 4.88+) | `TextNode(text: "...", fontSize: 0.1)` |
| Text color | `color = Color.White` | `color: .white` |
| Typeface | `typeface = Typeface.create("serif", Typeface.ITALIC)` | N/A |
| Facing the camera | Omit `rotation` | wrap the label in a `BillboardNode` |
| Parallel to the screen, for labels off to the side | `cameraPositionProvider = { cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }` | N/A |
| Scene-placed text | `rotation = Rotation(...)` | add `TextNode` without `BillboardNode` |
| Custom shapes/pins | `BillboardNode(bitmap = customBitmap)` | compose custom entity tree |
| Background | `backgroundColor = Color.Transparent` | N/A (transparent by default) |
| Size (meters) | `height` including padding, optional `maxWidth` preserves the aspect ratio | Derived from font size |
| Text rendering | Canvas → texture quad | `MeshResource.generateText` |

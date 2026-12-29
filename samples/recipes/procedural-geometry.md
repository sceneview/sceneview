# Recipe: Procedural Geometry

**Intent:** "Create 3D shapes without any model files"

**Prompt:** "Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials."

**Demo:** `geometry`

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later. Start with `SphereNode(color = Color.Red)`. Animate the color or change its alpha freely. SceneView manages the material.
Omit subdivision counts to let spheres, cylinders, cones and tori adapt as the camera moves.
For a hexagonal post, use `CylinderNode(sideCount = 6, color = Color.Red)`.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

@Composable
fun ProceduralScene() {
    SceneView(Modifier.fillMaxSize()) {
        val steel = Color(0xFF607D8B)
        PlaneNode(
            size = Size(x = 4f, y = 0f, z = 4f),
            color = Color(0xFFCFD8DC), roughness = 0.8f,
            position = Position(y = -0.5f),
        )
        CubeNode(size = Size(0.5f), color = steel, metallic = 0.2f)
        SphereNode(radius = 0.3f, color = steel, metallic = 0.2f, position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, color = steel, metallic = 0.2f, position = Position(x = -1f))
    }
}
```

## iOS (Swift + SwiftUI)

```swift
struct ProceduralScene: View {
    var body: some View {
        SceneView { root in
            let cube = GeometryNode.cube(size: 0.5)
            root.addChild(cube.entity)

            let sphere = GeometryNode.sphere(radius: 0.3)
                .position(.init(x: 1, y: 0, z: 0))
            root.addChild(sphere.entity)

            let cylinder = GeometryNode.cylinder(radius: 0.2, height: 0.8)
                .position(.init(x: -1, y: 0, z: 0))
            root.addChild(cylinder.entity)
        }
        .cameraControls(.orbit)
    }
}
```

## Key concepts

| Concept | Android | iOS |
|---|---|---|
| Cube | `CubeNode(size = Size(0.5f))` | `GeometryNode.cube(size: 0.5)` |
| Sphere | `SphereNode(radius = 0.3f)` | `GeometryNode.sphere(radius: 0.3)` |
| Cylinder | `CylinderNode(radius, height)` | `GeometryNode.cylinder(radius, height)` |
| Plane | `PlaneNode(size = Size(x = 1f, z = 1f))` | `GeometryNode.plane(width, depth)` |
| Material | `SphereNode(color = color)` | `SimpleMaterial(color:)` |
| Mesh generation | Filament VertexBuffer | RealityKit MeshResource |

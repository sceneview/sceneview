# Recipe: Procedural Geometry

**Intent:** "Create 3D shapes without any model files"

**Prompt:** "Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials."

**Demo:** `geometry`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

@Composable
fun ProceduralScene() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val shapeMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF607D8B), metallic = 0.2f, roughness = 0.4f)
    }
    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFCFD8DC), metallic = 0f, roughness = 0.8f)
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
    ) {
        PlaneNode(
            size = Size(x = 4f, y = 0f, z = 4f),
            materialInstance = floorMaterial,
            position = Position(y = -0.5f),
        )
        CubeNode(size = Size(0.5f), materialInstance = shapeMaterial)
        SphereNode(radius = 0.3f, materialInstance = shapeMaterial, position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, materialInstance = shapeMaterial, position = Position(x = -1f))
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
| Material | `materialLoader.createColorInstance(color)` | `SimpleMaterial(color:)` |
| Mesh generation | Filament VertexBuffer | RealityKit MeshResource |

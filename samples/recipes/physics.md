# Recipe: Physics Simulation

**Intent:** "Add gravity and bounce physics to objects in a scene"

**Prompt:** "Build a Jetpack Compose 3D scene where tapping drops spheres that fall under gravity and bounce off a floor."

**Demo:** `rolling-balls`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.SphereNode as SphereNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.random.Random

private data class BallSpec(val id: Int, val spawnPosition: Position)

@Composable
fun PhysicsScene() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Gray, metallic = 0f, roughness = 0.6f)
    }
    val ballMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFE53935), metallic = 0.1f, roughness = 0.35f)
    }
    var nextId by remember { mutableIntStateOf(0) }
    var balls by remember { mutableStateOf(listOf<BallSpec>()) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
        autoCenterContent = false, // keep the floor anchored at y = 0f
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, _ ->
                val spawn = Position(Random.nextFloat() * 2f - 1f, 2.5f, Random.nextFloat() * 2f - 1f)
                balls = balls + BallSpec(nextId++, spawn)
            },
        ),
    ) {
        CubeNode(size = Size(5f, 0.1f, 5f), materialInstance = floorMaterial, position = Position(y = -0.05f))
        balls.forEach { ball ->
            key(ball.id) {
                var sphereNode by remember { mutableStateOf<SphereNodeImpl?>(null) }
                SphereNode(
                    radius = 0.15f,
                    materialInstance = ballMaterial,
                    position = ball.spawnPosition,
                    apply = { sphereNode = this },
                )
                sphereNode?.let { node ->
                    PhysicsNode(node = node, restitution = 0.7f, floorY = 0f, radius = 0.15f)
                }
            }
        }
    }
}
```

## iOS (Swift + SwiftUI)

```swift
struct PhysicsScene: View {
    @State private var balls: [Entity] = []

    var body: some View {
        SceneView { root in
            // Floor
            let floor = GeometryNode.cube(size: 5.0, color: .gray)
                .scale(.init(x: 1, y: 0.02, z: 1))
            root.addChild(floor.entity)

            // Balls (RealityKit has built-in physics)
            for ball in balls {
                root.addChild(ball)
            }
        }
        .cameraControls(.orbit)
        .onTapGesture {
            let sphere = GeometryNode.sphere(radius: 0.15, color: .red)
                .position(.init(
                    x: Float.random(in: -1...1),
                    y: 3,
                    z: Float.random(in: -1...1)
                ))

            // RealityKit physics components
            sphere.entity.components.set(
                PhysicsBodyComponent(
                    massProperties: .default,
                    material: .generate(
                        staticFriction: 0.5,
                        dynamicFriction: 0.5,
                        restitution: 0.7
                    ),
                    mode: .dynamic
                )
            )
            sphere.entity.generateCollisionShapes(recursive: true)
            balls.append(sphere.entity)
        }
    }
}
```

## Key concepts

| Concept | Android | iOS |
|---|---|---|
| Physics engine | Custom Euler integration | RealityKit PhysicsBodyComponent |
| Gravity | `GRAVITY = -9.8f` constant | Built-in (configurable) |
| Bounce | `restitution: Float` | `PhysicsMaterialResource.restitution` |
| Collision | Floor plane check | `generateCollisionShapes` |
| Sleep | `SLEEP_THRESHOLD` auto-sleep | Built-in deactivation |
| Cross-platform math | `sceneview-core/physics/` | N/A (RealityKit native) |

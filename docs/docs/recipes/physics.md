---
# Generated from samples/recipes/physics.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/physics.md
title: "Physics Simulation"
description: "Add gravity and bounce physics to objects in a scene. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Physics Simulation

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Add gravity and bounce physics to objects in a scene.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Rolling balls](https://sceneview.dev/open/?demo=rolling-balls) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose 3D scene where tapping drops spheres that fall under gravity and bounce off a floor.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/physics-balls-light.webp" width="540" height="1200" decoding="async" alt="Rolling balls physics demo on Android with material pills and Burst or Tilt controls">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/physics-balls-dark.webp" width="540" height="1200" loading="lazy" decoding="async" alt="Rolling balls physics demo on Android with material pills and Burst or Tilt controls">
<figcaption class="sv-shot-cap">Real-time gravity and collisions driven inside onAnimationFrame using Rubber, Chrome, Brass, and Glass materials.</figcaption>
</figure>
</div>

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

## Key concepts

| Concept | Android |
| --- | --- |
| Physics engine | Custom Euler integration |
| Gravity | `GRAVITY = -9.8f` constant |
| Bounce | `restitution: Float` |
| Collision | Floor plane check |
| Sleep | `SLEEP_THRESHOLD` auto-sleep |
| Cross-platform math | `sceneview-core/physics/` |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md)

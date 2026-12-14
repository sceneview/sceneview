---
description: "Drop and bounce objects with SceneView's built-in PhysicsNode: gravity, floor collisions and restitution."
---

# Advanced guide: Physics simulation

**Time:** ~15 minutes

**Level:** Intermediate

**What you'll build:** A scene with bouncing spheres affected by gravity

---

## Overview

Since 3.2.0, SceneView includes a lightweight, built-in physics simulation via `PhysicsNode`.
No external physics engine is required — gravity, floor collisions, and bounce are handled
automatically.

---

## Step 1 — Create a sphere and attach physics

```kotlin
@Composable
fun PhysicsScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
            ?: createEnvironment(environmentLoader)
    }

    SceneView(
        engine = engine,
        modelLoader = modelLoader,
        environment = environment,
        autoCenterContent = false
    ) {
        // Declare a sphere node and capture its instance for PhysicsNode
        var sphere by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
        SphereNode(
            radius = 0.15f,
            position = Position(y = 3f),
            apply = { sphere = this }
        )

        // Attach physics — it will fall and bounce
        sphere?.let { node ->
            PhysicsNode(
                node = node,
                restitution = 0.7f,          // 70% energy preserved per bounce
                linearVelocity = Position(),  // starts at rest, gravity pulls it down
                floorY = 0f,                  // bounce off Y = 0
                radius = 0.15f               // match the sphere radius
            )
        }
    }
}
```

---

## Step 2 — Key parameters

| Parameter | Effect |
|---|---|
| `restitution` | Bounciness `[0, 1]`. `0` = no bounce, `1` = perfectly elastic |
| `linearVelocity` | Initial velocity in m/s — use `Position(x = 1f, y = 5f)` to launch at an angle |
| `floorY` | Y-coordinate of the ground plane |
| `radius` | Collision radius — offsets contact so the sphere surface touches the floor |

*(The older overload accepting `mass` is `@Deprecated`: gravity-only Euler integration is mass-independent, so `mass` is a no-op.)*

---

## Step 3 — Multiple objects with different properties

```kotlin
SceneView(
    engine = engine,
    modelLoader = modelLoader,
    environment = environment,
    autoCenterContent = false
) {
    // Low-bounce ball
    var heavyBall by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
    SphereNode(
        radius = 0.2f,
        position = Position(x = -0.5f, y = 4f),
        apply = { heavyBall = this }
    )
    heavyBall?.let { PhysicsNode(node = it, restitution = 0.2f, radius = 0.2f) }

    // High-bounce ball
    var rubberBall by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
    SphereNode(
        radius = 0.1f,
        position = Position(x = 0.5f, y = 3f),
        apply = { rubberBall = this }
    )
    rubberBall?.let { PhysicsNode(node = it, restitution = 0.9f, radius = 0.1f) }
}
```

The physics system automatically:

- Applies gravity (9.8 m/s² downward)
- Detects floor collisions using the `floorY` + `radius` offset
- Puts objects to sleep once they stop moving

---

## What's next

- Combine with `ModelNode` to drop 3D models instead of primitive spheres
- Use `linearVelocity` to create projectile effects
- See the `rolling-balls` demo ([`RollingBallsDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/RollingBallsDemo.kt)) in `samples/android-demo` (and the [physics recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md)) for an interactive physics example

---
description: "Draw 3D lines and polylines with LineNode and PathNode, and add camera-facing labels with TextNode in SceneView."
---

# Advanced guide: Lines, paths, and text labels

**Time:** ~15 minutes

**Level:** Intermediate

**What you'll build:** 3D line drawings and floating text labels in world space

---

## Overview

Since 3.2.0, SceneView provides three geometry primitives for annotation and visualization:

- **`LineNode`** — a single line segment between two points
- **`PathNode`** — a polyline through multiple points (open or closed)
- **`TextNode`** — a one-line label that faces the camera by default from 4.88

---

## Lines and paths

`LineNode` and `PathNode` draw lines one device pixel wide, almost invisible on a phone: they are debugging aids. For a line the user must see, use [`TubeNode`](../nodes.md#tubenode), which takes the same `points` and a `radius` in meters.

### Single line

```kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    LineNode(
        start = Position(x = -1f, y = 0f, z = 0f),
        end = Position(x = 1f, y = 1f, z = 0f)
    )
}
```

### Path (polyline)

```kotlin
val points = remember {
    (0..100).map { i ->
        val t = i / 100f * Math.PI.toFloat() * 4
        Position(
            x = t * 0.1f - 2f,
            y = sin(t) * 0.5f,
            z = cos(t) * 0.5f
        )
    }
}

SceneView(engine = engine, modelLoader = modelLoader) {
    PathNode(points = points)
}
```

### Closed path (polygon)

```kotlin
val triangle = remember {
    listOf(
        Position(0f, 1f, 0f),
        Position(-1f, -0.5f, 0f),
        Position(1f, -0.5f, 0f)
    )
}

SceneView(engine = engine, modelLoader = modelLoader) {
    PathNode(points = triangle, closed = true)
}
```

---

## Text labels

From Android 4.88, `TextNode("Hello")` faces the scene camera. The label is `height` meters
tall including padding. Its width follows the measured single line, including changes to the
text or typeface. An optional `maxWidth` shrinks both dimensions to fit. Colors use
`androidx.compose.ui.graphics.Color`. Use `backgroundColor = Color.Transparent` for letters alone.
A fixed local `rotation` overrides the camera. Use `Rotation(0f)` for a wall or
`Rotation(x = -90f)` for a tabletop.

```kotlin
SceneView {
    TextNode("Hello 3D!", color = Color.White, height = 0.2f)
}
```

A label off the view axis that must stay a rectangle (a card beside the model) should not face
the eye, which shows it as a parallelogram: see
[What "facing the camera" means](../nodes.md#what-facing-the-camera-means) for the
screen-parallel form.

### Positioning labels

Set the label's position like any node:

```kotlin
TextNode(
    text = "Earth",
    position = Position(y = 2f)
)
```

---

## Combining lines and labels

A common pattern is annotating a 3D scene with measurement lines and labels:

```kotlin
SceneView(engine = engine, modelLoader = modelLoader, cameraNode = cameraNode) {
    // Measurement line
    LineNode(
        start = Position(-1f, 0f, 0f),
        end = Position(1f, 0f, 0f)
    )

    // Label at midpoint
    TextNode(
        text = "2.0 m",
        height = 0.15f,
        maxWidth = 0.4f,
        position = Position(y = 0.2f)
    )
}
```

---

## What's next

- See the `lines-paths` demo ([`LinesPathsDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LinesPathsDemo.kt)) and the [text labels recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md) for `TubeNode` curves alongside camera-facing and flat floor `TextNode` / `BillboardNode` labels
- See `two-d-in-three-d` ([`TwoDInThreeDDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/TwoDInThreeDDemo.kt)) for interactive Compose UI (`ViewNode`), image (`ImageNode`), and video (`VideoNode`) panels in 3D

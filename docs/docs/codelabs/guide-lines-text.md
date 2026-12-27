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
- **`TextNode`** — a text label rendered on a quad that faces the camera when given a `cameraPositionProvider`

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

`TextNode` renders text to a bitmap and displays it on a quad that turns toward the camera
when it is given a `cameraPositionProvider`.

```kotlin
val cameraNode = rememberCameraNode(engine)

SceneView(
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode
) {
    TextNode(
        text = "Hello 3D!",
        fontSize = 48f,
        textColor = android.graphics.Color.WHITE,
        backgroundColor = 0xCC000000.toInt(),
        typeface = Typeface.DEFAULT_BOLD,
        widthMeters = 0.6f,
        heightMeters = 0.2f,
        // Read by the node on each frame — no Compose state, no recomposition.
        cameraPositionProvider = { cameraNode.worldPosition }
    )
}
```

A label off the view axis that must stay a rectangle (a card beside the model) should not face
the eye, which shows it as a parallelogram: see
[What "facing the camera" means](../nodes.md#what-facing-the-camera-means) for the
screen-parallel form.

### Parameters

| Parameter | Effect |
|---|---|
| `text` | The string to display |
| `fontSize` | Font size in pixels for the bitmap texture |
| `textColor` | ARGB text color |
| `backgroundColor` | ARGB background fill |
| `typeface` | `android.graphics.Typeface` of the text (default `Typeface.DEFAULT_BOLD`) |
| `widthMeters` / `heightMeters` | Size of the quad in world space (read once, at creation) |
| `position` / `scale` | Local transform of the label |
| `cameraPositionProvider` | Lambda returning camera position — label faces the camera. Without it the label does not turn |

The backing bitmap is 512 × 128 px. `bitmapWidth` / `bitmapHeight` are not parameters of the
composable: they belong to the constructor of the node class, `io.github.sceneview.node.TextNode`.

### Positioning labels

Set the label's position like any node:

```kotlin
TextNode(
    text = "Earth",
    position = Position(x = 0f, y = 2f, z = 0f),
    cameraPositionProvider = { cameraNode.worldPosition }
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
        fontSize = 36f,
        widthMeters = 0.4f,
        heightMeters = 0.15f,
        position = Position(0f, 0.2f, 0f),
        cameraPositionProvider = { cameraNode.worldPosition }
    )
}
```

---

## What's next

- See the `lines-paths` demo ([`LinesPathsDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LinesPathsDemo.kt)) in `samples/android-demo` for polyline, rounded, and spline routes rendered with `TubeNode`
- See the [text labels recipe](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md) for camera-facing 3D text labels and billboards, and `two-d-in-three-d` ([`TwoDInThreeDDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/TwoDInThreeDDemo.kt)) for interactive Compose UI (`ViewNode`), image (`ImageNode`), and video (`VideoNode`) panels in 3D

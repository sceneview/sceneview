---
description: "Starting points for SceneView apps: 3D product viewers, AR placement, room measurement, room capture inspection and procedural geometry, with the guides for each."
---

# Use Cases

Choose a starting point for your app. These captures come from the repository's
working viewers and product demos; the linked guides explain the SDK integration.

## E-commerce: 3D product viewer

Show a GLB on a product page with orbit, zoom and environment lighting. Keep a product
photo as the loading poster. Start with the [Android quickstart](quickstart.md) or
[Web quickstart](quickstart-web.md), then add [model loading and animation](recipes.md).
Use self-contained GLB files and ensure you have permission to distribute each asset.

## E-commerce: AR try-before-you-buy

Place furniture or products on a detected surface. Preserve authored dimensions when
size matters; scaling a model to fit a viewport is suitable for browsing, but changes
its apparent real-world size. Follow the [AR Compose codelab](codelabs/codelab-ar-compose.md)
and [anchor reference](nodes.md#anchornode).

## Measurement: room size and clearance

![Room measurement in the existing AR product demo](/assets/demos/use-case-room-size-light.jpg#only-light)
![Room measurement in the existing AR product demo](/assets/demos/use-case-room-size-dark.jpg#only-dark)

Use surface hit tests and anchors to present measured distances or a known-size volume.
AR tracking is approximate: show units and tracking state and let the user retry a
measurement. Start with [AR anchors and hit testing](nodes.md#anchornode).
The [room scan page](/use-cases.html) walks through three room examples with captures
from the demo app and the code behind each one.

## Architecture: inspect a room capture

![Room map shown in the existing room capture demo](/assets/demos/use-case-room-map-light.jpg#only-light)
![Room map shown in the existing room capture demo](/assets/demos/use-case-room-map-dark.jpg#only-dark)

Let users inspect a captured room or building model before opening AR. SceneView
provides rendering, camera controls and model picking; your app supplies the capture,
annotations and editing rules. Follow [model loading](recipes.md#loading-display) and
[model formats](formats.md) to prepare your assets.

## Education and data: procedural geometry

Build diagrams and manipulable shapes with geometry, text labels and Compose controls.
Use [geometry nodes](nodes.md#cubenode), [lines and text](codelabs/guide-lines-text.md)
and [Material 3 integration](integrations.md#material-3-material-design).
SceneView supplies a scene renderer; a game needing a scene editor, authored physics,
asset pipelines or animation state machines needs a game engine.

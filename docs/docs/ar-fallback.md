---
title: View in your room without ARCore — SceneView Android
description: "ARFallbackSceneView shows a 3D model over the camera on Android phones ARCore does not support: an assumed floor, the phone's orientation sensors, and an honest notice that it is not AR."
---

# View in your room without ARCore

!!! warning "Experimental, from 4.85"
    `ARFallbackSceneView` is `@ExperimentalSceneViewApi`: its API can still change.

On a phone ARCore does not support, `ARSceneView` reports `ARCoreAvailability.Unsupported` and an app can only say "AR isn't available". `ARFallbackSceneView` (`io.github.sceneview.ar.fallback`, in `arsceneview`) is what to show instead: the back camera behind the model, the model on an **assumed** floor with the lens' perspective, turned with the phone's orientation sensors. A touch on the floor places the model, a drag moves it, a pinch scales it and a twist turns it.

It uses Camera2 only: no ARCore, no Google Play services, no extra dependency. These phones only install an app whose manifest declares AR as optional.

## It is not AR

Say so in your UI, as the built-in overlay does.

- The phone's **position** is not measured. When the person walks or steps aside, the model moves with them. Only turning and tilting the phone is followed.
- The floor is assumed level and `phoneHeight` (1.4 m by default) below the phone. The model's size is as right as that guess: a phone really held at 1.2 m with 1.4 m assumed shows the model about 15 % too small. Never use it to check that furniture fits.
- There are no planes, anchors, hit tests, occlusion or light estimation. The content is plain `NodeScope` content, the same you give an `AnchorNode`.

`ARFallbackState.tracking` tells what the phone's sensors follow:

| `ARFallbackTracking` | Sensors | What the person sees |
|---|---|---|
| `Rotation` | gyroscope + accelerometer | The model keeps its bearing while the phone turns and tilts. The bearing drifts slowly; `recenter()` brings it back. |
| `Tilt` | no gyroscope (many entry-level phones) | Floor and perspective follow the tilt, but the model stays in front of the camera when the person turns around. |
| `None` | none answering | A fixed view, level, facing forward. |

## Use it for `Unsupported` only

With `NotInstalled`, `NeedsUpdate`, `CheckFailed` or `SessionFailed`, AR can still start: keep `ARSceneView` and its overlays. The complete example, with the same content in both views, is in [llms.txt](https://sceneview.dev/llms.txt) under "ARFallbackSceneView".

## Signature

<!-- notest signature, not a statement -->
```kotlin
@ExperimentalSceneViewApi
@Composable
fun ARFallbackSceneView(
    modifier: Modifier = Modifier,
    state: ARFallbackState = rememberARFallbackState(),
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environment: Environment = rememberAREnvironment(engine),  // The room's light is not estimated.
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    gestures: ARFallbackGestures = ARFallbackGestures.All,   // ARFallbackGestures(scale = false) keeps the real size; ARFallbackGestures.None for your own touches.
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,  // Camera and sensors run while resumed.
    overlay: (@Composable BoxScope.(state: ARFallbackState) -> Unit)? = { ARFallbackOverlay(it) },  // Says "preview without AR"; asks for the camera when refused.
    content: @Composable NodeScope.() -> Unit,
)

@ExperimentalSceneViewApi
@Composable
fun rememberARFallbackState(phoneHeight: Float = 1.4f): ARFallbackState
```

## State

`ARFallbackState` is snapshot state. It is not saved across an activity re-creation: after one, the model is back in front of the phone.

- `tracking: ARFallbackTracking` and `camera: ARFallbackCameraState` (`Starting`, `Running`, `PermissionDenied`, `Unavailable`) are read-only.
- `phoneHeight: Float` is the assumed height of the phone above the floor, in meters, 0.3 to 3. The phone, not the eyes: 1.4 m standing, about 1 m seated. `rememberARFallbackState(phoneHeight)` applies a new value to the remembered state.
- `position: Position?` (`y = 0`; the person stands at the origin and first looks toward `-Z`; `null` until the view has placed the model), `rotationDegrees: Float` and `scale: Float` (0.1 to 10) say where the model stands. Gestures write them, and so can you.
- `floorPointAt(x, y): Position?` is the assumed floor under a pixel of the view, `null` above the horizon. Use it in a touch handler of your own.
- `recenter()` puts the model back in front of the phone, at the scale it has, and forgets the bearing drift. Offer it as a button.
- `requestCameraPermission()`, `openAppSettings()` and `retryCamera()` are what the default overlay calls.

## Gestures

`gestures` takes an `ARFallbackGestures(move, turn, scale)`. `ARFallbackGestures(scale = false)` keeps the model at its real size; `ARFallbackGestures.None` handles no touch. While any gesture is on, the view takes the touches of its whole surface, so nodes of the content get no tap.

## Overlay and camera permission

The camera permission is asked for once when the view appears. `overlay` defaults to `ARFallbackOverlay(state, modifier)`: one line, in English or French, saying it is a preview without AR and that the size is approximate, or a card when the camera is refused or busy. Pass your own composable for another wording or language, and keep the two facts it states. Pass `null` only when your screen already says them.

## Limits

- On an emulator, the `Tilt` mode and the pitch in `Rotation` have been checked. Bearing hold in `Rotation` and the picture-to-pose delay are covered by unit tests only: they have not been measured on an emulator or on a real phone yet.
- Two `ARFallbackSceneView`s on screen compete for the one back camera.

---
title: Migration Guide
description: "Upgrade SceneView: what to read from 2.x, 3.x, an older 4.x release, Sceneform or an end-of-life platform, then the release-to-release notes, newest first."
---

# Migration Guide

Upgrade straight to the current **{{ sceneview_version }}** release. Find where you come from:

| You come from | Read |
|---|---|
| SceneView 2.x or 3.x | [Upgrading from 2.3.x](upgrading-from-2-3.md): API replacements and build requirements. Do not install an intermediate 3.x release. If a 2.0.1–2.2.1 app only needs 16 KB pages, [2.3.5 keeps the 2.x API](upgrading-from-2-3.md#from-20-21-or-22). |
| An older 4.x release | The sections below between your version and the current one, newest first. |
| Sceneform | [Sceneform replacement](sceneform-replacement.md) |
| SceneViewSwift, `flutter_sceneview` or `@sceneview-sdk/react-native` | [End of life](end-of-life.md): these packages stopped at 4.68.0. |

The sections below are historical release-to-release notes, newest first. The
2.x-to-3.x section explains the original Compose transition; apply those API changes
while targeting the current 4.x dependency.

SceneView is open source and maintained by its community. If your app ships with it, you can
support the project on [Open Collective](https://opencollective.com/sceneview).

!!! tip "Google Play 16 KB deadline & fixed-price migrations"
    Still on Sceneform before Google Play's February 1, 2027 16 KB deadline? **Both upgrades are free:** on `com.gorisse.thomas.sceneform`, change the version to **1.24.1**; on Google's `com.google.ar.sceneform`, use **1.24.1** and follow the [upgrade list](https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171) (packages keep their names, `.sfb` models convert to `.glb`, and AGP 8.5.1+ is required). Check your APK or Gradle file locally with the free [16 KB readiness checker](/16kb/). When you want the maintainers to move your app to SceneView 4.x, Open Source Collective contracts and invoices fixed-price work online:
    buy a [$500 Migration diagnostic](https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798)
    (written plan within 10 business days — [sample report](/migration-diagnostic-sample.html)), a [$1,900 Migration PR](https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802)
    after the diagnostic, or view Incident and 2.3 LTS options on [For teams](/teams.html).

---

## SceneView 4.89.x → next release (Android)

### Showing content while hosting a Cloud Anchor

- Compose now observes `sharedAnchorNode`. Previously, calling `host()` exposed the new node immediately. Now it stays null until hosting succeeds. Use your own local anchor for an immediate preview.
- Hosting a different local anchor destroys the previous node. If hosting fails, the new node stays hidden and the last announced ID remains available to resolve. A failed retry on the same working anchor keeps its frame. A failed host reports failure and broadcasts no new ID.
- An incoming ID changes `sharedCloudAnchorId` while the working node stays visible. Resolve the new ID even if a node is visible. Only a successful replacement switches frames. Simultaneous hosts can still have different frames.
- If another ID supersedes a pending resolution, its late result is discarded and `onResolved(null)` runs. A failed resolve also reports null. Starting another host or resolve, or stopping the session, cancels the previous attempt without a callback.

## SceneView 4.88.x → 4.89 (Android)

### Custom splat materials ([#6331](https://github.com/sceneview/sceneview/pull/6331))

`SplatNode` replaces its textures as detail changes. If you read `positionScaleTexture`, `colorOpacityTexture`,
`rotationScaleTexture` or `orderTexture`, rebuild against 4.89 without those properties. Create your own
textures from `node.splatCloud` using `io.github.sceneview.splat.SplatBuffers`. Pack the three attributes in
file order and use `packOrder` with `sortBackToFront` as the camera moves. Pass the four textures and their
width to `MaterialLoader.createSplatInstance` on the main thread. Ordinary `SplatNode` calls need no changes.

### Exhaustive `when` on `RenderQuality` ([#6160](https://github.com/sceneview/sceneview/pull/6160))

If your `when` lists every preset without an `else`, add `RenderQuality.Adaptive`. Group it with
`RenderQuality.Default` for the initial look. Mark code that names the new entry with
`@OptIn(ExperimentalSceneViewApi::class)`. Existing scenes keep their default.

A component compiled against 4.88 that loops over `RenderQuality.entries` and uses an exhaustive
`when` expression can throw `NoWhenBranchMatchedException` on `Adaptive`, even without opting in.
Upgrade to a compatible version of the component or rebuild it against 4.89 with an `Adaptive` branch
or an `else` fallback.

### `splatCount` keeps the scan whole ([#6265](https://github.com/sceneview/sceneview/pull/6265))

Lowering `splatCount` used to remove the splats closest to the camera. It now merges neighboring
splats into larger ones. The scan looks softer and keeps its shape. The new count takes effect
when the background sort finishes. Setting it to `0` still hides the scan immediately.

**If you set a limit for performance**, you can remove it and let `SplatNode` adapt to the GPU.
Merging reduces sorting and vertex work. At the same count, the scan can cover more pixels
than before because the front of the subject stays visible.
On an entry-level phone, a scan seen up close can drop to a few frames per second. Keep a lower
count there if motion matters more than detail.

**If you used the count for a reveal effect**, use `shownSplats` to choose which points to draw.
This example shows just the points above `height` in the file's coordinates.

```kotlin
SceneView {
    SplatNode(
        splatCloud = cloud,
        shownSplats = remember(cloud, height) {
            BooleanArray(cloud.count) { cloud.positions[it * 3 + 1] > height }
        },
    )
}
```

---

## SceneView 4.87.x → 4.88 (Android)

If you defined `fun SceneScope.ModelNode(path: String, …)` or `fun SceneScope.SplatNode(path: String, …)`, rename it and its calls to keep your behavior. Kotlin now picks the built-in member for matching calls such as `ModelNode("chair.glb")`.

### Shape colors and materials ([#6277](https://github.com/sceneview/sceneview/pull/6277))

Shapes now default to light gray, with shading wherever the mesh has normals. Pass
`materialInstance = null` for the previous flat gray. For a solid color, import
`androidx.compose.ui.graphics.Color` and use `ShapeNode(polygonPath = points, color = Color.Red)`.

If you passed vertex data of type `io.github.sceneview.math.Color`, rename `color` to
`vertexColor` and supply `materialInstance`. Keep your custom material if you had one.

```kotlin
// 4.87
ShapeNode(polygonPath = points, color = vertexData)

// 4.88
ShapeNode(polygonPath = points, vertexColor = vertexData, materialInstance = null)
```

### Tap to place, or to pick ([#6285](https://github.com/sceneview/sceneview/pull/6285))

Replace the saved frame and placement listener with `ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } })`.
See [one object per tap](recipes/tap-to-place-ar-compose.md) for the anchor list and the floor filter.

In both scenes, existing listeners still work. If the last argument was a positional content
lambda inside the parentheses, name it `content =` or move it outside the parentheses.
Use `SceneView(onTap = { hit -> println(hit.node?.name to hit.worldPosition) })` for a 3D pick.
For a custom ray, a center reticle or depth-only placement, keep your own hit test.

`onTap` skips a node hidden with `isVisible = false` on it or any parent. Existing
`onGestureListener` and node `onSingleTapConfirmed` callbacks still pick hidden colliders.
To give `onTap` a target that draws nothing, use a plain node with its default visibility,
for example `Node(apply = { collisionShape = io.github.sceneview.collision.Sphere(0.1f) })`.
To enlarge a model's touch area, set `collisionShape` on the model itself.

`onTap`, `onPlaneTap` and `onPartTap` each have to stay enabled from finger down to delivery.
Recomposition can update an active callback. Hiding or destroying the target cancels its tap
without passing it to the object or plane behind it. Pausing the scene or the AR session
cancels pending taps, including `onPartTap` while the mesh loads. Existing `onGestureListener`
and node callbacks still arrive.

### Hidden and paused models ([#6303](https://github.com/sceneview/sceneview/pull/6303))

The scene now rests while its animated models are hidden or paused.

- To resume from the paused pose, call `node.setAnimationSpeed(clip, 1f)` or set `node.playingAnimations[clip]?.speed = 1f`. Both wake the scene. In Compose, change `animationSpeed` while keeping the same `animationName`.
- A model hidden with `isVisible = false` no longer moves its bones until it shows again, at the pose it would have reached. If something else follows those bones, such as a node or your `onFrame`, hide the mesh alone with `setLayerVisible(false)`.

### Frame stats and model thumbnails

- Replace `rememberDebugStats()`, its `onFrame` call and the sibling `DebugOverlay(stats)` with [`DebugOverlay()`](recipes/debug-overlay.md) inside `SceneView` or `ARSceneView`. Remove the utility imports. Custom displays use `DebugOverlay { stats -> … }` and read `stats.isIdle` as a property.
- The content of `SceneView { }` and `ARSceneView { }` is laid out over the surface. A `Text` written there, in a scene placed in a `Column`, used to land below the scene: it now shows on top of it.
- For an image, replace the thumbnail state switch with [`ModelThumbnail(path, contentDescription = name, modifier)`](recipes/model-thumbnails.md). The lower-level snapshot functions remain available.

### Play a camera path

Replace manual `advanceFrame` and `applyPose` calls with [`SceneView(cameraPath = player)`](recipes/camera-path.md).
Keep the player attached to scrub the last frame. For an intro followed by orbit controls, use
`cameraPath = player.takeUnless { it.isFinished }`. If you passed every argument positionally, name the last one `content = …`.

### Spatial audio follows the screen and camera

Remove the lifecycle effect and the per-frame camera listener update. Sounds now pause when the
screen stops, even in already compiled callers. Pass `pauseOnStop = false` to manage playback
yourself. If you passed lambdas by position, name them `apply = …` and `content = …`.
A trailing lambda still works.

`AudioListener(AudioListenerSource.Anchor(node))` now follows the node's world pose.
`setSpatialAudioListenerPose` still sets a global pose, even before a scene opens.
Use `AudioListener()` in a scene to return to its camera.

### The camera orbits by the size of the view

A drag as long as the shorter side of the view is about half a turn. It used to depend on the pixels.
A 1080 px phone does not change. In a small card the same swipe now turns further, and a manipulator
of your own keeps its speed.

### A new orbit starts the gesture again

When `rememberCameraManipulator` rebuilds its orbit, or when `cameraManipulator` becomes `null` or
comes back, the drag or pinch under way ends and starts again where the fingers are. A fling, a
`recenter()` or a double-tap zoom of the old orbit stops there. Keep a `DefaultCameraManipulator` that
you build yourself in `remember`: a new one at each recomposition ends the drag each time.

### `SceneStage.Studio` stays when you pass a camera or a light ([#6261](https://github.com/sceneview/sceneview/pull/6261))

In a call with a `stage`, your `environment`, lights, `cameraNode`, `cameraManipulator` or `isOpaque`
now replace their own part and leave the rest. Before, any of them turned the whole stage off, and
most scenes went black.

```kotlin
// Your light and your camera. The screen behind and the shadow stay.
SceneView(stage = SceneStage.Studio, mainLightNode = sun, cameraNode = camera) { ModelNode(instance) }
```

Remove what you had added to get the background back. If you prefer the 4.87 rendering:

- **To drop the whole stage,** remove `stage` from the call.
- **If the scene has its own floor or shadow,** pass `SceneStage(groundShadow = false)`.
- **If you want the direct `SurfaceView`,** pass `surfaceType = SurfaceType.Surface`. The background is
  then black, or the sky of your environment.
- **If you leave the camera where `rememberCameraNode(engine)` puts it,** the stage frames the scene
  with it, through a 37 mm lens instead of 28 mm. A `focalLength` you set is kept, and a camera that
  your code moves gets its own lens back. Pass `SceneStage(framing = false)` to keep the camera there.

A scene on the stage that already passed `surfaceType = SurfaceType.Surface` stands on black: its ground
is now the one of a dark screen, with a faint light around the shadow, in the light theme too.
`SceneStage(darkBackground = false)` brings the other one back.

### The first shadow on `SceneStage.Studio`

On Android in 4.88, a chair casts a soft ellipse from its first visible frame on both light
and dark backgrounds. The ellipse weakens with height, so a marker held above the floor starts
with a faint shadow. Lifting an object weakens its shadow immediately.

Once an object's shape has held for 250 ms and its textures are ready, the stage captures its
silhouette from below. Over the next 220 ms, the ellipse blends into the silhouette. Contact
appears under the chair's feet. A ring lying flat briefly has a spot in its open center that
fades as the rim comes into focus. An animated or skinned model, a changing shape or an object
whose capture fails keeps the ellipse.

For screenshots, wait for the blend to finish. Capture can take seconds on a slow GPU.
A missing texture delays only its own object's capture. A theme change in the same scene
reuses the captured heights. A new scene starts with the ellipse again.

### Text labels

Replace `TextNode("Hi", fontSize = 48f, textColor = argb, heightMeters = 0.2f, widthMeters = 0.6f)`
with `TextNode("Hi", color = Color(argb), height = 0.2f, maxWidth = 0.6f)`. Convert `backgroundColor`
to Compose `Color` too. Omit `maxWidth` to fit the line at full height. Labels now face the camera
by default. Use `rotation = Rotation(0f)` to keep the previous fixed orientation. A library compiled
against the old call keeps working.
The low-level bitmap constructor stays unchanged.

### Round shapes

For the previous fixed grids, set `stacks = 24, slices = 24` on spheres, `sideCount = 24`
on cylinders and cones, or `majorSegments = 32, minorSegments = 16` on tori.
Omit the counts to let Compose choose the detail level.

### Directional shadows

Use `ShadowGround(size = Size(10f, 0f, 10f))` for the previous fixed extent at the origin.
Omit `size` to fit the casters. Both modes fade at the edges. Without a `position`, the ground stays
under the lowest caster, so it rises with an object that jumps: pass `position = Position(0f)` there.

### Another `cameraNode` is the one that gestures move ([#6269](https://github.com/sceneview/sceneview/pull/6269))

When a `SceneView` changed `cameraNode`, it showed the new camera but its manipulator and its fit
stayed on the first one, so a drag did nothing on screen. The camera you pass is now the one that
moves, as if the scene had started with it: the default orbit turns it around the origin, from where
it stands. Each camera keeps its own orbit, and finds it again when you go back to it, unless you
placed the camera elsewhere since. Remember your cameras, so that they are the same ones when they
come back.

- **If the other camera must stay still, or your code moves it,** pass `cameraManipulator = null` with
  it. The other camera then needs the orbit it had by default, from where it starts:

```kotlin
// Read once: the camera moves with its orbit.
val home = remember(freeCamera) { freeCamera.worldPosition }
val orbit = rememberCameraManipulator(orbitHomePosition = home)
SceneView(
    cameraNode = if (playing) filmCamera else freeCamera,
    cameraManipulator = if (playing) null else orbit,
) { ModelNode(instance) }
```

- **With `autoFitContent = true` and no manipulator,** SceneView fits a replacement perspective
  camera to the content. Leave `autoFitContent` off to keep a pose you chose. A stage frames
  only an unplaced perspective camera. Use `SceneStage(framing = false)` to disable framing.
  An orthographic camera keeps its pose. Adjust its projection bounds to change the visible area.
- **If you pass one manipulator for several cameras,** it moves the one on screen, which takes its
  view, and a gesture under way goes on from one to the other. Pass one manipulator per camera to
  keep a view for each.
- **If your manipulator holds a camera,** as `FovZoomCameraManipulator` does, create it in
  `remember(cameraNode) { … }`. Kept for another camera, it still zooms the first one, and fails once
  that one is destroyed.
- **If two scenes on screen show the same camera,** give each its own, or pass
  `cameraManipulator = null` to one of them. Two manipulators that move one camera draw without end.

### A camera under another node is no longer moved twice ([#6269](https://github.com/sceneview/sceneview/pull/6269))

A manipulator gives a pose in the world. It was applied in the frame of the camera's parent, so a
camera under a node that is moved, turned or scaled, as those of `ModelNode.cameraNodes` are, was not
where you had placed it. It now shows what it sees from there.

- **If the model animates its camera,** pass `cameraManipulator = null`: the default orbit holds the
  camera where it was.
- **If you counted on it to orbit around a node that moves,** put the orbit in the frame of that node
  yourself:

```kotlin
class CarriedOrbit(
    private val orbit: CameraGestureDetector.CameraManipulator,
    private val carrier: Node,
) : CameraGestureDetector.CameraManipulator by orbit {
    override fun getTransform() = carrier.worldTransform * orbit.getTransform()
}

val orbit = rememberCameraManipulator()
val invalidator = rememberRenderInvalidator()
SceneView(
    cameraNode = camera,
    cameraManipulator = remember(orbit, carrier) { CarriedOrbit(orbit, carrier) },
    renderInvalidator = invalidator,
) { ModelNode(instance) }
```

  Remember it as above: the scene glides to each new manipulator, so one built at every recomposition
  starts that glide again and holds the view back. When your code moves the orbit, with
  `orbit.recenter()` for example, call `invalidator.requestRender()` after it: a scene at rest only
  sees the moves of the library's own manipulators.

### The cameras and lights of a glTF model follow the nodes above them ([#6275](https://github.com/sceneview/sceneview/pull/6275))

`ModelNode.cameraNodes` and `lightNodes` ignored the nodes the file has above them, so a camera or a
light under a node that is moved, turned, scaled or animated was somewhere else. They now hang on that
node, as the meshes do, and their `parent` is no longer the `ModelNode`.

If your code corrected this by writing their `position` or `transform` in the frame of the model, remove
that code, or write `worldTransform` instead. A camera or a light directly under the scene of the file
does not change.

A camera under a scaled node uses its world position and rotation for drawing, taps and hotspots.
Its `near` and `far` stay in meters. Switching to another camera keeps the first camera's children
in the scene for as long as their model is there.

An embedded camera now keeps the file's lens and clipping planes. Remove any workaround that
reapplied them after a rotation. SceneView keeps the full frame visible, showing more above and
below on a narrower screen and more on the sides on a wider one. A missing aspect ratio gives
a square reference frame. Orthographic views keep parallel lines parallel.

To replace the lens, assign `camera.focalLength = 28.0` (millimeters) or call
`camera.setProjection(fovInDegrees = 60.0)` on the camera node. Reading `focalLength` gives the
effective focal length in meters, or positive infinity for an orthographic camera. Setting only
`near` or `far` preserves the framing.

---

## SceneView 4.86.x → 4.87 (Android)

### `ViewNode` no longer needs a window manager ([#6254](https://github.com/sceneview/sceneview/pull/6254))

`ViewNode(windowManager = manager)` keeps its behavior and compiles with a deprecation warning. If
warnings fail your build, add `@Suppress("DEPRECATION")` at those calls while you migrate.

```kotlin
SceneView {
    ViewNode { Button(onClick = { useGold() }) { Text("Use gold") } }
}
```

Remove the manager and the theme you repeated inside the panel. Four things differ from the old form:

- **Size** depends on the scene. At scale 1, `SceneView` uses 250 dp per meter and `ARSceneView`
  uses 600 dp per meter at the root and under anchors. To keep the size you had at 250 pixels
  per meter, remove the `1f / density` factor from `scale` or multiply a fixed scale by the
  test phone's density. In AR, multiply the result by 2.4.
  For example, `Scale(0.2f)` at density 3 becomes `Scale(0.6f)` in 3D or `Scale(1.44f)` in AR.
  An explicit `apply = { pxPerUnits = 500f }` still fixes the number of pixels per meter.
- **Direction:** the panel faces the camera. For a fixed sign, pass `rotation = Rotation(x = 0f)` or your
  own angles. If you passed both a rotation and a camera target, omit the rotation to keep following the
  target. `cameraPositionProvider` no longer takes `null`: `rotation` alone switches between the two.

    ```kotlin
    // Before: rotation = Rotation(y = 30f),
    //         cameraPositionProvider = if (faceCamera) ({ cameraNode.worldPosition }) else null
    ViewNode(
        rotation = if (faceCamera) null else Rotation(y = 30f),
        cameraPositionProvider = { cameraNode.worldPosition },
    ) { Text("Gold") }
    ```

- **Placement:** directly inside `ARSceneView`, a panel without `position` appears one meter in front
  of the camera on its first tracked frame and stays there. The old form put it at the world origin:
  pass `position = Position(z = 0f)` to keep that. With the front camera, always pass a `position`.
- **Light:** the panel keeps its UI colors. For scene lighting, set `unlit = false`.

If you have a custom window, pass `viewNodeWindowManager` only to the scene.

---

## SceneView 4.85.x → 4.86 (Android)

### `cameraExposure` is deprecated, `objectExposure` is in stops ([#792](https://github.com/sceneview/sceneview/issues/792))

`ARSceneView(cameraExposure = …)` still compiles, with a warning, and still sends its value to
Filament on an absolute scale that draws lit objects white. Remove it, then add `objectExposure`
only if the objects are too dark or too bright. The old number has no meaning in stops: do not
copy it.

```kotlin
// 4.86: 0f changes nothing, 1f doubles the exposure of the lit objects, -1f halves it
ARSceneView(objectExposure = -1f) { }
```

- **Never pass both:** no overload takes the two, so the call does not compile.
- **If you followed the 4.85 recipe,** remove your own `cameraNode` and its `setExposure` effect, and
  pass the slider's value: `objectExposure = stops`.
- **`AutoPlacementScene`** takes `objectExposure` too.

### A `CameraManipulator` of your own that declares `recenter()` ([#6248](https://github.com/sceneview/sceneview/issues/6248))

`CameraManipulator` now has a `recenter()`, which `rememberSceneCameraState()` calls. If your own
class already declares one, it stops compiling. Add `override`, and return `true` once it handled
the call:

```kotlin
override fun recenter(): Boolean {
    // your existing code
    return true
}
```

### `apply` and `content` passed by position

`SpatialAudioNode` takes `handleAudioFocus` before `apply`, `SceneView` takes `cameraState` before
`content`, and `AutoPlacementScene` takes `objectExposure` before `content`. A lambda passed there by
position no longer compiles: name it. A trailing lambda is still `content`.

```kotlin
// 4.85
SpatialAudioNode(source, position, falloff, true, false, 1f, 1f, { controller = this })
// 4.86
SpatialAudioNode(source, position, falloff, true, false, 1f, 1f, apply = { controller = this })
```

### A model that fails to load leaves the previous one on screen ([#3717](https://github.com/sceneview/sceneview/issues/3717))

**Breaking change in behavior.** Give `rememberModelInstance` another file: it now returns the
previous model until the new one loads, and keeps it if that load fails. Until 4.85 it went back to
`null` after a failure, and during a switch between an asset and a URL. If you read that `null`, ask
for the state of the file instead:

```kotlin
// 4.85
val model = rememberModelInstance(modelLoader, path)
if (model == null) Text("Loading, or failed")
// 4.86
val state = rememberModelLoadState(modelLoader, path)
val model = (state as? ModelLoadState.Ready)?.instance
if (state is ModelLoadState.Failed) Text("Could not load the model")
```

### On a wall, a twist shows its angle and a pinch its size ([#3740](https://github.com/sceneview/sceneview/issues/3740))

On a wall, `AutoPlacementModel` in `AutoPlacementScene` now shows the angle during a twist and
the percentage during a pinch. If your app already shows the percentage, hide your label while
`state.phase == PlacementPhase.ADJUSTING` to keep the ring and avoid a duplicate.
`state.showsSelectionRing = false` hides the ring and both badges.

### The first finger picks the object in AR ([#6102](https://github.com/sceneview/sceneview/issues/6102))

In `ARSceneView`, touch a small object and drag straight off it. The object keeps the drag, twist or
pinch until the last finger lifts. In 4.85, leaving the object before the drag started could lose it.
The anchor still follows the surface under the moving finger.

A drag that starts on empty floor stays there even if it crosses a model. With `AutoPlacementModel`
or `AutoPlacementNode`, it still edits the placed object. A tap on empty space still delivers
`node == null` to `onSingleTapConfirmed`, so you can place or deselect an object.

Both scenes process batched moves in time order. For the current hit, use `onTouchEvent`, which
receives the original Android event once, including its history.

### When ARCore stops sending depth ([#5992](https://github.com/sceneview/sceneview/issues/5992))

SceneView clears the depth mask for models after more than 300 ms of camera time without
a new depth image. Late images and raw depth reprojected to a new camera pose both count
as updates. The next image restores occlusion without blending in the old view. The person
mask is unchanged. No app changes are needed.

---

## SceneView 4.84.x → 4.85 (Android and Web)

### The pinch follows the fingers

**Breaking change in behavior.** Spreading two fingers by 1.4 now brings the orbit camera 1.4
times closer, on every screen. That holds for fingers that stop before lifting; a pinch released
in motion glides on with the speed it had, as before (`inertia`). Until 4.84 the zoom was computed from pixels, event by event: the
same gesture zoomed by 1.5 on one phone and hit the zoom limit on another. With the defaults you
change nothing.

- **`pinchZoomSpeed` and `pinchZoomDamping` are deprecated and ignored.** A
  `DefaultCameraManipulator(…, pinchZoomSpeed = 1f / 30f)` still compiles, with a warning, and
  gets the pinch that follows the fingers: a value written for the old pixel gain is never read
  as something else. Remove the two arguments. This also goes for a subclass that passes them to
  `super(…)`, and for the `speed` and `damping` arguments of `zoomedDistanceForPinch`.
- **To zoom further or less for the same spread, set `pinchZoomSensitivity`**, a property of
  `DefaultCameraManipulator`: `1`, the default, follows the fingers; `2` zooms twice as far in
  ratio. An old `pinchZoomSpeed` of `1f / 30f`, twice the old default, is
  `.apply { pinchZoomSensitivity = 2f }`.
- **Three calls no longer compile:** a constructor given `pinchZoomSpeed` without both
  `eyePosition` and `targetPosition` (or `orbitRadius` without `targetPosition`), a constructor
  given `pinchZoomDamping` or `manipulatorZoomSpeed` without `pinchZoomSpeed`, such as
  `DefaultCameraManipulator(pinchZoomDamping = 1f)`, and `zoomedDistanceForPinch(…, damping = 1f)`
  without `speed`. Remove the argument.
- **A zoom button** that calls `scrollUpdate` passes a ratio, not a number of pixels: write
  `scrollUpdate(0, 0, prevSeparation = 100f, currSeparation = 150f)` to come 1.5 times closer.
  A call with a separation of `0`, such as
  `scrollUpdate(0, 0, prevSeparation = 0f, currSeparation = 100f)`, has no ratio: it keeps the
  pixel step of the default `pinchZoomSpeed` of 4.84, whatever yours was, and logs a warning that
  gives the new form.
- **Your own `CameraManipulator`**: the first `scrollUpdate` of a pinch now starts from where the
  second finger landed, the separation `scrollBegin` receives. To follow the fingers, multiply your
  distance by `prevSeparation / currSeparation`, or call `zoomedDistanceForPinch`.

### The camera follows a swipe from its first move

With `rememberCameraManipulator` you change nothing. The camera now follows a finger as soon as it
is past the touch slop, in however few events Android delivers the swipe.

If you wrote your own `CameraManipulator`, `grabUpdate` now comes in the same touch event as
`grabBegin`: `grabBegin` is on the edge of the touch slop, `grabUpdate` where the finger is. If you
build a `CameraGestureDetector` yourself, `orbitTouchSlop = 0f` now orbits from the first move
instead of the third.

A two-finger pan whose second finger sets off late looks like a pinch at first. Within 0.3 s the camera
corrects itself: your manipulator receives a `scrollUpdate` back to the first separation, `scrollEnd()`,
`grabEnd()` and `stopInertia()`, then `grabBegin(…, strafe = true)` in the same touch.

### A pinched node keeps its size between the fingers

**Breaking change in behavior.** Pinch an editable node and it follows the fingers: twice as far
apart, twice as large, counted from where Android recognizes the pinch: a few millimeters after the
fingers start, once they are far enough apart. Until 4.84 every touch event applied the whole pinch again, so a slow pinch
ran to `editableScaleRange` within a few frames. If you only set `isEditable = true`, you change
nothing.

- **You set `scaleGestureSensitivity`:** remove it, except `0f`, which still turns the pinch off.
  The old default, `0.5`, and lower values were a
  brake on that runaway. The default is now `1`, which follows the fingers; a value you keep is a
  power of their ratio (`0.5`: fingers twice as far apart make the node 1.4 times larger).
- **You compute the size as `startScale * detector.scaleFactor`:** the factor is now the step since
  the previous call, no longer the whole pinch. SceneView resizes an editable node itself, also when
  the finger is on a node inside it: in `rememberOnGestureListener`, write no scale then, or every step
  counts twice. To size it yourself, answer `false` on the editable node:
  `node.onScale = { _, _, factor -> node.scale *= factor; false }`. When neither the touched node nor
  any node above it is editable, nobody else writes the scale: `node.scale *= detector.scaleFactor`.
- **You read `detector.currentSpan`:** nothing changes. In `Node.onScale` it is `0` while a released
  pinch glides on, as in 4.84: check `detector.isInProgress` first.

### A touch-down ends the gesture before it ([#6177](https://github.com/sceneview/sceneview/pull/6177))

**Change in behavior.** Your code still compiles. When your `onTouchEvent` takes the end of a drag or a
pinch, the camera now ends it right then. When that end never comes, because a parent view took the
touch, the camera ends it at the next touch-down, instead of jumping to the new finger. Your own
`CameraManipulator` then receives `scrollEnd()` for a pinch, `grabEnd()` and `stopInertia()`: let each
of them do nothing when there is nothing to end.

A camera gesture also ends when its fingers change, and the next one starts from where the fingers
are. Lift a finger during a pinch, put it back elsewhere: the camera no longer jumps.

In `SceneView` with a camera manipulator, a touch has one owner until the last finger lifts. An
editable node owns it when the finger lands on the node or on a node inside it, or drifts onto it
while the touch is still a tap (8 dp). Otherwise the camera keeps the gesture, even when an orbit
crosses an editable node. A gesture that starts on an editable node no longer moves the camera once it
leaves it.

### `onSmoothEnd` waits for the node to arrive ([#6206](https://github.com/sceneview/sceneview/pull/6206))

**Change in behavior.** Your code still compiles. A smooth move now ends 1 mm from its target, and a
resize 0.1 % from it. Until 4.84 it ended as soon as one frame changed less than `0.001`: about 12 mm away at
the default speed, and in a single frame for a model at a scale of `0.01`. `onSmoothEnd` therefore
comes later: 1.4 s after the start of a 1 m move, not 0.9 s. If what follows starts too late, raise
the speed:

```kotlin
node.smoothTransformSpeed = 8f // 5f by default
```

If you call `updateSmoothTransform` of `sceneview-core` yourself, `convergenceDelta` is now what is left
to the target, and a share of the size for the scale. `0.012f` ends a move where `0.001f` did.

### The shadow of `SceneStage.Studio` has the shape of each object ([#6187](https://github.com/sceneview/sceneview/pull/6187))

Every picture of a staged scene changes: the shadow is no longer one ellipse under the whole
scene but the silhouette of each object, darker where it touches the ground, and on a dark
screen the floor around it is lit a little more. Nothing changes in your code. If you compare
screenshots of a staged scene with reference images, record them again, and take them a second
after the last thing moved: the silhouette is taken once the object's shape has held for a
quarter of a second and fades in over the ellipse. [See how height affects the first shadow in 4.88](#the-first-shadow-on-scenestagestudio).

### Turning a glTF part keeps it in place (Android)

`door.rotation = Rotation(y = 90f)` now keeps the door's position and scale from the file or
the latest animation frame. Remove any workaround that reads `door.transform` first or sets all three components.
A part the file mirrors reads as mirrored on X, whatever axis the file used: turn it from where it is,
`part.quaternion *= Quaternion.fromAxisAngle(Direction(y = 1f), 90f)`, rather than to an absolute angle.

### `centerOrigin` makes the point the origin of the node

**Breaking change in behavior.** `ModelNode(…, centerOrigin = Position(0f, 0f, 0f))` now moves the
model inside its node, so that the chosen point of its bounding box is the node's origin. The
model turns and is scaled about that point, by `rotation`, `scale` or a gesture, and a model
whose file has its pivot elsewhere no longer wanders when you turn it. A scene without
`centerOrigin`, with a model whose pivot is already the chosen point, or with a model you neither
turn nor scale after it is created, renders as before.

Until 4.84, `centerOrigin` moved the node instead, once, for the scale it had then and no
rotation. What reads differently:

- **`node.position`, `node.worldPosition` and `node.transform` no longer hold the offset.** After
  `ModelNode(instance, centerOrigin = Position(0f, -1f, 0f))`, `position` is `Position(0f)`, not
  `-(center + origin * halfExtent) * scale`, and `node.position = point` puts the chosen point
  there instead of discarding the alignment. The composable's `position` parameter needs no
  change. If you subtracted the offset yourself, stop.
- **A position saved in 4.84 has the offset in it.** A `NodeState`, or a position or transform of
  your own, saved from a centered model in 4.84 and restored in 4.85 on the same centered model
  moves it by the offset once more. Subtract the old offset from what you saved,
  `-(center + origin * halfExtent) * scale` with the scale the model had when it was centered,
  or save the scene again. The origin itself is not saved: give the model the same
  `centerOrigin` before you restore its state.
- **`node.centerOrigin(…)` called twice no longer adds up**: each call says where the origin is.
- **A model turned, or scaled after it was centered, is drawn elsewhere**: about the chosen
  point, which is the fix. In 4.84 a `scale` set after `centerOrigin` grew the model from the
  pivot of its file. If you compensated with a parent `Node` that carried the rotation, it
  still works; you can also turn the `ModelNode` itself.

On Android, `node.worldTransform` is still the matrix that takes the coordinates of the
file to the world, so `boundingBox`, `center`, `worldBoundingBox`, the collision box, and the
child nodes you place in the model's coordinates stay where they are. For a centered model it is
no longer `parent.worldTransform * node.transform`: the move comes after.

**On the web**, call `handle.centerOrigin(0, -1, 0)` after `await sv.addModelNode(url)` to put
the bottom center at the node's position. Remove any offset you added to `setPosition` to keep
the model grounded. `getWorldPosition()` now reports the chosen point. The asset root moves
inside the node, so picking follows the model while `node.worldTransform` and child nodes
stay relative to the pivot. In Kotlin/JS, `node.centerOrigin(…)` also works while the model
loads. The last choice takes effect before `onLoaded`.

### `SplatNode` takes `scaleToUnits` and `centerOrigin`

They follow the rule above: the chosen point of the scan's box is the node's origin. They sit
before `position` in the composable, as on `ModelNode`, so a call that passes `position` without
naming it no longer compiles. Name it:

```kotlin
SplatNode(splatCloud = cloud, position = Position(z = -2f))
```

The `SplatNode` class, created in code, no longer takes the camera position as a trailing lambda. Name
that one too:

```kotlin
SplatNode(materialLoader, cloud, cameraPositionProvider = { eye })
```

A call that names its parameters needs no change, and a scan without the two new ones renders,
and is touched, as before.

---

## SceneView 4.83.x → 4.84 (Android)

### Handle a failed model read

**Breaking change in behavior.** If you caught `IOException`, `SecurityException` or
`Resources.NotFoundException` to load a fallback, check the result instead. A missing asset,
an HTTP error, a revoked permission or a missing Android resource now gives `null` from
`loadModel` and `loadModelInstance`, or an empty list from `loadInstancedModel`. For example, use
`modelLoader.loadModelInstance(url) ?: modelLoader.loadModelInstance("models/fallback.glb")`.

`loadInstancedModel` also returns an empty list if Filament rejects the bytes after a successful
read. It previously threw `IllegalArgumentException` in that case. Cancellation still propagates.

For the **main file**, `awaitModelInstance` throws the original read exception and
`rememberModelLoadState` exposes it in `ModelLoadState.Failed.error`. A thumbnail includes
the error in `ModelThumbnailState.Failed.reason`. Android `SceneViewer` retries a bundled
asset with `awaitModelInstance` only if `loadModelInstance` returns `null`. If the retry
fails, `SceneViewerError.cause` carries its exception.

If a `.gltf` opens but an external `.bin` is missing, `awaitModelInstance` throws an
`IllegalArgumentException` without the buffer's read exception. A missing texture is
logged and the model loads without it.

### `ModelNode` takes `onPartTap` before `apply` ([#4386](https://github.com/sceneview/sceneview/issues/4386))

**Source break**, in two cases:

- The `ModelNode` composable has a new `onPartTap` parameter, between `isEditable` and `apply`. A call
  that passes `apply` by position no longer compiles, or, if its lambda uses nothing of the node, runs
  at each tap: name it, `apply = { … }`. A trailing lambda is still `content`, and a library compiled
  against 4.83 still finds the previous function.
- The `ModelNode` class has new `parts` and `onPartTap` members, and neither can be overridden. Rename
  yours if your subclass declares one with the same name.

### `SceneView` takes `stage` before `content` ([#6136](https://github.com/sceneview/sceneview/pull/6136))

**Source break** only for a call that passes all its arguments by position, `content` between the
parentheses included: it no longer compiles. Name it, `content = { … }`. A trailing lambda is still
`content`, and a library compiled against 4.83 still finds the previous function.

### Rolling bodies slow down, then stop ([#6102](https://github.com/sceneview/sceneview/issues/6102))

**Breaking change in behavior.** Your code still compiles. On a level static floor, once a
`PhysicsNode`, a `PhysicsBody` or a `simulateStep` body stops bouncing, it now rolls on, loses 0.5
m/s every second and falls asleep with a velocity of zero. At 1 m/s that is about 1 m of rolling. In
4.83 it stopped dead at the end of its bounces or, at 60 frames per second and from some heights,
never stopped. A body under a tilted `gravity`, or on the surface a `floorProvider` gives, still
never sleeps. Writing a `velocity` other than zero to a `PhysicsBody` at rest now sets it off again,
as a new `gravity` does; 4.83 ignored it.

### Generated meshes face outward ([#6102](https://github.com/sceneview/sceneview/issues/6102))

**Breaking change in behavior.** Your code still compiles. The triangles of `generateHeightmap`,
`generateLathe`, `generateRoundedCube`, and of `generateExtrude` with a counter-clockwise section,
faced inward, so a single-sided material showed the inside of the shape. They now face outward. If you
reversed the indices or culled the front faces to make up for it, remove that: it would now hide the
outside.

### `ModelFormat` has a `SPLAT` value ([#2646](https://github.com/sceneview/sceneview/issues/2646))

**Source break** if your code lists every `ModelFormat` in a `when` without an `else`: add a branch for
`SPLAT`, the headerless Gaussian scan. Open it with `rememberSplatCloud`, as `SPZ` and `PLY_SPLAT`.

### Smaller changes in behavior ([#6102](https://github.com/sceneview/sceneview/issues/6102))

- `AnimatableModel.animate(repeat = false)` plays the animations once. It repeated them forever: pass
  `true` if you relied on that.
- The `ImageNode` composable follows a new `size`, `center` or `normal`, and `VideoNode` a new `size`.
  In 4.83 only their first values counted.
- The `LightNode` composable writes `intensity`, `direction` and `color` when they change, no longer at
  each recomposition. A value you set on the node itself now stays.
- `rememberAudioSource` stays `null` when the file is missing. It returned a silent source.
- A custom `ARPermissionHandler` is asked `requestARCoreInstall(false)` on each return from the ARCore
  installer, and at each resume after that, until it returns `false`
  ([#6116](https://github.com/sceneview/sceneview/issues/6116)). Return `false` once ARCore is ready:
  the session starts then. In 4.83 it was asked once.
- When the user declines the ARCore install, `onSessionFailed` gets an
  `UnavailableUserDeclinedInstallationException` at each resume, until they tap **Install** on the card
  ([#6116](https://github.com/sceneview/sceneview/issues/6116)). Do not show a message every time.
- An `ARSceneView` in a `Dialog` now finds the host activity: it asks for the camera permission and
  checks ARCore there ([#6116](https://github.com/sceneview/sceneview/issues/6116)). In 4.83 it had no
  handler and did neither. Pass `permissionHandler = null` if your app does both itself.
- On the web, a `sceneview-web` viewer that is scrolled out of view or has no size stops drawing, and
  its animations wait for it ([#6111](https://github.com/sceneview/sceneview/pull/6111)). An
  `onFrame` subscriber, or a `canvas.captureStream()`, keeps it drawing.

### A dragged `AnchorNode` stays on real surfaces ([#6156](https://github.com/sceneview/sceneview/pull/6156))

**Change in behavior.** Your code still compiles. The drag of an editable `AnchorNode` or `PoseNode`
took the first thing ARCore met under the finger, be it a feature point or the level of a table
continued past its edges, and could leave the object in mid-air. It now takes the nearest detected
plane, within its edges, unless the depth shows something in front of it: a bed ARCore has no plane for
still holds the object. Without depth, in a session that has detected the floor under that bed, the
object goes to the floor. Past the edges, a node on the floor or on a wall stays on it. One on a table
follows what ARCore sees at that height, up to 1 m further, and waits next to the table. A node that is
on no detected plane still follows feature points and depth. To get the 4.83 drag back, set it on the
node. The `DepthPoint` filter is part of it: without it, the node follows the depth that `ARSceneView`
turns on by itself for its plane marks. Remove the filter only if your app turns depth on, with
`depthMode` or in `sessionConfiguration`:

```kotlin
AnchorNode(
    anchor = anchor,
    apply = {
        isEditable = true
        moveHitTest = { frame, event ->
            frame.hitTest(event).firstOrNull { it.trackable !is DepthPoint }
                ?.takeIf { it.trackable.trackingState == TrackingState.TRACKING }
        }
    },
) { /* your model */ }
```

In an `AutoPlacementScene`, the drag of your own `AnchorNode` now takes `phase` through `ADJUSTING` and
back to `PLACED`, as with `AutoPlacementNode`, and shows the detected surfaces meanwhile. In 4.83 it
ended in `RECOVERING`, then `RECOVERY_FAILED`: remove any code that reset the placement for that.

As in 4.83, `AutoPlacementResult.anchor` stays the anchor from before that drag, now detached. To host a
Cloud Anchor, or to save or share the place, read `anchor` on your `AnchorNode`, or keep the one
`onAnchorChanged` gives you.

### A photo panorama lies the way its HDR does ([#4921](https://github.com/sceneview/sceneview/issues/4921))

**Breaking change in behavior**, for the experimental `rememberEquirectEnvironment` and
`loadEquirectEnvironment` of 4.83 only. Your code still compiles. In 4.83 the center of a JPEG,
PNG or WebP panorama faced the default camera (-Z), half a turn away from the same panorama loaded
as a `.hdr`. From 4.84 both lie the same way, the center of the image at +Z: a scene keeps its
view and its sun when you replace an HDR with the photo made from it. To keep a 4.83 view, turn
your camera and your models half a turn around the vertical axis (negate their `x` and `z`), or
shift the image by half its width. The direction of the estimated light follows the image.

### The light of a photo panorama is stronger ([#4921](https://github.com/sceneview/sceneview/issues/4921))

**Breaking change in behavior**, for the same experimental API. Your code still compiles; the main
light a photo gives goes up to 110,000 lux, where 4.83 stopped at 20,000: a sun the photo burnt to
white now gets the light the ground of the photo received. Expect about three times more light on
a sunny photo, and harder shadows. To cap it at the 4.83 level, pass your own main light:

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun SceneWithThePreviousLight() {
    val engine = rememberEngine()
    val environmentLoader = rememberEnvironmentLoader(engine)
    val environment = rememberEnvironment(environmentLoader, "environments/street.jpg")
    val sun = environment.panoramaLight
    SceneView(
        engine = engine,
        environment = environment,
        mainLightNode = rememberMainLightNode(engine) {
            // No sun or lamp found in the photo: the soft overhead light, as SceneView sets it.
            lightDirection = sun?.direction ?: Direction(0f, -1f, 0f)
            intensity = sun?.intensity?.coerceAtMost(20_000f) ?: 1_500f
            sun?.let { color = it.color }
        },
    )
}
```

`rememberEquirectEnvironment(environmentLoader, url)` is deprecated: `rememberEnvironment(environmentLoader, url)`
does the same, reads a `.hdr` too, and returns the default neutral environment instead of `null`
while the photo loads.

## SceneView 4.82.x → 4.83.0 (Android)

### One camera rule for `SceneView` ([#5694](https://github.com/sceneview/sceneview/pull/5694))

**Breaking change in behavior.** Your code still compiles; the default camera answers differently.
A `CameraManipulator` written from scratch is not affected. One that wraps or extends the default
one is, `FovZoomCameraManipulator` included. The wrapped Filament `Manipulator` now only measures
pointer moves: read the camera with `getTransform()`, not with `manipulator.getLookAt()`.

| Gesture | Before | Now | To keep the previous behavior |
|---|---|---|---|
| Double tap | zooms x2 on every tap | goes to a close-up, or back to the initial framing | `doubleTapPolicy = DoubleTapPolicy.ZoomByFactor` |
| Two-finger tap | zooms out x2 | does nothing | the same setting |
| Orbit | can go under the floor | stops between 5° and 85° above the horizon | `orbitPitchLimit = OrbitPitchLimit.FreeOrbit` (under the floor again, up to 85° either way) |
| Zoom | 0.15 to 8 times the initial distance | 0.2 to 6 times | `minZoomDistanceFactor = 0.15f`, `maxZoomDistanceFactor = 8f` |
| Pinch, once the fingers lift | glides with a 0.35 s time constant | 0.25 s | `inertia = Inertia()`, set on the manipulator |

To keep the previous behavior, set the five values on the manipulator:

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.DoubleTapPolicy
import io.github.sceneview.gesture.Inertia
import io.github.sceneview.gesture.OrbitPitchLimit
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator

@Composable
fun SceneWithPreviousGestures() {
    // Where SceneView starts when you pass neither a manipulator nor a cameraNode.
    val cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(0f, 0.4f, 2.75f))
    (cameraManipulator as? CameraGestureDetector.DefaultCameraManipulator)?.apply {
        doubleTapPolicy = DoubleTapPolicy.ZoomByFactor
        orbitPitchLimit = OrbitPitchLimit.FreeOrbit
        minZoomDistanceFactor = 0.15f
        maxZoomDistanceFactor = 8f
        inertia = Inertia()
    }
    SceneView(cameraManipulator = cameraManipulator) {
        // your content
    }
}
```

- **Keep your own starting point.** If you already call `rememberCameraManipulator(...)`, keep your
  call. If you pass your own `cameraNode`, give its starting position as a constant, not
  `cameraNode.worldPosition`, which changes on every orbit. With no position at all,
  `rememberCameraManipulator()` starts 1 m from the center instead of 2.8 m.
- **Set `inertia` as a property, and write `Inertia()`.** Passing it to
  `rememberCameraManipulator(inertia = Inertia())` changes nothing, because it equals the default,
  and the `Inertia.Default` object keeps the shorter pinch.
- **`FovZoomCameraManipulator`:** set the values on the manipulator you give it as `inner`. Its own
  pinch now glides for 0.25 s, with no setting.
- When system animations are off, a double tap now jumps instead of animating.
- **Buttons that move the camera:** stop calling `scroll()` or `jumpToBookmark()` on the Filament
  `Manipulator` you gave to `DefaultCameraManipulator`, in a subclass too. Gestures no longer move
  it: after a drag, `scroll()` makes the camera jump back near its starting point, and after a pinch
  or a double tap, `jumpToBookmark()` may do nothing. Zoom through the `CameraManipulator`, and
  change `key` to go back to the start. In 4.83.0, also call `requestRender()` on a
  `rememberRenderInvalidator()` after the zoom: a scene at rest did not see it.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberCameraManipulator

@Composable
fun SceneWithCameraButtons() {
    var resets by remember { mutableIntStateOf(0) }
    // If you build your own manipulator, do it in the `creator` lambda: a new key calls it again.
    val cameraManipulator = rememberCameraManipulator(orbitRadius = 3f, key = resets)
    Column {
        SceneView(
            modifier = Modifier.weight(1f),
            cameraManipulator = cameraManipulator,
        ) {
            // your content
        }
        Button(onClick = {
            // Two fingers spreading by 1.5: 1.5 times closer. No scrollEnd(): the zoom would glide on.
            cameraManipulator.scrollBegin(0, 0, 100f)
            cameraManipulator.scrollUpdate(0, 0, prevSeparation = 100f, currSeparation = 150f)
        }) { Text("Zoom in") }
        Button(onClick = { resets++ }) { Text("Reset the view") }
    }
}
```

### Placed objects look right without settings ([#5272](https://github.com/sceneview/sceneview/issues/5272))

**Breaking change in the look of `AutoPlacementScene`.** No signature changed, so your code
still compiles.

| | Before | Now | To keep the previous look |
|---|---|---|---|
| Soft contact shadow | off | on | `state.showsContactShadow = false` |
| Shadow cast by the estimated light | on | off | `groundShadows = true` |

You can delete `groundShadows = false` and `state.showsContactShadow = true` if you set them
by hand. `PlacementScene` keeps its defaults.

**Content without a known size keeps no shadow by default.** The contact shadow needs
the object's bounds: `AutoPlacementModel` has them, `AutoPlacementNode` takes them as `size`. If you
pass no `size`, or draw with your own `AnchorNode`, set `groundShadows = true` to keep the shadow
you had.

While `AutoPlacementNode` content is still loading its model, the shadow, the ring and
`state.guide.dimensions` now wait for it. The 3 s of dimension marks start when it appears.
A `Node` subclass of your own counts as drawn from the start, whatever it draws with. A plain `Node`
with nothing under it waits forever: to draw with Filament entities of your own, use a subclass, or
attach the entity to the transform of the `Node`.

When ARCore drops the anchor right after the placement, the scene now replaces it
([#4907](https://github.com/sceneview/sceneview/issues/4907)). Around an `AnchorNode` of your own,
write `key(placement.anchor) { AnchorNode(anchor = placement.anchor) { … } }`: a new anchor makes a
new node, and in 4.83.0 your model leaves with the old one without the `key`. From 4.83.1 the model
moves to the new node as it is, with or without it.

### Directional shadows show again ([#5996](https://github.com/sceneview/sceneview/pull/5996))

**Change in rendering.** Your code still compiles. Since the move to Filament 1.77, a
`DIRECTIONAL` light cast almost no visible shadow on a hardware GPU. It does again, the default main
light included, on every surface that receives shadows and on the models themselves.

If your app made up for the missing shadow, with a stronger light or a shadow drawn by hand, remove
that first. The default shadow is rather crisp, so that it stays whole under a tall object. Under
furniture or a small object, 0.15 to 0.2 looks softer and more natural. To change it, or to keep the
previous look, set the size of the light:

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode

@Composable
fun SoftShadowScene() {
    val engine = rememberEngine()
    val mainLight = rememberMainLightNode(engine)
    LaunchedEffect(mainLight) {
        // 0.05 by default, 0.15 to 0.2 for a softer shadow, 1f for the previous look
        mainLight.updateShadowOptions { shadowBulbRadius = 0.15f }
    }
    SceneView(
        engine = engine,
        mainLightNode = mainLight,
    )
}
```

On a `LightNode` in the scene, pass `nodeApply = { updateShadowOptions { shadowBulbRadius = 0.15f } }`.

---

## SceneView 4.80.x → 4.81.0 (Android)

### Plane marks, depth and shadows ([#5605](https://github.com/sceneview/sceneview/pull/5605))

**Breaking change for custom AR scenes.** Plane marks no longer receive shadows.
They keep a fixed size in meters, stay inside the tracked polygon and disappear when
ARCore pauses or merges the plane. The renderer draws no dark border or surface fill.

In a plain `ARSceneView`, add one `ShadowReceiverPlane` per tracked plane to restore
shadows from a shadow-casting directional light. The receivers work with the marks
visible or hidden.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.Session
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.rememberDetectedPlanes

@Composable
fun SceneWithGroundShadows() {
    var arSession by remember { mutableStateOf<Session?>(null) }
    ARSceneView(onSessionCreated = { arSession = it }) {
        val planes by rememberDetectedPlanes(session = arSession)
        planes.forEach { plane ->
            key(plane) { ShadowReceiverPlane(plane = plane) }
        }
        // Add your shadow-casting models here.
    }
}
```

`AutoPlacementScene` and `PlacementScene` already provided receivers with the default
`groundShadows = true` (since 4.83.0, only `PlacementScene` does by default). Adding another receiver can darken the same shadow twice.
The separate soft shadow under a floor or tabletop model became off by default in 4.81
and is on again since 4.83.0. On 4.81 and 4.82, set `state.showsContactShadow = true` on the state shared by
`AutoPlacementScene` and `AutoPlacementModel`. Wall placements never draw it.

**Check your session settings.** With no `depthMode` or `sessionConfiguration`,
`ARSceneView` and the deprecated `ARScene` alias now request `AUTOMATIC` depth on
supported devices to hide marks behind real objects. Depth costs processing time and
battery. Changing the mode can briefly interrupt tracking.

- To keep visible marks without requesting depth, pass `planeDepthOcclusion = false`.
  This also skips the marks' depth test if you explicitly enable depth for another feature.
  Once requested, the implicit depth stays on until the session closes: turning off
  `planeRenderer` or `SceneUnderstanding.planeVisualization` later only hides the marks.
  From 4.81.0 to 4.82.0 it also switched depth off on the running session, which could
  crash ARCore ([#5931](https://github.com/sceneview/sceneview/issues/5931)): update, or pass
  `planeDepthOcclusion = false`.
- Changing `depthMode` yourself on a running session could crash ARCore the same way. Depth
  still turns on at once, but a mode that runs now stays in ARCore until the session resumes
  from a pause of at least a second, or closes; `session.config` reads the mode you asked for.
  After a switch from `RAW_DEPTH_ONLY` to `AUTOMATIC`, ARCore therefore still has raw depth
  alone: `frame.acquireDepthImage16Bits()` throws `IllegalStateException`, and
  `Frame.depthImage()` returns `null`. To switch for good at once, wrap the view in
  `key(depthMode) { ARSceneView(depthMode = depthMode) { … } }`.
- In `PlacementScene` and horizontal `AutoPlacementScene`, the implicit request lasts
  for the session once `planeRenderer` or `state.showsPlaneGuide`, respectively, has been true.
  The marks fade after placement and return during adjustment. Sampling stops once they
  fade, but gestures leave ARCore's depth mode unchanged. Set the corresponding flag to
  `false` from the start to skip the guide and its request. Wall placement explicitly requests depth
  for wall hits.
- A `sessionConfiguration` callback starts with the requested mode or `DISABLED`.
  Even if you only change an unrelated option, set `config.depthMode` in the callback
  if you need depth. Leave it disabled to keep a horizontal guide without depth.
- Raw `frame.hitTest(x, y)` results can now include `DepthPoint` because ARCore shares
  depth across the session. For plane placement, require a tracked, unsubsumed `Plane`
  and a hit inside its polygon. The default drag handler skips implicit depth hits.

**Model occlusion requires explicit depth.** Implicit depth only hides marks, even with
`SceneUnderstanding.Full` or a camera stream that has occlusion enabled. To hide models
behind real objects, enable both settings in `ARSceneView`.

```kotlin
ARSceneView(
    depthMode = Config.DepthMode.AUTOMATIC,
    sceneUnderstanding = SceneUnderstanding(occlusion = true),
) { /* Model nodes */ }
```

Import `com.google.ar.core.Config` and `io.github.sceneview.ar.scene.SceneUnderstanding`.
In `AutoPlacementScene`, set `config.depthMode` in `sessionConfiguration` and enable
`cameraStream.isDepthOcclusionEnabled` on the supplied stream.

### Automatic placement defaults

**Check for a measured plane.** Once the asset is ready, `SURFACE` checks the center
ray and visible plane centers for an upward-facing plane 0.25–3 m away. After 600 ms
of tracked search without a usable plane, it tries an estimated floor using ARCore
Instant Placement. This adds no Depth API request. Set `state.estimatedFallbackMillis = null`
to require a detected surface for initial placement. `WALL` always waits for a wall.

A world anchor holds the estimate while you pan. The model eases onto a refined world
anchor or a plane under the object. If neither succeeds within five seconds of eligible
tracking time, it stays at the estimated height. Gestures, interrupted moves, camera or
anchor tracking loss, session pauses and frame gaps over 250 ms pause the clock.

- Use `result.planeOrNull`. Even in `SURFACE`, `result.plane` throws for an estimate.
  `onPlaced` fires once. Read `result.anchor` when you need it because refinement,
  dragging and Recenter can replace it.
- A refined world anchor or a timed-out estimate can have both `state.isSettled` and
  `state.isEstimated` set to `true`. The Cloud Anchors demo disables the fallback and
  sets `config.instantPlacementMode = Config.InstantPlacementMode.DISABLED`. It only
  maps and hosts when `state.isSettled && !state.isEstimated`.

**Screen-wide gestures.** Drag, twist or pinch anywhere on screen. Double-tap
to switch between 100% and the last resized scale. A tap on empty space deselects.
Automatic placement has no reticle. The footprint ring appears only during adjustment.

Detected surfaces limit drags to tracked polygons within 3 m. If you know the support
is the floor, set `state.allowsOffPolygonFloorDrag = true` to slide past its edge at
the same height, up to 5 m away. The floor must be the lowest tracked upward-facing
plane at least 1 m below the camera. A low table can qualify before ARCore detects
the floor. `state.showsContactShadow` draws a soft shadow beyond the edge (on by default since 4.83.0).
An estimated floor has no polygon and allows dragging up to 5 m with either setting.

**Recenter queues a move.** `state.recenter()` returns `true` when queued and `false`
for walls, missing placements or unavailable tracking. A center hit must match the
tracked floor height. Disabling instant placement also disables estimated moves.
Losing camera tracking cancels the request silently. After two seconds or five failed
attempts, the original anchor stays in place. Call `ARHapticFeedback(state)` in
your composable to receive `ARHapticEvent.InvalidMove` feedback on failure.

### From `PlacementScene` to `AutoPlacementScene`

`PlacementScene` and `WallPlacementScene` are deprecated at warning level. Existing
binaries still link and products that require several objects placed by tap can keep using
the legacy composables. If warnings fail your build, add `@Suppress("DEPRECATION")`
at those call sites during migration.

In manual `PlacementScene`, the center reticle hides when the hit is within 15 cm of
a visible `AnchorNode` after placement and returns when aimed elsewhere. The distance
follows the anchor, so a model offset can shift the visible object. Set `showReticle = false`
for a custom cursor or `fadePlaneOnFirstPlacement = false` to keep the marks visible.

Before, the named `onPlaced` block composed a model for each anchor created by tapping.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Suppress("DEPRECATION")
@Composable
fun ManualPlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
                    ModelNode(modelInstance = instance, isEditable = true)
                }
            }
        },
    )
}
```

With `AutoPlacementScene`, load the model before setting `assetReady`. Pass the same
`AutoPlacementState` to the scene and model. `AutoPlacementModel` owns grounding and
manipulation. Remove the old `AnchorNode` wrapper for this model.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "models/chair.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```

For a wall, set `surface = PlacementSurface.WALL`. Review any manual mount height, seam
callbacks and `PlacementController`-based actions when migrating, since automatic placement
owns one object and chooses the wall contact point. Use `sceneContent` for other anchors
and `onPlaced` for one-shot placement notifications.

## SceneView 4.79.x → 4.80.0 (Android)

This release has three breaking changes.

### Build floor and dependencies ([#5701](https://github.com/sceneview/sceneview/pull/5701))

**What your app needs to use this release.** These are the settings the `consumer-floor` CI job builds a
client app with:

- `compileSdk` 37 and Kotlin 2.3. Filament, which SceneView depends on, requires both. An app on
  `compileSdk` 36 with Kotlin 2.2 fails only on Filament's requirements, not on SceneView's.
- JVM target 11 or 21: both build.

**What changed in SceneView's own artifacts.** `sceneview` and `arsceneview` now declare
`minCompileSdk` 35, Kotlin 2.2 metadata and JVM 11 bytecode. SceneView no longer raises your app's
floor by itself; Filament still does, and your app's floor will drop when Filament's does.

**Dependencies.**
SceneView now declares `dev.romainguy:kotlin-math` 1.6.0, Compose BOM 2026.06.01
and `androidx.core:core-ktx` 1.18.0. If your app relied on SceneView to supply
kotlin-math 1.7+, Compose 1.12 or Core 1.19, declare the versions you use in
your app's `dependencies` block.

**Building SceneView from source** is separate from all of the above: it uses the toolchain pinned
in `gradle/libs.versions.toml` and `compileSdk` 37.

### AR camera colors and custom color grading ([#5435](https://github.com/sceneview/sceneview/pull/5435))

`createARView` now uses Filmic tone mapping with Filament's luminance scaling, paired with its exact
inverse in the camera, video, view-texture, semantics-overlay and splat materials. Shadows darken the
camera image without an orange halo, and bright saturated models keep more of their color.

- If you do not set a `ColorGrading` on your AR view, nothing to do.
- If you set a custom Filmic `ColorGrading`, add `.luminanceScaling(true)` to its builder. Without it,
  camera colors shift: a camera pixel `#2196F2` displays as RGB 0/151/217.

### `ModelNode.stopAnimation()` is a member ([#5663](https://github.com/sceneview/sceneview/pull/5663))

`ModelNode` now has a final, deprecated `stopAnimation()` member, so the no-argument call compiles
without an import. Its warning points to `playingAnimations.clear()`.

- If a subclass of `ModelNode` declares its own `stopAnimation()`, it no longer compiles. Rename
  or remove it, and call `playingAnimations.clear()` where you need to stop every animation.

## SceneView 4.69.x to 4.70.0 (Android) — camera permission recovery `SettingsWithRequest`

Replace `ARCameraPermissionRecovery.RequestWithSettings` (4.69.6 and 4.69.7) with
`ARCameraPermissionRecovery.SettingsWithRequest`. Settings remains the primary action and
another permission request remains the secondary action. The old name is a deprecated alias
and existing source still compiles. The enum still has three entries, in the same order:
`Request`, `SettingsWithRequest`, `Settings`; use these in exhaustive `when` expressions.

## SceneView 4.53.x to 4.54.0 (Android) — `rememberMediaPlayer` returns a `MediaPlayerState`

### The video player is prepared off the main thread, and says when it fails

`rememberMediaPlayer` used to call the blocking `MediaPlayer.prepare()` during composition — a
frozen frame for a long clip, an ANR for a slow one — and turned every failure into `null`, which
was also what it returned for nothing at all: a missing asset and an unsupported codec looked the
same as a video that was fine, and `VideoNode(videoPath = …)` then rendered nothing without a word.

It now prepares the player with `prepareAsync()` and returns where it stands:

```kotlin
sealed interface MediaPlayerState {
    data object Preparing : MediaPlayerState
    class Ready(val player: MediaPlayer) : MediaPlayerState
    class Failed(val cause: Exception) : MediaPlayerState
}
```

```kotlin
// Before
val context = LocalContext.current
val player = rememberMediaPlayer(context, assetFileLocation = "videos/promo.mp4", autoStart = true)
SceneView {
    player?.let { VideoNode(player = it, position = Position(z = -2f)) }
}

// After
SceneView {
    when (val video = rememberMediaPlayer("videos/promo.mp4", autoPlay = true)) {
        is MediaPlayerState.Ready -> VideoNode(player = video.player, position = Position(z = -2f))
        is MediaPlayerState.Failed -> Unit // video.cause says why: show your own fallback
        MediaPlayerState.Preparing -> Unit // not ready yet: show your own placeholder
    }
}
```

`VideoNode(videoPath = …)` keeps its shape and gains `onError`:

```kotlin
SceneView {
    VideoNode(
        videoPath = "videos/promo.mp4",
        position = Position(z = -2f),
        onError = { cause -> videoError = cause }
    )
}
```

**Key differences:**

- **`rememberMediaPlayer(context, assetFileLocation, isLooping, autoStart): MediaPlayer?` is
  removed outright — there is no deprecated overload.** Both video APIs are
  `@ExperimentalSceneViewApi`, and a nullable player cannot tell "not ready yet" from "never will
  be". The parameters are now `(fileLocation, isLooping, autoPlay)`: no `context` (it is read from
  the composition), `assetFileLocation` → `fileLocation`, `autoStart` → `autoPlay` (the name
  `VideoNode(videoPath, autoPlay)` already used).
- **The first composition never has a player.** Code that read `player.videoWidth` or called
  `player.seekTo(…)` right after `rememberMediaPlayer` must move under the
  `is MediaPlayerState.Ready` branch.
- **`fileLocation` and `videoPath` accept a URL.** A location with a scheme (`https://`, `file://`,
  `content://`, `android.resource://`) is streamed or read from there; a location without one is
  still a path under `assets/`. A streamed URL uses the `INTERNET` permission the library declares.
- **`isLooping` and `autoPlay` are reactive.** They were read once; they are now applied each time
  they change, so `autoPlay = isPlaying` is a play/pause button. If you start and pause the player
  yourself, pass `autoPlay = false` and leave it there.
- **A failure reaches you, once.** `MediaPlayerState.Failed.cause` (or `onError`) is the exception
  thrown while opening the source — a `FileNotFoundException` for a missing asset — or a
  `MediaPlayerException(what, extra)` with the codes the player reported. It is also logged once,
  at warning level, under the `MediaPlayerState` tag.
- **Do not release the player.** It is released when the location changes and when the call leaves
  the composition, as before. The asset descriptor, which used to leak, is now closed as soon as
  the player has its source.
- **Your own `MediaPlayer`** still goes to `VideoNode(player = …)`. Prepare it with
  `prepareAsync()` and hand it over from `setOnPreparedListener`; `MediaPlayer.create(…)` and
  `prepare()` inside `remember { }` block the main thread exactly as the old helper did.

### `Node.worldRotation` reads the same Euler angles as `Node.rotation`

Through 4.53.0 the two getters used two conventions. `rotation` is ZYX and reads back what was
written; the `worldRotation` getter returned kotlin-math's `Mat4.rotation`, which is YXZ with the
yaw sign negated. Its setter was ZYX all along, so `node.worldRotation = node.worldRotation`
turned any node that had yaw.

| Written `rotation` (no parent) | `worldRotation` through 4.53.0 | `worldRotation` now |
|---|---|---|
| `(0, 30, 0)` | `(0, -30, 0)` | `(0, 30, 0)` |
| `(20, 30, 15)` | `(12.05, -33.68, 13.25)` | `(20, 30, 15)` |
| `(0, 120, 0)` | `(0, -120, 0)` | `(180, 60, 180)` |
| `(20, 0, 0)`, `(0, 0, 15)` | unchanged | unchanged |

Only the **`worldRotation` getter** changes. `rotation`, `worldQuaternion`, `worldTransform`,
both setters and what is drawn on screen are untouched.

- **If you negated `worldRotation.y`** to line it up with `rotation.y`, drop the negation.
- **If you read a heading from `worldRotation.y`**, read it from `worldQuaternion` instead. Y is
  now the middle angle of a ZYX triple and stays within ±90°: past a quarter turn the same
  orientation reads as `(180, 60, 180)`, exactly as `rotation` has always done.
- **If you rebuilt the orientation** with
  `Quaternion.fromEuler(Rotation(x, -y, z), RotationsOrder.YXZ)`, use
  `Quaternion.fromEuler(node.worldRotation)` — or `node.worldQuaternion` directly.

---

## SceneView 4.37.x to 4.38.0 (Android) — `isRendering` replaced by `frameRatePolicy`

### `SceneView(isRendering:)` is removed; render-on-demand is the default

A `SceneView` no longer renders every vsync for as long as it is composed. The new
`frameRatePolicy` parameter defaults to `FrameRatePolicy.OnDemand()`: the library tracks what makes
the picture change, holds the display's full cadence while anything is happening, then draws a
short tail of settle frames and parks the loop.

`isRendering: Boolean` is **removed outright — there is no deprecated overload.** Keeping one
would have meant two parameters that can disagree about the same thing, and the boolean's whole
contract ("you work out when the scene is dirty") is precisely what the new default replaces.

```kotlin
// Before — you computed "is anything dirty" yourself and fed it in
var isDirty by remember { mutableStateOf(true) }
LaunchedEffect(dirtyToken) {
    isDirty = true
    delay(200)
    isDirty = false
}
SceneView(isRendering = isAnimating || isInteracting || isDirty) { /* … */ }

// After — that is the library's job now
SceneView { /* … */ }
```

**What keeps your scene awake:** a gesture or camera motion, an active node (animation,
physics, video, hosted view), an async load, mirroring, pending framing, or a non-null
`SceneView(onAnimationFrame = …)` driver. `SceneView(onFrame = …)` is an observer and does **not**
keep the loop awake. Subscribing to `onAnimationFrame` also wakes an already parked scene;
passing `null` lets it draw its settle tail and park again. The driver runs before scene updates
on each render-loop tick, even when the GPU declines to present; `maxFps` still caps presentation.

**Key differences:**

- `isRendering = true` (or omitting the parameter) becomes
  `frameRatePolicy = FrameRatePolicy.Continuous()` if you genuinely want a frame every vsync. If you
  never passed the parameter at all, the honest migration is usually to change **nothing** and take
  the new default.
- The `isDirty` state, the `dirtyToken`, the `LaunchedEffect { delay(200) }` window — **delete
  them, do not translate them.** Every source they were standing in for (touch, camera coast,
  animation, smooth transform, video, `ViewNode`, splat sort, async load, mirrorer, auto-fit, node
  added/moved/removed, visibility, geometry, material swap, surface resize, lifecycle resume) is
  now tracked by the library.
- **Never invalidate from a recomposition, and never write Compose state from `onFrame`.** The
  library asks for a frame from the thing that changed, never from the fact that a recomposition
  happened — and your screen should do the same. A counter that writes snapshot state on every
  presented frame recomposes its host on every presented frame; if any of that feeds back into the
  scene, the screen is measuring its own loop rather than the scene's. `DebugStats` holds plain
  fields and `DebugOverlay` reads them on a 250 ms tick, which is the pattern to copy.
- **A `ViewNode` keeps the scene awake while its view is drawing, and only then.** The hosted
  Android `View` animates on its own schedule — a ripple, a spinner, a cursor, an inner fling, a
  recomposition of hosted Compose content — and
  the library cannot see inside it, so the node reports itself active from the one thing that is
  observable: every buffer the view hierarchy queues onto its `SurfaceTexture`. An animating view
  therefore holds the full cadence for as long as it animates, and a view that has finished drawing
  parks with the rest of the scene. A `VideoNode` answers the same way, plus a direct read of
  `player.isPlaying`.
- Pre-compiled consumers must recompile. A caller passing nine or more **positional** arguments
  gets a type error at slot 9 rather than a silent behavior change — the slot went from `Boolean`
  to `FrameRatePolicy`.
- `maxFps` is new, and it is an argument of both modes rather than a policy of its own:
  `OnDemand(maxFps = 30)` renders on demand and, when it does render, never faster than 30 fps;
  `Continuous(maxFps = 30)` is a steady 30 fps. Either way the display is voted `maxFps` rather
  than the panel maximum. `null` (the default) means the display's own cadence.
- **Direct Filament edits are the one thing the default cannot see.** Anything written below the
  scene graph leaves nothing to invalidate on. The full list, and it is a list rather than an
  example, because the cost of missing one is a frozen image:
  - a `MaterialInstance` parameter (Filament's own `setParameter`) on an instance you already hold;
  - a light property written through `LightManager` rather than through the node;
  - a `Skybox` or `IndirectLight` assigned straight onto the Filament `Scene`;
  - morph-target weights and bone transforms written through `RenderableManager`;
  - an external `Stream` — a camera or video surface — pushing new content;
  - `View` options changed at runtime (bloom, ambient occlusion, dynamic resolution, blend mode)
    on a `View` you own.

  For all of them: call `node.requestRender()` on a node you hold, or take the new
  `renderInvalidator` parameter with `rememberRenderInvalidator()` and call
  `invalidator.requestRender()` after the edit. Call it on the main thread — post to it from a
  background upload rather than calling across. The request returns
  immediately, and there is no "await one frame" API. The next `onFrame` reports a submission: a
  `PixelCopy` or a screenshot taken then can still show the previous image.
- **`ARSceneView` does not take this parameter.** With a surface, its loop follows the live
  camera. It skips the *GPU submit* when ARCore returns a duplicate `Frame.timestamp` and
  nothing in the scene changed —
  `session.update()` still runs every vsync, so tracking, anchors and plane detection are
  unaffected.

**Action:** delete the `isRendering` argument and the dirty-tracking behind it. Pass
`frameRatePolicy = FrameRatePolicy.Continuous()` only if your scene is driven by something the
library cannot observe — an external simulation writing into Filament each frame, a custom
`Renderer` hook, a texture updated off-thread.

### Where the line is: SDK mutators invalidate, raw Filament objects do not

This is the one rule to carry out of the migration, and it is the adoption risk the whole default
turns on — a missed invalidation does not crash, log or fail a test. It shows the previous frame,
forever, and reads as "the slider is broken".

**Anything you change through a SceneView type asks for its own frame.** Setting
`lightNode.intensity`, `lightNode.color`, `lightNode.lightDirection`, `cameraNode.setExposure(…)`,
a projection, `focusDistance`, a node's transform, `materialInstance` / `setMaterialInstanceAt`,
`setGeometry`, `setLayerVisible`, morph weights or bone matrices *through the node*, shadow flags,
priority, culling, blend order — all of these invalidate on their own. From 4.83.1, so do an
animation that starts, a node's `onFrame`, and the setters of `io.github.sceneview.material`
(`setColor`, `setBaseColorFactor`…). You do not call `requestRender()` after them, and you do not need `Continuous()` to make them show.

The same goes for `scrollUpdate()`, `grabUpdate()` or `doubleTapZoom()` called from a button on one of
SceneView's camera manipulators. Only a `CameraManipulator` class you wrote yourself still needs
`renderInvalidator.requestRender()` after a move that no touch on the scene made.

**Anything you change on a raw Filament object does not.** The SDK hands these out and never sees
them again, so nothing is left to observe the write:

```kotlin
// Raw Filament object → the SDK cannot see this. Ask for the frame yourself.
indirectLight.intensity = 30_000f
indirectLight.setRotation(rotation)
materialInstance.setParameter("roughnessFactor", 0.2f)
view.ambientOcclusionOptions = options
scene.skybox = skybox
lightManager.setIntensity(instance, lux)   // through the manager, not the node

renderInvalidator.requestRender()          // ← the missing line
```

Take the invalidator with `rememberRenderInvalidator()` and pass it as
`SceneView(renderInvalidator = …)`, or call `requestRender()` on any node you hold. The rule of
thumb that costs nothing to apply: **if the type you are writing to came from `com.google.android
.filament`, ask for a frame.**

Measured, so it is not hypothetical: a demo screen dragging *Environment rotation* from 302° to
100° and *Exposure* from 1.00 to 2.72 on a parked scene produced **0** frames and a viewport still
lit the old way. Both writes went into an `IndirectLight`.

### Check your app for heuristics that read the frame rate

This is the failure mode that survives the mechanical migration, because it compiles, it is in
*your* code, and it looks like it is measuring something else.

**Any heuristic built on a run of closely spaced frames breaks under `OnDemand`.** The pattern is
always some form of "I will believe the scene is up once I have seen N frames within M
milliseconds of each other" — a loading cover, a splash dismissal, a warm-up probe, an "is the GPU
keeping up" check. It worked because every `SceneView` drew every vsync forever, so frames were a
clock you could count on. They are not a clock any more. A finished scene presents a short settle
tail and parks: our own demo app measured **3 frames in 10 s** on a fully drawn model, and its
loading cover — which wanted 8 frames within 250 ms of each other — never lifted. At 12 s the
scaffold replaced the spinner with a "Still loading…" card, over a scene that had been complete
for ten seconds. Nudging the camera restarted the loop, satisfied the streak and dismissed the
card, which is the tell: the signal was reading the frame rate and reporting it as progress.

**A readiness signal must never depend on cadence — a parked scene is a ready scene.** Rewrite the
rule to count frames without looking at the intervals between them, and if what you actually need
is "has the GPU finished", ask the GPU: `Engine.flushAndWait()` blocks until the backend has
executed the queued work, which is the fact the timing was being used to guess. Two presented
frames are enough to start that question, because Filament refuses a new frame while the driver is
behind — a second accepted submission is itself the evidence that the first was drained.

Do **not** fix this by holding the loop awake to feed the heuristic. That re-creates exactly the
drain this release exists to remove, and hides the bug instead of closing it.

### `onFrame` cannot be what keeps your loop awake

The same shape, one level down, and it is the one that costs you a screen rather than a cover.

`onFrame` fires **once per submitted frame, right after that frame was handed to the GPU**. Under
`Continuous` that was indistinguishable from "every vsync, forever", so it became the natural home
for anything per-frame: advancing an animation clock, stepping a physics simulation, driving a
turntable, syncing an audio listener pose. Under `OnDemand` it closes on itself. Nothing else
invalidates the scene, so the loop settles and parks; parked means no presented frame; no presented
frame means no `onFrame`; and the clock that was going to ask for the next frame is the one that
just stopped running. The screen does not stutter — it freezes on open, with a fully drawn, entirely
correct first frame, which is why it reads as "the animation is broken" and not as "the loop
stopped".

Two things to check in every per-frame callback you own:

- **Does it drive motion?** Move it to `SceneView(onAnimationFrame = …)`. A non-null callback
  declares continuous activity under `OnDemand()` without `requestRender()` or a policy switch.
  Pass `null` while paused. Use `FrameRatePolicy.Continuous()` for work driven outside this callback.
  A node, a light or, from 4.83.1, a material that `onFrame` changes does ask for one more frame, so
  a motion that never pauses keeps playing there. Its first half second without a change ends it.
- **Does it apply a change the user just made?** Then apply it **outside** `onFrame` and request the
  frame after: `onFrame` runs after submission, so a pose written there lands in the *next* frame.
  One `requestRender()` would draw the old pose, then park one frame behind, permanently.

Tie the subscription to the state that decides — `isPlaying`, `isReplaying`, "is this band on
screen". Changing `onAnimationFrame` from `null` to a callback wakes a parked loop automatically
and queues a presentation. If a short animation ends before `maxFps` allows a frame, its final
edits remain pending until the cap permits presentation, even after the callback is cleared.
For example:

`SceneView(onAnimationFrame = if (isPlaying) animationDriver else null) { … }`, where
`animationDriver` has type `(Long) -> Unit`.

The subscription must follow the motion, not a flag only a gesture clears. A driver held by
`isReplaying`, where `isReplaying` goes false only when the user presses Reset, is the same lie as a
loader that never resolves: the spheres stop bouncing, the flag stays true, and the screen renders a
frozen picture at 57 fps until someone touches it. Tie the declaration to the thing that is actually
moving.

### Animation drivers hold the loop open; `SceneView(onFrame = …)` does not

The callback you drive from keeps the loop awake; the callback you watch from does not:

| | when it runs | effect on the loop |
|---|---|---|
| `SceneView(onAnimationFrame = …)` | before scene updates and rendering | **pins** — pass `null` to let the scene park |
| `SceneView(onFrame = …)` | after its frame was submitted | **none** by itself — it is an observer; only a change it writes asks for one more frame |
| `node.onFrame = { … }` | before the frame is drawn | **pins** — a non-null slot asks for a frame every tick |

`Node.onFrame` is a *driver*: custom per-frame simulations and procedural motion step there, and a driver that only runs
when a frame happens could never produce the first one. So setting it is read as "keep rendering",
and `node.onFrame = null` is how you stop asking. A transform written there is on screen in the same
frame — it runs ahead of the GPU submit, not after it.

Two consequences worth knowing before you go looking for a leak:

- **A node you hand an `onFrame` to will not let its scene park.** That is the safe default, and it
  is under your control. If the callback only *observes*, hold the value in Compose state instead.
- **The library's own per-frame work does not go through that slot** and does not pin anything.
  `BillboardNode` (and `TextNode`, which is one) re-orients only when the camera has actually moved;
  a settled `PhysicsNode` reports itself idle; `rememberModelAnimationState` observes without
  costing you a frame. Before 4.37 every one of them quietly held its scene at full cadence — a
  screen with two `TextNode`s on it ran at 57 fps on a still picture. None of this needs a change in
  your code.

---

## SceneView 4.14.x to 4.15.1 (iOS, end of life) — native Apple camera modes added to `CameraControlMode`

### Three new `CameraControlMode` cases — `.none`, `.tilt`, `.dolly`

`CameraControlMode` now exposes three **native Apple** cases that delegate to
`realityViewCameraControls(_:)` introduced in iOS 18 / macOS 15:

| New case | Behavior | SDK requirement |
|---|---|---|
| `.none` | Disables all gesture interaction | iOS 18+, macOS 15+ |
| `.tilt` | Tilt camera up/down about horizontal axis | iOS 18+, macOS 15+ |
| `.dolly` | Move camera forward/back along look direction | iOS 18+, macOS 15+ |

**This is additive.** Existing code using `.orbit`, `.pan`, or `.firstPerson`
compiles and runs unchanged.

**visionOS note.** `realityViewCameraControls(_:)` is `@available(visionOS, unavailable)`.
On visionOS, `SceneView` automatically falls back to its custom gesture handlers.
No `#if os()` guards are required in app code.

```swift
// Before v4.15.1 — only 3 modes
.cameraControls(.orbit)    // .orbit | .pan | .firstPerson

// v4.15.1+ — 6 modes; native Apple modes available on iOS 18+ / macOS 15+
.cameraControls(.orbit)    // existing modes unchanged
.cameraControls(.none)     // lock all camera gestures (iOS 18+ / macOS 15+)
.cameraControls(.tilt)     // native tilt — Apple's realityViewCameraControls (iOS 18+ / macOS 15+)
.cameraControls(.dolly)    // native dolly — Apple's realityViewCameraControls (iOS 18+ / macOS 15+)
```

**Action:** no migration required. If you previously worked around the absence of
a "no gestures" mode by disabling the modifier entirely, you can now use
`.cameraControls(.none)`.

---

## SceneView 4.10.x to 4.11.0 (Android) — `CloudAnchorNode.host()` returns `HostCloudAnchorFuture`

### `CloudAnchorNode.host()` now returns the underlying ARCore `HostCloudAnchorFuture`

Pre-v4.11.0, `CloudAnchorNode.host(session, ttlDays, onCompleted)` returned `Unit`
and stored the in-flight future privately — apps had no way to cancel a pending
host request when the UI scope was leaving. The network round-trip ran to
completion regardless, whether or not the caller was still listening.

v4.11.0 surfaces the underlying ARCore [`HostCloudAnchorFuture`](https://developers.google.com/ar/reference/java/com/google/ar/core/HostCloudAnchorFuture)
as the return value so callers can cancel via `future.cancel()` — typically from
`DisposableEffect.onDispose { future?.cancel() }`. The same change applies to
`CloudAnchorNode.resolve(...)`, `TerrainAnchorNode.resolve(...)`, and
`RooftopAnchorNode.resolve(...)`.

**Why cancel.** Each pending host/resolve future is **one ARCore API request**.
Without explicit cancellation, the request runs to completion (a few seconds,
sometimes longer for cross-continent resolves) even after the user has
navigated away from the screen that started it. Host and resolve requests are
subject to the ARCore API quotas — see
[Google's Cloud Anchors developer guide](https://developers.google.com/ar/develop/java/cloud-anchors/developer-guide#api_quotas_for_host_and_resolve_requests).
Cancellation does **not** invoke the `onCompleted` callback (matches ARCore
semantics), so observers stay clean.

**Action — source compatibility.** Most call sites are unaffected — the new
return type is purely additive. The only break is for callers that wrote
`val unused: Unit = node.host(...)` or any test that asserts the return type is
`Unit`. Adjust the local binding and (recommended) cancel the future on dispose:

```kotlin
// pre-v4.11.0
DisposableEffect(anchorNode) {
    anchorNode.host(session, ttlDays = 1) { id, state -> /* ... */ }
    onDispose { /* nothing to cancel — the future was internal */ }
}

// v4.11.0 — capture the future, cancel on dispose to stop the pending request
DisposableEffect(anchorNode) {
    val future = anchorNode.host(session, ttlDays = 1) { id, state -> /* ... */ }
    onDispose { future.cancel() }
}
```

The same pattern applies to `CloudAnchorNode.resolve(engine, session, id) { ... }`,
`TerrainAnchorNode.resolve(...)`, and `RooftopAnchorNode.resolve(...)`. The
node's own `destroy()` lifecycle still calls `cancelHost()` internally, so an
app that doesn't cancel explicitly still cleans up on scene disposal — but it
pays the round-trip until destroy fires.

---

## SceneView 4.3.x to 4.4.0 (iOS, end of life) — true camera motion + skybox renders + mirror retired

### `Environment.showSkybox = true` now actually paints the HDR as background

Pre-v4.4.0 the flag set up IBL lighting from the HDR but never rendered the HDR
as the scene background — the void stayed neutral. v4.4.0 wires the HDR resource
through `RealityViewContent.environment = .skybox(...)`.

**Action**:

- If your app set `showSkybox: false` to *explicitly* hide a background that was
  already invisible, you can leave the code as-is — `false` continues to render
  the neutral default.
- If your app set `showSkybox: true` and was depending on the void-background
  bug (e.g. compositing the scene over a custom SwiftUI background), explicitly
  flip to `showSkybox: false`. The IBL still lights your scene.

```swift
// pre-v4.4.0 (the bug)
.environment(.custom(name: "city", hdrFile: "city.hdr", showSkybox: true))
//                                                       ^^^^ silently ignored

// v4.4.0 (intended behavior)
.environment(.custom(name: "city", hdrFile: "city.hdr", showSkybox: true))
//                                                       ^^^^ now renders HDR as background
.environment(.custom(name: "city", hdrFile: "city.hdr", showSkybox: false))
//                                                       ^^^^ neutral background, IBL still applies
```

### Orbit + pan modes now physically move the perspective camera

Pre-v4.4.0 `applyCamera()` rotated + scaled the scene root while the perspective
camera stayed pinned at `[0, 0.3, 2]`. v4.4.0 positions the camera in world-space
via `CameraControls.cameraPosition()` so the skybox correctly wraps around the
camera as it orbits.

**Action**:

- Most apps need no code change — the apparent on-screen framing of existing
  scenes is preserved at the new defaults (the SceneView's internal `CameraControls`
  default `orbitRadius` was bumped from `5.0` to `2.0` to match the old camera
  distance, so a 1m model fills the same fraction of viewport).
- If your code reads `entities.root.scale` / `.orientation` via reflection,
  debug-overlay, or a custom modifier, those now stay at identity in orbit / pan
  modes. Migrate to `CameraControls.cameraTransform()` to recover the camera
  matrix.

### `CameraControls` defaults changed (BREAKING for direct constructors)

If your app constructs `CameraControls()` directly (rather than using the
`.cameraControls(_:)` modifier):

- `orbitRadius` default: `5.0` → `2.0` (camera-to-target distance, was unreachable
  through any public modifier before so this aligns with the SceneView's
  internal default)
- `minRadius` default: `0.5` → `1.0` (pinch-in floor — `0.5` clipped into 1m-extent
  models under the new true-camera path; `1.0` matches typical bundled demo content)

**Action**:

```swift
// pre-v4.4.0 implicit defaults
var controls = CameraControls()
// controls.orbitRadius == 5.0, controls.minRadius == 0.5

// v4.4.0 — bump explicitly if you want the pre-v4.4.0 framing for non-bundled content
var controls = CameraControls()
controls.orbitRadius = 5.0
controls.minRadius = 0.5
```

### FOV no longer bleeds from `firstPerson` pinch into `orbit` / `pan`

Pre-v4.4.0, pinching FOV down to e.g. 30° in `.firstPerson` then switching to
`.orbit` kept the 30° pinched FOV on the perspective camera (visible as a stuck
zoom-in). v4.4.0 writes the baseline `60°` FOV in orbit/pan regardless, and
mirrors `camera.fov` only in `.firstPerson`. On `.firstPerson` exit, `camera.fov`
itself is reset to `60` so the next entry starts fresh.

**Action**: no code change required — the previous behavior was a bug.

### Apple package support

The Apple package is frozen; see [End of life](end-of-life.md).

### Attribution

The skybox-renders + true-orbit camera fixes were ported with `Co-authored-by`
credit from [@radcli14](https://github.com/radcli14)'s
[sceneview-swift PR #1](https://github.com/sceneview/sceneview-swift/pull/1).

---

## SceneView 4.2.x to 4.3.0 (iOS, end of life) — silent-stub modes now active

### `.cameraControls(.pan)` and `.cameraControls(.firstPerson)` no longer silently orbit

In v4.2.0 these two modes existed in the enum but `applyCamera()` ignored
them — they produced orbit behavior at runtime. v4.3.0 wires them to
real per-mode handlers.

**Action**:

- Apps that called `.cameraControls(.pan)` *expecting* orbit behavior
  should switch to `.cameraControls(.orbit)` (or drop the modifier
  entirely — orbit is the default).
- Apps that called `.cameraControls(.firstPerson)` get FOV-zoom pinch
  instead of dolly. To keep the v4.2.0 orbit-with-dolly behavior,
  switch to `.orbit`.

```swift
// v4.2.0 (silent stub)
SceneView { /* ... */ }
  .cameraControls(.pan)   // actually orbited

// v4.3.0 (wired)
SceneView { /* ... */ }
  .cameraControls(.pan)   // now translates target; drop modifier for orbit
```

### Library-level auto-center is on by default

iOS v4.3.0 introduces an intermediate `contentRoot` Entity and translates
it on the first frame the scene's `visualBounds` is non-empty so the
centroid lands on the world origin. Most demos benefit; scenes that rely
on intentional off-center placement (carousels, dioramas, story-mode)
will see content re-center.

**Action**: append `.autoCenterContent(false)` for off-center-by-design
scenes.

```swift
// v4.2.0 — manual per-demo centring
SceneView { root in
    let model = ModelNode.load("hero.usdz")
    model.entity.position = .init(x: 0, y: -0.5, z: -2)  // intentional offset
    root.addChild(model.entity)
}

// v4.3.0 — opt out of library centring to keep the offset
SceneView { root in
    let model = ModelNode.load("hero.usdz")
    model.entity.position = .init(x: 0, y: -0.5, z: -2)
    root.addChild(model.entity)
}
.autoCenterContent(false)   // ← restore strict v4.2.0 placement
```

---

## SceneView 3.6.x to 4.0.0

4.0.0 is a **strictly additive** release for the SDK side. Existing 3.6.x code compiles and runs unchanged. The version bump reflects two new capabilities, not breaking changes.

### 1. New: AR Debug — Rerun.io integration

SceneView can now stream an ARCore / ARKit session to the [Rerun](https://rerun.io) viewer for scrub-and-replay debugging. See the full guide in the [llms.txt reference](https://github.com/sceneview/sceneview/blob/main/llms.txt).

Quick wire-up on Android:

```kotlin
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.rerun.rememberRerunBridge

@Composable
fun MyARScreen() {
    val debuggable = (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val bridge = rememberRerunBridge(enabled = debuggable)
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        onSessionUpdated = { session, frame ->
            bridge.logFrame(session, frame)
        }
    )
}
```

And on iOS (end of life):

```swift
import SceneViewSwift

struct MyARView: View {
    @StateObject private var bridge = RerunBridge(host: "192.168.1.42")

    var body: some View {
        ARSceneView()
            .onFrame { frame, _ in bridge.logFrame(frame) }
            .onAppear { bridge.connect() }
            .onDisappear { bridge.disconnect() }
    }
}
```

No breaking changes — this is a new `io.github.sceneview.ar.rerun` package on Android and a new `SceneViewSwift.RerunBridge` type on iOS. Nothing existing was touched.

### 2. New: `ARSceneView.onFrame` hook (iOS, end of life)

`SceneViewSwift.ARSceneView` gained a new `onFrame(_ handler:)` modifier mirroring Android's `onSessionUpdated` callback. Fires from the existing `ARSessionDelegate.session(_:didUpdate:)` without adding a second delegate. Used by the Rerun bridge, but useful for any per-frame custom logic (pose streaming, custom tracking analytics, etc.).

```swift
ARSceneView()
    .onFrame { frame, arView in
        // runs on the ARKit delegate queue — do NOT block
    }
```

### 3. Version bump — just the number

Update your Gradle references. SceneViewSwift, `flutter_sceneview` and `@sceneview-sdk/react-native`
are end of life: see [End of life](end-of-life.md).

```kotlin
// Before
implementation("io.github.sceneview:sceneview:3.6.2")
implementation("io.github.sceneview:arsceneview:3.6.2")

// After (4.0.0+)
implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
```

`4.0.0` and every later 4.x release are on Maven Central — use the current version shown above.

### 4. `sceneview-mcp` moved to the 4.x line

During the 4.0.0 release candidate, the 4.x line of the [`sceneview-mcp`](https://www.npmjs.com/package/sceneview-mcp) npm package shipped under the `@next` tag while `@latest` stayed on `3.6.4`. That is over: `@latest` is now on the 4.x line (with the Rerun integration docs), so the plain package name is all you need:

```json
"sceneview": {
  "command": "npx",
  "args": ["-y", "sceneview-mcp"]
}
```

There is also a **new** [`rerun-3d-mcp`](https://www.npmjs.com/package/rerun-3d-mcp) package (`@latest = 1.0.0`) that generates the Rerun integration boilerplate on demand:

```bash
npx rerun-3d-mcp
```

---

## SceneView 3.5.x to 3.6.0

SceneView 3.6.0 simplifies the API surface so that AI assistants and developers can write correct
code on the first try. All changes use `@Deprecated(replaceWith = ...)` — the Kotlin compiler will
auto-suggest fixes via IDE quick actions.

### 1. `Scene` composable renamed to `SceneView`, `ARScene` to `ARSceneView`

The `Scene { }` composable is renamed to `SceneView { }` and `ARScene { }` is renamed to
`ARSceneView { }`. This aligns Android naming with Apple (SwiftUI already uses `SceneView` and
`ARSceneView`) and avoids confusion with Filament's internal `Scene` class.

```kotlin
// Before
Scene(modifier = Modifier.fillMaxSize()) { /* nodes */ }
ARScene(modifier = Modifier.fillMaxSize()) { /* AR nodes */ }

// After (3.6.0)
SceneView(modifier = Modifier.fillMaxSize()) { /* nodes */ }
ARSceneView(modifier = Modifier.fillMaxSize()) { /* AR nodes */ }
```

`SceneScope` and `ARSceneScope` are **unchanged** — only the top-level composable names changed.

### 2. `CameraNode` composable renamed to `SecondaryCamera`

The `CameraNode { }` composable inside `SceneView { }` creates a non-active camera — it does NOT
become the scene's rendering camera. The name was misleading, so it's renamed to `SecondaryCamera`.

```kotlin
// Before
SceneView(cameraNode = rememberCameraNode(engine)) {
    CameraNode { /* secondary camera — name was confusing */ }
}

// After (3.6.0)
SceneView(cameraNode = rememberCameraNode(engine)) {
    SecondaryCamera { /* clearly named as non-primary */ }
}
```

The scene's active camera is still set via `SceneView(cameraNode = rememberCameraNode(engine))` —
this has NOT changed.

### 3. All geometry nodes now have uniform transform params

Every geometry composable (`CubeNode`, `SphereNode`, `CylinderNode`, `PlaneNode`, `LineNode`,
`PathNode`) now accepts the same `position`, `rotation`, `scale` trio. Previously, some were missing.

```kotlin
// Before — SphereNode had no rotation or scale
SphereNode(radius = 0.2f, materialInstance = mat)

// After (3.6.0) — all geometry nodes have the full trio
SphereNode(
    radius = 0.2f,
    materialInstance = mat,
    position = Position(x = 1f),
    rotation = Rotation(y = 45f),
    scale = Scale(2f)
)
```

### 4. `LightNode` — explicit params instead of dual lambdas

`LightNode` now exposes `intensity`, `direction`, and `position` as direct parameters instead of
requiring two separate `apply` / `nodeApply` lambdas.

```kotlin
// Before
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    apply = { intensity(100_000f); direction(0f, -1f, 0f) },
    nodeApply = { position = Position(0f, 5f, 0f) }
)

// After (3.6.0)
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    intensity = 100_000f,
    direction = Direction(0f, -1f, 0f),
    position = Position(0f, 5f, 0f)
)
```

### 5. `VideoNode` — convenience overload with asset path

New overload that handles `MediaPlayer` lifecycle automatically:

```kotlin
// Before — manual MediaPlayer setup
val player = rememberMediaPlayer(context, assetFileLocation = "videos/promo.mp4")
SceneView {
    player?.let { VideoNode(player = it, position = Position(z = -2f)) }
}

// After (3.6.0) — one-liner
SceneView {
    VideoNode(videoPath = "videos/promo.mp4", position = Position(z = -2f))
}
```

!!! note "Changed in 4.54.0"
    The "Before" lines are the 3.5 API. `rememberMediaPlayer` no longer takes a `context` nor
    returns a nullable player: see
    [`rememberMediaPlayer` returns a `MediaPlayerState`](#sceneview-453x-to-4540-android-remembermediaplayer-returns-a-mediaplayerstate).

### 6. New composables: `ShapeNode` and `PhysicsNode`

Both are now available directly in the `SceneView { }` DSL:

```kotlin
SceneView {
    ShapeNode(
        polygonPath = listOf(Position2(0f, 0f), Position2(1f, 0f), Position2(0.5f, 1f)),
        color = colorOf(0xFF2196F3.toInt())
    )
    var sphere by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }
    SphereNode(radius = 0.1f, materialInstance = mat, apply = { sphere = this })
    sphere?.let { PhysicsNode(node = it, restitution = 0.6f, floorY = 0f, radius = 0.1f) }
}
```

### 7. Swift: Declarative `SceneView` with `@NodeBuilder` (iOS, end of life)

SwiftUI `SceneView` now supports a declarative builder matching Android's `SceneView { }`:

```swift
// Before — imperative
SceneView { root in
    root.addChild(cube.entity)
    root.addChild(sphere.entity)
}

// After (3.6.0) — declarative
SceneView {
    GeometryNode.cube(size: 0.3, color: .red)
        .position(.init(x: -1, y: 0, z: -2))
    GeometryNode.sphere(radius: 0.2, color: .blue)
        .position(.init(x: 1, y: 0, z: -2))
}
```

### 8. Swift: `NodeGesture` automatic cleanup (iOS, end of life)

`NodeGesture` now tracks entities with weak references and automatically purges stale handlers.
Entity fluent extensions are available for cleaner syntax:

```swift
// Before — static calls only
NodeGesture.onTap(entity) { print("Tapped!") }

// After (3.6.0) — fluent chaining
entity.onTap { print("Tapped!") }
       .onDrag { translation in entity.position += translation }
```

---

## SceneView 3.1.x to 3.2.x

### New node types (non-breaking)

v3.2.0 adds 8 new node composables in `SceneScope`. No migration required — these are additive.

| Node | Purpose |
|---|---|
| `PhysicsNode` | Rigid body simulation (gravity, floor collision, sleep) |
| `DynamicSkyNode` | Time-of-day sun positioning and coloring |
| `FogNode` | Atmospheric fog (density, height, color) |
| `ReflectionProbeNode` | Local/global IBL override zones |
| `LineNode` | Single line segment between two points |
| `PathNode` | Polyline through ordered points |
| `BillboardNode` | Camera-facing image quad |
| `TextNode` | Camera-facing text label |

### Dependency management change

Sample apps now use the Gradle version catalog (`libs.*`) instead of hardcoded versions.
If you copied a sample `build.gradle` as a starting point, update your dependencies:

```kotlin
// Before (hardcoded)
implementation "androidx.compose.ui:ui:1.10.5"
implementation "androidx.compose.material3:material3:1.3.2"

// After (version catalog)
implementation libs.androidx.compose.ui
implementation libs.androidx.compose.material3
```

Or if you're not using a version catalog, bump to the latest versions listed in
`gradle/libs.versions.toml`.

### Edge-to-edge

All sample activities now call `enableEdgeToEdge()` before `setContent {}`. If you're
building on a sample, add it to your `onCreate`:

```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent { /* ... */ }
}
```

### 16 KB page-size alignment (API 35+, required for Play Store)

Google Play requires apps that target Android 15 (API 35) or higher to support 16 KB memory
page sizes on 64-bit devices. **From February 1, 2027**, Play blocks the release of an app update
that does not ([Android developer guide](https://developer.android.com/guide/practices/page-sizes)).

SceneView's native dependencies are already built for it: Filament (1.77.3) and ARCore (1.57.0)
ship 16 KB-aligned `.so` files. SceneView adds the AGP flag to its own library modules; your
**app-level** `build.gradle` / `build.gradle.kts` should opt in too:

```groovy
// app/build.gradle (Groovy DSL)
android {
    experimentalProperties["android.nativeLibraryAlignmentPageSize"] = "16k"
    // …
}
```

```kotlin
// app/build.gradle.kts (Kotlin DSL)
android {
    experimentalProperties["android.nativeLibraryAlignmentPageSize"] = "16k"
    // …
}
```

The flag handles packaging: it aligns the native libraries stored uncompressed in the APK/AAB.
It cannot fix a library whose ELF `LOAD` segments were linked for 4 KB pages. Any other prebuilt
`.so` your app ships must be rebuilt (NDK r28+, or `-Wl,-z,max-page-size=16384`) or replaced by a
16 KB build from its vendor. Sceneform 1.23 and older are such libraries: they bundle Filament
1.21 and an old ARCore.

Check the result with Android Studio's APK Analyzer (its *Alignment* column), Google's
`check_elf_alignment.sh`, or `zipalign -c -P 16 -v 4 app.apk`.

---

## SceneView 2.x to 3.x

SceneView 3.0 is a ground-up rewrite around Jetpack Compose. The core concepts are the same
(Filament engine, ARCore session, node graph), but the API is fully Compose-native. This guide
walks through every breaking change with before/after examples.

---

### 1. Dependency version

```kotlin
// Before
implementation("io.github.sceneview:sceneview:2.3.0")
implementation("io.github.sceneview:arsceneview:2.3.0")

// After
implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
```

---

### 2. `SceneView` — nodes move into the content block

The `childNodes` parameter is gone (`Scene(childNodes = …)` remains as a deprecated 2.x shim). Declare nodes directly inside the `SceneView { }` trailing lambda.

```kotlin
// Before (2.x) — Scene, nodes passed as a list
Scene(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    childNodes = rememberNodes {
        add(
            ModelNode(
                modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                scaleToUnits = 1.0f
            )
        )
        add(CylinderNode(engine = engine, radius = 0.1f, height = 1.0f))
    },
    cameraManipulator = rememberCameraManipulator()
)

// After — nodes declared as composables in the DSL
val modelInstance = rememberModelInstance(modelLoader, "models/helmet.glb")

SceneView(
    modifier = Modifier.fillMaxSize()
) {
    modelInstance?.let { instance ->
        ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
    }
    CylinderNode(radius = 0.1f, height = 1.0f)
}
```

Key differences:

- `engine` and `modelLoader` parameters have sensible defaults — you only need to provide them
  explicitly if you're sharing resources across multiple scenes.
- `rememberModelInstance` is async and returns `null` while loading. Use `?.let { }` to show the
  node only when ready. It triggers recomposition automatically.
- No more `add()` calls. The Compose runtime manages the node lifecycle.

---

### 3. Node hierarchy — `NodeScope` replaces `addChildNode`

```kotlin
// Before — imperative parent/child wiring
val parentNode = Node(engine).apply {
    addChildNode(
        ModelNode(modelInstance = helmet).apply {
            position = Position(y = 0.1f)
        }
    )
}

// After — declarative nesting via NodeScope
Node(position = Position(y = 0.0f)) {   // trailing lambda opens a NodeScope
    ModelNode(modelInstance = helmet, position = Position(y = 0.1f))
}
```

Every node composable in `SceneScope` accepts an optional `content` trailing lambda. Nodes
declared inside that lambda are automatically parented to the enclosing node.

---

### 4. `ARSceneView` — AR nodes move into the content block

```kotlin
// Before (2.x) — ARScene, nodes passed as a list
var anchor: Anchor? = null

ARScene(
    modifier = Modifier.fillMaxSize(),
    childNodes = rememberNodes { /* populated imperatively in onSessionUpdated */ },
    onSessionUpdated = { session, frame ->
        if (anchor == null) {
            anchor = frame.hitTest(centerX, centerY)
                .firstOrNull { it.trackable is Plane }
                ?.createAnchor()
                ?.also { a ->
                    childNodes.add(AnchorNode(engine, a).apply {
                        addChildNode(ModelNode(modelInstance = helmet))
                    })
                }
        }
    }
)

// After — state drives composition
var anchor by remember { mutableStateOf<Anchor?>(null) }

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    onSessionUpdated = { _, frame ->
        if (anchor == null) {
            anchor = frame.getUpdatedPlanes()
                .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                ?.let { it.createAnchorOrNull(it.centerPose) }
        }
    }
) {
    anchor?.let { a ->
        AnchorNode(anchor = a) {
            ModelNode(modelInstance = helmet, scaleToUnits = 0.5f)
        }
    }
}
```

The anchor state variable drives everything. When `anchor` becomes non-null, `AnchorNode` enters
the composition. When it is cleared, the node is removed and destroyed automatically.

---

### 5. Model loading — `rememberModelInstance` replaces synchronous creation

```kotlin
// Before — blocking, called inside rememberNodes or init
val instance = modelLoader.createModelInstance("models/helmet.glb")

// After — async, null while loading
val instance = rememberModelInstance(modelLoader, "models/helmet.glb")
// instance is null until the file is loaded, then recomposition fires
```

`rememberModelInstance` reads the file on `Dispatchers.IO` and creates the Filament asset on the
main thread, so it is both non-blocking and thread-safe.

---

### 6. `SurfaceType` and `isOpaque` — a transparent background

`surfaceType` picks the Android view that hosts the render; `isOpaque` still exists and decides
whether the background is cleared to transparent. To see Compose content *behind* the scene, pass
`isOpaque = false` and an environment without a skybox. To draw a button or a label *in front of* it,
pass `SurfaceType.TextureSurface` too: a transparent `SurfaceView` lies over the window.

```kotlin
SceneView(
    surfaceType = SurfaceType.TextureSurface,   // TextureView: composited with the Compose layers
    isOpaque = false,                           // translucent blend mode, clear alpha 0
    environment = rememberEnvironment(environmentLoader, isOpaque = false), // no skybox
)

SceneView(surfaceType = SurfaceType.Surface)    // SurfaceView, opaque, best performance (default)
```

`TextureSurface` alone still renders an opaque black background.

---

### 7. `ViewNode` — Compose UI as a 3D surface

From 4.87, use `ViewNode { … }` inside `SceneView` or `ARSceneView`.

```kotlin
SceneView {
    ViewNode { Card { Text("Hello from 3D!") } }
}
```

Coming from `ViewNode(windowManager = manager)`: [what changes in 4.87](#viewnode-no-longer-needs-a-window-manager-6254).

See [ViewNode](nodes.md#viewnode) for AR positioning and window limitations.

---

### 8. Activity / Fragment structure

All samples (and the recommended app structure) have moved from Fragment + XML layout to a single
`ComponentActivity` with `setContent { }`. There is no Fragment API in 3.0.

```kotlin
// Before — Fragment with layout inflation
class MainFragment : Fragment() {
    override fun onCreateView(...) = layoutInflater.inflate(R.layout.fragment_main, ...)
    override fun onViewCreated(view: View, ...) {
        val sceneView = view.findViewById<ARSceneView>(R.id.sceneView)
        sceneView.onSessionUpdated = { ... }
    }
}

// After — Activity with Compose
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ARSceneView(modifier = Modifier.fillMaxSize()) {
                // AR content here
            }
        }
    }
}
```

---

### 9. Sceneform / legacy Java classes

The legacy `com.google.ar.sceneform.*` packages are gone in 4.x — replace imports such as
`com.google.ar.sceneform.rendering.Color` with `io.github.sceneview.math.Color` / `colorOf(...)`.
The collision types under `io.github.sceneview.collision.*` remain in Kotlin (in `sceneview-core`)
under the same package path.

---

### Summary checklist

| Change | Action |
|---|---|
| Bump dependency to `{{ sceneview_version }}` | Update `build.gradle` |
| Remove `childNodes = rememberNodes { }` | Move node declarations into `SceneView { }` |
| Replace `add(ModelNode(...))` | Use `ModelNode(...)` composable directly |
| Replace `addChildNode(...)` | Use nested `NodeScope` content lambda |
| Replace `modelLoader.createModelInstance(...)` | Use `rememberModelInstance(modelLoader, path)` |
| Transparent background | `surfaceType = SurfaceType.TextureSurface` **and** `isOpaque = false` |
| Replace Fragment + XML layout | Use `ComponentActivity` + `setContent { }` |
| Replace imperative `anchor` node wiring | Drive with `mutableStateOf<Anchor?>` |

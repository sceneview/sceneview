# SceneView recipes

**Do not improvise.** The complete screens of this page are compiled against the library by CI:
[loading, error and your own background](#loading-error-and-your-own-background),
[one object per tap](#one-object-per-tap), [a model on a picture](#a-model-on-a-picture),
[glasses on a face](#glasses-on-a-face), [switch animations](#switch-animations),
[shapes and colors](#shapes-and-colors) and [automatic placement](#place-a-model-in-ar). The other
patterns name the demo to read before you write code.

**The nodes have no import.** `ModelNode`, `Node`, `AnchorNode` and the others belong to the content of
`SceneView { }` and `ARSceneView { }`: `import io.github.sceneview.ModelNode` does not compile.

## Copyable samples

<!-- recipes-index:start -->
- [Animated Model with Controls](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md): Display an animated 3D GLB model in Jetpack Compose with a button to pause and resume one animation. (demo: `animation-physics`)
- [AR Face Filter](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-face.md): Build an Android AR face filter screen in Jetpack Compose using the front camera and ARCore face mesh tracking to render a translucent lit mask on the user's face. (demo: `ar-face`)
- [AR Plane Node & Room Surfaces](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-plane-node.md): Build an Android AR screen in Jetpack Compose with ARSceneView and PlaneNode that detects horizontal and vertical surfaces, traces each plane's growing polygon perimeter with distinct floor vs wall colors without blocking taps, and anchors a 3D model with a size label onto the detected floor. (demo: `ar-plane-node`)
- [AR Placement (automatic)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md): Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it. (demo: `ar-placement`)
- [AR Wall Placement](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-wall-placement.md): Build an Android AR screen in Jetpack Compose that hangs a framed picture on a wall automatically and lets the user drag it along the wall. (demo: `ar-placement`)
- [AR When ARCore Is Missing (3D fallback)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-without-arcore.md): Build an Android screen in Jetpack Compose that shows a product in AR with ARCore, offers to install Google Play Services for AR when it is missing, and shows the same 3D model without the camera on a phone that does not support AR.
- [Blender → SceneView Asset Pipeline](https://github.com/sceneview/sceneview/blob/main/samples/recipes/blender-to-sceneview.md): Export a 3D model from Blender as a GLB file and display it in an interactive Jetpack Compose viewer.
- [Object Exposure in AR (not the camera image)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md): Build an Android AR screen in Jetpack Compose where I tap to place a 3D model, with a slider that makes the model brighter or darker, from -2 to +2 stops, and leaves the camera image as it is.
- [Camera Paths with Playback Controls](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-path.md): Build a Jetpack Compose camera flight through 3D rings with SceneView. Place the camera keyframes at the ring centers, add a pause and play button, and let me drag a slider to inspect any frame. (demo: `camera-path`)
- [Contact Shadow (procedural, works on walls)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/contact-shadow.md): Display a wall-mounted 3D TV model in Jetpack Compose with a soft procedural contact shadow behind it on the wall. (demo: `contact-shadow-preview`)
- [Custom Geometry](https://github.com/sceneview/sceneview/blob/main/samples/recipes/custom-geometry.md): Draw a trefoil knot in Jetpack Compose with SceneView. Generate a ribbon mesh in Kotlin, give it smooth normals, and update its width with a slider without reloading the geometry. (demo: `custom-geometry`)
- [Frame Rate and Node Count](https://github.com/sceneview/sceneview/blob/main/samples/recipes/debug-overlay.md): Show a live frame rate, frame time and sphere count over a SceneView in Jetpack Compose. Switch between 27 and 125 spheres and let the scene stop drawing when the camera rests. (demo: `debug-overlay`)
- [Editable Model (Drag, Rotate, Scale)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/editable-model.md): Show a 3D model in Jetpack Compose that the user can drag, rotate with two fingers, and pinch to scale, with visual editing feedback. (demo: `camera-gestures`)
- [Environment Lighting (360° photo or HDR)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/environment-lighting.md): Render a 3D GLB model in Jetpack Compose lit by a 360° panorama photo or an HDR file, with its reflections on the model, the panorama in the background and the shadow of the model on the ground. (demo: `lighting`)
- [Finger Drawing in 3D](https://github.com/sceneview/sceneview/blob/main/samples/recipes/finger-drawing.md): Build a Jetpack Compose 3D sketchpad with SceneView. Turn each drag into a rounded TubeNode under my finger and let me switch between drawing and orbiting the sketch. (demo: `finger-drawing`)
- [Ground Shadow Catcher (3D scene)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md): Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor.
- [Tap a Part of a Model](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-parts.md): Build a Jetpack Compose 3D viewer using SceneView that detects which part of a GLB model was tapped with `onPartTap`, tints that part with `setColor`, shows its name and exact 3D hit coordinates when `hit.isExact` is true, places a marker on the surface, and lets the user reset. (demo: `picking-collision`)
- [Model Thumbnails](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-thumbnails.md): Build a Jetpack Compose gallery of GLB thumbnails with SceneView. Share one offscreen renderer across the grid, show each model from two angles, and handle loading and failed previews in each cell. (demo: `model-thumbnails`)
- [Display a 3D GLB model in Jetpack Compose (Model Viewer)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md): Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures. (demo: `model-viewer`)
- [Multi-Model Scene](https://github.com/sceneview/sceneview/blob/main/samples/recipes/multi-model.md): Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting. (demo: `model-viewer`)
- [Physics Simulation](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md): Build a Jetpack Compose 3D scene where tapping drops spheres that fall under gravity and bounce off a floor. (demo: `rolling-balls`)
- [Point & Ask — explain what the camera sees (on-device AI)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/point-and-ask.md): Build an offline Android AR screen in Jetpack Compose where tapping captures the camera frame and asks on-device Gemini Nano to describe what the camera sees. (demo: `point-and-ask`)
- [Procedural Geometry](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md): Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials. (demo: `geometry`)
- [3D Product Configurator](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-configurator.md): Build a 3D product configurator in Jetpack Compose with SceneView: load a hosted GLB model, let the user tap a part via ModelNode.onPartTap, customize its color, metallic roughness finish, or custom MaterialInstance, switch KHR_materials_variants editions, and reset parts safely. (demo: `product-configurator`)
- [Product Page (3D Hero + View in Your Space AR)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-page.md): Build an e-commerce product page in Jetpack Compose with a 3D GLB hero that orbits as the user scrolls, product details below it, and a View in your space button that switches to AR placement. (demo: `product-page`)
- [Spatial Audio](https://github.com/sceneview/sceneview/blob/main/samples/recipes/spatial-audio.md): Build a Jetpack Compose scene with a ball orbiting a listener. Make a looping mono sound follow the ball, turn the listener with the camera, and pause playback when the app goes into the background. (demo: `spatial-audio`)
- [Gaussian Splat Viewer](https://github.com/sceneview/sceneview/blob/main/samples/recipes/splat-preview.md): Build a Jetpack Compose Gaussian splat viewer with SceneView. Load a PLY, SPZ or SPLAT file, frame the subject, and use a slider to limit the number of splats without decoding the file again. (demo: `splat-preview`)
- [3D Text Labels](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md): Place camera-facing 3D text pills, custom bitmap billboards, and scene-anchored floor text in a Jetpack Compose 3D scene. (demo: `lines-paths`)
- [Interactive Compose UI in 3D](https://github.com/sceneview/sceneview/blob/main/samples/recipes/two-d-in-three-d.md): Use SceneView and Jetpack Compose to place a camera-facing button above a 3D sphere. Tap the button to switch the sphere between blue and gold and drag to orbit. (demo: `two-d-in-three-d`)
<!-- recipes-index:end -->

## 1. Model viewer (3D, GLB)
[`ModelViewerDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ModelViewerDemo.kt) — `ModelNode(modelInstance, scaleToUnits, centerOrigin)` with hero-orbit camera manipulator.

### Loading, error and your own background

`rememberModelInstance` is `null` while the model loads and also when it fails.
`rememberModelLoadState` tells them apart. The scene is black by default: `stage = SceneStage.Studio` (4.84) shows
your background. With your own `environment`, lights or camera, pass `surfaceType = SurfaceType.TextureSurface` and
`isOpaque = false` instead.

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

@Composable
fun ProductModel(url: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var attempt by remember { mutableIntStateOf(0) }
    // A new key loads again; a recomposition alone does not.
    val state = key(attempt) { rememberModelLoadState(modelLoader, url) }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFECEFF1), Color(0xFFB0BEC5)))),
        contentAlignment = Alignment.Center,
    ) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio, // shows what is behind, with a soft shadow under the model
        ) {
            if (state is ModelLoadState.Ready) ModelNode(modelInstance = state.instance, scaleToUnits = 1f)
        }
        when (state) {
            is ModelLoadState.Loading -> CircularProgressIndicator()
            is ModelLoadState.Failed -> Button(onClick = { attempt++ }) { Text("Load failed. Retry") }
            is ModelLoadState.Ready -> Unit
        }
    }
}
```

## 2. Camera controls (orbit / zoom / pan)
[`CameraAndGesturesDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/CameraAndGesturesDemo.kt) — the Camera & Gestures demo: pass a custom `cameraManipulator =` to `SceneView`, or `null` to lock the camera. Its `StudioCameraManipulator` owns a spherical pose, so it can also coast on release and fly between framings — things Filament's own `Manipulator` cannot express.

## 3. Automatic AR model placement
Use `AutoPlacementScene` and `AutoPlacementModel` in the [placement recipe](#place-a-model-in-ar).
The demo uses [`TapToPlaceArSession.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/common/placement/TapToPlaceArSession.kt).

### One object per tap

`AutoPlacementScene` places one object. For several, keep a list of anchors.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.placementHit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ChairsOnTheFloor() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val anchors = remember { mutableStateListOf<Anchor>() }
    val latestFrame = remember { arrayOfNulls<Frame>(1) } // no state: a frame draws nothing by itself

    Box(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            onSessionUpdated = { _, frame -> latestFrame[0] = frame },
            onSessionPaused = { latestFrame[0] = null },
            onSessionFailure = { anchors.clear() },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    val frame = latestFrame[0]
                    if (node == null && frame != null) { // a node: the tap hit a chair
                        // The point of a detected plane under the finger, or null.
                        placementHit(frame, event.x, event.y, instantPlacement = false)
                            ?.createAnchorOrNull()?.let { anchors.add(it) }
                    }
                }
            ),
        ) {
            anchors.forEach { anchor ->
                key(anchor) {
                    AnchorNode(anchor = anchor) {
                        // Inside the loop: each chair needs its own instance.
                        rememberModelInstance(modelLoader, "models/chair.glb")?.let {
                            ModelNode(modelInstance = it)
                        }
                    }
                }
            }
        }
        Button(
            onClick = { anchors.removeAt(anchors.lastIndex) },
            enabled = anchors.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { Text("Remove last") }
    }
}
```

## 4. Augmented image tracking
[`ARImageDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARImageDemo.kt) — `AugmentedImageNode(augmentedImage = …) { ModelNode(...) }`, one node per detected `AugmentedImage`. The reference-image database is configured via `sessionConfiguration`.

### A model on a picture

```kotlin
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// Decode the poster before this enters the composition: the session reads it once.
@Composable
fun ModelOnPoster(poster: Bitmap) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var images by remember { mutableStateOf(listOf<AugmentedImage>()) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = false,
        sessionConfiguration = { session, config ->
            config.augmentedImageDatabase = AugmentedImageDatabase(session).also {
                it.addImage("poster", poster, 0.6f) // the printed width, in meters
            }
        },
        onSessionUpdated = { session, _ ->
            // All of them: `frame.getUpdatedAugmentedImages()` has only those that changed in this frame.
            images = session.getAllTrackables(AugmentedImage::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        },
    ) {
        images.forEach { image ->
            key(image) {
                AugmentedImageNode(augmentedImage = image) { // +Y points out of the picture
                    rememberModelInstance(modelLoader, "models/rocket.glb")?.let {
                        ModelNode(modelInstance = it, scaleToUnits = 0.3f)
                    }
                }
            }
        }
    }
}
```

## 5. Augmented face mesh
[`ARFaceDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARFaceDemo.kt) — `AugmentedFaceNode(augmentedFace = face, meshMaterialInstance = …)` draws the mesh of a tracked `AugmentedFace`. It needs `sessionFeatures = setOf(Session.Feature.FRONT_CAMERA)`, `sessionCameraConfig = ::frontCameraConfig` and `augmentedFaceMode = Config.AugmentedFaceMode.MESH3D`.

### Glasses on a face

No `AugmentedFaceNode` here: a `Node` at the pose of the face. Its origin is behind the nose; +Y goes
to the top of the head and +Z out of the nose.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.rotation
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun GlassesFilter() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val glasses = rememberModelInstance(modelLoader, "models/glasses.glb")
    var face by remember { mutableStateOf<Pose?>(null) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = false,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig, // without it, the back camera and no face
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        planeFindingMode = Config.PlaneFindingMode.DISABLED,
        onSessionUpdated = { session, _ ->
            face = session.getAllTrackables(AugmentedFace::class.java)
                .firstOrNull { it.trackingState == TrackingState.TRACKING }
                ?.centerPose
        },
    ) {
        face?.let { pose ->
            Node(position = pose.position, rotation = pose.rotation) {
                glasses?.let {
                    // 15 cm wide, 5 cm in front of the center of the head.
                    ModelNode(modelInstance = it, scaleToUnits = 0.15f, position = Position(z = 0.05f))
                }
            }
        }
    }
}
```

## 6. Movable light (drag the light source)
[`LightingDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LightingDemo.kt) — the "Movable Light" mode of the consolidated Lighting demo: `LightNode(type = LightManager.Type.POINT, intensity = 30_000f, direction, position, color, apply = { falloff(6f) })`. Disable default main light via `mainLightNode = null` for clean drag effect.

## 7. Multi-model and animation
[`AnimationPhysicsDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/AnimationPhysicsDemo.kt) — `ModelNode` plays the animation that `animationName` names and follows its changes. `autoAnimate` is read once, when the node is created; `animationLoop` and `animationSpeed` when `animationName` changes.

### Switch animations

A button for each clip, and one that pauses and resumes at the same frame.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode as ModelNodeType // the class, to name the type
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedFox() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val fox = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    // The names in the file: a name it does not have plays nothing.
    val clips = remember(fox) {
        fox?.animator?.let { animator -> List(animator.animationCount) { animator.getAnimationName(it) } }.orEmpty()
    }
    var clip by remember { mutableStateOf("Walk") }
    val node = remember(fox) { arrayOfNulls<ModelNodeType>(1) }
    // While paused: the index of the clip, and for how many nanoseconds it had played.
    var paused by remember(fox, clip) { mutableStateOf<Pair<Int, Long>?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.weight(1f), engine = engine, modelLoader = modelLoader) {
            fox?.let {
                ModelNode(
                    modelInstance = it,
                    autoAnimate = false,
                    animationName = clip, // a new name stops the previous clip
                    scaleToUnits = 1f,
                    apply = { node[0] = this },
                )
            }
        }
        Row {
            clips.forEach { name ->
                Button(onClick = { clip = name }, enabled = name != clip) { Text(name) }
            }
            Button(onClick = {
                val playing = node[0]?.playingAnimations ?: return@Button
                val held = paused
                if (held == null) {
                    paused = playing.entries.firstOrNull()?.let { it.key to System.nanoTime() - it.value.startTime }
                    playing.clear() // the model holds its pose
                } else {
                    playing[held.first] = ModelNodeType.PlayingAnimation(startTime = System.nanoTime() - held.second)
                    node[0]?.requestRender()
                    paused = null
                }
            }) { Text(if (paused == null) "Pause" else "Resume") }
        }
    }
}
```

## 8. Lights and environment
[`LightingDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/LightingDemo.kt) (Image rig) — `environment = rememberHDREnvironment(environmentLoader, "environments/sky.hdr") ?: rememberEnvironment(environmentLoader)`. It is `null` while the file loads, and lives in `io.github.sceneview.environment`.

## 9. Procedural geometry
[`GeometryDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/GeometryDemo.kt) — use the per-shape composables (`CubeNode`, `SphereNode`, `CylinderNode`, etc.) directly. Each takes `materialInstance` plus its shape parameter (e.g. `radius`, `size`).

### Shapes and colors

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
fun ShapesOnAFloor() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    // There is no `rememberMaterialInstance`: create each material once, in `remember`.
    val wood = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF8D6E63), roughness = 0.8f) }
    val redMetal = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Red, metallic = 1f, roughness = 0.3f)
    }

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, materialLoader = materialLoader) {
        PlaneNode(size = Size(x = 3f, z = 3f), materialInstance = wood) // x and z: it lies flat
        CubeNode(size = Size(0.4f), materialInstance = redMetal, position = Position(y = 0.2f)) // from its center
        SphereNode(radius = 0.15f, position = Position(x = 0.6f, y = 0.15f)) // gray by default
    }
}
```

## 10. Custom geometry / mesh
[`CustomGeometryDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/CustomGeometryDemo.kt) — generates a torus knot in Kotlin. From 4.86, inside `SceneView { }`, use `val shape = rememberGeometry(vertices, indices)` with a `List<Geometry.Vertex>` and a `List<Int>`, then `GeometryNode(geometry = shape, materialInstance = paint)`. Both calls are in scope. Compose updates and releases the buffers. For wireframe, pass edge indices and `primitiveType = RenderableManager.PrimitiveType.LINES`. Earlier versions use `MeshNode` with caller-owned buffers.

For a flat 2D polygon (triangulated, no thickness), use `ShapeNode(polygonPath = listOf(Position2(…), …), materialInstance = …)` instead — it triangulates the outline for you and supports holes and Delaunay refinement.

## 11. Physics (bouncing spheres)
[`RollingBallsDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/RollingBallsDemo.kt) — `PhysicsNode(node, restitution, linearVelocity, floorY, radius)`. Gravity and a flat floor at `floorY`, with bounces. Bodies do not collide with each other: the demo computes its own contacts.

## 12. Gesture editing (pinch / rotate / drag a node)
[`CameraAndGesturesDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/CameraAndGesturesDemo.kt) — the Camera & Gestures demo, behind its Move dock item: `ModelNode(isEditable = true)`, pinch and twist. For a drag, see `samples/recipes/editable-model.md`: the model slides on the surface of its parent node. Listen via `rememberOnGestureListener(onMoveBegin = …, onScaleBegin = …, onRotateBegin = …)`.

## 13. ViewNode (Compose UI inside 3D)
[`PickingAndCollisionDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/PickingAndCollisionDemo.kt) — the unified Picking & Collision demo puts both halves in **one** scene (#3329): a `CollisionSystem` ray hit-test with per-node tap highlights, and a `ViewNode(windowManager) { Card { Text("…") } }` card floating over the same shapes, with `val windowManager = rememberViewNodeManager()`, also passed as `SceneView(viewNodeWindowManager = windowManager)`. Touches now reach the embedded view (#2845), so `Button.onClick` fires — but a Material `Surface`/`Card` consumes the gesture even with nothing clickable inside, and a consumed gesture never reaches `onSingleTapUp`. Set `isTouchForwardingEnabled = false` on the node when you want the scene-level tap handler instead.

## 14. Point & Ask (on-device AI explains the augmented scene)
[`PointAndAskDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/PointAndAskDemo.kt) — tap → **composited window capture** (`PixelCopy.request(activity.window, …)` — camera + placed 3D nodes, so the model sees the *augmented* scene; hide overlays first) → **Gemini Nano** via ML Kit GenAI Prompt API: `Generation.getClient()`, gate on `checkStatus()`, then either one-shot `generateContent(generateContentRequest(ImagePart(bitmap), TextPart(question)) {})` or, as the demo does, **streamed** `generateContentStream(request)` (a `Flow` of text deltas grown into the answer card — see `AskEngine.askStream`). Camera-only variant: `frame.cameraImage()` (in `onSessionUpdated`, current frame only) → `Image.toArgbBitmap(rotationDegrees)` off the main thread. The question is a free-form user field (blank → default prompt); long-press drops a prop (`hitTest` → `AnchorNode` + `ModelNode`). Answers are **world-anchored**: the tap is hit-tested (tracked `Point`, or a `Plane` that is `HORIZONTAL_UPWARD_FACING` **and** in-polygon), `hit.createAnchorOrNull()` pins an `AnchorNode(anchor) { ViewNode(windowManager) { … } }` card at that pose (capped list, explicit width on the content, **no facing rotation for those hits** — a horizontal/Point hit pose already faces the device and a `ViewNode` faces its own +Z; this does NOT hold on a VERTICAL plane, whose Z+ lies in the wall and would pin the card edge-on, so wall taps are filtered out and fall through to the screen-space card — pin them with `wallFacingRotation()` if you want them; `null` when anchors pile up, hidden during the capture so the model never re-reads its own answers); no hit falls back to the screen-space card. Fully on-device (AICore, Pixel 8+); emulators are always `UNAVAILABLE` — swap in a canned engine under QA mode (see `AskEngine.kt`). Markdown recipe: `samples/recipes/point-and-ask.md`.

## AR recording / playback
[`ARRecordPlaybackDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARRecordPlaybackDemo.kt) — `val recorder = rememberARRecorder(); recorder.start(file); recorder.stop()`. To replay, pass `playbackDataset = file` to `ARSceneView`.

## Photo and video capture (rendered scene → JPEG / MP4, no MediaProjection)
[`SceneCapture.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/recording/SceneCapture.kt), the shared Take photo / Record video actions of the demo app's `DemoScaffold` — `val recorder = rememberSceneRecorder(); ARSceneView(surfaceMirrorer = recorder.surfaceMirrorer)` (also on `SceneView`). Photo: `scope.launch { recorder.savePhoto() }` — a full-resolution `PixelCopy` saved as JPEG (or `PhotoFormat.PNG`). Video: `recorder.startRecording(settings = VideoSettings(recordAudio = true, maxDurationMillis = 60_000))`, then `recorder.stopRecording()` — an H.264 MP4 at 1080p30, the mic only when the app holds `RECORD_AUDIO`; the recording also ends, file finalised, when the screen goes to the background (`ON_STOP`) or the scene leaves composition. A watermark: `recorder.overlay = CaptureOverlay { canvas, width, height -> … }`, drawn on photos and on video frames (API 29+), never on screen. Captures exactly what Filament renders (in AR, camera feed + virtual content composited) — never the Compose UI — with no MediaProjection consent dialog or foreground service. **Unlike `ARRecorder`** (which records an ARCore dataset for deterministic replay), this produces a shareable photo or video. For a custom encoder, `rememberSurfaceMirrorer()` + `startMirroring(surface)` / `stopMirroring(surface)` is the layer underneath.

## Other platforms

The web has its own API: use the `sceneview-web` skill, and do not translate Compose line by line.
Apple, end of life at 4.68.0: [`cheatsheet-ios.md` at the last release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md).

## Place a model in AR

Use `AutoPlacementScene` with `AutoPlacementModel`. The model appears at its authored
size and accepts gestures anywhere on screen. There is no reticle.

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

Put the GLB in `src/main/assets/models/`. After 600 ms of tracked search without a usable
surface, `SURFACE` tries an estimated floor. It can refine onto a plane or a world anchor.
After five seconds of eligible tracking time without a match, it keeps the guessed height.
Read `placement.planeOrNull` even when `state.isSettled` is true. Set
`state.estimatedFallbackMillis = null` to wait for a detected surface.
`state.recenter()` queues a move in front of the camera. Tracking loss cancels it silently.
Call `ARHapticFeedback(state)` for `ARHapticEvent.InvalidMove` feedback if the request
expires after two seconds or fails five times.

Detected surfaces limit drags to polygons within 3 m. Set `state.allowsOffPolygonFloorDrag = true`
only for a known floor to slide past the edge up to 5 m away. A low table may look like
the floor. Estimated floors allow dragging up to 5 m even with this flag off.
A soft contact shadow is drawn under the model by default, also beyond the edge.
`groundShadows = true` adds light-driven receivers after placement and during adjustment.
In a custom `ARSceneView`, add one `ShadowReceiverPlane` per tracked plane. The marks receive no shadows.

Set `surface = PlacementSurface.WALL` for wall placement. For a host toolbar or bottom sheet,
pass its occupied space as `coachingContentPadding` to keep built-in cards clear of it.

For photos or MP4 video in 4.85 and later, create `val recorder = rememberSceneRecorder()` and
pass `surfaceMirrorer = recorder.surfaceMirrorer` to `AutoPlacementScene`. Recording can start
while the scene looks for a surface. It includes the camera feed and rendered nodes, never the coaching overlay.

**Manual placement.** `PlacementScene` and `WallPlacementScene` are deprecated with a
warning. For multiple objects placed by tap, see [One object per tap](#one-object-per-tap).
See [From PlacementScene to AutoPlacementScene](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).

## Recipe: grounding an object with a contact shadow — #2740

A model without a shadow reads as *floating*. On a floor, catch a real one with
`ShadowReceiverPlane`. On a **wall**, you cannot: indoor light comes from the ceiling, so it
grazes the wall and a flat-mounted TV casts nothing onto it. Use `ContactShadow`, which draws its
own gradient in the shader — no shadow map, no light dependency:

```kotlin
// inside SceneView { }
ContactShadow(
    size = Size(x = 2.4f, y = 1.6f, z = 0f),   // XY quad → a WALL
    context = ContactShadowContext.Wall,        // Floor / Wall / TableTop
    normal = Direction(z = 1f),
    position = Position(x = 0f, y = 1.3f, z = -1.99f),
)
```

**The one footgun:** `Plane` does not rotate its geometry to match `normal`, so `size` decides the
quad's plane and the two must agree — `Size(x, 0f, z)` + `Direction(y = 1f)` for a floor,
`Size(x, y, 0f)` + `Direction(z = 1f)` for a wall. Mismatch them and the shadow either z-fights
with the surface or floats off it.

Pick the `ContactShadowContext` rather than tuning numbers: `Floor` is centred and dense, `Wall`
is fainter, wider than tall and pushed below the object, `TableTop` is tight and crisp. It lives
in `sceneview`, not `arsceneview` — plain 3D scenes ground models the same way. Non-AR preview
demo: [`ContactShadowPreviewDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ContactShadowPreviewDemo.kt).

## Recipe: open a `.3mf` print (#3482)

A `.3mf` is what ChatGPT, every slicer and every image-to-print flow emit for a printable model.
**There is no 3MF API to learn.** `ModelLoader` sniffs the payload by its ZIP magic and converts it
to GLB in memory, so the file goes through the loader entry point you already use — the code below
is the same code you would write for a `.glb`:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun PrintViewer(location: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        // `location` is a .3mf, a .glb or a .gltf — an asset path, a URL, or a file:// / content://
        // URI shared in from another app. Same call for all of them.
        rememberModelInstance(modelLoader, location)?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 0.3f)
        }
    }
}
```

Identical in AR: an anchored `ModelNode` takes the same instance, because by the time a node sees
it a 3MF *is* a glTF model.

**Do not** add a format check, a branch, or a "3MF support" flag before calling the loader — and do
not decide the format from the file's extension or its MIME type. Android does not reliably report
either: measured on an emulator, a `.3mf` arriving through the share sheet has
`application/octet-stream` as its type *and* no queryable display name at all. When you genuinely
need to know what a buffer holds, ask its bytes, on any platform:

```kotlin
import io.github.sceneview.core.threemf.ThreeMfLoader

fun describe(bytes: ByteArray): String =
    if (ThreeMfLoader.isThreeMf(bytes)) {
        val model = ThreeMfLoader.parse(bytes)
        "a print: ${model.triangleCount} triangles, unit ${model.unit.id}"
    } else {
        "not a 3MF"
    }
```

**Drop `scaleToUnits` when the real size is the point.** Conversion scales the file's declared unit
to metres, so a 60 mm print is 0.06 scene units and lands life-size in AR with no magic number;
`scaleToUnits` overrides that to frame the model at a fixed size, which is what a viewer wants and
what an AR preview of a real object does not.

Full behaviour — Z-up to Y-up, flat per-face normals, `<basematerials>` and `<colorgroup>` colours,
`ThreeMfModel` — is in `llms.txt § 3MF`. The demo app's "Open with" path
([`OpenedModel.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/OpenedModel.kt))
is the worked example of receiving one of these files from another app.

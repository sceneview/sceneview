import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";

export const MIGRATION_GUIDE = withKotlinImports(`# Migrating to SceneView 4.x

From 2.x or 3.x to ${LATEST_SCENEVIEW_RELEASE}. Version-by-version details: https://sceneview.dev/docs/migration/

An existing app on 2.0.1 to 2.2.1 that only needs 16 KB pages for Google Play does not have to migrate: changing the version to 2.3.5 is free and keeps the 2.x API. See https://sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22.

## 1. Gradle

\`\`\`kotlin
implementation("io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}")   // 3D
implementation("io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}") // AR, includes sceneview
\`\`\`

## 2. Renames

| Before | 4.x |
|--------|-----|
| \`Scene(…)\` (2.x, 3.x) | \`SceneView(…)\`. \`Scene\` still compiles, with a deprecation warning |
| \`ARScene(…)\`, \`ArSceneView\` | \`ARSceneView(…)\`. \`ARScene\` still compiles, with a warning |
| \`childNodes = rememberNodes { add(…) }\` | Nodes declared in the \`SceneView { }\` block. Only \`Scene\` and \`ARScene\` still take the list: rename the call and move its nodes together |
| \`CameraNode(…)\` composable | \`SecondaryCamera(…)\` |
| \`isRendering = true\` | \`frameRatePolicy = FrameRatePolicy.Continuous()\`. The default draws on demand |
| \`rememberMediaPlayer(context, …)\` | \`rememberMediaPlayer("videos/promo.mp4")\`, returns a \`MediaPlayerState\` |
| \`PlacementScene\` | \`AutoPlacementScene\` with \`AutoPlacementModel\` |

## 3. Nodes Are Declared, Not Added

**Before** (2.x):
\`\`\`kotlin notest 2.x code, shown to recognize what to replace
val modelNode = ModelNode().apply { loadModelGlbAsync("models/chair.glb", scaleToUnits = 1f) }
sceneView.addChildNode(modelNode)
\`\`\`

**After**:
\`\`\`kotlin
@Composable
fun ChairScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        // null while loading, and if loading fails
        rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1f)
        }
    }
}
\`\`\`

A child is declared in the trailing lambda of its parent: that replaces \`node.setParent(…)\` and \`parent.addChildNode(…)\`. Compose destroys the nodes: never call \`node.destroy()\` or \`engine.destroy()\`.

## 4. Loading

| Before | 4.x |
|--------|-----|
| \`modelLoader.loadModelAsync(path)\` in a composable | \`rememberModelInstance(modelLoader, path)\` |
| Outside Compose | \`modelLoader.loadModelInstance(path)\` (suspend, nullable), or \`loadModelInstanceAsync(path) { instance -> }\` |
| \`environment = environmentLoader.createHDREnvironment(path)!!\` | \`rememberHDREnvironment(environmentLoader, path) ?: rememberEnvironment(environmentLoader)\`: read once, and a missing file no longer closes the app |
| \`materialLoader.loadMaterial(path)\` from assets | \`materialLoader.createMaterial(path)\` |

From 4.84, if you caught \`IOException\` to load a fallback, check \`loadModel\` and \`loadModelInstance\` for \`null\`, or \`loadInstancedModel\` for an empty list. Use \`awaitModelInstance\` for the main file's read exception.

## 5. Lights

\`type\` is the only required parameter. The trailing lambda declares child nodes; Filament builder calls go in \`apply\`. There is **no \`engine\` parameter**.

\`\`\`kotlin
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    intensity = 30_000f,
    direction = Direction(y = -1f),
    apply = { castShadows(true) },
)
\`\`\`

## 6. Gestures

\`isEditable = true\` replaces \`TransformableNode\`: pinch scales, two-finger twist rotates. A drag also needs \`isPositionEditable = true\` and a parent with a surface: it slides the node over the collision shape of its parent. In AR, put \`apply = { isEditable = true }\` on the \`AnchorNode\`: its drag follows the detected planes.

\`\`\`kotlin
PlaneNode(size = Size(x = 4f, z = 4f)) { // the floor
    ModelNode(
        modelInstance = modelInstance,
        scaleToUnits = 1f,
        isEditable = true,
        apply = { isPositionEditable = true },
    )
}
\`\`\`

## 7. Compose UI in the Scene

\`ViewNode\` replaces \`ViewRenderable\`. From 4.87 it inherits the theme and faces the camera by default.

\`\`\`kotlin
SceneView {
    ViewNode {
        Card { Text("Hello 3D world") }
    }
}
\`\`\`

## 8. AR

- \`ArFragment\` and XML layouts → the \`ARSceneView\` composable. It asks for the camera permission itself.
- \`onTapArPlane\` → \`ARSceneView(onTapOnPlane = { hit, plane -> … })\`.
- \`PlacementNode\` → \`AutoPlacementScene\` with \`AutoPlacementModel\`: \`get_sample("ar-model-viewer")\`.
- \`node.worldPosition = hit.hitPose.position\` drifts → \`AnchorNode(anchor = anchor)\`, with the anchor from \`hit.createAnchorOrNull()\`.
- Session settings are a lambda:

\`\`\`kotlin
ARSceneView(
    sessionConfiguration = { session, config ->
        if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
            config.depthMode = Config.DepthMode.AUTOMATIC
        }
        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
    },
)
\`\`\`

## 9. From Sceneform 1.x

| Sceneform | SceneView 4.x |
|-----------|---------------|
| \`com.google.ar.sceneform.*\` | \`io.github.sceneview.*\`. Do not just swap the package: the class names differ |
| \`.sfa\` / \`.sfb\` | Not readable: export to \`.glb\` |
| \`ModelRenderable.builder().setSource(…)\` | \`rememberModelInstance(modelLoader, "models/file.glb")\` |
| \`node.setRenderable(renderable)\` | \`ModelNode(modelInstance = instance)\` |
| \`node.localPosition = Vector3(x, y, z)\` | \`position = Position(x, y, z)\` |

## Checklist

- [ ] \`Scene\` / \`ARScene\` → \`SceneView\` / \`ARSceneView\`
- [ ] No node list, no \`addChildNode\`, no \`setParent\`: nodes are declared in the block
- [ ] Every \`rememberModelInstance\` result is null-checked
- [ ] \`LightNode(type = …, apply = { … })\`, without \`engine\`
- [ ] No manual \`destroy()\`
- [ ] No Filament call on \`Dispatchers.IO\`
`);

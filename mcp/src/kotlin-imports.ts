/**
 * Import lines for the Kotlin we serve. Without them an agent guesses the package of each name.
 *
 * CI compiles the result as a whole file (`tools/extract-doc-snippets.js`), so a name that is
 * missing here fails the build instead of reaching anyone.
 *
 * Each name is written as in code: an extension after its dot, with `(` when it is a function. Any
 * other name after a dot is a member: `Math.PI`, `view.width`.
 */
const PACKAGES: Record<string, string> = {
  "android.graphics": "Bitmap BitmapFactory Paint",
  "android.view": "MotionEvent",
  "androidx.compose.animation.core": "animateFloatAsState spring",
  "androidx.compose.foundation": ".background(",
  "androidx.compose.foundation.gestures": "detectTransformGestures",
  "androidx.compose.foundation.layout":
    "Arrangement Box Column Row Spacer .fillMaxSize( .fillMaxWidth( .height( .padding( .width(",
  "androidx.compose.foundation.shape": "RoundedCornerShape",
  "androidx.compose.material3":
    "Button ButtonDefaults Card CardDefaults FilterChip MaterialTheme OutlinedTextField Slider Text",
  "androidx.compose.runtime":
    "Composable CompositionLocalProvider DisposableEffect LaunchedEffect SideEffect key mutableFloatStateOf mutableIntStateOf mutableStateListOf mutableStateOf remember withFrameNanos",
  "androidx.compose.ui": "Alignment Modifier",
  "androidx.compose.ui.graphics": "Color",
  "androidx.compose.ui.input.pointer": ".pointerInput(",
  "androidx.compose.ui.platform": "LocalContext LocalView",
  "androidx.compose.ui.text.font": "FontWeight",
  "androidx.compose.ui.unit": ".dp .sp",
  "com.google.android.filament": "LightManager View",
  "com.google.ar.core": "Anchor AugmentedImage Config Frame Future Plane Session",
  "io.github.sceneview":
    "AdaptiveSavings AssetLoadState ExperimentalSceneViewApi FrameRatePolicy LocalAdaptiveSavings LocalRenderQuality ModelLoadState RenderQuality SceneStage SceneTap SceneView createEnvironment rememberCameraManipulator rememberCameraNode rememberCollisionSystem rememberEngine rememberEnvironment rememberEnvironmentLoader rememberMainLightNode rememberMaterialLoader rememberModelInstance rememberModelLoadState rememberModelLoader rememberOnGestureListener rememberRenderInvalidator rememberScene rememberSplatCloud rememberView rememberViewNodeManager",
  "io.github.sceneview.ar":
    "ARSceneView ARTap AutoPlacementModel AutoPlacementNode AutoPlacementScene PlacementPhase PlacementSize PlacementSurface rememberAutoPlacementState",
  "io.github.sceneview.ar.arcore":
    ".addAugmentedImage( .createAnchorOrNull( .getUpdatedAugmentedImages(",
  "io.github.sceneview.ar.node": "CloudAnchorNode",
  "io.github.sceneview.audio":
    "AudioController AudioFalloff AudioListener AudioListenerSource SpatialAudioNode rememberAudioSource",
  "io.github.sceneview.camera":
    "CameraPath CameraPathPlayer CameraPose CameraPoseKeyframe CameraPosePath CameraTimeline rememberCameraPathPlayer",
  "io.github.sceneview.capture": "PhotoFormat SceneRecorder VideoSettings rememberSceneRecorder",
  "io.github.sceneview.components": "PRIORITY_DEFAULT PRIORITY_FIRST PRIORITY_LAST",
  "io.github.sceneview.core.model": "ModelUnit UnsupportedModelFormat",
  "io.github.sceneview.environment": "rememberHDREnvironment",
  "io.github.sceneview.loaders": "UnsupportedGltfExtensionException",
  "io.github.sceneview.math": "Direction Position Rotation Scale Size toLinearSpace",
  "io.github.sceneview.node": "DynamicSkyNode ModelPart",
  "io.github.sceneview.snapshot":
    "ModelSnapshot ModelSnapshotOptions ModelThumbnail ModelThumbnailState rememberModelSnapshot rememberModelThumbnail",
  "io.github.sceneview.utils": ".screenToPlane( DebugStats",
  "kotlin.math": "PI abs cos sin",
};

const IMPORTS = new Map(
  Object.entries(PACKAGES).flatMap(([pkg, names]) =>
    names.split(" ").map((name) => [name, `${pkg}.${name.replace(/\W/g, "")}`] as const)
  )
);

/** The import lines `code` needs, sorted, followed by an empty line. */
export function kotlinImports(code: string): string[] {
  const text = code
    .replace(/"(?:[^"\\]|\\.)*"/g, '""')
    .replace(/\/\/.*$/gm, "")
    // The `ARTap` of `onTap` has it as a member. The import is for the hit of ARCore.
    .replace(/(\bonTap\s*=\s*\{\s*(\w+)\s*->\s*\2)\.createAnchorOrNull\(/g, "$1(");
  const found = new Set<string>();
  for (const [name] of text.matchAll(/\.\w+\(?|[A-Za-z_]\w*/g)) {
    const fqn = IMPORTS.get(name);
    if (fqn) found.add(fqn);
  }
  if (/\bby\s+(remember|animate)/.test(text)) found.add("androidx.compose.runtime.getValue");
  if (/\bvar\s+\w+\s+by\s/.test(text)) found.add("androidx.compose.runtime.setValue");
  return [...[...found].sort().map((fqn) => `import ${fqn}`), ""];
}

/** Adds the imports it lacks to every ```kotlin block that declares a composable. A `package` line marks a finished file. */
export function withKotlinImports(markdown: string): string {
  return markdown.replace(/(^```kotlin\n)([\s\S]*?)(?=^```)/gm, (block, fence, code) => {
    if (!/^@Composable\s+fun /m.test(code) || /^package /m.test(code)) return block;
    const own: string[] = code.match(/^import .*/gm) ?? [];
    const names = new Set(own.map((line) => /(\w+)\s*(?:\/\/.*)?$/.exec(line)?.[1]));
    const body = code.replace(/^import .*\n/gm, "").replace(/^\n+/, "");
    // `import androidx.compose.runtime.*` brings them all.
    const missing = kotlinImports(body).filter(
      (line) =>
        line && !names.has(line.split(".").pop()) && !own.includes(line.replace(/\w+$/, "*"))
    );
    if (missing.length === 0) return block;
    return `${fence}${[...own, ...missing].sort().join("\n")}\n\n${body}`;
  });
}

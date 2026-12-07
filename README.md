<p align="center">
  <a href="https://sceneview.dev/">
    <img src="website-static/assets/brand/sceneview-hero-banner.png" alt="SceneView — Declarative 3D & AR for Jetpack Compose & Web (Apache 2.0)" width="100%">
  </a>
</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.sceneview/sceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/sceneview?label=Android%203D&logo=android&color=34a853" alt="Android 3D"></a>
  <a href="https://central.sonatype.com/artifact/io.github.sceneview/arsceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/arsceneview?label=Android%20AR&logo=android&color=34a853" alt="Android AR"></a>
  <a href="https://www.npmjs.com/package/sceneview-web"><img src="https://img.shields.io/npm/v/sceneview-web?label=sceneview-web&logo=javascript&color=f7df1e" alt="sceneview-web"></a>
  <a href="https://www.npmjs.com/package/sceneview-mcp"><img src="https://img.shields.io/npm/v/sceneview-mcp?label=MCP&logo=npm&color=d97706" alt="MCP Server"></a>
  <a href="https://github.com/sceneview/sceneview/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/sceneview/sceneview/ci.yml?branch=main&label=CI&logo=github" alt="CI"></a>
  <a href="https://github.com/sceneview/sceneview/blob/main/LICENSE"><img src="https://img.shields.io/github/license/sceneview/sceneview?color=blue" alt="License"></a>
  <a href="https://github.com/sceneview/sceneview"><img src="https://img.shields.io/github/stars/sceneview/sceneview?style=flat&color=yellow&logo=github" alt="GitHub Stars"></a>
  <a href="https://discord.gg/UbNDDBTNqb"><img src="https://img.shields.io/discord/893787194295222292?color=7389D8&label=Discord&logo=discord&logoColor=ffffff" alt="Discord"></a>
  <a href="https://opencollective.com/sceneview"><img src="https://img.shields.io/opencollective/all/sceneview?label=Open%20Collective&color=7FADF2&logo=opencollective" alt="Open Collective"></a>
</p>

> **The AI-first 3D & AR SDK for Jetpack Compose — and the web.**

```kotlin
// build.gradle.kts — the current release
implementation("io.github.sceneview:sceneview:4.79.0")    // 3D
implementation("io.github.sceneview:arsceneview:4.79.0")  // AR, includes the 3D module
```

SceneView 2.x and 3.x are outdated; if you learned the 2.x API, here is the 4.x equivalent:
[Coming from SceneView 2.x](#coming-from-sceneview-2x).

Declarative 3D and AR for app developers who want a model on screen, or in the room, without a
game engine: Filament + ARCore on Android, Filament.js + WebXR in the browser, and a Compose
Multiplatform viewer. It is the
maintained successor to Google Sceneform. Open source, Apache 2.0.

| Building with | Add | Then write |
|---|---|---|
| Jetpack Compose — 3D | `io.github.sceneview:sceneview:4.79.0` | `SceneView { }` |
| Jetpack Compose — AR | `io.github.sceneview:arsceneview:4.79.0` | `AutoPlacementScene` for model placement, `ARSceneView { }` for custom AR |
| Android Views / XML | the same | `SceneView { }` inside a `ComposeView` |
| Kotlin / Compose Multiplatform (Android, desktop) | `io.github.sceneview:sceneview-compose:4.79.0` | `SceneViewer(model = …)` in `commonMain` |
| Web | `npm install sceneview-web` | `SceneView.modelViewer("canvas", "model.glb")` |

`sceneview-compose` is the Compose Multiplatform viewer façade with its own API; Android `io.github.sceneview.*` code needs `io.github.sceneview:sceneview` for 3D or `io.github.sceneview:arsceneview` for AR.

Moving from Sceneform?
[The mapping](https://sceneview.dev/docs/sceneform-replacement/). Which artifact fits your app:
[3D and AR library, per platform](https://sceneview.dev/docs/3d-ar-library/).

**Used in production.** More than 1,300 stars on GitHub, and over 500 public repositories declare
SceneView as a dependency. It ships on Google Play in the Volkswagen, Audi, Porsche and CUPRA
apps, Philips Hue, Medal and IKEA, is declared by the open-source apps Bitkey (Block) and Vocable
(WillowTree), and is a dependency of the GeneXus Augmented Reality module and the TruVideo camera
SDK. The Niantic Spatial SDK samples use it for AR. Lenskart ships
[Sceneform Maintained](https://github.com/sceneview/sceneform-android), SceneView's predecessor, and Safie presented
SceneView in [a public talk](https://speakerdeck.com/jeromecha/mobile-dev-japan-number-3-safie-viewer-android-and-sceneview).

**AI-first** means one thing here: any assistant — Gemini / Antigravity, Cursor, GitHub Copilot,
Codex, or Claude Code — reading [`llms.txt`](./llms.txt), [`AGENTS.md`](./AGENTS.md), or
[the MCP server](./mcp/) (`npx -y sceneview-mcp`) writes SceneView code that works on the first
try. When it doesn't, the API or the doc gets fixed. Setup for each tool:
[Use SceneView with your AI coding agent](https://sceneview.dev/docs/ai-agents/).

Using SceneView? You can [support it on Open Collective](https://opencollective.com/sceneview) or through [GitHub Sponsors](https://github.com/sponsors/sceneview).

---

## Try it

<p>
  <a href="https://play.google.com/store/apps/details?id=io.github.sceneview.demo"><img src="website-static/assets/brand/stores/google-play-badge-trimmed.png" alt="Get it on Google Play" height="56"></a>&nbsp;
  <a href="https://apps.apple.com/us/app/sceneview-demo-sdk-samples/id6761329763"><img src="website-static/assets/brand/stores/app-store.svg" alt="Download on the App Store" height="56"></a>&nbsp;
  <a href="https://sceneview.dev/web-demo/"><img src="website-static/assets/brand/stores/web-demo.svg" alt="Open the web demo" height="56"></a>
</p>

The demo apps are built from [`samples/`](samples/). Any demo opens straight from a link:
`https://sceneview.dev/open?demo=<id>`. Start with
[Cosmos](https://sceneview.dev/open?demo=cosmos), the galaxy the catalogue opens on, or
[Materials](https://sceneview.dev/open?demo=materials), nine physically based materials
you can turn around.

<p align="center">
  <a href="https://sceneview.dev/open?demo=materials"><img src="website-static/assets/demos/materials.webp" alt="Materials demo in the Android app: nine spheres, from polished chrome and gold to crystal and neon, seen as the camera turns around them" width="300"></a>
  <br>
  <sub>The Materials demo, screen-recorded in the Android app.</sub>
</p>

### Help test the demos

Install the Android demo, record your screen while you use a demo, and tell us what breaks or
confuses you: [open an issue](https://github.com/sceneview/sceneview/issues/new?labels=user-feedback)
with the recording attached, or send it from the app (any demo, Settings, then Send feedback).

### Built with SceneView

Live showcases and standalone apps powered by SceneView:

- **[Living AR Dragon Showcase](https://thomasgorisse.github.io/arcamera/dragon/)** — 3D dragon anchored at true 1:1 scale on a real floor with ARCore + Filament, then animated in-scene.
- **[3D AR Viewer](https://thomasgorisse.github.io/arcamera/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with) · [App Store](https://apps.apple.com/us/app/3d-ar-viewer-ai-model-maker/id6790808866)) — inspect `.glb`, `.stl`, and `.obj` files or turn a photo into a 3D model and place it at real scale in AR.
- **[Will It Fit](https://thomasgorisse.github.io/willitfit/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with)) — real-3D clearance & furniture fit in AR before moving day.

---

## Quick start

One minimal, working example per platform. The full reference for each is in
[`llms.txt`](./llms.txt).

### Android

```kotlin
// build.gradle.kts
implementation("io.github.sceneview:sceneview:4.79.0")
```

The app module needs `compileSdk = 37`, `minSdk` 24 or higher, AGP 9.4.0+, Kotlin 2.3 or newer and JVM
target 21 for both Java and Kotlin: SceneView ships Java 21 bytecode with public `inline`
functions. The [quickstart requirements](docs/docs/quickstart.md#requirements) give the Gradle
snippet and the reason for each.

Stuck on AGP 8 / compileSdk 36 / Kotlin 2.2? Use `4.18.0`, the newest release that builds there.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelScreen() {
    SceneView(modifier = Modifier.fillMaxSize()) {          // orbit camera + default lighting
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

Download the Khronos glTF Sample Assets **Toy Car** (CC0):
[ToyCar.glb](https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb).
Save it as `app/src/main/assets/models/toy_car.glb`, as in the
[quickstart](docs/docs/quickstart.md#step-3-add-a-3d-model).

`rememberModelInstance` returns `null` until the model is loaded, then recomposes.
Never call `modelLoader.createModel*` from a background
coroutine: Filament calls must run on the main thread, and `rememberModelInstance` handles that.

#### Loading state and errors

`rememberModelInstance` returns `null` while loading or after a failure; use
`rememberModelLoadState` to tell them apart. Keep the scene visible and overlay its status.
Incrementing `retry` changes the composition `key` and starts a fresh load of the same path;
recomposition alone does not retry.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState

@Composable
fun ModelScreenWithLoading() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) { rememberModelLoadState(modelLoader, "models/toy_car.glb") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            if (state is ModelLoadState.Ready) {
                ModelNode(modelInstance = state.instance, scaleToUnits = 1f, autoAnimate = true)
            }
        }
        when (state) {
            is ModelLoadState.Loading -> CircularProgressIndicator()
            is ModelLoadState.Failed -> Button(onClick = { retry++ }) { Text("Load failed. Retry") }
            is ModelLoadState.Ready -> Unit
        }
    }
}
```

### AR (Android)

```kotlin
// build.gradle.kts
implementation("io.github.sceneview:arsceneview:4.79.0")   // includes the 3D module
```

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
    val instance = rememberModelInstance(modelLoader, "models/toy_car.glb")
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

It places the model automatically at its authored size and accepts gestures anywhere on screen. A drag stays on detected planes unless the support is known to be a floor: then `state.allowsOffPolygonFloorDrag = true` lets it slide past plane edges, up to 5 m. After 600 ms of tracked search without a usable surface, it tries an estimated floor; set `state.estimatedFallbackMillis = null` to wait for a detected surface. Call `state.recenter()` to bring the object back in front of the camera.
See [automatic placement](docs/docs/cheatsheet.md#automatic-placement-recommended).

`arsceneview` already declares the `CAMERA` permission and marks ARCore as optional. An AR
Optional app declares `android.hardware.camera.ar` and `android.hardware.camera` as
`<uses-feature … android:required="false" />`; an AR Required app overrides the ARCore value
with `tools:replace="android:value"`. Both snippets are in the
[AR manifest](docs/docs/quickstart.md#ar-manifest) section.

### Coming from SceneView 2.x

2.x code may still compile, with deprecation warnings, but always write the 4.x form below. Use
the dependency lines at the top of this page; 4.x needs `compileSdk = 37`, AGP 9.4.0+, Kotlin 2.3+
and JVM target 21 (see [Android](#android)), and a project stuck on AGP 8 uses `4.18.0`. Then:

| SceneView 2.x | SceneView 4.x |
|---|---|
| `github.com/SceneView/sceneview-android` | `github.com/sceneview/sceneview` (the same repository, renamed; old links redirect) |
| `Scene(…)`, `ARScene(…)` | `SceneView(…) { }`, `ARSceneView(…) { }` |
| `childNodes = rememberNodes { add(ModelNode(…)) }` | declare the nodes in the trailing block: `SceneView { ModelNode(…) }` |
| `ModelNode(modelInstance = modelLoader.createModelInstance("models/x.glb"))` | `rememberModelInstance(modelLoader, "models/x.glb")?.let { ModelNode(modelInstance = it) }` |
| `import io.github.sceneview.node.ModelNode` | no import: `ModelNode`, `AnchorNode` and the other nodes are members of the block |
| `AnchorNode(engine, anchor).apply { addChildNode(modelNode) }` | `AnchorNode(anchor = anchor) { ModelNode(…) }` |
| tap listener, `frame.hitTest(…)`, `childNodes += AnchorNode(…)` | `AutoPlacementScene(assetReady = instance != null, state = state) { placement -> instance?.let { AutoPlacementModel(placement, state, it) } }`. See [From PlacementScene to AutoPlacementScene](docs/docs/migration.md#sceneview-479x-to-4800-android-from-placementscene-to-autoplacementscene). |

`rememberEngine()`, `rememberModelLoader(engine)`, `planeRenderer`, `sessionConfiguration` and
`onSessionUpdated` keep their names. Every other construct is in
[the full 2.x → 4.x table](https://sceneview.dev/docs/upgrading-from-2-3/#sceneview-2x-to-4x-name-by-name),
and [Upgrading from 2.3.x](https://sceneview.dev/docs/upgrading-from-2-3/) walks through
the move with before/after code.

### Web

```html
<canvas id="viewer" style="width: 100%; height: 480px"></canvas>
<script src="https://cdn.jsdelivr.net/gh/sceneview/sceneview@v4.79.0/website-static/js/filament/filament.js"></script>
<script src="https://cdn.jsdelivr.net/gh/sceneview/sceneview@v4.79.0/website-static/js/sceneview.js"></script>
<script> SceneView.modelViewer("viewer", "model.glb") </script>
```

### Compose Multiplatform (Android · desktop)

```kotlin
// commonMain dependencies
implementation("io.github.sceneview:sceneview-compose:4.79.0")
```

```kotlin
SceneViewer(model = ModelSource.Asset("models/toy_car.glb"), modifier = Modifier.fillMaxSize())
```

A viewer by design — load, orbit, light, tap; no AR. Android and desktop are maintained.
The retained iOS host requires end-of-life SceneViewSwift 4.68.0. Scope and historical iOS setup:
[`sceneview-compose/`](sceneview-compose/README.md).

### iOS, Flutter and React Native

SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native
(`@sceneview-sdk/react-native`) is end of life: **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay
installable and the source stays in this repository — [what that means and the timeline](DEPRECATION.md).

### Your AI assistant

```bash
npx -y sceneview-mcp   # Standard stdio MCP server (works in any MCP client)
```

Works across **Gemini / Antigravity**, **Cursor**, **GitHub Copilot**, **Codex**, and
**Claude Code** via `npx -y sceneview-mcp`, [`AGENTS.md`](./AGENTS.md), and
[`llms.txt`](./llms.txt). Ask: *"Add a 3D model viewer to my Compose screen."* Per-client
snippets are in [Use with AI](#use-with-ai).

---

## Runs on

Each row is a published package plus an app or page you can open today, backed by a real
capture of it.

| Platform | Status | Install | Open it | Capture |
|---|---|---|---|---|
| **Android** | Shipped · Stable | [Maven Central](https://central.sonatype.com/artifact/io.github.sceneview/sceneview) | [Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo) | <img src="website-static/assets/demos/runs-on-android.jpg" alt="SceneView Android demo: Model Viewer rendering a helmet with Filament" height="160"> |
| **iOS** | End of life — [package 4.68.0, demo app 4.69.7](DEPRECATION.md) | [Swift Package](SceneViewSwift/) | [App Store](https://apps.apple.com/us/app/sceneview-demo-sdk-samples/id6761329763) | <img src="website-static/assets/demos/runs-on-ios.jpg" alt="SceneView iOS demo: Model Viewer rendering a helmet with RealityKit" height="160"> |
| **Web** | Shipped · Alpha | [npm `sceneview-web`](https://www.npmjs.com/package/sceneview-web) | [Live web demo](https://sceneview.dev/web-demo/) | <img src="website-static/assets/demos/runs-on-web.jpg" alt="SceneView web demo: Toy Car rendered by Filament.js in a browser" height="100"> |

*Shipped* means released and publicly reachable; the second word is the API maturity.
The other platforms in the table below join this section once a capture backs them.

---

## Platforms

| Platform | Renderer | Framework | Status |
|---|---|---|---|
| **Android** | Filament | Jetpack Compose | Stable |
| **Android TV** | Filament | Compose TV | Alpha |
| **iOS / macOS / visionOS** | RealityKit | SwiftUI | End of life — [4.68.0 is the last release](DEPRECATION.md) |
| **Web** | Filament.js (WebGL2 / WASM) | JavaScript + Kotlin/JS | Alpha |
| **Compose Multiplatform** | Filament (Android, desktop); retained iOS host uses end-of-life SceneViewSwift | `sceneview-compose` | Alpha — viewer subset |
| **Desktop (JVM)** | Filament, via filament-kmp | Compose Desktop (`sceneview-compose`) | Alpha |
| **Flutter** | Native per platform | PlatformView | End of life — [4.68.0 is the last release](DEPRECATION.md) |
| **React Native** | Native per platform | Fabric | End of life — [4.68.0 is the last release](DEPRECATION.md) |
| **AI assistants** | — | `npx -y sceneview-mcp`, `AGENTS.md`, `llms.txt` | Stable |

> **Legacy targets note:** SwiftUI (`SceneViewSwift`, Apple demo frozen at `4.69.7`), Flutter (`flutter_sceneview`), and React Native (`@sceneview-sdk/react-native`) reached end of life at **`4.68.0`** (November 2026); published versions remain installable — see [DEPRECATION.md](DEPRECATION.md).

## Install

| Platform | Coordinate |
|---|---|
| Android 3D | `io.github.sceneview:sceneview:4.79.0` |
| Android AR | `io.github.sceneview:arsceneview:4.79.0` |
| Compose Multiplatform | `io.github.sceneview:sceneview-compose:4.79.0` |
| KMP core only (math, collision, physics) | `io.github.sceneview:sceneview-core:4.79.0` |
| Apple (SPM) — deprecated | `https://github.com/sceneview/sceneview.git`, `exact: "4.68.0"` |
| Web, script tag | the two `<script>` tags in [Web](#web) |
| Web, bundler (Kotlin/JS) | `npm install sceneview-web` — see [SceneView Web](#sceneview-web) |
| Flutter — deprecated | [`flutter_sceneview`](https://pub.dev/packages/flutter_sceneview) on pub.dev |
| React Native — deprecated | [`@sceneview-sdk/react-native`](https://www.npmjs.com/package/@sceneview-sdk/react-native) on npm |
| AI assistants | `npx -y sceneview-mcp` — see [Use with AI](#use-with-ai) |

To check for a newer release, look at [Maven Central](https://central.sonatype.com/artifact/io.github.sceneview/sceneview) or [`maven-metadata.xml`](https://repo1.maven.org/maven2/io/github/sceneview/sceneview/maven-metadata.xml). The search.maven.org index is stale: it still shows an old 2.x release as the latest.

---

## Use with AI

SceneView ships tool-agnostic, open-standard context so **any** coding assistant writes working
3D & AR code on the first try — whether you use **Gemini / Antigravity**, **Cursor**, **GitHub Copilot**,
**Codex**, or **Claude Code**:

- **[The MCP server](./mcp/)** (`npx -y sceneview-mcp`) — free, no API key. Key tools:
  `validate_code` (checks a snippet for known pitfalls and unknown symbols before you run it),
  `get_node_reference` (exact node signatures), `list_samples` / `get_sample` (38 samples), and
  `get_setup` / `get_ar_setup` (project wiring).
- **[`AGENTS.md`](./AGENTS.md)** — standard repository instructions honored across Gemini / Antigravity,
  Cursor, GitHub Copilot, Codex, Junie, Cline, and others (alongside mirrors `.github/copilot-instructions.md`,
  `.cursorrules`, and `CLAUDE.md`).
- **[`llms.txt`](./llms.txt)** — complete single-file API reference (composables, node types,
  threading rules, recipes) whose Kotlin snippets are compiled in CI. Hosted at
  `https://sceneview.dev/llms.txt` for environments without MCP support.

### MCP setup

Start the standard stdio server with `npx -y sceneview-mcp`, or connect any client below:

```json
// Gemini CLI (~/.gemini/settings.json), Google Antigravity (mcp_config.json),
// Cursor (.cursor/mcp.json), Cline, JetBrains AI Assistant
{ "mcpServers": { "sceneview": { "command": "npx", "args": ["-y", "sceneview-mcp"] } } }

// GitHub Copilot in VS Code (.vscode/mcp.json)
{ "servers": { "sceneview": { "type": "stdio", "command": "npx", "args": ["-y", "sceneview-mcp"] } } }
```

```bash
copilot mcp add sceneview -- npx -y sceneview-mcp   # GitHub Copilot CLI
codex   mcp add sceneview -- npx -y sceneview-mcp   # Codex
claude  mcp add sceneview -- npx -y sceneview-mcp   # Claude Code
```

HTTP-only clients (such as Gemini in Android Studio or web assistants) can connect to the hosted
endpoint `https://mcp.sceneview.dev/mcp` or run locally with `npx sceneview-mcp --http`.
All client configurations: [sceneview.dev/#ai-setup](https://sceneview.dev/#ai-setup) ·
[MCP Registry](https://registry.modelcontextprotocol.io).

### Agent skills & plugins

The reusable SceneView skills under [`agents/`](agents/) (`sceneview`, `sceneview-ios`,
`sceneview-web`) work across standard skill-compatible clients via `.agents/skills/` as well as
native marketplace plugins:

- **Codex / ChatGPT plugin** (`.codex-plugin/plugin.json`):
  ```bash
  codex plugin marketplace add "$PWD"    # absolute path — a relative one does not resolve
  codex plugin add sceneview@sceneview-local
  ```
  Over HTTP the MCP server also exposes an inline `view_3d_model` widget for public GLB/glTF URLs
  ([agents/OPENAI-PLUGIN.md](agents/OPENAI-PLUGIN.md)).
- **Claude Code plugin**: `/plugin marketplace add sceneview/claude-marketplace`, then
  `/plugin install sceneview@sceneview` (maintainer workflow plugin: `sceneview-contrib@sceneview`
  in [sceneview/claude-marketplace](https://github.com/sceneview/claude-marketplace)).

Vertical MCP servers (Rerun AR debugging and others) are listed in the [MCP README](./mcp/README.md).

---

## Android in depth

### 3D scene

`SceneView` is a composable that renders a Filament viewport. Nodes are composables inside it.

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("envs/studio.hdr")
            ?: createEnvironment(environmentLoader)
    },
    cameraManipulator = rememberCameraManipulator()
) {
    // Model — async loaded, appears when ready
    rememberModelInstance(modelLoader, "models/toy_car.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f, autoAnimate = true)
    }

    // Geometry — procedural shapes
    CubeNode(size = Size(0.2f))
    SphereNode(radius = 0.1f, position = Position(x = 0.5f))

    // Nesting — same as Column { Row { } }
    Node(position = Position(y = 1.0f)) {
        LightNode(type = LightManager.Type.POINT, apply = { intensity(50_000f) })
        CubeNode(size = Size(0.05f))
    }
}
```

### Node composables — 27 in 3D, 15 more in AR

| Category | Nodes | What they do |
|---|---|---|
| **Models** | `ModelNode` | glTF/GLB with skeletal/morph animations. `isEditable = true` for gestures. |
| **Primitives** | `CubeNode` · `SphereNode` · `CylinderNode` · `ConeNode` · `TorusNode` · `CapsuleNode` · `TubeNode` · `PlaneNode` | Procedural geometry, parametric size/segments |
| **Curves & shapes** | `LineNode` · `PathNode` · `ShapeNode` | Single segments, polylines, extruded 2D polygons |
| **Custom geometry** | `MeshNode` | Your own Filament `VertexBuffer` / `IndexBuffer` |
| **Surfaces** | `ImageNode` · `VideoNode` · `BillboardNode` | PNG/JPG plane, video plane (MediaPlayer), camera-facing sprite |
| **3D text** | `TextNode` | World-space text label that always faces the camera |
| **Compose-in-3D** | `ViewNode` | Any Compose UI rendered as a 3D surface, fully touch-interactive |
| **Gaussian splats** | `SplatNode` | Render a Gaussian-splat capture |
| **Lighting & sky** | `LightNode` · `ReflectionProbeNode` · `DynamicSkyNode` · `FogNode` | Sun/dir/point/spot lights, local IBL, time-of-day sky, atmospheric fog |
| **Physics** | `PhysicsNode` | Simple rigid-body simulation (gravity, collisions) |
| **Cameras** | `CameraNode` · `SecondaryCamera` | Main and picture-in-picture cameras |
| **Group** | `Node` | Empty pivot for nesting and transform inheritance |

### AR scene

`ARSceneView` is `SceneView` with ARCore: the camera follows real-world tracking. See the
[AR quick start](#ar-android) above.

| Node | What it does |
|---|---|
| `AnchorNode` | Pin a node to a real-world ARCore `Anchor` |
| `HitResultNode` · `DepthHitResultNode` | Live surface cursor from each frame's hit-test (planes or depth) |
| `PoseNode` | Position a node at any ARCore `Pose` |
| `PlaneNode` · `ReticleNode` | Render a detected plane, or a placement reticle |
| `PointCloudNode` · `DepthMeshNode` · `SceneMeshNode` | Feature points, depth mesh, classified geospatial scene mesh |
| `AugmentedImageNode` | Image tracking — pose + 2D extent of a detected image |
| `AugmentedFaceNode` | Face mesh overlay (front camera) |
| `CloudAnchorNode` | Persistent cross-device anchor (host + resolve) |
| `StreetscapeGeometryNode` | **Geospatial** — semantic city mesh (buildings, terrain) |
| `TerrainAnchorNode` | **Geospatial** — anchor pinned to ground at a lat/lng |
| `RooftopAnchorNode` | **Geospatial** — anchor pinned to a building rooftop |

| Feature | API surface |
|---|---|
| **Automatic placement** | `AutoPlacementScene` + `AutoPlacementModel` — grounded, gesture-ready, no tap |
| **Plane / depth / instant placement** | `ARSceneView(planeRenderer = …, depthMode = …, instantPlacementMode = …)` |
| **Geospatial (VPS)** | `Streetscape` + `Terrain` + `Rooftop` anchors via `Earth` session |
| **Cloud Anchors** | `CloudAnchorNode.host(ttlDays = N)` + `.resolve(id)` |
| **Augmented Faces & Images** | `AugmentedFaceNode`, `AugmentedImageDatabase`, runtime image add |
| **Image Stabilization (EIS)** | `ARSceneView(imageStabilizationMode = ImageStabilizationMode.EIS)` |
| **Camera exposure & focus** | `ARSceneView(sessionCameraConfig = …, focusMode = …, cameraExposure = …)` |
| **Record & Replay** | `rememberARRecorder()` to capture, `ARSceneView(playbackDataset = file)` to replay 1:1 — see [AR debugging](#ar-debugging) |
| **Rerun.io live debug** | `rememberRerunBridge()` streams poses, planes and point clouds to the Rerun viewer |
| **Permission flow** | `ARPermissionHandler` — auto-detected from `ComponentActivity` |

### Capabilities

| Capability | What it gives you | Where it lives |
|---|---|---|
| **Gestures** | Drag, pinch-to-scale, two-finger rotate, elevate, tap. Per-node opt-in via `isEditable`. | `NodeGestureDelegate`, `OnGestureListener` |
| **Animations** | Skeletal/morph from glTF, plus per-node spring/property/smooth-transform. | `ModelNode.playAnimation()`, `NodeAnimationDelegate` |
| **Physics** | Rigid-body dynamics — gravity, collisions, impulses. Pure Kotlin Multiplatform, no JNI. | `PhysicsNode`, `sceneview-core` |
| **Collision & raycasting** | Ray vs box / sphere intersections, hit-testing, frustum culling. | `CollisionSystem`, `Ray`, `Box`, `Sphere` |
| **Procedural geometry** | Cube/sphere/cylinder/cone/torus/capsule generators, extrusion from 2D shapes (Earcut + Delaunator). | `sceneview-core` geometry + triangulation |
| **HDR environment** | IBL lighting + skybox from `.hdr` / `.ktx`. Async load + reactive swap. | `EnvironmentLoader`, `rememberEnvironment` |
| **Custom materials** | Filament `.filamat` materials with parameters, plus built-in unlit / lit / overlay variants. | `MaterialLoader` |
| **Post-processing** | Bloom, depth of field, SSAO, vignette, color grading, tone mapping. | `View.bloomOptions`, `dynamicResolutionOptions`, … |
| **Compose UI in 3D** | Any `@Composable` as a textured plane in world space. Touches are forwarded, so `Button.onClick`, ripples and inner scrolling work. | `ViewNode` + `ViewNode.WindowManager` |
| **Multiple cameras** | Picture-in-picture, mini-map, security-camera views. | `SecondaryCamera` |
| **Reactive scene graph** | Change state → the tree updates. No imperative `parent.addChild()`. | `SceneScope` / `ARSceneScope` DSL |

---

## Model formats

| Format | Android | Apple | Web |
|---|---|---|---|
| glTF / GLB | ✅ | — convert to USDZ (`tools/convert-usdz.sh`) | ✅ |
| USDZ / Reality / USD | — | ✅ RealityKit | — |
| STL (binary + ASCII) | ✅ converted to GLB in memory | ✅ ModelIO, millimetres by default | — |
| OBJ + MTL | ✅ converted to GLB, material colours | ✅ ModelIO | — |
| PLY (binary + ASCII) | ✅ converted to GLB, vertex colours | ✅ ModelIO, vertex colours | — |
| 3MF | ✅ converted to GLB, declared units honoured | ✅ SceneViewSwift parser, declared units honoured | — |

There is no per-format API on Android: `rememberModelInstance(modelLoader, path)` accepts all of
them. On Apple, RealityKit reads no glTF, so `.gltf` / `.glb` are deliberately not in
`ModelFormat`; USD/Reality load through RealityKit and the mesh formats through `MeshAsset`. The format is decided by the file's bytes, not its extension, so a file shared into your
app as `application/octet-stream` with no name still opens. The converters are dependency-free
Kotlin in `sceneview-core`. Tracked next:
[one `ModelFormat` entry point](https://github.com/sceneview/sceneview/issues/3489) and
[every format on the web](https://github.com/sceneview/sceneview/issues/3491). Details:
[Model formats](https://sceneview.dev/docs/formats/).

---

## Apple (iOS / macOS / visionOS) — end of life at 4.68.0

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

Native Swift Package built on RealityKit, with a node set mirroring the Android API. Content you
can build synchronously uses the `@NodeBuilder` form:

```swift
SceneView {
    GeometryNode.cube(size: 0.1, color: .blue)
        .position(.init(x: 0.5, y: 0, z: 0))
    LightNode.directional(intensity: 1000)
}
.environment(.studio)
.cameraControls(.orbit)
```

AR on iOS — tap a detected plane to place content:

```swift
ARSceneView(
    planeDetection: .horizontal,
    onTapOnPlane: { position, arView in
        let anchor = AnchorNode.world(position: position)
        anchor.add(GeometryNode.cube(size: 0.1, color: .blue).entity)
        arView.scene.addAnchor(anchor.entity)
    }
)
```

**Nodes** — `ModelNode` · `GeometryNode` (cube/sphere/cylinder/cone/torus/capsule/plane) ·
`LightNode` · `ImageNode` · `VideoNode` · `TextNode` · `ViewNode` · `BillboardNode` · `MeshNode` ·
`LineNode` · `PathNode` · `ShapeNode` · `PhysicsNode` · `ReflectionProbeNode` · `DynamicSkyNode` ·
`FogNode` · `CameraNode` · `AnchorNode` · `AugmentedImageNode` · `SceneReconstructionNode`
(visionOS scene mesh). Plus an iOS `RerunBridge` with the same wire format as Android.

Full guide: [SceneViewSwift/README.md](SceneViewSwift/README.md).

---

## SceneView Web

Two `<script>` tags and one call (see [Web](#web) above). The wrapper is ~24 KB gzipped; the
engine it drives is Filament — the same renderer as Android SceneView — compiled to WebAssembly
(~2.3 MB gzipped).

**JavaScript API (script tag):**
- `SceneView.modelViewer(canvasOrId, url, options?)` — all-in-one viewer with orbit + auto-rotate
- `SceneView.create(canvasOrId, options?)` — empty viewer, load a model later
- `viewer.loadModel(url)` — load or replace a glTF/GLB model
- `viewer.setAutoRotate(enabled)` — toggle rotation
- `viewer.dispose()` — release resources

**Kotlin/JS (`sceneview-web`, npm only)** — the power-user API: `OrbitCameraController`, the
geometry DSL, reactive node updates, and **WebXR** through `ARSceneView` (`immersive-ar`,
hit-test, anchors, light estimation), `VRSceneView` (`immersive-vr`, controllers) and the
low-level `WebXRSession`. The module builds a webpack bundle, so it has no Maven coordinate:

```bash
npm install sceneview-web
```

The package expects a `Filament` global and does not include the `SceneView.modelViewer` script
helpers. A Kotlin Multiplatform project that only needs the shared core (collision, math,
geometry, animation, physics — no renderer) uses
`implementation("io.github.sceneview:sceneview-core-js:4.79.0")`.

[Landing page](https://sceneview.dev/) · [Web demo](https://sceneview.dev/web-demo/) · [npm](https://www.npmjs.com/package/sceneview-web)

---

## The Compose-native successor to Sceneform

Google [archived Sceneform](https://github.com/google-ar/sceneform-android-sdk) in 2021 and ships
no first-party declarative AR renderer. SceneView descends from the maintained Sceneform
community fork: ARCore for perception, Filament for rendering, Jetpack Compose for the API, and
glTF (`.glb` / `.gltf`) instead of the deprecated `.sfb` format.

Coming from Sceneform? The [migration guide](https://sceneview.dev/docs/migration/) maps it
concept by concept (`ArFragment` → `ARSceneView { }`, `ModelRenderable` →
`rememberModelInstance`, and so on).

---

## AR debugging

- **Record & Replay** — capture an ARCore session once with `rememberARRecorder()`, replay it 1:1
  at your desk with `ARSceneView(playbackDataset = file)`. See
  [`docs/docs/ar-recording.md`](docs/docs/ar-recording.md) and the
  [Record & Playback demo](samples/android-demo/RECORDING_PLAYBACK.md).
- **Hosted Rerun viewer** — export a scan's **Rerun recording** from the 3D Scan demo, host the `.rrd` file at
  an https address that ends in `.rrd`, and open
  `https://sceneview.dev/rerun/?url=<encoded-url>` to scrub the session frame by frame in a
  browser, with no local install. The host has to allow cross-origin requests (CORS): a public
  GitHub repository's `raw.githubusercontent.com` link and GitHub Pages do, a GitHub release
  asset does not (checked 2026-10-13); an R2 or S3 bucket does with a CORS rule that allows
  `https://sceneview.dev`. Architecture and the Kotlin API
  (`RerunBridge.requestSaveAndShare`) are in the *AR Debug — Rerun.io* section of
  [`llms.txt`](./llms.txt).

---

## Architecture

Each platform uses its **native renderer**. Shared logic lives in Kotlin Multiplatform.

```
sceneview-core (Kotlin Multiplatform)
├── math, collision, geometry, physics, animation, model-format converters
│
├── sceneview (Android)          → Filament + Jetpack Compose
├── arsceneview (Android)        → ARCore
├── sceneview-compose (KMP)      → one SceneViewer for Android, iOS and desktop
├── SceneViewSwift (Apple)       → RealityKit + SwiftUI
├── sceneview-web (Web)          → Filament.js + WebXR
└── flutter/ · react-native/     → bridges to the native views
```

## Samples

| Sample | Platform | Run |
|---|---|---|
| `samples/android-demo` | Android — 3D & AR | `./gradlew :samples:android-demo:assembleDebug` |
| `samples/android-tv-demo` | Android TV | `./gradlew :samples:android-tv-demo:assembleDebug` |
| `samples/ios-demo` | iOS — 3D & AR | Open in Xcode |
| `samples/web-demo` | Web | `cd samples/web-demo && cp ../../website-static/js/sceneview.js site/js/sceneview.js && npx http-server site -p 8080` |
| `samples/desktop-demo` | Desktop (JDK 21+) | `./gradlew :samples:desktop-demo:run` |
| `samples/flutter-demo` | Flutter | `cd samples/flutter-demo && flutter run` |
| `samples/react-native-demo` | React Native | See its README |

## Used in

In Google Play apps (checked in their published builds: the Volkswagen Group and Philips Hue apps on
November 17, 2026, Medal and IKEA on November 9, 2026):

- **[Volkswagen](https://www.volkswagen.com/)** — [Volkswagen](https://play.google.com/store/apps/details?id=com.volkswagen.weconnect).
- **[Audi](https://www.audi.com/)** — [myAudi](https://play.google.com/store/apps/details?id=de.myaudi.mobile.assistant).
- **[Porsche](https://www.porsche.com/)** — [My Porsche](https://play.google.com/store/apps/details?id=de.porsche.one).
- **[CUPRA](https://www.cupra.com/)** — [My CUPRA](https://play.google.com/store/apps/details?id=com.cupra.mycupra).
- **[Philips Hue](https://www.philips-hue.com/)** — [Philips Hue](https://play.google.com/store/apps/details?id=com.philips.lighting.hue2): ships SceneView's AR module (`ARSceneView`).
- **[Medal](https://medal.tv/)** — [Medal](https://play.google.com/store/apps/details?id=tv.medal.recorder).
- **[IKEA](https://www.ikea.com/)** — [IKEA](https://play.google.com/store/apps/details?id=com.ingka.ikea.app).

Declared in their public source code or published build files (checked November 17, 2026):

- **[Meshtastic](https://github.com/meshtastic/Meshtastic-Android/blob/main/feature/node/build.gradle.kts)**: the Android app's 3D and AR device viewer (SceneView 4.69.5).
- **[Bitkey by Block](https://github.com/proto-at-block/bitkey/blob/main/app/gradle/libs.versions.toml)**: 3D rendering of the hardware wallet in the Android app (SceneView 2.3.0).
- **[Vocable AAC by WillowTree](https://github.com/willowtreeapps/vocable-android/blob/main/gradle/libs.versions.toml)**: head tracking for hands-free communication (ARSceneView 2.3.3).
- **[Niantic Spatial](https://github.com/nianticspatial/nsdk-samples-kotlin/blob/main/NsdkSamples/NsdkSamples/build.gradle.kts)**: the Kotlin samples of its spatial SDK (ARSceneView 2.3.1).
- **[GeneXus](https://central.sonatype.com/artifact/com.genexus.android/AugmentedReality)**: its Android augmented reality module, in the Maven Central POM (SceneView 2.3.0).
- **[TruVideo](https://central.sonatype.com/artifact/com.truvideo.com/sdk-camera)**: its camera SDK, in the Maven Central POM (ARSceneView 2.3.0).

Confirmed by the team (November and December 2026):

- **[Wikiloc](https://www.wikiloc.com/)** — [Wikiloc - Trails of the World](https://play.google.com/store/apps/details?id=com.wikiloc.wikilocandroid).
- **[Forty](https://www.forty.co.il/)** — pregnancy and cycle tracker: [Google Play](https://play.google.com/store/apps/details?id=com.forty.eliran.forum) · [App Store](https://apps.apple.com/il/app/pregnancy-tracker-forty/id1341872033).
- **Lascade** — [AR Measure Tape: SmartRuler](https://play.google.com/store/apps/details?id=com.lascade.measure).
- **Arte** — [Arte: 3D Art Gallery Studio](https://play.google.com/store/apps/details?id=in.xrconnect.gallerypreview) (Google Play).

**Your team ships SceneView?** Write to [hello@sceneview.dev](mailto:hello@sceneview.dev?subject=Our%20app%20ships%20SceneView) with the app's name. It goes into this list once you've approved the line, and you can reach the maintainer directly when something breaks.

## Built with SceneView

- **[Living AR Dragon Showcase](https://thomasgorisse.github.io/arcamera/dragon/)** —
  3D dragon anchored at true 1:1 scale on a real floor with ARCore + Filament, then animated in-scene.
- **[3D AR Viewer](https://thomasgorisse.github.io/arcamera/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with) · [App Store](https://apps.apple.com/us/app/3d-ar-viewer-ai-model-maker/id6790808866)) —
  open a 3D file from any app or link (GLB, glTF, STL, OBJ, PLY, 3MF) or turn a photo into a 3D model and see it in your room at real size.
- **[Will It Fit](https://thomasgorisse.github.io/willitfit/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with)) —
  check real-3D clearance and furniture fit in AR before you buy.

---

## Maintainer

[Thomas Gorisse](https://github.com/ThomasGorisse) — Mobile SDKs and the AI agent pipeline behind them · Creator of SceneView, open-source 3D & AR

## Links

- [Website](https://sceneview.dev/) · [Web demo](https://sceneview.dev/web-demo/) · [Documentation](https://sceneview.dev/docs/)
- [Discord](https://discord.gg/UbNDDBTNqb) · [Contributing](CONTRIBUTING.md) · [Changelog](CHANGELOG.md) · [Migration v2 → v3](MIGRATION.md)

## Sponsors

<!-- Same message as the website home page (#fund) and companies.html#sponsor: edit the three together.
     Optional, never insistent (no guilt, no "almost nobody"). Generic on purpose: no company is named. Open Collective first, GitHub Sponsors second, nothing else. -->

If SceneView helps you build, consider supporting its maintenance.

Recurring contributions fund bug fixes, Filament updates, documentation and releases. Individuals and small teams are welcome; small contributions matter too. Teams that want public recognition can choose a sponsor tier with a logo and link.

**[Support SceneView on Open Collective](https://opencollective.com/sceneview)** · or through [GitHub Sponsors](https://github.com/sponsors/sceneview)

Sponsorship supports shared maintenance. It does not include a support contract or priority on issues. Thank you to everyone who contributes code, reports bugs, improves the docs or sponsors SceneView.

Questions about SceneView in your product: [hello@sceneview.dev](mailto:hello@sceneview.dev).

<a href="https://opencollective.com/sceneview"><img src="https://opencollective.com/sceneview/organizations.svg?avatarHeight=56&width=830" alt="Logos of the companies sponsoring SceneView on Open Collective"></a>

<a href="https://opencollective.com/sceneview"><img src="https://opencollective.com/sceneview/individuals.svg?avatarHeight=40&width=830&button=false" alt="Avatars of the people backing SceneView on Open Collective"></a>

[How sponsorship works](.github/SPONSORS.md)

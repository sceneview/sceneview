<p align="center">
  <a href="https://sceneview.dev/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="website-static/assets/brand/sceneview-readme-hero-dark.webp">
      <img src="website-static/assets/brand/sceneview-readme-hero-light.webp" alt="SceneView — 3D and AR for Jetpack Compose: animated Phoenix glTF in Filament alongside Android ARCore room surfaces and lantern placement" width="100%">
    </picture>
  </a>
</p>

<p align="center"><strong>Declarative 3D &amp; AR for Jetpack Compose — and the web.</strong></p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.sceneview/sceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/sceneview?label=Android%203D&logo=android&color=34a853" alt="Android 3D" height="19"></a>
  <a href="https://central.sonatype.com/artifact/io.github.sceneview/arsceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/arsceneview?label=Android%20AR&logo=android&color=34a853" alt="Android AR" height="19"></a>
  <a href="https://www.npmjs.com/package/sceneview-web"><img src="https://img.shields.io/npm/v/sceneview-web?label=sceneview-web&logo=javascript&color=f7df1e" alt="sceneview-web" height="19"></a>
  <a href="https://www.npmjs.com/package/sceneview-mcp"><img src="https://img.shields.io/npm/v/sceneview-mcp?label=MCP&logo=npm&color=d97706" alt="MCP Server" height="19"></a>
  <a href="https://github.com/sceneview/sceneview/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/sceneview/sceneview/ci.yml?branch=main&label=CI&logo=github" alt="CI" height="19"></a>
  <a href="https://github.com/sceneview/sceneview/blob/main/LICENSE"><img src="https://img.shields.io/github/license/sceneview/sceneview?color=blue" alt="License" height="19"></a>
  <a href="https://github.com/sceneview/sceneview"><img src="https://img.shields.io/github/stars/sceneview/sceneview?style=flat&color=yellow&logo=github" alt="GitHub Stars" height="19"></a>
</p>

Render glTF/GLB models in Jetpack Compose and on the web, and place them in a real room on Android with shadows and depth occlusion — no game engine. Apache 2.0 successor to Sceneform, powered by Filament, with an official MCP server.

## Try it

<p>
  <a href="https://play.google.com/store/apps/details?id=io.github.sceneview.demo"><img src="website-static/assets/brand/stores/google-play-badge-trimmed.png" alt="Get it on Google Play" height="44"></a>
  <a href="https://sceneview.dev/web-demo/"><img src="website-static/assets/brand/stores/web-demo.svg" alt="Open the web demo" height="44"></a>
</p>

Open a demo directly with `https://sceneview.dev/open?demo=<id>`. Try [Cosmos](https://sceneview.dev/open?demo=cosmos) or [Materials](https://sceneview.dev/open?demo=materials), nine physically based materials. The apps are built from [the samples](samples/README.md). [Report a problem](https://github.com/sceneview/sceneview/issues/new?labels=user-feedback) with a screen recording.

| Building with | Entry point |
|---|---|
| [Jetpack Compose — 3D](#android) | `SceneView { }` |
| [Jetpack Compose — AR](#ar-android) | `AutoPlacementScene("models/chair.glb")` from 4.88 for placement, `ARSceneView { }` for custom AR |
| [Android Views / XML](https://sceneview.dev/docs/quickstart/) | `SceneView { }` inside a `ComposeView` |
| [Compose Multiplatform (Android, desktop)](https://sceneview.dev/docs/compose-multiplatform/) | `SceneViewer(model = ModelSource.Asset(…))` in `commonMain` — viewer, no AR |
| [Web](#web) | `SceneView.modelViewer("canvas", "model.glb")` |

## Quick start

### Android

```kotlin
// app/build.gradle.kts
implementation("io.github.sceneview:sceneview:4.88.0")
```

In a project created from Google's current Compose template, that line is all the setup: CI follows the [quickstart](https://sceneview.dev/docs/quickstart/) in a new one every week. In an older app, use `compileSdk` 37, Kotlin 2.3 or newer and AGP 9.0.1 or newer: see the [requirements](https://sceneview.dev/docs/quickstart/#requirements).

<!-- BEGIN GENERATED README DEPENDENCIES -->
Android builds with Filament 1.77.3, ARCore 1.57.0, Compose BOM 2026.09.00 and Kotlin 2.4.21.
<!-- END GENERATED README DEPENDENCIES -->

From **4.88**, this screen loads the Khronos glTF Sample Assets **Toy Car** (CC0, 2 MB), hosted on `sceneview.dev`: no file to add. Drag to orbit, pinch to zoom and use two fingers to pan.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun ModelScreen() {
    SceneView(stage = SceneStage.Studio) {
        ModelNode("https://sceneview.dev/models/platforms/ToyCar.glb", scaleToUnits = 1f)
    }
}
```

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/docs/assets/images/recipes/model-viewer-dark.webp">
    <img src="docs/docs/assets/images/recipes/model-viewer-light.webp" alt="ToyCar.glb rendered in Jetpack Compose with SceneStage.Studio" width="340">
  </picture><br>
  <sub><code>ToyCar.glb</code> rendered inside <code>SceneView(stage = SceneStage.Studio)</code>.</sub>
</p>

`ModelNode` belongs to the scene block. No node import is needed. Studio frames the car, adds a soft contact shadow and lets your screen show through. For a black background and a front view, omit the stage.

Put a file under `app/src/main/assets/models/` and write `SceneView { ModelNode("models/toy_car.glb") }`. Absolute paths, file and content URIs and HTTPS URLs work too. Each call gets its own instance. Copies share the HTTP download. The first model appears when loaded. Change the path in place to keep the current model until the next one succeeds. Failures go to Logcat and to [`onState`](https://sceneview.dev/docs/quickstart/#loading-state-and-errors).

Keep the path when you add a named clip, part taps or a material. For example, `ModelNode("robot.glb", animationName = "Walk", onPartTap = { it.part.setColor(Color.Red) })` plays Walk and colors the part you tap. Use `apply = { … }` for one-time setup.

<!-- next-calls:start -->
**The next calls, from 4.88.** The file comes first. If you name it, it is `fileLocation`. Nodes and `Hotspot` need no import. This is a whole file. Its [bicycle](https://sketchfab.com/3d-models/bicycle-197dd882a69846e0825e80566996cbba) (TheDrone, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), 4 MB) is hosted on `sceneview.dev`:

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import io.github.sceneview.AssetLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

@Composable
fun BikeScreen() {
    var title by remember { mutableStateOf("City bike") }
    var state by remember { mutableStateOf<AssetLoadState>(AssetLoadState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    Box(contentAlignment = Alignment.Center) {
        SceneView(
            stage = SceneStage.Studio, // frames it all and lets your screen show through
            onTap = { hit -> title = if (hit.node == null) "Background" else "City bike" },
        ) {
            key(attempt) { // a new key loads again
                ModelNode("https://sceneview.dev/models/platforms/city_bike.glb", onState = { state = it }) {
                    // In the units of the file: here meters, from the ground between the wheels
                    Hotspot(Position(-0.22f, 0.87f, 0f), "Leather saddle") // a dot: a tap opens this note
                    Hotspot(Position(-0.1f, 0.19f, 0.2f), "Pedals", onClick = { title = "Pedals" }) // a dot: a tap runs your code
                    TextNode(title, height = 0.15f, position = Position(y = 1.45f)) // words you see without a tap
                }
            }
            // A plinth under the wheels, and a warm light from the upper left in place of the default one
            CubeNode(size = Size(1.9f, 0.1f, 0.7f), position = Position(y = -0.05f), color = Color.White)
            LightNode(color = Color(0xFFFFD0A0), direction = Direction(1f, -1f, -1f), apply = { castShadows(true) })
        }
        if (state is AssetLoadState.Loading) CircularProgressIndicator()
        if (state is AssetLoadState.Failed) Button(onClick = { attempt++ }) { Text("Retry") }
    }
}
```

`onTap` tests the box around a model. For its exact surface, use `onPartTap`. In a list or a grid, `ModelThumbnail(fileLocation, contentDescription = "City bike")` from `io.github.sceneview.snapshot` (experimental) draws a picture instead of one live scene per cell. A model turns about the origin of its file. To turn it about its own center, add `centerOrigin = Position(0f)` next to `rotation`.
<!-- next-calls:end -->

Before 4.88 or to share an instance with the rest of the screen, import `io.github.sceneview.rememberModelInstance` and use `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }` inside the scene.

<details>
<summary>Android build requirements, older toolchains, and build troubleshooting</summary>

**Android build requirements**

Building SceneView or its demos **from source** requires **JDK 21 or newer** to run Gradle.
Set `JAVA_HOME` in your shell or select JDK 21 as the Gradle JDK in Android Studio.
See the [development setup](CONTRIBUTING.md#development-environment-setup).

SceneView 4.80.0 supports app JVM targets 11 and 21. Its Android libraries declare
`minCompileSdk` 35 and emit Kotlin 2.2 metadata. Filament still requires `compileSdk` 37
and Kotlin 2.3+.
CI builds a standalone app with these settings in [tools/consumer-floor](tools/consumer-floor).

| SceneView | compileSdk | AGP | Kotlin | App JVM target |
|---|---|---|---|---|
| 4.80.0 and later | 37 | 9.4.1 | 2.3.20 | 11 or 21 |
| 4.79.0 | 37 | 9.4.1 | 2.3.20 | 21 |
| 4.34.0 | 36 | 8.9.1 | 2.3.20 | 21 |
| 4.18.0 | 36 | 8.9.1 | 2.2.20 | 21 |

**If the build fails**

- `requires … compile against version 37` or `requires Android Gradle plugin` — use `compileSdk = 37` with AGP 9.4.1. Filament 1.76+ requires `compileSdk` 37. For 36, pick the row matching your Kotlin version.
- `incompatible version of Kotlin` or `source must not be null` — use Kotlin 2.3.20. Kotlin 2.2 can read SceneView 4.80.0 metadata, but Filament needs Kotlin 2.3+.
- `Cannot inline bytecode built with JVM target 21` — set both Java and Kotlin targets to 21 for Filament's inline math. With SceneView 4.80.0, `rememberNode` and `Position` arithmetic work at target 11.

</details>

### AR (Android)

Replace the 3D dependency with the AR module, which includes it, and add the [camera permission and AR manifest entries](https://sceneview.dev/docs/quickstart/#ar-manifest):

```kotlin
implementation("io.github.sceneview:arsceneview:4.88.0")
```

From **4.88**, one call places the chair at its authored size on a floor or table. On an ARCore-supported device, drag to move it, twist to rotate and pinch to scale.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ar.AutoPlacementScene

@Composable
fun ARPlacementScreen() {
    AutoPlacementScene("https://sceneview.dev/models/platforms/SheenChair.glb")
}
```

<p align="center">
  <img src="docs/docs/assets/images/guides/chair-ar-floor.webp" alt="Leather armchair standing on a real tiled floor in Android AR with SceneView" width="280"><br>
  <sub>A 3D armchair on a real floor, filmed on a phone.</sub>
</p>

The trailing block adds children to the placed model, like the one of `ModelNode`: `AutoPlacementScene(path) { TextNode("Oak chair", position = Position(y = 1f)) }`. Pass `onState` by name to observe loading.

Models over 10 m initially fit into 1 m. Pass `size = PlacementSize.RealWorld` to keep their exact dimensions or `size = PlacementSize.FitInto(0.5f)` for a half-meter preview. Before 4.88, use `AutoPlacementScene(assetReady = …)` with `AutoPlacementModel`. The surface guide fades after placement, and gestures (including double tap) work anywhere on screen. For floor-drag bounds, contact shadows, fallback timing, and `recenter()`, see [automatic placement](docs/docs/cheatsheet.md#automatic-placement-recommended) and [the placement migration guide](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene). For custom hit tests, anchors and session callbacks, use [`ARSceneView`](https://sceneview.dev/docs/quickstart/).

<!-- next-calls-ar:start -->
**A tap that places a model in AR, from 4.88.** With the `arsceneview` dependency, this is a whole file. Its Khronos glTF Sample Assets **Sheen Chair** (CC0, 4 MB) is hosted on `sceneview.dev`:

```kotlin
import androidx.compose.runtime.*
import com.google.ar.core.Anchor
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position

@Composable
fun PlaceChairScreen() {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } }) { // needs a detected plane
        anchor?.let {
            AnchorNode(it) { // in meters, from the point you tapped
                ModelNode("https://sceneview.dev/models/platforms/SheenChair.glb") // at the size of its file
                TextNode("Sheen chair", position = Position(y = 0.85f)) // there at once, while the model loads
            }
        }
    }
}
```
<!-- next-calls-ar:end -->

### Web

```html
<canvas id="viewer" style="display: block; width: 100%; height: 480px"></canvas>
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://sceneview.dev/js/sceneview.js"></script>
<script> SceneView.modelViewer("viewer", "model.glb", { studio: "light" }) </script>
```

From `sceneview-web` 4.83, the same viewer comes from npm, with a React component:

```tsx
import { ModelViewer } from "sceneview-web/react";

<ModelViewer src="/models/chair.glb" alt="Chair" studio="light" style={{ height: 480 }} />
```

Without React, import `sceneview-web/viewer`. For 3MF and, from 4.86, STL, OBJ and PLY meshes,
use the [main entry](https://sceneview.dev/docs/quickstart-web/#show-a-part-on-your-page)
with `import { createViewer } from "sceneview-web"`.

<p align="center">
  <a href="https://sceneview.dev/web-demo/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="website-static/assets/demos/web-demo-open-dark.webp">
      <img src="website-static/assets/demos/web-demo-open-light.webp" alt="SceneView Web Demo rendering a KitchenAid stand mixer in Filament.js WebGL2" width="480">
    </picture>
  </a><br>
  <sub>The <a href="https://sceneview.dev/web-demo/">Web demo</a> running on Filament.js (WebGL2/WASM).</sub>
</p>

## What it opens and does on Android

<table width="100%">
  <tr>
    <td width="33%" align="center" valign="top">
      <a href="https://sceneview.dev/product-configurator.html">
        <picture>
          <source media="(prefers-color-scheme: dark)" srcset="docs/docs/assets/images/recipes/model-parts-dark.webp">
          <img src="docs/docs/assets/images/recipes/model-parts-light.webp" alt="SheenChair with its tapped seat tinted using ModelNode onPartTap and setColor" width="100%">
        </picture>
      </a><br>
      <sub><strong>Part configurator:</strong> <code>onPartTap</code> + <code>hit.part.setColor()</code></sub>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="https://sceneview.dev/android-stl-3mf-viewer.html">
        <picture>
          <source media="(prefers-color-scheme: dark)" srcset="website-static/assets/demos/icosahedron-3mf-dark.webp">
          <img src="website-static/assets/demos/icosahedron-3mf-light.webp" alt="3MF geometric model rendered directly in SceneView without external conversion" width="100%">
        </picture>
      </a><br>
      <sub><strong>3MF, STL, OBJ, PLY:</strong> converted in memory</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="https://sceneview.dev/docs/gaussian-splats/">
        <img src="website-static/assets/demos/splat-raccoon.webp" alt="Gaussian splat scan of two raccoons in a tree trunk, rendered by SplatNode" width="100%">
      </a><br>
      <sub><strong>Gaussian splats:</strong> <code>SplatNode</code></sub>
    </td>
  </tr>
</table>

The calls go inside `SceneView { }`:

- **GLB and glTF** from 4.88 use `ModelNode("models/chair.glb")`. Earlier versions use `rememberModelInstance(modelLoader, "models/chair.glb")?.let { ModelNode(modelInstance = it) }`.
- **Tap one part of a model and color it.** From 4.88 use `ModelNode(path, onPartTap = { hit -> hit.part.setColor(Color.Red) })`. From 4.84 the instance form accepts the same callback, where `hit.part` is an `io.github.sceneview.node.ModelPart` (one glTF mesh primitive). Call `hit.part.reset()` to undo. [3D product configurator](https://sceneview.dev/product-configurator.html).
- **STL, OBJ, PLY and 3MF** use `ModelNode("models/part.stl")` from 4.88 or `rememberModelInstance(modelLoader, "models/part.stl")` since 4.35.0. SceneView converts the file in memory: no parser, converter or WebView to add. Units, axes, colors and limits: [STL and 3MF on Android](https://sceneview.dev/android-stl-3mf-viewer.html).
- **Gaussian splats** use `SplatNode("splats/scan.splat")` from 4.88. It centers the scan. Use `SplatNode(cloud, centerOrigin = Position(0f))` for the same framing with a decoded cloud. Earlier versions use `rememberSplatCloud("splats/scan.splat")?.let { SplatNode(splatCloud = it) }`. Import `io.github.sceneview.rememberSplatCloud`; size the scan with `scaleToUnits = 0.5f` from 4.85, `scale = Scale(0.5f)` before. `.splat` files need 4.84; `.spz` and `.ply` load from a path since 4.45.0. [Show a scan](https://sceneview.dev/docs/gaussian-splats/).
- **AR with ARCore** from 4.88 uses `AutoPlacementScene("models/chair.glb")` to place a model without a tap. It keeps authored size up to 10 m and initially fits larger models into 1 m. The `assetReady` form with `AutoPlacementModel` works from 4.39.0. `ARSceneView { }` takes the same nodes, splats included.
- **A phone without ARCore:** no crash and nothing to catch. The AR scene offers to install or update it, and `onARCoreAvailability` gets `ARCoreAvailability.Unsupported` on a phone that cannot run it: show the model in `SceneView { }` there. [Handle every phone](https://sceneview.dev/docs/recipes/ar-without-arcore/).
- **Jetpack Compose only:** `SceneView { }` and `ARSceneView { }` are composables, with no View to wrap, no XML layout and no game engine.

## Runs on

| Platform | Status | Install &amp; docs |
|---|---|---|
| Android 3D / AR | Stable | `io.github.sceneview:sceneview:4.88.0` / `io.github.sceneview:arsceneview:4.88.0` · [Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo) |
| Web | Alpha | `npm install sceneview-web` or [script tags](#web) · [Web demo](https://sceneview.dev/web-demo/) |
| Compose Multiplatform / desktop (JVM) | Alpha — viewer subset | `io.github.sceneview:sceneview-compose:4.88.0` · [Desktop sample](samples/desktop-demo/) |
| Android TV | Alpha | Android 3D artifact · [TV sample](samples/android-tv-demo/) |
| Android XR | Preview — opt-in | AR artifact + XR dependency · [XR setup](https://sceneview.dev/docs/android-xr/) |
| KMP core (math, collision, geometry, physics) | Shared library | `io.github.sceneview:sceneview-core:4.88.0` / `io.github.sceneview:sceneview-core-js:4.88.0` · [Architecture](https://sceneview.dev/docs/architecture/) |
| SwiftUI, Flutter, React Native | End of life at 4.68.0 | [What this means](DEPRECATION.md) · [Retained documentation](https://sceneview.dev/docs/end-of-life/) |

## Use with AI

[Setup for each assistant](https://sceneview.dev/docs/ai-agents/) · [MCP tools](mcp/README.md).

```bash
npx -y sceneview-mcp
claude mcp add --transport stdio sceneview -- npx -y sceneview-mcp
```

- **Codex:** `codex mcp add sceneview -- npx -y sceneview-mcp`. **ChatGPT:** register `https://mcp.sceneview.dev/mcp` as a connector in developer mode ([details](mcp/README.md#use-as-a-remote-connector)).
- **Claude Code:** marketplace `sceneview/claude-marketplace`, plugin `sceneview@sceneview` (skills `sceneview` and `sceneview-web`); configure MCP separately with the command above.
- **Cursor:** [plugin](.cursor-plugin/plugin.json) with skills, [Kotlin rule](agents/cursor/sceneview.mdc) and MCP.
- **Gemini CLI:** `gemini extensions install https://github.com/sceneview/sceneview`.
- **Other assistants:** copy [the app-project snippet](agents/AGENTS-snippet.md) into your project's instructions.

MCP can validate code, look up APIs, search models, analyze a project, generate a 3D model
(Meshy, Tripo, TRELLIS or parametric), preview it with `view_3d_model`, and show a box of given dimensions in AR at real size with `show_in_space`.
Code and documentation tools need no key; AI generation uses your provider key. Parametric generation needs no key.
Without MCP, start with the [API index](https://sceneview.dev/llms.txt) (about 17 kB)
or load the [complete API reference](https://sceneview.dev/llms-full.txt) (about 680 kB).

## Used in

- **Published Android builds** (November 2026): [Volkswagen](https://play.google.com/store/apps/details?id=com.volkswagen.weconnect), [myAudi](https://play.google.com/store/apps/details?id=de.myaudi.mobile.assistant), [My Porsche](https://play.google.com/store/apps/details?id=de.porsche.one), [My CUPRA](https://play.google.com/store/apps/details?id=com.cupra.mycupra), [Philips Hue](https://play.google.com/store/apps/details?id=com.philips.lighting.hue2), [Medal](https://play.google.com/store/apps/details?id=tv.medal.recorder) and [IKEA](https://play.google.com/store/apps/details?id=com.ingka.ikea.app).
- **Public source or published dependencies** (November 2026): [Meshtastic](https://github.com/meshtastic/Meshtastic-Android/blob/main/feature/node/build.gradle.kts), [Bitkey](https://github.com/proto-at-block/bitkey/blob/main/app/gradle/libs.versions.toml), [Vocable AAC](https://github.com/willowtreeapps/vocable-android/blob/main/gradle/libs.versions.toml), [Niantic Spatial samples](https://github.com/nianticspatial/nsdk-samples-kotlin/blob/main/NsdkSamples/NsdkSamples/build.gradle.kts), [GeneXus](https://central.sonatype.com/artifact/com.genexus.android/AugmentedReality) and [TruVideo](https://central.sonatype.com/artifact/com.truvideo.com/sdk-camera).
- **Confirmed by their teams** (November–December 2026): [Wikiloc](https://play.google.com/store/apps/details?id=com.wikiloc.wikilocandroid), [Forty](https://play.google.com/store/apps/details?id=com.forty.eliran.forum), [Lascade / SmartRuler](https://play.google.com/store/apps/details?id=com.lascade.measure), [Arte](https://play.google.com/store/apps/details?id=in.xrconnect.gallerypreview) and [Rendr / Legendr](https://play.google.com/store/apps/details?id=com.rendrsoftworks.legendr).

**Your team ships SceneView?** Write to [hello@sceneview.dev](mailto:hello@sceneview.dev?subject=Our%20app%20ships%20SceneView) with the app's name. It goes into this list once you've approved the line, and you can reach the maintainer directly when something breaks.

## Built with SceneView

- **[Living AR Dragon Showcase](https://thomasgorisse.github.io/arcamera/dragon/)** —
  3D dragon anchored at true 1:1 scale on a real floor with ARCore + Filament, then animated in-scene.
- **[3D AR Viewer](https://thomasgorisse.github.io/arcamera/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with) · [App Store](https://apps.apple.com/us/app/3d-ar-viewer-ai-model-maker/id6790808866)) —
  open a 3D file from any app or link (GLB, glTF, STL, OBJ, PLY, 3MF) or turn a photo into a 3D model and see it in your room at real size.
- **[Will It Fit](https://thomasgorisse.github.io/willitfit/)** ([Google Play](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit&referrer=utm_source%3Dsceneview%26utm_medium%3Dreadme%26utm_campaign%3Dbuilt_with) · [App Store](https://apps.apple.com/app/id6843017159)) —
  check real-3D clearance and furniture fit in AR before you buy.

Also by the SceneView maintainers: **[SceneView 3D](https://sceneview.dev/shopify/)** ([Shopify App Store](https://apps.shopify.com/sceneview-3d)) turns a product photo into a 3D model for a store's product page. Its storefront viewer is model-viewer, not this SDK.

## Coming from SceneView 2.x

Use the 4.x Compose API for new code. Do not use 2.x or 3.x APIs such as
`Scene`, `ARScene`, `rememberNodes` and `childNodes`.
[Upgrade from 2.x or 3.x](https://sceneview.dev/docs/upgrading-from-2-3/).
SceneView 2.2.1 is from June 2024, 2.3.0 from April 2025 and 4.0.0 from April 2026. None of them is current.
SceneView 2.2.1 and older ship native libraries without the
[16 KB page alignment](https://developer.android.com/guide/practices/page-sizes) required by Google Play from February 1, 2027 ([free browser 16 KB checker](https://sceneview.dev/16kb/)).
An app on 2.0.1–2.2.1 can keep its 2.x code: [change the version to 2.3.5](https://sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22).

Replace the old scene and node APIs with these 4.x composables.

| 2.x | 4.x |
|---|---|
| `Scene(…)` / `ARScene(…)` | `SceneView { }` / `ARSceneView { }` |
| `childNodes = …` | Declare node composables inside the scene block |
| `modelLoader.loadModelInstance(…)` | `rememberModelInstance(modelLoader, path)` |
| `anchorNode.addChildNode(modelNode)` | `AnchorNode(anchor = anchor) { ModelNode(…) }` |

[2.x / 3.x upgrade guide](https://sceneview.dev/docs/upgrading-from-2-3/) ·
[Sceneform migration](https://sceneview.dev/docs/migration/).

## Documentation and contributing

- [Quick start](https://sceneview.dev/docs/quickstart/) — installation, assets, loading and AR setup.
- [Nodes](https://sceneview.dev/docs/nodes/) and [recipes](https://sceneview.dev/docs/recipes/) — node reference and practical examples.
  The [complete API reference](llms.txt) also covers `WallPlacementScene`, `NodeEditingOverlay`, `ContactShadow`, `GroundContact`, `ShadowReceiverPlane`, `DimensionMarks`, `SpatialAudioNode` / `AudioListener` and `TubeNode` with per-point radii.
- [Model formats](https://sceneview.dev/docs/formats/) — Open GLB, glTF, STL, OBJ, PLY meshes and 3MF with `rememberModelInstance(modelLoader, path)` on Android or `viewer.loadModel(url)` in the main `sceneview-web` entry from 4.86.
- [AR recording and debugging](https://sceneview.dev/docs/ar-recording/) — ARCore datasets, replay and Rerun; [complete API reference](llms.txt) covers `playbackDatasetUri` (`content://`) and `SceneRecorder` camera-plus-content recording.
- [Architecture](https://sceneview.dev/docs/architecture/) — Android uses a shared engine per process and suspends rendering in the background.
- [Samples](samples/README.md) (including Android Auto and recipes).
- [Contributing](CONTRIBUTING.md) · [Repository agent instructions](AGENTS.md) · [Changelog](CHANGELOG.md) · [Discord](https://discord.gg/UbNDDBTNqb).
- [For companies](https://sceneview.dev/companies.html) · [Paid support](https://sceneview.dev/teams.html) · [Production use](https://sceneview.dev/production.html).

This repository was `SceneView/sceneview-android`. Old links redirect here. Maintained by [Thomas Gorisse](https://github.com/ThomasGorisse).

## Paid support for production apps

The SDK and help on issues stay free. Preparing for Google Play's February 1, 2027 16 KB deadline? Check your APK/AAB or `build.gradle` locally with the free [16 KB readiness checker](https://sceneview.dev/16kb/). Teams shipping SceneView or Sceneform in production can also buy fixed-scope work from the maintainers, contracted and invoiced by Open Source Collective: a [$500 migration diagnostic](https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798) ([sample report](https://sceneview.dev/migration-diagnostic-sample.html)), a follow-up [$1,900 Migration PR](https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802), an Incident ($600) or a 90-day 2.3 LTS ($1,800). Prices and scope: [sceneview.dev/teams.html](https://sceneview.dev/teams.html).

## Sponsors

<!-- Same message as the website home page (#fund) and companies.html#sponsor: edit the three together.
     Optional, never insistent (no guilt, no "almost nobody"). Generic on purpose: no company is named. Open Collective first, GitHub Sponsors second, nothing else. -->

If SceneView helps you build, consider supporting its maintenance.

Recurring contributions fund bug fixes, Filament updates, documentation and releases. Individuals and small teams are welcome; small contributions matter too. Teams that want public recognition can choose a sponsor tier with a logo and link.

**[Support SceneView on Open Collective](https://opencollective.com/sceneview)** · or through [GitHub Sponsors](https://github.com/sponsors/sceneview)

Sponsorship supports shared maintenance. It does not include a support contract or priority on issues. Thank you to everyone who contributes code, reports bugs, improves the docs or sponsors SceneView.

Questions about SceneView in your product: [hello@sceneview.dev](mailto:hello@sceneview.dev).

<a href="https://opencollective.com/sceneview"><img src="https://opencollective.com/sceneview/individuals.svg?avatarHeight=40&width=830&button=false" alt="Avatars of the people backing SceneView on Open Collective"></a>

[How sponsorship works](.github/SPONSORS.md)

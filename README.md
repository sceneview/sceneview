<p align="center"><a href="https://sceneview.dev/"><img src="website-static/assets/brand/sceneview-hero-banner.png" alt="SceneView — Declarative 3D & AR for Jetpack Compose & Web (Apache 2.0)" width="100%"> </a></p>

> **Declarative 3D & AR for Jetpack Compose — and the web.**

**Current release: SceneView 4.x** — `implementation("io.github.sceneview:sceneview:4.80.0")`
(`io.github.sceneview:arsceneview:4.80.0` for AR). Put `toy_car.glb` in `app/src/main/assets/models/`.
Drag to orbit, pinch to zoom and use two fingers to pan.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelScreen() {
    SceneView {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

Inside `SceneView`, the scope provides `modelLoader` and the `ModelNode` composable.
No node import is needed. `io.github.sceneview.node.ModelNode` is the underlying class.

Use the 4.x Compose API for new code. Do not use 2.x or 3.x APIs such as
`Scene`, `ARScene`, `rememberNodes` and `childNodes`.
[Upgrade from 2.x or 3.x](https://sceneview.dev/docs/upgrading-from-2-3/).
SceneView 2.2.1 and older ship native libraries without the
[16 KB page alignment](https://developer.android.com/guide/practices/page-sizes) required by Google Play.

<p align="center"><a href="https://central.sonatype.com/artifact/io.github.sceneview/sceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/sceneview?label=Android%203D&logo=android&color=34a853" alt="Android 3D"></a> <a href="https://central.sonatype.com/artifact/io.github.sceneview/arsceneview"><img src="https://img.shields.io/maven-central/v/io.github.sceneview/arsceneview?label=Android%20AR&logo=android&color=34a853" alt="Android AR"></a> <a href="https://www.npmjs.com/package/sceneview-web"><img src="https://img.shields.io/npm/v/sceneview-web?label=sceneview-web&logo=javascript&color=f7df1e" alt="sceneview-web"></a> <a href="https://www.npmjs.com/package/sceneview-mcp"><img src="https://img.shields.io/npm/v/sceneview-mcp?label=MCP&logo=npm&color=d97706" alt="MCP Server"></a> <a href="https://github.com/sceneview/sceneview/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/sceneview/sceneview/ci.yml?branch=main&label=CI&logo=github" alt="CI"></a> <a href="https://github.com/sceneview/sceneview/blob/main/LICENSE"><img src="https://img.shields.io/github/license/sceneview/sceneview?color=blue" alt="License"></a> <a href="https://github.com/sceneview/sceneview"><img src="https://img.shields.io/github/stars/sceneview/sceneview?style=flat&color=yellow&logo=github" alt="GitHub Stars"></a></p>

This repository was `SceneView/sceneview-android`. Old links redirect here.

**Android build requirements**

The current release needs compileSdk 37, AGP 9.4+, Kotlin 2.3+ and JVM target 21.
For older projects, choose the row that matches your toolchain. CI checks the supported
combinations in `consumer-floor.yml`.

| Your project | SceneView |
|---|---|
| compileSdk 37, AGP 9.4+, Kotlin 2.3+ | the current release |
| compileSdk 36, AGP 8.9+, Kotlin 2.3 | `4.34.0` |
| compileSdk 36, AGP 8.9+, Kotlin 2.2 | `4.18.0` |
| Kotlin 2.1 or older | none: move Kotlin to 2.2+ |

The build errors that mean "pick another row", and their fix:

- `FileAnalysisException … IllegalArgumentException: source must not be null`, or `Module was compiled with an incompatible version of Kotlin. The binary version of its metadata is 2.4.0`: Kotlin is too old for this release. Move Kotlin to 2.3, or take `4.18.0` on Kotlin 2.2.
- `Dependency '…' requires libraries and applications that depend on it to compile against version 37 or later of the Android APIs`, or `requires Android Gradle plugin 9.1.0 or higher`: set `compileSdk = 37` with AGP 9.4+, or take `4.34.0`.
- `Cannot inline bytecode built with JVM target 21 into bytecode that is being built with JVM target 11`: set Java and Kotlin JVM target 21 (every row needs it; `kotlin-math` operators are inline).

Render glTF/GLB models, physically based materials, ARCore shadows, and depth occlusion straight
inside Android Compose or the browser without embedding a game engine. SceneView is the maintained
Apache 2.0 successor to Sceneform, powered by Google Filament, with an official MCP server for AI
coding assistants.

| Building with | Entry point | Start here |
|---|---|---|
| Jetpack Compose — 3D | `SceneView { }` | [Android quick start](#android) |
| Jetpack Compose — AR | `AutoPlacementScene` + `AutoPlacementModel` for model placement, `ARSceneView { }` for custom AR | [AR quick start](#ar-android) |
| Android Views / XML | `SceneView { }` inside a `ComposeView` | [Android setup](https://sceneview.dev/docs/quickstart/) |
| Compose Multiplatform (Android, desktop) | `SceneViewer(model = ModelSource.Asset(…))` in `commonMain` — viewer, no AR | [Multiplatform guide](https://sceneview.dev/docs/compose-multiplatform/) |
| Web | `SceneView.modelViewer("canvas", "model.glb")` | [Web quick start](#web) |

## Try it

<p>
  <a href="https://play.google.com/store/apps/details?id=io.github.sceneview.demo"><img src="website-static/assets/brand/stores/google-play-badge-trimmed.png" alt="Get it on Google Play" height="56"></a>&nbsp;
  <a href="https://sceneview.dev/web-demo/"><img src="website-static/assets/brand/stores/web-demo.svg" alt="Open the web demo" height="56"></a>
</p>

Open a demo directly with `https://sceneview.dev/open?demo=<id>`.
Try [Cosmos](https://sceneview.dev/open?demo=cosmos) or
[Materials](https://sceneview.dev/open?demo=materials), nine physically based materials.
The apps are built from [the samples](samples/README.md).
[Report a problem](https://github.com/sceneview/sceneview/issues/new?labels=user-feedback) with a screen recording.

## Quick start

### Android

```kotlin
// app/build.gradle.kts
implementation("io.github.sceneview:sceneview:4.80.0")
```

Requires `compileSdk = 37`, `minSdk = 24` or higher, AGP 9.4.0+, Kotlin 2.3+ and JVM target 21
for Java and Kotlin. See [requirements and Gradle setup](https://sceneview.dev/docs/quickstart/#requirements).
For AGP 8 / compileSdk 36 / Kotlin 2.2, see the [compatibility guidance](https://sceneview.dev/docs/quickstart/).

<!-- BEGIN GENERATED README DEPENDENCIES -->
Android builds with Filament 1.77.3, ARCore 1.57.0, Compose BOM 2026.09.00 and Kotlin 2.4.21.
<!-- END GENERATED README DEPENDENCIES -->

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

For loading indicators and failure handling, use `rememberModelLoadState`:
[loading state and errors](https://sceneview.dev/docs/quickstart/#loading-state-and-errors).

### AR (Android)

Replace the 3D dependency with the AR module, which includes it:

```kotlin
implementation("io.github.sceneview:arsceneview:4.80.0")
```

Add the [camera permission and AR manifest entries](https://sceneview.dev/docs/quickstart/#ar-manifest).
On an ARCore-supported device, this places the model on a floor or table without a tap,
keeps its bottom on the surface, and enables move, rotate and scale gestures:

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

`AutoPlacementModel` uses the asset's actual size by default. Pass `scaleToUnits` to fit
it to a preview size. The surface guide fades after placement. Gestures, including double tap,
work anywhere on screen.
On detected planes, drags stay inside the plane polygons by default. If your app knows
the object is on the floor, set `state.allowsOffPolygonFloorDrag = true` to let it slide
past the edges at the same height, up to 5 m from the camera. Set
`state.showsContactShadow = true` for a soft shadow beyond the edge. An estimated floor has no
polygon and allows dragging up to 5 m from the camera even with the flag off.

After 600 ms of tracked search without a usable surface, the scene tries ARCore Instant
Placement on an estimated floor. The model can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated height.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface. Call
`state.recenter()` to queue a move in front of the camera on a tracked or estimated floor.

See [automatic placement](docs/docs/cheatsheet.md#automatic-placement-recommended) and
[the placement migration guide](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).
For custom hit tests, anchors and session callbacks, use
[`ARSceneView`](https://sceneview.dev/docs/quickstart/).

### Web

```html
<canvas id="viewer" style="width: 100%; height: 480px"></canvas>
<script src="https://cdn.jsdelivr.net/gh/sceneview/sceneview@v4.80.0/website-static/js/filament/filament.js"></script>
<script src="https://cdn.jsdelivr.net/gh/sceneview/sceneview@v4.80.0/website-static/js/sceneview.js"></script>
<script> SceneView.modelViewer("viewer", "model.glb") </script>
```

For bundlers and Kotlin/JS, use `npm install sceneview-web`; its API differs from these script helpers.
The web renderer uses a separate Filament version from Android. See the [web guide](https://sceneview.dev/docs/quickstart-web/).

## Coming from SceneView 2.x

Replace the old scene and node APIs with these 4.x composables.

| 2.x | 4.x |
|---|---|
| `Scene(…)` / `ARScene(…)` | `SceneView { }` / `ARSceneView { }` |
| `childNodes = …` | Declare node composables inside the scene block |
| `modelLoader.loadModelInstance(…)` | `rememberModelInstance(modelLoader, path)` |
| `anchorNode.addChildNode(modelNode)` | `AnchorNode(anchor = anchor) { ModelNode(…) }` |

[2.x / 3.x upgrade guide](https://sceneview.dev/docs/upgrading-from-2-3/) ·
[Sceneform migration](https://sceneview.dev/docs/migration/).

## Runs on


| Platform | Status | Install | Demo / capture |
|---|---|---|---|
| Android 3D / AR | Stable | `io.github.sceneview:sceneview:4.80.0` / `io.github.sceneview:arsceneview:4.80.0` | [Google Play](https://play.google.com/store/apps/details?id=io.github.sceneview.demo) · <img src="website-static/assets/demos/runs-on-android.jpg" alt="SceneView Android Demo rendering a PBR chronograph watch in Jetpack Compose" height="160"> |
| Web | Alpha | `npm install sceneview-web` or [script tags](#web) | [Web demo](https://sceneview.dev/web-demo/) · <img src="website-static/assets/demos/runs-on-web.jpg" alt="SceneView Web Demo rendering Mars Perseverance Rover in Filament.js WebGL2" height="100"> |
| Compose Multiplatform / desktop (JVM) | Alpha — viewer subset | `io.github.sceneview:sceneview-compose:4.80.0` | [Desktop sample](samples/desktop-demo/) |
| Android TV | Alpha | Android 3D artifact | [TV sample](samples/android-tv-demo/) |
| Android XR | Preview — opt-in | AR artifact + XR dependency | [XR setup](https://sceneview.dev/docs/android-xr/) |
| KMP core (math, collision, geometry, physics) | Shared library | `io.github.sceneview:sceneview-core:4.80.0`; JS: `io.github.sceneview:sceneview-core-js:4.80.0` | [Architecture](https://sceneview.dev/docs/architecture/) |
| SwiftUI, Flutter, React Native | End of life at 4.68.0 | [What this means](DEPRECATION.md) | [Retained documentation](https://sceneview.dev/docs/end-of-life/) |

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
Without MCP: [complete API reference](https://sceneview.dev/llms.txt) (about 670 kB),
[compact overview](https://sceneview.dev/llms-full.txt) (about 15 kB); the filenames reverse the usual convention.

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

---

<!-- Shopify 3D: add to Built with SceneView when its Shopify App Store listing is published. -->

## Documentation and contributing

- [Quick start](https://sceneview.dev/docs/quickstart/) — installation, assets, loading and AR setup.
- [Nodes](https://sceneview.dev/docs/nodes/) and [recipes](https://sceneview.dev/docs/recipes/) — node reference and practical examples.
  The [complete API reference](llms.txt) also covers `WallPlacementScene`, `NodeEditingOverlay`, `ContactShadow`, `GroundContact`, `ShadowReceiverPlane`, `DimensionMarks`, `SpatialAudioNode` / `AudioListener` and `TubeNode` with per-point radii.
- [Model formats](https://sceneview.dev/docs/formats/) — Android GLB, glTF, STL, OBJ, PLY and 3MF through `rememberModelInstance(modelLoader, path)`; `ModelFormat.sniff` detects formats from bytes. Web support differs; follow [web format support](https://github.com/sceneview/sceneview/issues/3491).
- [AR recording and debugging](https://sceneview.dev/docs/ar-recording/) — ARCore datasets, replay and Rerun; [complete API reference](llms.txt) covers `playbackDatasetUri` (`content://`) and `SceneRecorder` camera-plus-content recording.
- [Architecture](https://sceneview.dev/docs/architecture/) — Android uses a shared engine per process and suspends rendering in the background.
- [Samples](samples/README.md) (including Android Auto and recipes).
- [Contributing](CONTRIBUTING.md) · [Repository agent instructions](AGENTS.md) · [Changelog](CHANGELOG.md) · [Discord](https://discord.gg/UbNDDBTNqb).
- [For companies](https://sceneview.dev/companies.html) · [Production use](https://sceneview.dev/production.html).

Maintained by [Thomas Gorisse](https://github.com/ThomasGorisse).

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

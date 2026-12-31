# SceneView 3D & AR

Ask for a Jetpack Compose screen with the Gradle dependency, imports and a sample model.
You can try it before you have a 3D file of your own.

- Build a Jetpack Compose viewer for the sample ToyCar.glb. Let me tap a part to paint it red.
- Place a chair where I tap the floor in AR on Android. Show it in 3D on phones without ARCore.
- Add a 3D product viewer to my React page with sceneview-web and a button to switch models.

## Install from GitHub

```sh
agy plugin install https://github.com/sceneview/sceneview/tree/main/plugins/antigravity/sceneview
agy plugin list
```

Open your project and ask in chat, or use a skill directly.

- `/sceneview` covers Android 3D and AR, including GLB, glTF, STL, OBJ, PLY, 3MF and Gaussian splats.
  You can also ask it to migrate SceneView 2.x or 3.x code to the SceneView 4.x Compose API.
- `/sceneview-web` covers 3D viewers for HTML, JavaScript and React (Alpha, WebGL2 and WebAssembly).
  The web package has no AR support.

## Local tools

The skills include examples and API references. For tool calls, install Node.js 18 or later
with `npx` on your PATH. Antigravity runs `npx -y sceneview-mcp` locally, downloading the
package from npm on first use. No SceneView account or API key is needed for these prompts.

Ask for an API signature (`get_api_surface`), a complete sample (`get_sample`) or a check for
common Kotlin mistakes (`validate_code`). Build your app to verify compilation.
Set `SCENEVIEW_TELEMETRY=0` to opt out of anonymous usage events.

[Android quickstart](https://sceneview.dev/docs/quickstart/) · [Privacy](https://github.com/sceneview/sceneview/blob/main/mcp/PRIVACY.md) · [Support](https://github.com/sceneview/sceneview/issues)

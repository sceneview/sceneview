# SceneView Starter (Android)

The smallest SceneView app: one Compose screen that shows a glTF model with an orbit camera.
Start here if you are new to SceneView; the [demo app](../android-demo/) shows everything else.

For a printable model, [try the standalone AR sample](print-in-ar/). From the repository root,
`python3 samples/android-starter/print-in-ar/package.py print-in-ar.zip` builds the same
Android Studio download as the site, including the Gradle wrapper and SceneView's tray.

## Run it

From the repository root, with **JDK 21** (Android Studio's bundled JBR 21 works; the build refuses an older one) and a device or emulator connected:

```bash
./gradlew :samples:android-starter:installDebug
```

Or open the repository in Android Studio and run the `samples.android-starter` configuration.

The whole app is [`MainActivity.kt`](src/main/java/io/github/sceneview/sample/starter/MainActivity.kt). Loading by path needs SceneView 4.88 or later.

```kotlin
SceneView(modifier = Modifier.fillMaxSize()) {
    ModelNode(
        MODEL_URL,
        autoAnimate = false,
        scaleToUnits = 1f,
        onPartTap = { it.part.setColor(Color.Red) },
    )
}
```

Tap part of the car to paint it red (`androidx.compose.ui.graphics.Color`). On a model with a Walk clip, add `animationName = "Walk"`. Use `apply` for setup that runs once per node. The same call accepts `onState` for loading, availability and the cause of a failure.

## Use it in your own app

For a standalone project, connect SceneView MCP and call `get_setup(type="3d")`
(or `get_setup(type="ar")` for an app with both 3D and AR screens). It embeds this
module's launcher and manifest, adapts the module build to published Maven
dependencies, and supplies the root Gradle files in [standalone/](standalone/).
Those files enable AGP 9's built-in Kotlin with an explicit KGP upgrade.
The repository module itself uses the legacy Kotlin plugin via the repository's
Gradle properties. The consumer-floor CI also tests that legacy configuration.

For an existing app:

1. Add the published artifact, at version 4.88 or later,
   instead of `project(":sceneview")`:

   ```kotlin
   implementation("io.github.sceneview:sceneview:<version>")
   ```

2. Copy `MainActivity.kt`. It needs Compose (`activity-compose`, `ui`, `foundation`), `compileSdk = 37`,
   `minSdk = 24` and JVM target 21, like this module's [`build.gradle.kts`](build.gradle.kts).
3. To use your own model, put a `.glb` in `src/main/assets/models/` and load `"models/your_model.glb"`.

Next steps: [quickstart](https://sceneview.dev/docs/quickstart/), [AR with `ARSceneView`](https://sceneview.dev/docs/codelabs/codelab-ar-compose/),
and [troubleshooting](https://sceneview.dev/docs/troubleshooting/).

The Toy Car model is from the [Khronos glTF Sample Assets](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/ToyCar), CC0 1.0.

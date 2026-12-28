import { ANDROID_STARTER_FILES, AR_STARTER_ACTIVITY } from "./generated/android-starter.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { SAMPLES } from "./samples.js";

export function androidStarterProject(ar: boolean): string {
  const projectFiles: Record<string, string> = { ...ANDROID_STARTER_FILES };
  if (ar) {
    // Serve one complete source file: the snippet checker compiles each block
    // in isolation, and the launcher calls both the real starter and the AR recipe.
    const path = "app/src/main/java/io/github/sceneview/sample/starter/MainActivity.kt";
    const sources = [AR_STARTER_ACTIVITY, projectFiles[path], SAMPLES["ar-model-viewer"].code];
    const imports = new Set(sources.flatMap((source) => source.match(/^import .*$/gm) ?? []));
    const bodies = sources.map((source) => source.replace(/^(?:package|import) .*\n/gm, "").trim());
    projectFiles[path] = [
      "package io.github.sceneview.sample.starter",
      [...imports].sort().join("\n"),
      ...bodies,
    ].join("\n\n");
  }
  const files = Object.entries(projectFiles).map(([path, source]) => {
    let code = source.replace("SCENEVIEW_VERSION", LATEST_SCENEVIEW_RELEASE);
    if (ar && path === "app/build.gradle.kts") {
      code = code.replace("io.github.sceneview:sceneview:", "io.github.sceneview:arsceneview:");
    }
    if (ar && path.endsWith("AndroidManifest.xml")) {
      code = code
        .replace('android:name=".MainActivity"', 'android:name=".ARMainActivity"')
        .replace(
          "    <application",
          '    <uses-feature android:name="android.hardware.camera" android:required="false" />\n' +
            '    <uses-feature android:name="android.hardware.camera.ar" android:required="false" />\n\n' +
            "    <application"
        );
    }
    const language = path.endsWith(".xml")
      ? "xml"
      : path.endsWith(".properties")
        ? "properties"
        : "kotlin";
    return `#### \`${path}\`\n\n\`\`\`${language}\n${code}\n\`\`\``;
  });
  const gradle =
    ANDROID_STARTER_FILES["gradle/wrapper/gradle-wrapper.properties"].match(
      /gradle-([\d.]+)-bin/
    )?.[1];
  return `### Complete minimal project

The model path calls in this project require SceneView 4.88 or later.
Create these files in an empty directory. Use JDK 21, Android SDK 37 and Gradle ${gradle}.
Set \`ANDROID_HOME\` to your installed Android SDK or open the project in Android Studio to configure the SDK location.
With that Gradle installed, run \`gradle wrapper --gradle-version ${gradle}\` to create the wrapper scripts and JAR, then \`./gradlew :app:assembleDebug\`.
Open the project in Android Studio to run it. The launcher shows a model over HTTPS; no bundled asset is needed.
${ar ? "The launcher offers a 3D viewer and a View in AR button when ARCore reports support. The AR scene handles camera permission and ARCore installation." : ""}

${files.join("\n\n")}`;
}

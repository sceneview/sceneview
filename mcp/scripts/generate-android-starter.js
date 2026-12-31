import { read, write } from "./files.js";

const starter = (file) => read(`samples/android-starter/${file}`).trimEnd();
const floor = Object.fromEntries(
  [...read("tools/consumer-floor/gradle.properties").matchAll(/^([a-z]+)=(.*)$/gm)].map(
    ([, name, value]) => [name, value]
  )
);
const files = Object.fromEntries(
  [
    "settings.gradle.kts",
    "build.gradle.kts",
    "gradle.properties",
    "gradle/wrapper/gradle-wrapper.properties",
  ].map((file) => [file, starter(`standalone/${file}`)])
);
for (const version of [
  `version "${floor.agp}"`,
  `version "${floor.kotlin}"`,
  `kotlin-gradle-plugin:${floor.kotlin}"`,
]) {
  if (!files["build.gradle.kts"].includes(version)) {
    throw new Error("Android starter toolchain must match tools/consumer-floor");
  }
}

// Convert the in-repository module into a consumer of the published artifact.
const moduleBuild = starter("build.gradle.kts");
files["app/build.gradle.kts"] = moduleBuild
  .slice(moduleBuild.indexOf("plugins {"))
  .replace("alias(libs.plugins.android.application)", 'id("com.android.application")')
  .replace("    alias(libs.plugins.kotlin.android)\n", "")
  .replace("alias(libs.plugins.compose.compiler)", 'id("org.jetbrains.kotlin.plugin.compose")')
  .replace('project(":sceneview")', '"io.github.sceneview:sceneview:SCENEVIEW_VERSION"')
  .replace("libs.androidx.compose.bom", `"androidx.compose:compose-bom:${floor.bom}"`)
  .replace(
    "libs.androidx.activity.compose",
    `"androidx.activity:activity-compose:${floor.activity}"`
  )
  .replace("libs.androidx.compose.ui", '"androidx.compose.ui:ui"')
  .replace(
    "libs.androidx.compose.foundation)",
    '"androidx.compose.foundation:foundation")\n    implementation("androidx.compose.material3:material3")'
  );
if (/\blibs\.|project\(/.test(files["app/build.gradle.kts"])) {
  throw new Error("Unresolved Android starter dependency or plugin");
}
for (const file of [
  "src/main/AndroidManifest.xml",
  "src/main/java/io/github/sceneview/sample/starter/MainActivity.kt",
]) {
  files[`app/${file}`] = starter(file);
}

write(
  "mcp/src/generated/android-starter.ts",
  `// Generated from samples/android-starter and tools/consumer-floor.\nexport const ANDROID_STARTER_FILES = ${JSON.stringify(files, null, 2)};\nexport const AR_STARTER_ACTIVITY = ${JSON.stringify(starter("standalone/ARMainActivity.kt"))};\n`
);

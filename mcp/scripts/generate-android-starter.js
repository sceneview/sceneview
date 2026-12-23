import { mkdirSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { writeIfChanged } from "./write-if-changed.js";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const starter = resolve(root, "samples/android-starter");
const read = (file) => readFileSync(resolve(starter, file), "utf8").trimEnd();
const floor = Object.fromEntries(
  readFileSync(resolve(root, "tools/consumer-floor/gradle.properties"), "utf8")
    .split("\n")
    .filter((line) => /^[a-z]+=/.test(line))
    .map((line) => line.split("="))
);
const activity = "src/main/java/io/github/sceneview/sample/starter/MainActivity.kt";
const manifest = "src/main/AndroidManifest.xml";
const files = Object.fromEntries(
  [
    "settings.gradle.kts",
    "build.gradle.kts",
    "gradle.properties",
    "gradle/wrapper/gradle-wrapper.properties",
  ].map((file) => [file, read(`standalone/${file}`)])
);
if (
  !files["build.gradle.kts"].includes(`version "${floor.agp}"`) ||
  !files["build.gradle.kts"].includes(`kotlin-gradle-plugin:${floor.kotlin}"`) ||
  !files["build.gradle.kts"].includes(`version "${floor.kotlin}"`)
) {
  throw new Error("Android starter toolchain must match tools/consumer-floor");
}

// Convert the in-repository module into a consumer of the published artifact.
const moduleBuild = read("build.gradle.kts");
files["app/build.gradle.kts"] = moduleBuild
  .slice(moduleBuild.indexOf("plugins {"))
  .replace("alias(libs.plugins.android.application)", 'id("com.android.application")')
  .replace("    alias(libs.plugins.kotlin.android)\n", "")
  .replace("alias(libs.plugins.compose.compiler)", 'id("org.jetbrains.kotlin.plugin.compose")')
  .replace(
    'implementation(project(":sceneview"))',
    'implementation("io.github.sceneview:sceneview:SCENEVIEW_VERSION")'
  )
  .replace("libs.androidx.compose.bom", `"androidx.compose:compose-bom:${floor.bom}"`)
  .replace(
    "libs.androidx.activity.compose",
    `"androidx.activity:activity-compose:${floor.activity}"`
  )
  .replace("libs.androidx.compose.ui", '"androidx.compose.ui:ui"')
  .replace("libs.androidx.compose.foundation", '"androidx.compose.foundation:foundation"')
  .replace(
    'implementation("androidx.compose.foundation:foundation")',
    'implementation("androidx.compose.foundation:foundation")\n    implementation("androidx.compose.material3:material3")'
  );
if (/\blibs\.|project\(/.test(files["app/build.gradle.kts"])) {
  throw new Error("Unresolved Android starter dependency or plugin");
}
files[`app/${manifest}`] = read(manifest);
files[`app/${activity}`] = read(activity);
const arActivity = read("standalone/ARMainActivity.kt");

const out = resolve(root, "mcp/src/generated/android-starter.ts");
mkdirSync(dirname(out), { recursive: true });
writeIfChanged(
  out,
  `// Generated from samples/android-starter and tools/consumer-floor.\nexport const ANDROID_STARTER_FILES = ${JSON.stringify(files, null, 2)};\nexport const AR_STARTER_ACTIVITY = ${JSON.stringify(arActivity)};\n`
);

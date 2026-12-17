// Package only the trusted inputs of the CI consumer. Never copy a checkout's
// local.properties, app sources, .gradle directory or build outputs.
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";

const root = new URL("../../", import.meta.url);
const floor = new URL("tools/consumer-floor/", root);
const out = new URL("../dist/witness/", import.meta.url);
mkdirSync(new URL("app/src/main/", out), { recursive: true });
mkdirSync(new URL("gradle/wrapper/", out), { recursive: true });

for (const path of ["build.gradle", "gradle.properties"]) {
  copyFileSync(new URL(path, floor), new URL(path, out));
}
for (const path of [
  "gradle/wrapper/gradle-wrapper.jar",
  "gradle/wrapper/gradle-wrapper.properties",
]) {
  copyFileSync(new URL(path, root), new URL(path, out));
}

const settings = readFileSync(new URL("settings.gradle", floor), "utf8");
writeFileSync(new URL("settings.gradle", out), settings.replace("mavenLocal(); ", ""));
writeFileSync(new URL("app/src/main/AndroidManifest.xml", out), "<manifest />\n");

// CI tests both artifacts together. A 3D snippet must fail if it needs AR.
const app = readFileSync(new URL("app/build.gradle", floor), "utf8");
const dependencies =
  /implementation "io\.github\.sceneview:sceneview:\$sv"\s+implementation "io\.github\.sceneview:arsceneview:\$sv"/;
if (!dependencies.test(app)) throw new Error("Update the consumer-floor dependency selection");
writeFileSync(
  new URL("app/build.gradle", out),
  app.replace(dependencies, `implementation "io.github.sceneview:\${property('artifact')}:$sv"`)
);

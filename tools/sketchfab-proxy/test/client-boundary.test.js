import assert from "node:assert/strict";
import { readFile, readdir } from "node:fs/promises";
import { test } from "node:test";

const root = new URL("../../../", import.meta.url);
const read = (path) => readFile(new URL(path, root), "utf8");
const android = "samples/android-demo/src/main/java/io/github/sceneview/demo/sketchfab/";
const ios = "samples/ios-demo/SceneViewDemo/";

test("app configuration, build settings and transports cannot inject a Sketchfab token", async () => {
  for (const path of [
    "samples/android-demo/build.gradle",
    `${android}SketchfabConfig.kt`, `${android}SketchfabService.kt`,
    `${ios}Info.plist`, `${ios}Config.xcconfig`, `${ios}Secrets.xcconfig.template`,
    `${ios}Services/SketchfabConfig.swift`, `${ios}Services/SketchfabService.swift`,
    "samples/ios-demo/SceneViewDemo.xcodeproj/project.pbxproj",
  ]) {
    const source = await read(path);
    assert.doesNotMatch(source, /SKETCHFAB_API_KEY|SketchfabAPIKey|sketchfab\.api\.key/, path);
    assert.doesNotMatch(source, /["']Authorization["']/, path);
  }
  const kotlin = await read(`${android}SketchfabConfig.kt`);
  const swift = await read(`${ios}Services/SketchfabConfig.swift`);
  const kotlinURL = kotlin.match(/SKETCHFAB_PROXY_BASE_URL = "([^"]+)"/)?.[1];
  const swiftURL = swift.match(/SKETCHFAB_PROXY_BASE_URL = "([^"]+)"/)?.[1];
  assert.ok(kotlinURL);
  assert.equal(kotlinURL, swiftURL, "both apps must use the same public proxy");
  assert.equal(new URL(kotlinURL).protocol, "https:");
  assert.equal(new URL(kotlinURL).pathname, "/v3/");
  assert.notEqual(new URL(kotlinURL).hostname, "api.sketchfab.com");
});

test("no GitHub workflow passes the personal Sketchfab secret to app builds or QA", async () => {
  const directory = new URL(".github/workflows/", root);
  for (const name of await readdir(directory)) {
    if (!name.endsWith(".yml")) continue;
    assert.doesNotMatch(await readFile(new URL(name, directory), "utf8"), /secrets\.SKETCHFAB_API_KEY/, name);
  }
});

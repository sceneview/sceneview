import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { SYMBOLS } from "./generated/symbols.js";
import {
  IOS_NODE_TYPE_COUNT,
  IOS_NODE_TYPES,
  LATEST_FLUTTER_PUB_RELEASE,
  LATEST_SCENEVIEW_RELEASE,
} from "./generated/version.js";
import { getPlatformSetup, PLATFORM_IDS, type Platform, type SetupType } from "./platform-setup.js";
import { SAMPLES } from "./samples.js";

describe("PLATFORM_IDS", () => {
  it("contains all 7 platforms", () => {
    expect(PLATFORM_IDS).toHaveLength(7);
    expect(PLATFORM_IDS).toContain("android");
    expect(PLATFORM_IDS).toContain("ios");
    expect(PLATFORM_IDS).toContain("web");
    expect(PLATFORM_IDS).toContain("flutter");
    expect(PLATFORM_IDS).toContain("react-native");
    expect(PLATFORM_IDS).toContain("desktop");
    expect(PLATFORM_IDS).toContain("tv");
  });
});

describe("iOS node inventory (#2999)", () => {
  it("states the generated node count and lists every Swift node type", () => {
    const result = getPlatformSetup("ios", "3d");
    expect(result).toContain(`SceneViewSwift provides ${IOS_NODE_TYPE_COUNT} node types:`);
    for (const node of IOS_NODE_TYPES) {
      expect(result).toContain(`| \`${node}\` |`);
    }
    // No extra rows either: the table and the Swift tree are the same set.
    const rows = result.match(/^\| `[A-Za-z0-9]+Node` \|/gm) ?? [];
    expect(rows).toHaveLength(IOS_NODE_TYPE_COUNT);
  });
});

describe("getPlatformSetup", () => {
  it("returns Android 3D setup with Gradle dependency", () => {
    const result = getPlatformSetup("android", "3d");
    expect(result).toContain(`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`);
    expect(result).toContain("SceneView 4.88 or later");
    expect(result).toMatch(/ModelNode\(\s*MODEL_URL/);
    expect(result).toContain("onPartTap = { it.part.setColor(Color.Red) }");
    expect(result).toContain("it is AssetLoadState.Failed");
    expect(result).toContain('ModelNode("https://sceneview.dev/models/platforms/SheenChair.glb"');
    expect(result).toContain("SceneView(");
  });

  it("keeps the merged manifest AR Optional unless the app requires AR", () => {
    const result = getPlatformSetup("android", "ar");
    expect(result).toContain("already declares `android.permission.CAMERA`");
    expect(result).toContain("`com.google.ar.core` to `optional`");
    expect(result).toContain('android:name="android.hardware.camera" android:required="false"');
    expect(result).toContain('android:name="android.hardware.camera.ar" android:required="false"');
    expect(result).toContain('android:value="required" tools:replace="android:value"');
    expect(result).toContain("ComponentActivity");
  });

  it("uses placement APIs exported by the advertised Android AR dependency", () => {
    const result = getPlatformSetup("android", "ar");
    expect(result).toContain(
      `implementation("io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}")`
    );
    expect(result).not.toContain('implementation("io.github.sceneview:sceneview:');
    for (const name of ["AutoPlacementScene", "AutoPlacementModel", "rememberAutoPlacementState"]) {
      expect(result).toContain(name);
      expect(SYMBOLS.topLevel[name]).toEqual(["io.github.sceneview.ar"]);
    }
    for (const [type, members] of Object.entries({
      AutoPlacementState: ["recenter", "estimatedFallbackMillis", "showsContactShadow"],
      AutoPlacementResult: ["planeOrNull"],
    })) {
      const api = SYMBOLS.classes[`io.github.sceneview.ar.${type}`];
      expect(api.module).toBe("arsceneview");
      for (const member of members) {
        expect(result).toContain(`.${member}`);
        expect(api.members).toContain(member);
      }
    }
  });

  it("shares the automatic AR model placement sample", () => {
    const result = getPlatformSetup("android", "ar");
    const { code } = SAMPLES["ar-model-viewer"];
    expect(result).toContain("import io.github.sceneview.ar.AutoPlacementScene");
    expect(result).toContain("AutoPlacementScene(modelUrl)");
    expect(result).toContain(code.slice(code.indexOf("@Composable")));
    expect(result).not.toContain("onSingleTapConfirmed");
    expect(result).toContain("planeDepthOcclusion = false");
    expect(result).toContain("depthMode = Config.DepthMode.AUTOMATIC");
    expect(result).toContain("SceneUnderstanding(occlusion = true)");
  });

  it("shows the next calls of the README, each file with its own dependency", () => {
    const readme = readFileSync(new URL("../../README.md", import.meta.url), "utf8");
    const calls = (name: string) => {
      const from = readme.indexOf("\n", readme.indexOf(`<!-- ${name}:start -->`)) + 1;
      return readme.slice(from, readme.indexOf(`\n<!-- ${name}:end -->`));
    };
    expect(calls("next-calls")).toContain('"Pedals", onClick = ');
    expect(getPlatformSetup("android", "3d")).toContain(calls("next-calls"));
    expect(getPlatformSetup("android", "3d")).not.toContain("ARSceneView(");
    expect(calls("next-calls-ar")).toContain("createAnchorOrNull()");
    expect(getPlatformSetup("android", "ar")).toContain(calls("next-calls-ar"));
  });

  it("returns iOS 3D setup with SPM dependency", () => {
    const result = getPlatformSetup("ios", "3d");
    expect(result).toContain("SceneViewSwift");
    expect(result).toContain("Package.swift");
    expect(result).toContain("Exact Version 4.68.0");
    expect(result).toContain('exact: "4.68.0"');
    expect(result).toContain("RealityKit");
    expect(result).toContain("SceneViewSwift 4.65.0");
    expect(result).toContain('try await ModelNode.load("models/fox.glb")');
  });

  it("returns iOS AR setup with Info.plist", () => {
    const result = getPlatformSetup("ios", "ar");
    expect(result).toContain("NSCameraUsageDescription");
    expect(result).toContain("ARSceneView");
  });

  it("returns Web setup with npm install", () => {
    const result = getPlatformSetup("web", "3d");
    expect(result).toContain("npm install");
    expect(result).toContain("Filament.js");
  });

  it("returns 'AR not supported' for web AR", () => {
    const result = getPlatformSetup("web", "ar");
    expect(result).toContain("AR is not supported");
  });

  it("returns Flutter setup with pubspec", () => {
    const result = getPlatformSetup("flutter", "3d");
    expect(result).toContain("pubspec.yaml");
    expect(result).toContain("sceneview_flutter");
  });

  // The pubspec caret range must name a version that ALREADY EXISTS on
  // pub.dev. Until 2026-08-10 this guide interpolated LATEST_SCENEVIEW_RELEASE
  // — the in-flight SDK version, which runs ahead of the plugin's own release
  // train — and emitted `^4.26.0` while pub.dev's newest was 4.24.0: a line
  // `flutter pub get` cannot resolve, handed out by the server developers ask
  // how to install. Asserting "not the SDK version" is the half that actually
  // catches a regression; asserting the pub version alone would still pass if
  // the two happened to coincide at the moment someone reintroduced the bug.
  it("pins the Flutter pubspec to the pub.dev release, never to VERSION_NAME", () => {
    const result = getPlatformSetup("flutter", "3d");
    expect(result).toContain(`flutter_sceneview: ^${LATEST_FLUTTER_PUB_RELEASE}`);
    // Widened to `string` on purpose. Both constants are `as const`, so
    // comparing them directly is a TS2367 compile error ("no overlap")
    // precisely when they differ — which is the only situation in which the
    // guard has any work to do. Keeping the literal types here would mean the
    // suite stops compiling the day the two versions diverge.
    const pubRelease: string = LATEST_FLUTTER_PUB_RELEASE;
    const sdkRelease: string = LATEST_SCENEVIEW_RELEASE;
    if (pubRelease !== sdkRelease) {
      expect(result).not.toContain(`flutter_sceneview: ^${sdkRelease}`);
    }
  });

  // `platform :ios, '18.0'` alone is not a working Podfile: without the
  // explicit `pod 'SceneViewSwift'` line the build dies on "Unable to find a
  // specification for 'SceneViewSwift'". Both Flutter guides used to stop at the
  // platform line, so an AI reading this server produced a project that cannot
  // build on iOS — the exact failure mode this repo exists to prevent.
  it.each(["3d", "ar"] as const)(
    "gives the Flutter %s guide a Podfile that resolves SceneViewSwift",
    (type: SetupType) => {
      const result = getPlatformSetup("flutter", type);
      expect(result).toContain("platform :ios, '18.0'");
      expect(result).toContain("pod 'SceneViewSwift'");
      expect(result).toContain(
        ":podspec => 'https://raw.githubusercontent.com/sceneview/sceneview/main/SceneViewSwift.podspec'"
      );
    }
  );

  // The desktop guide invented an API. It showed `DesktopScene`, `WireframeCube`,
  // `WireframeSphere` and `Float3` — none of which exist anywhere in the repo —
  // and leaked a TypeScript `import` into a Kotlin block. Later it sent readers to
  // a wireframe Canvas in samples/desktop-demo, while the published
  // `io.github.sceneview:sceneview-compose` renders `SceneViewer` through Filament
  // on desktop. A fabricated symbol in a setup guide is worse than a missing
  // guide: it compiles in the reader's head and fails in their IDE.
  it("keeps the Desktop guide to symbols that actually exist", () => {
    const result = getPlatformSetup("desktop", "3d");
    expect(result).toContain("io.github.sceneview:sceneview-compose:");
    expect(result).toContain("SceneViewer(");
    expect(result).toContain("ModelSource.Asset(");
    for (const fabricated of ["DesktopScene", "WireframeCube", "WireframeSphere", "Float3"]) {
      expect(result).not.toContain(fabricated);
    }
    // No TypeScript in a Kotlin guide.
    expect(result).not.toMatch(/^import \{/m);
  });

  // Same bug class as the Desktop guide, in the two bridges: props that read
  // plausibly and exist nowhere. `modelUrl`, `onModelLoaded`, `tapToPlace`,
  // `onAnchorCreated` and `PlaneDetection.horizontal` were never part of either
  // bridge — use `controller.loadModel(ModelNode(modelPath: …))` in Dart
  // and `modelNodes={[{ src }]}` in TSX. A guide that invents props produces code
  // that fails at the first build, which is worse than no guide at all.
  it.each([
    ["flutter", "3d"],
    ["flutter", "ar"],
    ["react-native", "3d"],
    ["react-native", "ar"],
  ] as const)(
    "keeps the %s %s guide free of invented bridge props",
    (platform: Platform, type: SetupType) => {
      const result = getPlatformSetup(platform, type);
      for (const fabricated of [
        "modelUrl",
        "onModelLoaded",
        "tapToPlace",
        "onAnchorCreated",
        "PlaneDetection.",
      ]) {
        expect(result).not.toContain(fabricated);
      }
    }
  );

  it("loads a shared GLB through the Flutter 3D controller and flags the iOS AR restriction", () => {
    const viewer = getPlatformSetup("flutter", "3d");
    expect(viewer).toContain("controller.loadModel(");
    expect(viewer).toContain("models/chair.glb");
    expect(viewer).not.toContain("initialModels:");
    expect(getPlatformSetup("flutter", "ar")).toContain("UNSUPPORTED_FORMAT");
  });

  it.each(["3d", "ar"] as const)("avoids dart:io in the Flutter %s guide", (type: SetupType) => {
    const result = getPlatformSetup("flutter", type);
    expect(result).not.toContain("import 'dart:io'");
    expect(result).not.toContain("Platform.isIOS");
  });

  // A third bug class, and the nastiest of the three: props that DO exist and
  // DO compile, but are inert. `depthOcclusion` is declared on the RN bridge and
  // configured nowhere native (#909), so the invented-props test above cannot see
  // it — the identifier is real. A guide that enables it teaches an AI to promise
  // LiDAR occlusion that never happens, and the RN README says the opposite in
  // the same repo. Enabling an unbridged prop in an example is the assertion;
  // `false` plus the comment is the truthful form.
  it.each(["3d", "ar"] as const)(
    "never enables the unbridged depthOcclusion prop in the RN %s guide",
    (type: SetupType) => {
      const result = getPlatformSetup("react-native", type);
      expect(result).not.toContain("depthOcclusion={true}");
    }
  );

  it("returns React Native setup with npm install", () => {
    const result = getPlatformSetup("react-native", "3d");
    expect(result).toContain("npm install");
    expect(result).toContain("@sceneview-sdk/react-native");
  });

  it("returns Desktop setup with Compose Desktop", () => {
    const result = getPlatformSetup("desktop", "3d");
    expect(result).toContain("Compose Desktop");
  });

  it("returns 'AR not supported' for desktop AR", () => {
    const result = getPlatformSetup("desktop", "ar");
    expect(result).toContain("AR is not supported");
  });

  it("returns TV setup with D-pad controls", () => {
    const result = getPlatformSetup("tv", "3d");
    expect(result).toContain("D-pad");
    expect(result).toContain("leanback");
  });

  it("returns 'AR not supported' for TV AR", () => {
    const result = getPlatformSetup("tv", "ar");
    expect(result).toContain("AR is not supported");
  });

  it("returns error for unknown platform", () => {
    const result = getPlatformSetup("unknown" as Platform, "3d");
    expect(result).toContain("Unknown platform");
  });
});

// #3054 — see samples.test.ts. Android's and iOS's `status` fields were
// double-quoted strings holding `${LATEST_SCENEVIEW_RELEASE}`, so every
// `get_platform_setup` answer opened with "**Status:** Stable
// (v${LATEST_SCENEVIEW_RELEASE})".
describe("version interpolation (#3054)", () => {
  it("no platform setup leaks the LATEST_SCENEVIEW_RELEASE identifier", () => {
    for (const platform of PLATFORM_IDS) {
      expect(getPlatformSetup(platform, "3d")).not.toContain("LATEST_SCENEVIEW_RELEASE");
      expect(getPlatformSetup(platform, "ar")).not.toContain("LATEST_SCENEVIEW_RELEASE");
    }
  });

  it("Android status follows the maintained release", () => {
    expect(getPlatformSetup("android", "3d")).toContain(`Stable (v${LATEST_SCENEVIEW_RELEASE})`);
  });

  it.each(["ios", "flutter", "react-native"] as const)(
    "%s stays at its last release",
    (platform) => {
      for (const type of ["3d", "ar"] as const) {
        expect(getPlatformSetup(platform, type)).toContain("End of life at 4.68.0");
      }
    }
  );
});

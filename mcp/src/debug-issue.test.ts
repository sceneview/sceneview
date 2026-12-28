import { describe, expect, it } from "vitest";
import {
  autoDetectIssue,
  DEBUG_CATEGORIES,
  type DebugCategory,
  getDebugGuide,
} from "./debug-issue.js";

describe("DEBUG_CATEGORIES", () => {
  it("has 11 categories", () => {
    expect(DEBUG_CATEGORIES).toHaveLength(12);
  });

  it("includes all expected categories", () => {
    expect(DEBUG_CATEGORIES).toContain("model-not-showing");
    expect(DEBUG_CATEGORIES).toContain("ar-not-working");
    expect(DEBUG_CATEGORIES).toContain("crash");
    expect(DEBUG_CATEGORIES).toContain("performance");
    expect(DEBUG_CATEGORIES).toContain("build-error");
    expect(DEBUG_CATEGORIES).toContain("black-screen");
    expect(DEBUG_CATEGORIES).toContain("lighting");
    expect(DEBUG_CATEGORIES).toContain("gestures");
    expect(DEBUG_CATEGORIES).toContain("ios");
    expect(DEBUG_CATEGORIES).toContain("material");
    expect(DEBUG_CATEGORIES).toContain("animation");
  });
});

describe("getDebugGuide", () => {
  it("returns guide for model-not-showing", () => {
    const result = getDebugGuide("model-not-showing");
    expect(result).toContain("rememberModelInstance");
    expect(result).toContain("scaleToUnits");
    expect(result).toContain("LightNode");
  });

  it("returns guide for ar-not-working", () => {
    const result = getDebugGuide("ar-not-working");
    expect(result).toContain("CAMERA");
    expect(result).toContain("ARCore");
    expect(result).toContain("planeFindingMode");
  });

  it("returns guide for crash", () => {
    const result = getDebugGuide("crash");
    expect(result).toContain("SIGABRT");
    expect(result).toContain("main thread");
    expect(result).toContain("destroy order");
  });

  it("returns guide for performance", () => {
    const result = getDebugGuide("performance");
    // Off, Filament also drops tone mapping and gamma encoding: faster, and the wrong colors.
    expect(result).not.toContain("isPostProcessingEnabled");
    expect(result).toContain("FPS");
    expect(result).toContain("poly");
    expect(result).toContain("KTX2");
  });

  it("returns guide for build-error", () => {
    const result = getDebugGuide("build-error");
    expect(result).toContain("compileSdk = 37");
    expect(result).not.toContain("Java 17");
    expect(result).toContain("mavenCentral");
  });

  it("returns guide for black-screen", () => {
    const result = getDebugGuide("black-screen");
    expect(result).toContain("Camera permission");
    expect(result).toContain("lit by the default lights");
  });

  it("returns guide for lighting", () => {
    const result = getDebugGuide("lighting");
    expect(result).toContain("Intensity");
    expect(result).toContain("Shadows");
  });

  it("returns guide for gestures", () => {
    const result = getDebugGuide("gestures");
    expect(result).toContain("isEditable");
    expect(result).toContain("onTouchEvent");
  });

  it("points AR tap-to-place at a confirmed tap, not at ACTION_UP", () => {
    for (const category of ["gestures", "ar-not-working"] as const) {
      const result = getDebugGuide(category);
      expect(result).toContain(
        "rememberOnGestureListener(onSingleTapConfirmed = { event, node -> if (node == null)"
      );
      expect(result).not.toContain("Is `onTouchEvent` wired up?");
      expect(result).not.toContain("passed to `onTouchEvent` is a scene-node hit");
    }
  });

  it("returns guide for ios", () => {
    const result = getDebugGuide("ios");
    expect(result).toContain("USDZ");
    expect(result).toContain("SceneViewSwift 4.65.0");
    expect(result).toContain("UnsupportedModelExtensionError");
    expect(result).toContain("try await");
    expect(result).toContain("SPM");
  });

  it("returns guide for material", () => {
    const result = getDebugGuide("material");
    expect(result).toContain("Material");
    expect(result).toContain("texture");
    expect(result).toContain("Destroy order");
  });

  it("returns guide for animation", () => {
    const result = getDebugGuide("animation");
    expect(result).toContain("Animation");
    expect(result).toContain("animator");
    expect(result).toContain("applyAnimation");
  });

  it("returns error for unknown category", () => {
    const result = getDebugGuide("unknown" as DebugCategory);
    expect(result).toContain("Unknown debug category");
  });

  for (const category of DEBUG_CATEGORIES) {
    it(`${category}: guide is non-empty and well-formed`, () => {
      const result = getDebugGuide(category);
      expect(result.length).toBeGreaterThan(100);
      expect(result).toContain("#");
    });
  }
});

describe("autoDetectIssue", () => {
  it("detects model-not-showing from description", () => {
    expect(autoDetectIssue("My model is not showing")).toBe("model-not-showing");
    expect(autoDetectIssue("The 3D model doesn't appear")).toBe("model-not-showing");
    expect(autoDetectIssue("I can't see the model")).toBe("model-not-showing");
  });

  it("detects ar-not-working from description", () => {
    expect(autoDetectIssue("AR not working on my device")).toBe("ar-not-working");
    expect(autoDetectIssue("Planes are not detected")).toBe("ar-not-working");
    expect(autoDetectIssue("ARCore error")).toBe("ar-not-working");
  });

  // ── Natural phrasings the original ladder missed (#940)
  it("detects ar-not-working from natural 'black' phrasings (#940)", () => {
    expect(autoDetectIssue("my AR camera is black")).toBe("ar-not-working");
    expect(autoDetectIssue("the AR feed is black")).toBe("ar-not-working");
    expect(autoDetectIssue("AR black, no preview")).toBe("ar-not-working");
    expect(autoDetectIssue("ARScene black on launch")).toBe("ar-not-working");
    expect(autoDetectIssue("ARSceneView black")).toBe("ar-not-working");
    // Augmented Reality phrasing alongside "black" — covers the spelt-out
    // variant a non-engineer reaches for.
    expect(autoDetectIssue("Augmented Reality is dark on my phone")).toBe("ar-not-working");
  });

  it("detects ar-not-working from 'dark' synonym (#940 follow-up)", () => {
    expect(autoDetectIssue("AR mode is dark")).toBe("ar-not-working");
    expect(autoDetectIssue("AR feed dimmed even after granting camera")).toBe("ar-not-working");
  });

  it("does NOT route pure-3D 'camera black' to AR (#940 follow-up)", () => {
    // The 3D orbit-camera vs AR-session distinction matters — pre-fix the
    // bare /\bcamera\b.*\bblack\b/ regex over-matched here and shunted 3D
    // users to ARCore troubleshooting.
    expect(autoDetectIssue("the orbit camera in my 3D scene renders a black background")).not.toBe(
      "ar-not-working"
    );
    expect(autoDetectIssue("3D scene camera shows black, no model")).not.toBe("ar-not-working");
  });

  it("detects model-not-showing from natural phrasings (#940)", () => {
    expect(autoDetectIssue("model not visible")).toBe("model-not-showing");
    expect(autoDetectIssue("no model on screen")).toBe("model-not-showing");
  });

  it("detects crash from description", () => {
    expect(autoDetectIssue("My app crashes when loading a model")).toBe("crash");
    expect(autoDetectIssue("SIGABRT on destroy")).toBe("crash");
    expect(autoDetectIssue("Fatal exception in Filament")).toBe("crash");
  });

  it("detects performance from description", () => {
    expect(autoDetectIssue("The scene is very slow")).toBe("performance");
    expect(autoDetectIssue("Low FPS when rendering")).toBe("performance");
    expect(autoDetectIssue("High memory usage")).toBe("performance");
  });

  it("detects build-error from description", () => {
    expect(autoDetectIssue("Gradle build fails")).toBe("build-error");
    expect(autoDetectIssue("Cannot resolve dependency")).toBe("build-error");
  });

  it("detects black-screen from description", () => {
    expect(autoDetectIssue("I see a black screen")).toBe("black-screen");
    expect(autoDetectIssue("Nothing renders on screen")).toBe("black-screen");
  });

  it("detects lighting from description", () => {
    expect(autoDetectIssue("Model is too dark")).toBe("lighting");
    expect(autoDetectIssue("No shadows visible")).toBe("lighting");
    expect(autoDetectIssue("Scene is overexposed")).toBe("lighting");
  });

  it("detects gestures from description", () => {
    expect(autoDetectIssue("Can't tap on the model")).toBe("gestures");
    expect(autoDetectIssue("Drag to rotate not working")).toBe("gestures");
  });

  it("detects ios from description", () => {
    expect(autoDetectIssue("iOS model not loading")).toBe("ios");
    expect(autoDetectIssue("SwiftUI SceneView issue")).toBe("ios");
    expect(autoDetectIssue("Xcode SPM error")).toBe("ios");
  });

  it("detects material from description", () => {
    expect(autoDetectIssue("Model appears white and untextured")).toBe("material");
    expect(autoDetectIssue("Material not rendering correctly")).toBe("material");
    expect(autoDetectIssue("Transparent material not working")).toBe("material");
    expect(autoDetectIssue("Texture missing on model")).toBe("material");
  });

  it("detects animation from description", () => {
    expect(autoDetectIssue("Animation not playing on model")).toBe("animation");
    expect(autoDetectIssue("Bone deformation looks wrong")).toBe("animation");
    expect(autoDetectIssue("Animator returns null")).toBe("animation");
  });

  it("detects threading crash from description", () => {
    expect(autoDetectIssue("Wrong thread error in Filament")).toBe("crash");
    expect(autoDetectIssue("Crash when using Dispatchers.IO with model loading")).toBe("crash");
  });

  it("treats a crash as a crash, whatever else the sentence names", () => {
    for (const description of [
      "The app crashes when the planes hide after I place an anchor",
      "Fatal signal 11 (SIGSEGV) in tid 1234 (ms_depth), libarcore_c.so",
      "SIGSEGV in AR after placement",
    ]) {
      expect(autoDetectIssue(description), description).toBe("crash");
    }
    expect(getDebugGuide("crash")).toContain("planeDepthOcclusion = false");
    expect(autoDetectIssue("Planes are not detected")).toBe("ar-not-working");
  });

  it("detects more model-not-showing variants", () => {
    expect(autoDetectIssue("Model is null after loading")).toBe("model-not-showing");
    expect(autoDetectIssue("Nothing shows up in the scene")).toBe("model-not-showing");
    expect(autoDetectIssue("rememberModelInstance returns null")).toBe("model-not-showing");
  });

  it("reads a model that does not load as a model that does not show", () => {
    for (const description of [
      "my GLB is not loading",
      "The model isn't loading",
      "glTF file won't load on Android",
      "my .glb fails to load",
      "Failed to load models/chair.glb",
      "the model never loads",
      "my GLB stays stuck on loading",
      "model loading forever",
    ]) {
      expect(autoDetectIssue(description), description).toBe("model-not-showing");
    }
    // These have a guide of their own.
    for (const [description, category] of [
      ["the texture of my model doesn't load", "material"],
      ["the gradle dependency does not load", "build-error"],
      ["iOS model not loading", "ios"],
      ["my GLB is not loading on the web", "web"],
      ["app crashes, model not loading", "crash"],
      ["AR plane not detected, model not loading", "ar-not-working"],
      ["my model takes ages, loading is slow", "performance"],
    ]) {
      expect(autoDetectIssue(description), description).toBe(category);
    }
    expect(autoDetectIssue("How do I load a model?")).toBeNull();
  });

  it("detects more build-error variants", () => {
    expect(autoDetectIssue("Duplicate class error in build")).toBe("build-error");
    expect(autoDetectIssue("Unresolved reference to Scene")).toBe("build-error");
  });

  it("detects more gesture variants", () => {
    expect(autoDetectIssue("Pinch to zoom not working")).toBe("gestures");
    expect(autoDetectIssue("Can't select 3D object")).toBe("gestures");
  });

  it("returns null for unrecognized description", () => {
    expect(autoDetectIssue("How do I use SceneView?")).toBeNull();
  });
});

describe("web issues", () => {
  it.each([
    "SceneView is not defined in my web page",
    "sceneview.js shows a black canvas",
    "My React component shows nothing",
    "CORS error when loading a glb",
    "Next.js build fails with document is not defined",
    "the model is not showing on the web",
    "sceneview.js: glass is invisible in Chrome on Android",
    "WebGL context lost on Android Chrome with sceneview-web",
  ])("routes %j to the web guide", (text) => {
    expect(autoDetectIssue(text)).toBe("web");
  });

  it.each([
    ["React Native view is a black screen", "black-screen"],
    ["my chrome material looks black on Android", "material"],
    ["the chrome material is black", "material"],
    ["Compose Canvas drawn over SceneView is invisible", "model-not-showing"],
    ["React Native TypeScript app shows a black screen", "black-screen"],
    ["app crashes after npm install of the react-native-sceneview package on Android", "crash"],
    ["SIGABRT in Filament when the web app sends a model to my phone", "crash"],
    ["ARSceneView planes are not detected after opening from Chrome", "ar-not-working"],
    ["SceneViewSwift crash on iOS when loading usdz exported from Safari", "crash"],
    ["my model is not showing", "model-not-showing"],
    ["app crashes on destroy", "crash"],
  ])("keeps %j out of it", (text, category) => {
    expect(autoDetectIssue(text)).toBe(category);
  });

  it("gives the web causes, not the Android ones", () => {
    const guide = getDebugGuide("web");
    expect(guide).toContain("Access-Control-Allow-Origin");
    expect(guide).not.toContain("src/main/assets");
  });
});

describe("the way developers say it", () => {
  it.each([
    ["the model is not visible", "model-not-showing"], // "visible" contains "ibl": it was lighting.
    ["nothing is displayed", "model-not-showing"],
    ["I see nothing on screen", "model-not-showing"],
    ["model does not appear", "model-not-showing"],
    ["the model never shows up", "model-not-showing"],
    ["model disappears on second tap", "model-not-showing"],
    ["the model is too big", "model-not-showing"],
    ["java.io.FileNotFoundException: models/chair.glb", "model-not-showing"],
    ["the 3D view is blank", "black-screen"],
    ["the screen stays black", "black-screen"],
    ["white screen instead of the model", "black-screen"],
    ["AR session failed to start", "ar-not-working"],
    ["object drifts in AR", "ar-not-working"],
    ["the model is floating above the floor", "ar-not-working"],
    ["model does not appear in AR", "ar-not-working"],
    ["frame rate is low", "performance"],
    ["model is completely black", "lighting"],
    ["my AR object is too dark in the room", "lighting"],
    ["the AR camera preview is too dark", "lighting"],
    ["AR models look washed out", "lighting"],
    ["the AR camera feed is dark", "ar-not-working"],
    ["ARCore says it is too dark to track", "ar-not-working"],
    ["model appears pink", "material"],
    ["no shadows visible", "lighting"],
    ["web black canvas", "web"],
  ])("%j is %s", (text, category) => {
    expect(autoDetectIssue(text)).toBe(category);
  });

  it("does not read a keyword inside another word", () => {
    // "ios" in "scenarios", "tap" in "metaphor", "lag" in "flag", "agp" in "flagpole".
    for (const text of ["which scenarios are supported?", "how do I set a flag?", "a flagpole"]) {
      expect(autoDetectIssue(text), text).toBeNull();
    }
  });

  it("starts the black screen with the file that is missing", () => {
    const [, first] = getDebugGuide("black-screen").split("### 3D Black Screen");
    expect(first.indexOf("rememberModelLoadState")).toBeGreaterThan(0);
    expect(first.indexOf("rememberModelLoadState")).toBeLessThan(first.indexOf("No skybox"));
  });

  it("tells a dark object from a dark camera image, in AR", () => {
    const guide = getDebugGuide("lighting");
    expect(guide).toContain("objectExposure = 1f");
    expect(guide).toContain("AutoPlacementScene");
    expect(guide).not.toContain("setExposure(");
    expect(guide).toContain("Config.FlashMode.TORCH");
    expect(guide).not.toMatch(/cameraExposure = [\d.]/);
  });

  it("does not tell a phone without ARCore that it cannot install the app", () => {
    const guide = getDebugGuide("ar-not-working");
    expect(guide).toContain('android:name="android.hardware.camera.ar" android:required="false"');
    expect(guide).not.toContain('camera.ar" android:required="true"');
  });
});

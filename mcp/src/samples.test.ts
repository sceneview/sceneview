import { describe, expect, it } from "vitest";
import { GENERATED_RECIPES, type GeneratedRecipe } from "./generated/recipes.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import {
  buildSamples,
  getSample,
  HANDWRITTEN_SAMPLES,
  RECIPE_ID_ALIASES,
  SAMPLE_IDS,
  SAMPLES,
  type SampleTag,
} from "./samples.js";
import { dispatchTool } from "./tools/index.js";

const ANDROID_IDS = SAMPLE_IDS.filter(
  (id) => !SAMPLES[id].language || SAMPLES[id].language === "kotlin"
);
const IOS_IDS = SAMPLE_IDS.filter((id) => SAMPLES[id].language === "swift");
const RECIPE_SAMPLE_IDS = SAMPLE_IDS.filter((id) => SAMPLES[id].compiledInCi);

describe("SAMPLE_IDS", () => {
  it("preserves all 28 original Android sample IDs and adds the 8 new recipe samples", () => {
    const originalAndroidIds = [
      "model-viewer",
      "ar-model-viewer",
      "ar-augmented-image",
      "ar-cloud-anchor",
      "ar-point-cloud",
      "ar-face-mesh",
      "gltf-camera",
      "camera-manipulator",
      "camera-animation",
      "autopilot-demo",
      "physics-demo",
      "dynamic-sky",
      "line-path",
      "text-labels",
      "reflection-probe",
      "post-processing",
      "video-texture",
      "multi-model-scene",
      "gesture-interaction",
      "environment-lighting",
      "procedural-geometry",
      "compose-ui-3d",
      "node-hierarchy",
      "image-node",
      "billboard-sprite",
      "animation-state",
      "spring-animation",
      "ar-surface-cursor",
    ];
    for (const id of originalAndroidIds) {
      expect(ANDROID_IDS).toContain(id);
    }

    const addedRecipeIds = [
      "animated-model",
      "blender-to-sceneview",
      "camera-exposure",
      "contact-shadow",
      "editable-model",
      "ground-shadow-catcher",
      "point-and-ask",
      "product-page",
    ];
    for (const id of addedRecipeIds) {
      expect(ANDROID_IDS).toContain(id);
    }

    expect(ANDROID_IDS).toHaveLength(37);
  });

  it("contains all 8 iOS samples", () => {
    expect(IOS_IDS).toContain("ios-model-viewer");
    expect(IOS_IDS).toContain("ios-ar-model-viewer");
    expect(IOS_IDS).toContain("ios-ar-augmented-image");
    expect(IOS_IDS).toContain("ios-geometry-shapes");
    expect(IOS_IDS).toContain("ios-lighting");
    expect(IOS_IDS).toContain("ios-physics");
    expect(IOS_IDS).toContain("ios-text-labels");
    expect(IOS_IDS).toContain("ios-video-player");
    expect(IOS_IDS).toHaveLength(8);
  });

  it("has 49 total samples (37 Android [17 CI recipes + 20 hand-written] + 8 iOS + 4 Web)", () => {
    expect(RECIPE_SAMPLE_IDS).toHaveLength(GENERATED_RECIPES.length);
    expect(SAMPLE_IDS).toHaveLength(49);
  });

  it("SAMPLE_IDS matches keys of SAMPLES", () => {
    expect([...SAMPLE_IDS].sort()).toEqual(Object.keys(SAMPLES).sort());
  });
});

describe("every Android sample", () => {
  for (const id of ANDROID_IDS) {
    const sample = SAMPLES[id];

    it(`${id}: has all required fields`, () => {
      expect(sample.id).toBe(id);
      expect(sample.title).toBeTruthy();
      expect(sample.description).toBeTruthy();
      expect(sample.tags.length).toBeGreaterThan(0);
      expect(sample.dependency).toMatch(/^io\.github\.sceneview:/);
      expect(sample.prompt).toBeTruthy();
      expect(sample.code).toBeTruthy();
    });

    it(`${id}: code is non-empty Kotlin`, () => {
      expect(sample.code).toContain("@Composable");
      expect(sample.code).toContain("fun ");
    });

    it(`${id}: dependency is a valid sceneview artifact`, () => {
      expect([
        `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`,
        `io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}`,
      ]).toContain(sample.dependency);
    });
  }
});

describe("every iOS sample", () => {
  for (const id of IOS_IDS) {
    const sample = SAMPLES[id];

    it(`${id}: has all required fields`, () => {
      expect(sample.id).toBe(id);
      expect(sample.title).toBeTruthy();
      expect(sample.description).toBeTruthy();
      expect(sample.tags.length).toBeGreaterThan(0);
      expect(sample.tags).toContain("ios");
      expect(sample.tags).toContain("swift");
      expect(sample.prompt).toBeTruthy();
      expect(sample.code).toBeTruthy();
    });

    it(`${id}: language is swift`, () => {
      expect(sample.language).toBe("swift");
    });

    it(`${id}: code contains Swift markers`, () => {
      expect(sample.code).toContain("import SwiftUI");
      expect(sample.code).toContain("import SceneViewSwift");
    });

    it(`${id}: has SPM dependency URL`, () => {
      expect(sample.spmDependency).toBe("https://github.com/sceneview/sceneview");
    });
  }
});

describe("AR samples", () => {
  const androidArIds = ANDROID_IDS.filter((id) => SAMPLES[id].tags.includes("ar"));
  const iosArIds = IOS_IDS.filter((id) => SAMPLES[id].tags.includes("ar"));

  it("all Android AR samples use arsceneview dependency", () => {
    for (const id of androidArIds) {
      expect(SAMPLES[id].dependency).toBe(
        `io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}`
      );
    }
  });

  it("all Android AR samples use an Android AR composable", () => {
    for (const id of androidArIds) {
      expect(SAMPLES[id].code).toMatch(/\b(?:ARSceneView|AutoPlacementScene)\s*\(/);
    }
  });

  it("all iOS AR samples contain ARSceneView in code", () => {
    for (const id of iosArIds) {
      expect(SAMPLES[id].code).toContain("ARSceneView");
    }
  });

  it("has 10 Android AR samples", () => {
    expect(androidArIds).toHaveLength(10);
  });

  it("has 2 iOS AR samples", () => {
    expect(iosArIds).toHaveLength(2);
  });

  // Tap-to-place on a raw ACTION_UP in onTouchEvent moved the model at the end of every drag
  // or pinch and, returning true, hid the UP from the gesture detector (#4755 follow-up).
  describe("ar-surface-cursor manual interaction", () => {
    const id = "ar-surface-cursor";
    it("places on a confirmed tap on empty space, not on ACTION_UP", () => {
      const code = SAMPLES[id].code;
      expect(code).toContain("onGestureListener = rememberOnGestureListener(");
      expect(code).toContain("onSingleTapConfirmed = {");
      expect(code).toContain("if (node == null)");
      expect(code).toContain("(it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true");
      expect(code).toContain("createAnchorOrNull()");
      expect(code).toContain("isEditable = true");
      expect(code).not.toContain("onTouchEvent = {");
      expect(code).not.toContain("ACTION_UP)");
      expect(code).not.toContain("anchorCreated");
      expect(code).not.toContain("MotionEvent");
      // The old anchor is detached by the AnchorNode leaving composition, not by hand.
      expect(code).not.toContain(".detach()");
    });

    it("imports the ARCore Plane and the SceneView tap helpers", () => {
      const code = SAMPLES[id].code;
      expect(code).toContain("import com.google.ar.core.Plane\n");
      expect(code).toContain("import com.google.ar.core.Frame\n");
      expect(code).toContain("import com.google.ar.core.Anchor\n");
      expect(code).toContain("import io.github.sceneview.ar.arcore.createAnchorOrNull\n");
      expect(code).toContain("import io.github.sceneview.rememberOnGestureListener\n");
      expect(code).not.toContain("import io.github.sceneview.collision.Plane");
    });
  });

  it("ar-surface-cursor keeps every placed model and places at the cursor", () => {
    const code = SAMPLES["ar-surface-cursor"].code;
    expect(code).toContain("placedAnchors = placedAnchors + it");
    expect(code).toContain("latestFrame?.hitTest(view.width / 2f, view.height / 2f)");
    // A tap on the reticle must still count as empty space.
    expect(code).toContain("isTouchable = false");
  });

  it("serves automatic wall placement from a compiled Android recipe", () => {
    const sample = SAMPLES["ar-wall-placement"];
    expect(sample.compiledInCi).toBe(true);
    expect(sample.demoId).toBe("ar-placement");
    expect(sample.code).toContain("surface = PlacementSurface.WALL");
    expect(sample.code).toContain("AutoPlacementScene(");
    // Apply the bitmap's aspect ratio inside the border, even for a panorama.
    expect(sample.code).toContain("Size(imageWidth, imageWidth * picture.height / picture.width)");
    expect(sample.code).toContain("Size(width, imageSize.y + 2 * border,");
    expect(sample.code).toContain("size = imageSize,");
  });

  it("ar-model-viewer places the loaded model automatically at its authored size (from ar-tap-to-place recipe)", () => {
    const sample = SAMPLES["ar-model-viewer"];
    expect(sample.compiledInCi).toBe(true);
    expect(sample.recipeId).toBe("ar-tap-to-place");
    expect(sample.demoId).toBe("ar-placement");
    expect(sample.code).toContain("AutoPlacementScene(");
    expect(sample.code).toContain("assetReady = model != null");
    expect(sample.code).toContain("AutoPlacementModel(");
    expect(sample.code).toContain("PlacementSize.RealWorld");
    expect(sample.code).not.toMatch(/scaleToUnits|hitTest|onSingleTapConfirmed/);
  });
});

describe("3D samples", () => {
  const android3dIds = ANDROID_IDS.filter((id) => SAMPLES[id].tags.includes("3d"));
  const ios3dIds = IOS_IDS.filter((id) => SAMPLES[id].tags.includes("3d"));

  it("all Android 3D samples use sceneview dependency", () => {
    for (const id of android3dIds) {
      expect(SAMPLES[id].dependency).toBe(
        `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`
      );
    }
  });

  it("all Android 3D samples contain SceneView in code", () => {
    for (const id of android3dIds) {
      expect(SAMPLES[id].code).toContain("SceneView(");
    }
  });

  it("all iOS 3D samples contain SceneView in code", () => {
    for (const id of ios3dIds) {
      expect(SAMPLES[id].code).toContain("SceneView");
    }
  });

  it("has 27 Android pure-3D samples", () => {
    expect(android3dIds).toHaveLength(27);
  });

  it("has 6 iOS 3D samples", () => {
    expect(ios3dIds).toHaveLength(6);
  });
});

describe("getSample", () => {
  it("returns the correct sample by ID", () => {
    const s = getSample("model-viewer");
    expect(s).toBeDefined();
    expect(s!.id).toBe("model-viewer");
    expect(s!.title).toBe("Display a 3D GLB model in Jetpack Compose (Model Viewer)");
    expect(s!.compiledInCi).toBe(true);
  });

  it("resolves renamed recipe slugs via RECIPE_ID_ALIASES", () => {
    expect(RECIPE_ID_ALIASES).toEqual({
      "ar-face": "ar-face-mesh",
      "ar-tap-to-place": "ar-model-viewer",
      "multi-model": "multi-model-scene",
      physics: "physics-demo",
    });
    for (const [alias, canonicalId] of Object.entries(RECIPE_ID_ALIASES)) {
      expect(getSample(alias)).toBe(SAMPLES[canonicalId]);
    }
  });

  it("returns an iOS sample by ID", () => {
    const s = getSample("ios-model-viewer");
    expect(s).toBeDefined();
    expect(s!.id).toBe("ios-model-viewer");
    expect(s!.language).toBe("swift");
  });

  it("returns undefined for an unknown ID", () => {
    expect(getSample("nonexistent-scenario")).toBeUndefined();
  });

  it("returns all samples without undefined", () => {
    for (const id of SAMPLE_IDS) {
      expect(getSample(id)).toBeDefined();
    }
  });
});

describe("tag filtering (simulating list_samples tool)", () => {
  const filterByTag = (tag: string) =>
    Object.values(SAMPLES).filter((s) => s.tags.includes(tag as any));

  it("tag 'ar' returns only AR samples", () => {
    const results = filterByTag("ar");
    expect(results.length).toBe(12); // 10 Android + 2 iOS
    results.forEach((s) => {
      expect(s.tags).toContain("ar");
    });
  });

  it("tag '3d' returns only 3D samples", () => {
    const results = filterByTag("3d");
    expect(results.length).toBe(37); // 27 Android + 6 iOS + 4 Web
    results.forEach((s) => {
      expect(s.tags).toContain("3d");
    });
  });

  it("tag 'recipe' returns all CI-compiled recipes", () => {
    const results = filterByTag("recipe");
    expect(results).toHaveLength(GENERATED_RECIPES.length);
    for (const sample of results) {
      expect(sample.compiledInCi).toBe(true);
      expect(sample.sourceUrl).toMatch(
        /^https:\/\/github\.com\/sceneview\/sceneview\/blob\/main\/samples\/recipes\/.+\.md$/
      );
    }
  });

  it("tag 'physics' returns physics samples", () => {
    const results = filterByTag("physics");
    expect(results).toHaveLength(2); // Android + iOS
    expect(results.map((s) => s.id).sort()).toEqual(["ios-physics", "physics-demo"]);
  });

  it("tag 'image-tracking' returns augmented image samples", () => {
    const results = filterByTag("image-tracking");
    expect(results).toHaveLength(2); // Android + iOS
  });

  it("tag 'reflection' returns only reflection-probe sample", () => {
    const results = filterByTag("reflection");
    expect(results).toHaveLength(1);
    expect(results[0].id).toBe("reflection-probe");
  });

  it("tag 'anchor' returns AR samples that use anchors", () => {
    const results = filterByTag("anchor");
    expect(results.length).toBeGreaterThan(0);
    results.forEach((s) => {
      expect(s.tags).toContain("anchor");
    });
  });

  it("tag 'ios' returns only iOS samples", () => {
    const results = filterByTag("ios");
    expect(results).toHaveLength(8);
    results.forEach((s) => {
      expect(s.language).toBe("swift");
    });
  });

  it("tag 'swift' returns only Swift samples", () => {
    const results = filterByTag("swift");
    expect(results).toHaveLength(8);
    results.forEach((s) => {
      expect(s.language).toBe("swift");
    });
  });

  it("tag 'video' returns video samples", () => {
    const results = filterByTag("video");
    expect(results).toHaveLength(2);
    expect(results.map((s) => s.id).sort()).toEqual(["ios-video-player", "video-texture"]);
  });

  it("tag 'lighting' returns lighting samples", () => {
    const results = filterByTag("lighting");
    expect(results).toHaveLength(4);
    expect(results.map((s) => s.id)).toContain("environment-lighting");
    expect(results.map((s) => s.id)).toContain("ios-lighting");
    expect(results.map((s) => s.id)).toContain("web-environment");
    expect(results.map((s) => s.id)).toContain("dynamic-sky");
  });

  it("tag 'face-tracking' returns face mesh sample", () => {
    const results = filterByTag("face-tracking");
    expect(results).toHaveLength(1);
    expect(results[0].id).toBe("ar-face-mesh");
  });

  it("tag 'multi-model' returns multi-model sample", () => {
    const results = filterByTag("multi-model");
    expect(results).toHaveLength(1);
    expect(results[0].id).toBe("multi-model-scene");
  });

  it("tag 'hierarchy' returns node hierarchy sample", () => {
    const results = filterByTag("hierarchy");
    expect(results).toHaveLength(1);
    expect(results[0].id).toBe("node-hierarchy");
  });

  it("tag 'compose-ui' returns compose UI in 3D sample", () => {
    const results = filterByTag("compose-ui");
    expect(results).toHaveLength(1);
    expect(results[0].id).toBe("compose-ui-3d");
  });

  it("tag 'gestures' returns gesture samples", () => {
    const results = filterByTag("gestures");
    expect(results.length).toBeGreaterThanOrEqual(2);
    expect(results.map((s) => s.id)).toContain("gesture-interaction");
    expect(results.map((s) => s.id)).toContain("camera-manipulator");
  });

  it("unknown tag returns empty array", () => {
    expect(filterByTag("nonexistent-tag")).toHaveLength(0);
  });
});

// #3054 — `"…${LATEST_SCENEVIEW_RELEASE}…"` in a DOUBLE-QUOTED string never
// interpolates, so 28 sample prompts shipped the placeholder verbatim to the
// caller: an AI reading `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`
// writes exactly that into build.gradle.kts. Biome's `noTemplateCurlyInString`
// had been reporting it since adoption, to a lint script no CI job ever ran.
// That rule is a WARNING, so `mcp-ts-check.yml` would NOT fail on a relapse —
// this test is what pins the fix.
describe("version interpolation (#3054)", () => {
  it("no sample field leaks the LATEST_SCENEVIEW_RELEASE identifier", () => {
    for (const id of SAMPLE_IDS) {
      for (const [field, value] of Object.entries(SAMPLES[id])) {
        if (typeof value !== "string") continue;
        expect(`${id}.${field} → ${value}`).not.toContain("LATEST_SCENEVIEW_RELEASE");
      }
    }
  });

  // Guards the assertion above against becoming vacuous: it would also pass if
  // the prompts stopped naming a dependency at all.
  it("every prompt naming a Maven coordinate carries the real version", () => {
    const withCoordinate = SAMPLE_IDS.filter((id) =>
      SAMPLES[id].prompt.includes("io.github.sceneview:")
    );
    expect(withCoordinate.length).toBeGreaterThan(0);
    for (const id of withCoordinate) {
      expect(SAMPLES[id].prompt).toContain(`:${LATEST_SCENEVIEW_RELEASE}`);
    }
  });
});

describe("CI-compiled recipes integration", () => {
  it("serves every recipe in samples/recipes/*.md with its exact compiled Kotlin", () => {
    expect(GENERATED_RECIPES.length).toBeGreaterThanOrEqual(16);
    for (const recipe of GENERATED_RECIPES) {
      const sample = getSample(recipe.id);
      expect(sample, `Missing sample for recipe "${recipe.id}"`).toBeDefined();
      expect(sample!.compiledInCi).toBe(true);
      expect(sample!.recipeId).toBe(recipe.id);
      expect(sample!.title).toBe(recipe.title);
      expect(sample!.code).toBe(recipe.code);
      expect(sample!.sourceUrl).toBe(recipe.sourceUrl);
      expect(sample!.demoId).toBe(recipe.demo ?? undefined);
      if (recipe.prompt) {
        expect(sample!.prompt).toBe(recipe.prompt);
      }
    }
  });

  it("replaces the 8 overlapping hand-written samples with compiled recipe code", () => {
    const replaced: Record<string, string> = {
      "model-viewer": "model-viewer",
      "ar-model-viewer": "ar-tap-to-place",
      "ar-face-mesh": "ar-face",
      "physics-demo": "physics",
      "text-labels": "text-labels",
      "multi-model-scene": "multi-model",
      "environment-lighting": "environment-lighting",
      "procedural-geometry": "procedural-geometry",
    };

    for (const [sampleId, recipeId] of Object.entries(replaced)) {
      const sample = SAMPLES[sampleId];
      expect(sample.compiledInCi).toBe(true);
      expect(sample.recipeId).toBe(recipeId);
      expect(sampleId in HANDWRITTEN_SAMPLES).toBe(false);
    }
  });

  it("get_sample states CI compilation, demo id, GitHub link, and extra Gradle deps", async () => {
    const modelRes = await dispatchTool("get_sample", { scenario: "model-viewer" });
    expect(modelRes.isError).toBeFalsy();
    const modelText = modelRes.content[0].text;
    expect(modelText).toContain("## Display a 3D GLB model in Jetpack Compose (Model Viewer)");
    expect(modelText).toContain("Compiled in CI against SceneView");
    expect(modelText).toContain("**Demo:** `model-viewer`");
    expect(modelText).toContain(
      "https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md"
    );
    expect(modelText).toContain("rememberModelLoadState");

    // Recipe with extra Gradle dependency
    const askRes = await dispatchTool("get_sample", { scenario: "point-and-ask" });
    expect(askRes.isError).toBeFalsy();
    const askText = askRes.content[0].text;
    expect(askText).toContain(
      `implementation("io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}")`
    );
    expect(askText).toContain('implementation("com.google.mlkit:genai-prompt:1.0.0")');
    expect(askText).toContain("**Demo:** `point-and-ask`");

    // Recipe without a demo omits the Demo line
    const expRes = await dispatchTool("get_sample", { scenario: "camera-exposure" });
    expect(expRes.isError).toBeFalsy();
    expect(expRes.content[0].text).toContain("Compiled in CI against SceneView");
    expect(expRes.content[0].text).not.toContain("**Demo:**");

    // Recipe alias resolves cleanly
    const aliasRes = await dispatchTool("get_sample", { scenario: "multi-model" });
    expect(aliasRes.isError).toBeFalsy();
    expect(aliasRes.content[0].text).toContain("## Multi-Model Scene");
    expect(aliasRes.content[0].text).toContain("Compiled in CI against SceneView");
  });

  it("list_samples badges CI-compiled recipes and supports the 'recipe' tag", async () => {
    const res = await dispatchTool("list_samples", { tag: "recipe" });
    expect(res.isError).toBeFalsy();
    const text = res.content[0].text;
    expect(text).toContain(`tagged \`recipe\` (${GENERATED_RECIPES.length})`);
    expect(text).toContain("(compiled in CI)");
    expect(text).toContain("- `product-page` (compiled in CI): ");
  });
});

describe("buildSamples edge cases", () => {
  const mkRecipe = (overrides: Partial<GeneratedRecipe> = {}): GeneratedRecipe => ({
    id: "custom-recipe",
    title: "Custom Recipe",
    intent: "Do a custom 3D thing",
    prompt: "Build a custom 3D scene.",
    demo: "custom-demo",
    sourceUrl: "https://github.com/sceneview/sceneview/blob/main/samples/recipes/custom-recipe.md",
    code: "@Composable\nfun Custom() { SceneView {} }",
    isAr: false,
    extraDependencies: [],
    ...overrides,
  });

  it("accepts a recipe without a demo or prompt", () => {
    const { samples } = buildSamples(
      {},
      [mkRecipe({ id: "bare", demo: null, prompt: null, intent: null })],
      {}
    );
    expect(samples.bare.demoId).toBeUndefined();
    expect(samples.bare.prompt).toBe("");
    expect(samples.bare.description).toBe("Custom Recipe");
    expect(samples.bare.tags).toEqual(["3d", "recipe"]);
  });

  it("throws on recipe id collisions (duplicate recipe, handwritten collision, target collision, alias collision)", () => {
    const r = mkRecipe({ id: "dup" });
    expect(() => buildSamples({}, [r, { ...r, id: "DUP" }], {})).toThrow(/Duplicate recipe id/);

    expect(() =>
      buildSamples(
        {
          "video-texture": HANDWRITTEN_SAMPLES["video-texture"],
        },
        [mkRecipe({ id: "video-texture" })],
        {}
      )
    ).toThrow(/collides with a hand-written sample/);

    expect(() =>
      buildSamples({}, [mkRecipe({ id: "first" }), mkRecipe({ id: "second" })], {
        first: { sampleId: "same-target", tags: ["3d", "recipe"] as SampleTag[] },
        second: { sampleId: "same-target", tags: ["3d", "recipe"] as SampleTag[] },
      })
    ).toThrow(/Sample id collision/);

    expect(() =>
      buildSamples(
        {
          "video-texture": HANDWRITTEN_SAMPLES["video-texture"],
        },
        [mkRecipe({ id: "video-texture" })],
        {
          "video-texture": { sampleId: "other-id", tags: ["3d", "recipe"] as SampleTag[] },
        }
      )
    ).toThrow(/Recipe alias collision/);
  });
});

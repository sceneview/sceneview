import { describe, expect, it } from "vitest";
import { ANIMATION_GUIDE, GESTURE_GUIDE, PERFORMANCE_TIPS } from "../advanced-guides.js";
import {
  COLLISION_GUIDE,
  MATERIAL_GUIDE,
  MODEL_OPTIMIZATION_GUIDE,
  WEB_RENDERING_GUIDE,
} from "../extra-guides.js";
import {
  AR_SETUP_GUIDE,
  BEST_PRACTICES,
  PLATFORM_ROADMAP,
  TROUBLESHOOTING_GUIDE,
} from "../guides.js";
import { MIGRATION_GUIDE } from "../migration.js";
import { SAMPLES } from "../samples.js";
import { WEB_SETUP } from "../web-setup.js";
import {
  API_DOCS,
  dispatchTool,
  getAllTools,
  getToolDefinition,
  TOOL_DEFINITIONS,
} from "./index.js";

it("gives a program that embeds the tools their list, one by name, and the reference", () => {
  getAllTools().pop();
  expect(getAllTools()).toEqual(TOOL_DEFINITIONS);
  expect(getToolDefinition("get_sample")?.name).toBe("get_sample");
  expect(getToolDefinition("definitely_not_a_tool")).toBeUndefined();
  expect(API_DOCS).toContain("ModelNode");
});

it("defines each tool once", () => {
  const names = TOOL_DEFINITIONS.map((t) => t.name);
  expect(new Set(names).size).toBe(names.length);
});

describe("tools library — dispatchTool", () => {
  it.each([
    ["get_animation_guide", ANIMATION_GUIDE],
    ["get_ar_setup", AR_SETUP_GUIDE],
    ["get_best_practices", BEST_PRACTICES.all],
    ["get_collision_guide", COLLISION_GUIDE],
    ["get_gesture_guide", GESTURE_GUIDE],
    ["get_material_guide", MATERIAL_GUIDE],
    ["get_migration_guide", MIGRATION_GUIDE],
    ["get_model_optimization_guide", MODEL_OPTIMIZATION_GUIDE],
    ["get_performance_tips", PERFORMANCE_TIPS],
    ["get_platform_roadmap", PLATFORM_ROADMAP],
    ["get_troubleshooting", TROUBLESHOOTING_GUIDE],
    ["get_web_rendering_guide", WEB_RENDERING_GUIDE],
    ["get_web_setup", WEB_SETUP],
  ])("%s answers with its guide and the disclaimer", async (name, guide) => {
    const { content, isError } = await dispatchTool(name, undefined);
    expect(isError).toBeUndefined();
    expect(content).toEqual([{ type: "text", text: expect.stringContaining(guide) }]);
    expect(content[0].text).toMatch(/\*Generated code suggestion\. Review before use/);
  });

  it("runs a tool that needs args", async () => {
    const result = await dispatchTool("get_setup", { type: "3d" });
    expect(result.isError).toBeFalsy();
    expect(result.content[0]?.text).toContain("sceneview");

    const arSetup = await dispatchTool("get_setup", { type: "ar" });
    expect(arSetup.isError).toBeFalsy();
    expect(arSetup.content[0]?.text).toContain('get_sample("ar-model-viewer")');
  });

  it("keeps the legacy Xcode setup on the exact last Apple release", async () => {
    const result = await dispatchTool("get_ios_setup", { type: "3d" });
    expect(result.isError).toBeFalsy();
    expect(result.content[0]?.text).toContain("Exact Version 4.68.0");
    expect(result.content[0]?.text).toContain('exact: "4.68.0"');
    expect(result.content[0]?.text).not.toContain("from:");
    expect(result.content[0]?.text).toContain("SceneViewSwift 4.65.0");
  });

  it("opens both Apple setups with the end-of-life notice", async () => {
    for (const type of ["3d", "ar"]) {
      const result = await dispatchTool("get_ios_setup", { type });
      expect(result.content[0]?.text).toContain("**End of life:** SceneViewSwift 4.68.0");
    }
  });

  it("lists retired platforms at their last release", async () => {
    const result = await dispatchTool("list_platforms", {});
    for (const platform of ["iOS", "macOS", "visionOS", "Flutter", "React Native"]) {
      const row = result.content[0]?.text
        .split("\n")
        .find((line) => line.startsWith(`| ${platform} |`));
      expect(row).toContain("| End of life at 4.68.0 | 4.68.0 |");
    }
  });

  it("lists glTF support on all three Apple platforms", async () => {
    const result = await dispatchTool("list_platforms", {});
    for (const platform of ["iOS", "macOS", "visionOS"]) {
      expect(result.structuredContent?.platforms).toContainEqual(
        expect.objectContaining({
          platform,
          features: expect.arrayContaining(["USDZ and glTF/GLB models"]),
        })
      );
    }
  });

  it("returns an error result for unknown tools", async () => {
    const result = await dispatchTool("does_not_exist", {});
    expect(result.isError).toBe(true);
    expect(result.content[0]?.text).toMatch(/unknown tool/i);
  });

  it("returns an error result for missing required args", async () => {
    const result = await dispatchTool("validate_code", {});
    expect(result.isError).toBe(true);
    expect(result.content[0]?.text).toMatch(/missing required parameter/i);
  });

  it("resolves get_node_reference from the embedded llms.txt", async () => {
    const result = await dispatchTool("get_node_reference", { nodeType: "ModelNode" });
    expect(result.content[0]?.text).toMatch(/ModelNode/);
  });

  it("shows both ways to color a shape when asked about one node", async () => {
    const result = await dispatchTool("get_node_reference", { nodeType: "SphereNode" });
    const text = result.content[0].text;
    expect(text).toContain("SphereNode(color = Color.Red)");
    expect(text).toContain("materialInstance: MaterialInstance?");
    expect(text).not.toContain("materialInstance: MaterialInstance? = null");
    expect(text).toContain("Color.Unspecified");
    expect(text).toContain("from 4.88");
  });

  it("keeps the light overload separate from shape materials", async () => {
    const result = await dispatchTool("get_node_reference", { nodeType: "LightNode" });
    expect(result.content[0].text).toContain("LightNode(color = Color.Red)");
    expect(result.content[0].text).not.toContain("SphereNode(color = Color.Red)");
  });

  it("wires generate_3d_model and surfaces the BYOK missing-key guidance", async () => {
    // Ensure the BYOK env var is absent so no network is attempted.
    const originalKey = process.env.TRIPO_API_KEY;
    const originalRunware = process.env.RUNWARE_API_KEY;
    const originalMeshy = process.env.MESHY_API_KEY;
    delete process.env.TRIPO_API_KEY;
    delete process.env.RUNWARE_API_KEY;
    delete process.env.MESHY_API_KEY;
    try {
      const result = await dispatchTool("generate_3d_model", { prompt: "a low-poly chair" });
      expect(result.isError).toBe(true);
      expect(result.content[0]?.text).toContain("TRIPO_API_KEY");
      expect(result.content[0]?.text).toContain("platform.tripo3d.ai/api-keys");
      expect(result.content[0]?.text).toContain("RUNWARE_API_KEY");
      expect(result.content[0]?.text).toContain("MESHY_API_KEY");
    } finally {
      if (originalRunware !== undefined) process.env.RUNWARE_API_KEY = originalRunware;
      if (originalMeshy !== undefined) process.env.MESHY_API_KEY = originalMeshy;
      if (originalKey === undefined) {
        delete process.env.TRIPO_API_KEY;
      } else {
        process.env.TRIPO_API_KEY = originalKey;
      }
    }
  });
});

it("says which version a sample needs, next to a dependency that may be older", async () => {
  // ModelPart arrived in 4.84, but the marker now uses the color overload.
  const parts = await dispatchTool("get_sample", { scenario: "model-parts" });
  expect(parts.content[0].text).toContain("- SceneView 4.88 or later for the marker color");
  const viewer = await dispatchTool("get_sample", { scenario: "model-viewer" });
  expect(viewer.content[0].text).toContain(
    "- SceneView 4.88 or later for `ModelNode(fileLocation)`"
  );
});

it("says that a raw .splat file needs 4.84, where an agent reads how to load a scan", async () => {
  // On 4.83.1 `rememberSplatCloud("scan.splat")` stays null, without an error.
  const answer = await dispatchTool("get_node_reference", { nodeType: "SplatNode" });
  const lines = answer.content[0].text
    .split("\n")
    .filter((line) => /scan\.splat|\.splat off the main thread|headerless `\.splat`/.test(line));
  expect(lines.length).toBeGreaterThanOrEqual(3);
  for (const line of lines) expect(line).toContain("4.84");
});

describe("get_api_surface", () => {
  it("explains how to opt into adaptive quality before the release snapshot includes it", async () => {
    const result = await dispatchTool("get_api_surface", { name: "RenderQuality.Adaptive" });
    expect(result.content[0].text).toContain("4.89");
    expect(result.content[0].text).toContain("@OptIn(ExperimentalSceneViewApi::class)");
    expect(result.content[0].text).toContain("SceneView(renderQuality = RenderQuality.Adaptive)");
    const provider = await dispatchTool("get_api_surface", { name: "LocalRenderQuality" });
    expect(provider.content[0].text).toContain("val LocalRenderQuality:ProvidableCompositionLocal");
  });

  it("labels the new choice next to the published signatures and both providers", async () => {
    for (const name of [
      "RenderQuality",
      "SceneView",
      "ARSceneView",
      "LocalRenderQuality",
      "LocalAdaptiveSavings",
      "AdaptiveSavings",
    ]) {
      const { content } = await dispatchTool("get_api_surface", { name });
      expect(content[0].text, name).toContain("4.89");
      expect(content[0].text, name).toContain("RenderQuality.Adaptive");
      expect(content[0].text, name).toContain("@OptIn(ExperimentalSceneViewApi::class)");
      expect(content[0].text, name).toContain("ARSceneView ignores");
    }
  });

  it("never says that an enum entry does not exist, and lists them for one that does not", async () => {
    const text = async (name: string) =>
      (await dispatchTool("get_api_surface", { name })).content[0].text;
    // It used to answer "ModelFormat has no `STL`", then its one method.
    expect(await text("ModelFormat.STL")).not.toContain("has no");
    expect(await text("ModelFormat.STL")).toContain("enum class ModelFormat");
    // It used to answer with a grid of thumbnails, found on the word "Adaptive".
    const missing = await text("RenderQuality.NoSuchPreset");
    expect(missing).toContain("RenderQuality has no `NoSuchPreset`");
    expect(missing).toContain("RenderQuality.Performance");
    expect(missing).not.toContain("```");
  });

  it("keeps receiver, imports, defaults and overloads in a name slice", async () => {
    const result = await dispatchTool("get_api_surface", { name: "ModelNode" });
    const text = result.content[0].text;
    expect(text).toContain("class SceneScope {");
    expect(text).toContain("import io.github.sceneview.model.ModelInstance");
    expect(text).toContain("fun ModelNode(modelInstance:ModelInstance,autoAnimate:Boolean=true");
    expect(text).toContain("class ModelNode(");
    expect(text).not.toContain("fun CubeNode(");
    const loaders = await dispatchTool("get_api_surface", { name: "rememberModelInstance" });
    expect(loaders.content[0].text.match(/fun rememberModelInstance\(/g)).toHaveLength(3);
  });

  it("can narrow to a single package or a single scope member", async () => {
    const args = { package: "io.github.sceneview.ar" };
    const ar = await dispatchTool("get_api_surface", args);
    expect(ar.content[0].text).toContain("fun ARSceneView(");
    expect(ar.content[0].text).not.toContain("package io.github.sceneview.ar.node");
    const anchor = await dispatchTool("get_api_surface", { ...args, name: "AnchorNode" });
    expect(anchor.content[0].text).toContain("class ARSceneScope : SceneScope {");
    expect(anchor.content[0].text).toContain("fun AnchorNode(");
    expect(anchor.content[0].text).not.toContain("class AnchorNode(");
  });

  it("disambiguates ARCore hit tests from SceneView touch events", async () => {
    const hits = await dispatchTool("get_api_surface", { name: "HitResultNode" });
    expect(hits.content[0].text).toContain("import com.google.ar.core.HitResult");
    expect(hits.content[0].text).not.toContain("import io.github.sceneview.collision.HitResult");
    const scene = await dispatchTool("get_api_surface", { name: "ARSceneView" });
    expect(scene.content[0].text).toContain("import io.github.sceneview.collision.HitResult");
    // ARCore's comes under an alias from 4.88, where a tap returns it.
    expect(scene.content[0].text).not.toMatch(/^import com\.google\.ar\.core\.HitResult$/m);
  });

  it("keeps loader members and placement variants inside their declaring types", async () => {
    const color = await dispatchTool("get_api_surface", { name: "createColorInstance" });
    expect(color.content[0].text).toContain("class MaterialLoader(");
    expect(color.content[0].text.match(/fun createColorInstance\(/g)).toHaveLength(3);
    const size = await dispatchTool("get_api_surface", { name: "RealWorld" });
    expect(size.content[0].text).toContain("sealed interface PlacementSize {");
    expect(size.content[0].text).toContain("data object RealWorld : PlacementSize");
  });

  it.each([null, "", " "])("treats a blank filter (%s) as omitted", async (name) => {
    const pkg = "io.github.sceneview.ar";
    expect(await dispatchTool("get_api_surface", { name, package: pkg })).toEqual(
      await dispatchTool("get_api_surface", { package: pkg })
    );
    expect(await dispatchTool("get_api_surface", { name })).toEqual(
      await dispatchTool("get_api_surface", {})
    );
  });

  it("reports invalid or absent matches without falling back to the full file", async () => {
    for (const name of [".*", 0, false]) {
      expect((await dispatchTool("get_api_surface", { name })).isError).toBe(true);
    }
  });

  it("sends a 2.x name to its 4.x form", async () => {
    const scene = (await dispatchTool("get_api_surface", { name: "Scene" })).content[0].text;
    expect(scene).toMatch(/^\/\/ Scene is now SceneView:\n/);
    expect(scene).toContain("fun SceneView(");
    const nodes = (await dispatchTool("get_api_surface", { name: "rememberNodes" })).content[0]
      .text;
    expect(nodes).toContain("declare each node as a composable");
  });

  it.each(["3d", "ar"])("points %s setup to the snapshot", async (type) => {
    const result = await dispatchTool("get_setup", { type });
    expect(result.content[0].text).toContain("sceneview://api-surface");
  });
});

describe("the parameter names that assistants send", () => {
  it("reads `name` for `nodeType`, and `mode` for `type`", async () => {
    expect(await dispatchTool("get_node_reference", { name: "ModelNode" })).toEqual(
      await dispatchTool("get_node_reference", { nodeType: "ModelNode" })
    );
    expect(await dispatchTool("get_setup", { mode: "ar" })).toEqual(
      await dispatchTool("get_setup", { type: "ar" })
    );
    expect((await dispatchTool("get_setup", {})).isError).toBe(true);
    expect((await dispatchTool("get_node_reference", {})).isError).toBe(true);
  });

  it("says once what several names have in common", async () => {
    const { content } = await dispatchTool("get_api_surface", {
      name: "ModelNode, CubeNode, rememberEngine, rememberModelLoader",
    });
    const notes = content[0].text.split("\n").filter((line) => line.startsWith("//"));
    expect(new Set(notes).size).toBe(notes.length);
    expect(content[0].text).toMatch(/^\/\/ SceneView v\d/);
    for (const name of ["ModelNode", "CubeNode", "rememberEngine", "rememberModelLoader"]) {
      expect(content[0].text).toContain(`fun ${name}(`);
    }
  });

  it("answers several node types at once", async () => {
    const { content } = await dispatchTool("get_node_reference", {
      nodeType: "ModelNode, AnchorNode",
    });
    expect(content[0].text).toContain("fun ModelNode(");
    expect(content[0].text).toContain("fun AnchorNode(");
  });
});

describe("arguments that are not in the lists", () => {
  it.each([
    ["get_platform_setup", { platform: "android", type: "2d" }, "Types: 3d, ar"],
    ["get_platform_setup", { platform: "symbian", type: "3d" }, "Platforms: android"],
    ["debug_issue", { category: "memory" }, "Available categories"],
    ["get_api_surface", { name: "(" }, "No reference found"],
    ["get_node_reference", { nodeType: "a|b[" }, "No reference found"],
  ])("%s %j is an error that lists the right values", async (tool, args, text) => {
    const { content, isError } = await dispatchTool(tool, args);
    expect(isError).toBe(true);
    expect(content[0].text).toContain(text);
  });

  it("reads the description when the category does not exist", async () => {
    const { content, isError } = await dispatchTool("debug_issue", {
      category: "blank",
      description: "the screen stays black",
    });
    expect(isError).toBeFalsy();
    expect(content[0].text).toContain("Auto-detected category: **black-screen**");
  });
});

describe("samples", () => {
  it("name every library that their imports need", async () => {
    for (const { id, code, language } of Object.values(SAMPLES)) {
      if (language) continue;
      if (!code.includes("import androidx.compose.material3.")) continue;
      const { content } = await dispatchTool("get_sample", { scenario: id });
      expect(content[0].text, id).toContain("androidx.compose.material3:material3");
    }
  });
});

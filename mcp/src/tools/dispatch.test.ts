import { describe, expect, it } from "vitest";
import { SAMPLES } from "../samples.js";
import { dispatchTool, getAllTools, getToolDefinition, TOOL_DEFINITIONS } from "./index.js";

describe("tools library — getAllTools", () => {
  it("exposes at least the 15 free tools", () => {
    const names = getAllTools().map((t) => t.name);
    expect(names.length).toBeGreaterThanOrEqual(15);
    for (const free of [
      "get_sample",
      "list_samples",
      "get_setup",
      "validate_code",
      "get_node_reference",
      "get_platform_roadmap",
      "get_best_practices",
      "get_troubleshooting",
      "debug_issue",
      "list_platforms",
      "get_animation_guide",
      "get_gesture_guide",
      "get_performance_tips",
      "get_material_guide",
      "get_collision_guide",
    ]) {
      expect(names).toContain(free);
    }
  });

  it("has no duplicate tool names", () => {
    const names = TOOL_DEFINITIONS.map((t) => t.name);
    const unique = new Set(names);
    expect(unique.size).toBe(names.length);
  });

  it("returns a copy — mutating the result does not affect internal state", () => {
    const a = getAllTools();
    a.pop();
    const b = getAllTools();
    expect(b.length).toBe(a.length + 1);
  });
});

describe("tools library — getToolDefinition", () => {
  it("finds a known tool by name", () => {
    const def = getToolDefinition("get_sample");
    expect(def).toBeDefined();
    expect(def?.description).toMatch(/complete sample/i);
  });

  it("returns undefined for unknown names", () => {
    expect(getToolDefinition("definitely_not_a_tool")).toBeUndefined();
  });
});

describe("tools library — dispatchTool", () => {
  it("runs a simple free tool without args", async () => {
    const result = await dispatchTool("get_migration_guide", undefined);
    expect(result.isError).toBeFalsy();
    expect(result.content[0]?.type).toBe("text");
    expect(result.content[0]?.text.length).toBeGreaterThan(0);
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

describe("get_api_surface", () => {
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
    expect(scene.content[0].text).not.toContain("import com.google.ar.core.HitResult");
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
      if (language && language !== "kotlin") continue;
      if (!code.includes("import androidx.compose.material3.")) continue;
      const { content } = await dispatchTool("get_sample", { scenario: id });
      expect(content[0].text, id).toContain("androidx.compose.material3:material3");
    }
  });
});

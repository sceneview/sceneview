import { describe, expect, it } from "vitest";
import { API_SURFACE } from "./generated/api-surface.js";
import { LLMS_TXT } from "./generated/llms-txt.js";
import { SYMBOLS } from "./generated/symbols.js";
import { findNodeSection, parseNodeSections } from "./node-reference.js";
import { dispatchTool } from "./tools/handler.js";

const SECTIONS = parseNodeSections(LLMS_TXT);

// ─── parseNodeSections ────────────────────────────────────────────────────────

describe("parseNodeSections", () => {
  it("returns a non-empty map", () => {
    expect(SECTIONS.size).toBeGreaterThan(0);
  });

  it("contains ModelNode", () => {
    expect(SECTIONS.has("modelnode")).toBe(true);
  });

  it("contains LightNode", () => {
    expect(SECTIONS.has("lightnode")).toBe(true);
  });

  it("contains SceneView", () => {
    expect(SECTIONS.has("sceneview")).toBe(true);
  });

  it("contains ARSceneView", () => {
    expect(SECTIONS.has("arsceneview")).toBe(true);
  });

  it("contains AnchorNode", () => {
    expect(SECTIONS.has("anchornode")).toBe(true);
  });

  it("each section has a non-empty content string", () => {
    for (const [, section] of SECTIONS) {
      expect(section.content.length).toBeGreaterThan(0);
    }
  });

  it("section content starts with ### heading", () => {
    for (const [, section] of SECTIONS) {
      expect(section.content).toMatch(/^###\s/);
    }
  });

  it("ModelNode content includes scaleToUnits parameter", () => {
    const section = SECTIONS.get("modelnode")!;
    expect(section.content).toContain("scaleToUnits");
  });

  it("LightNode content mentions apply named parameter", () => {
    const section = SECTIONS.get("lightnode")!;
    expect(section.content).toContain("apply");
  });
});

// ─── findNodeSection ──────────────────────────────────────────────────────────

describe("findNodeSection", () => {
  it("finds ModelNode case-insensitively", () => {
    expect(findNodeSection(SECTIONS, "ModelNode")).toBeDefined();
    expect(findNodeSection(SECTIONS, "modelnode")).toBeDefined();
    expect(findNodeSection(SECTIONS, "MODELNODE")).toBeDefined();
  });

  it("finds ARSceneView case-insensitively", () => {
    expect(findNodeSection(SECTIONS, "ARSceneView")).toBeDefined();
    expect(findNodeSection(SECTIONS, "arsceneview")).toBeDefined();
  });

  it("returns undefined for an unknown type", () => {
    expect(findNodeSection(SECTIONS, "NonExistentNode")).toBeUndefined();
  });

  it("returned section has the correct canonical name", () => {
    const s = findNodeSection(SECTIONS, "lightnode");
    expect(s!.name).toBe("LightNode");
  });

  it("returned section content is non-empty markdown", () => {
    const s = findNodeSection(SECTIONS, "ModelNode");
    expect(s!.content.length).toBeGreaterThan(10);
  });
});

/** Every composable that a reader of the docs can ask for. */
function publicNames(): Set<string> {
  // An internal helper, and the JVM name of a `TubeNode` overload.
  const notPublic = new Set(["NodeLifecycle", "TubeNodeWithCaps"]);
  const names = new Set(
    Object.keys(SYMBOLS.topLevel).filter((name) => /^remember[A-Z]|[a-z](?:Node|View)$/.test(name))
  );
  for (const scope of ["SceneScope", "ar.ARSceneScope"]) {
    for (const member of SYMBOLS.classes[`io.github.sceneview.${scope}`].members) {
      if (/^[A-Z]/.test(member) && !notPublic.has(member)) names.add(member);
    }
  }
  expect(names.size).toBeGreaterThan(80);
  return names;
}

// ─── get_node_reference ───────────────────────────────────────────────────────

describe("get_node_reference", () => {
  const ask = async (nodeType: string) =>
    (await dispatchTool("get_node_reference", { nodeType })).content[0].text;

  it("answers for every node and remember helper of the public API", async () => {
    const lost: string[] = [];
    for (const name of publicNames()) if (!(await ask(name)).startsWith("## ")) lost.push(name);
    expect(lost).toEqual([]);
  });

  it("gives the import of a node that is not a scope member, and only then", async () => {
    expect(await ask("FogNode")).toContain("`import io.github.sceneview.node.FogNode`");
    expect(await ask("ModelNode")).not.toContain("import io.github.sceneview.node.ModelNode");
  });

  it("keeps both meanings of PlaneNode", async () => {
    const text = await ask("PlaneNode");
    expect(text).toContain("### PlaneNode — flat quad");
    expect(text).toContain("### PlaneNode — detected plane");
  });

  it("follows a renamed composable", async () => {
    expect(await ask("ARScene")).toContain("`ARScene` is now `ARSceneView`.");
  });

  it("gives the exact signature of a helper without a section", async () => {
    expect(await ask("rememberModelInstance")).toContain("fun rememberModelInstance(modelLoader:");
  });

  it("still says that an invented node does not exist", async () => {
    expect(await ask("HologramNode")).toMatch(/^No reference found/);
  });
});

// ─── get_api_surface ──────────────────────────────────────────────────────────

describe("get_api_surface", () => {
  const ask = (args: Record<string, unknown>) => dispatchTool("get_api_surface", args);

  it("answers for every name, the ones the compact surface leaves out included", async () => {
    const lost: string[] = [];
    for (const name of publicNames()) if ((await ask({ name })).isError) lost.push(name);
    expect(lost).toEqual([]);
    // Left out of the compact surface by design: the listing comes from llms.txt.
    expect(API_SURFACE).not.toContain("fun SceneScope.DimensionMarks(");
    expect((await ask({ name: "DimensionMarks" })).content[0].text).toContain(
      "fun SceneScope.DimensionMarks("
    );
  });

  it("says that an invented name does not exist", async () => {
    const result = await ask({ name: "ModellNode" });
    expect(result.isError).toBe(true);
    expect(result.content[0].text).toContain("has no such declaration on Android");
    expect(result.content[0].text).toContain("Did you mean `ModelNode`");
  });

  it("finds a name given with the wrong package", async () => {
    const { content } = await ask({ name: "ModelNode", package: "io.github.sceneview.ar" });
    expect(content[0].text).toMatch(/^\/\/ Not in io\.github\.sceneview\.ar:\n/);
    expect(content[0].text).toContain("\npackage io.github.sceneview\n");
  });

  it("names the classes of a member", async () => {
    const { content } = await ask({ name: "playAnimation" });
    expect(content[0].text).toContain("Member of `io.github.sceneview.node.ModelNode`.");
  });

  it("lists the packages when one is wrong", async () => {
    const result = await ask({ package: "io.github.sceneview.nope" });
    expect(result.isError).toBe(true);
    expect(result.content[0].text).toContain("io.github.sceneview, io.github.sceneview.ar,");
    expect(result.content[0].text).not.toContain("io.github.sceneview.ar, io.github.sceneview.ar,");
  });
});

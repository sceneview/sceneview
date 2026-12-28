import { describe, expect, it } from "vitest";
import { RECIPE_ID_ALIASES, SAMPLES } from "./samples.js";
import { TOOL_DEFINITIONS } from "./tools/definitions.js";
import { dispatchTool } from "./tools/index.js";

const text = (r: { content: Array<{ type: string; text?: string }> }) =>
  r.content.map((c) => c.text ?? "").join("\n");

describe("served recipes carry their setup", () => {
  it("point-and-ask states its minimum SDK", async () => {
    const id = RECIPE_ID_ALIASES["point-and-ask"] ?? "point-and-ask";
    expect(SAMPLES[id as keyof typeof SAMPLES].requirements?.join(" ")).toMatch(/minSdk 26/);
    const out = text(await dispatchTool("get_sample", { scenario: "point-and-ask" }));
    expect(out).toMatch(/\*\*Also needs:\*\*[\s\S]*minSdk 26/);
  });

  it.each([
    ["model-viewer", "4.88"],
    ["ar-model-viewer", "4.88"],
    ["multi-model-scene", "4.88"],
    ["custom-geometry", "4.86"],
    ["hotspots", "4.88"],
    ["splat-preview", "4.85"],
    ["two-d-in-three-d", "4.88"],
    ["procedural-geometry", "4.88"],
    ["autopilot-demo", "4.88"],
  ])("%s states the SceneView version its node requires", async (scenario, version) => {
    const out = text(await dispatchTool("get_sample", { scenario }));
    expect(out).toContain(`SceneView ${version} or later`);
  });

  it("a recipe importing Material 3 says SceneView does not bring it", () => {
    const withM3 = Object.values(SAMPLES).filter(
      (s) => s.compiledInCi && /import\s+androidx\.compose\.material3\./.test(s.code)
    );
    expect(withM3.length).toBeGreaterThan(0);
    for (const s of withM3) {
      expect(s.requirements?.some((r) => r.includes("material3"))).toBe(true);
    }
  });
});

describe("get_sample schema accepts recipe aliases", () => {
  const def = TOOL_DEFINITIONS.find((t) => t.name === "get_sample");
  const schema = def?.inputSchema as unknown as { properties: { scenario: { enum: string[] } } };
  const accepted = schema.properties.scenario.enum;

  it("lists every alias next to the canonical ids", () => {
    for (const alias of Object.keys(RECIPE_ID_ALIASES)) {
      expect(accepted).toContain(alias);
    }
    for (const id of Object.keys(SAMPLES)) {
      expect(accepted).toContain(id);
    }
  });
});

import { describe, expect, it } from "vitest";
import { sizeStep, summarizeAnswer } from "./answer-summary.js";
import { formatSearchResults, type SearchModelsResult } from "./search-models.js";
import { dispatchTool } from "./tools/index.js";

const outcome = async (tool: string, args: Record<string, unknown>) =>
  summarizeAnswer(await dispatchTool(tool, args)).outcome;

// These run the real tools: rewording a "nothing found" answer without updating
// `answer-summary.ts` would count every miss as an answer.
describe("what telemetry is told about an answer", () => {
  it.each([
    ["get_node_reference", { nodeType: "ZzzNode" }],
    ["get_api_surface", { name: "Zzzq" }],
    ["get_api_surface", { package: "zz" }],
    ["get_sample", { scenario: "zzzz" }],
    ["list_samples", { tag: "zz" }],
    ["debug_issue", { category: "zz" }],
    ["debug_issue", { description: "zzzz" }],
    ["get_setup", { type: "zz" }],
    ["get_platform_setup", { platform: "zz", type: "3d" }],
  ])("%s %o found nothing", async (tool, args) => {
    expect(await outcome(tool, args)).toBe("not_found");
  });

  it.each([
    ["get_node_reference", { nodeType: "ModelNode" }],
    ["get_api_surface", { name: "ModelNode, AnchorNode" }],
    ["get_sample", { scenario: "ar-model-viewer" }],
    ["get_ar_setup", {}],
    ["validate_code", { code: "fun a() {}" }],
    ["migrate_code", { code: "val a = 1" }],
  ])("%s %o found an answer", async (tool, args) => {
    expect(await outcome(tool, args)).toBe("found");
  });

  it.each([true, false])("an empty model search found nothing (keyless: %s)", (keyless) => {
    const empty = { ok: true, keyless, query: "zz", totalReturned: 0, results: [] };
    const text = formatSearchResults(empty as unknown as SearchModelsResult);
    expect(summarizeAnswer({ content: [{ type: "text", text }] }).outcome).toBe("not_found");
  });

  it("reports a list of names with one unknown as partial", async () => {
    expect(await outcome("get_api_surface", { name: "ModelNode, Zzzq" })).toBe("partial");
  });

  it.each([
    ["validate_code", {}],
    ["nope", {}],
  ])("%s %o is an error", async (tool, args) => {
    expect(await outcome(tool, args)).toBe("error");
  });

  it("rounds the size up to a step, so it does not tell which page was read", () => {
    expect([0, 1, 1_000, 1_001, 5_500, 17_948, 255_000, 9_000_000].map(sizeStep)).toEqual([
      0, 1_000, 1_000, 2_000, 8_000, 32_000, 256_000, 256_000,
    ]);
  });
});

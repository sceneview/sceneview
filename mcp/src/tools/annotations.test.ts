import { expect, it } from "vitest";
import { TOOL_DEFINITIONS } from "./index.js";

// The type makes every tool declare its hints. Anthropic's connectors directory also refuses a
// server with an untitled tool: https://claude.com/docs/connectors/building/submission
it("gives every tool a title of its own, so a picker can tell them apart", () => {
  const titles = TOOL_DEFINITIONS.map((tool) => tool.annotations.title.trim());
  expect(titles).not.toContain("");
  expect(new Set(titles).size).toBe(titles.length);
});

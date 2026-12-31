import { expect, it } from "vitest";
import { getLocalOnlyToolNames } from "../surfaces.js";
import { TOOL_DEFINITIONS } from "./index.js";

// The type makes every tool declare its hints. Anthropic's connectors directory also refuses a
// server with an untitled tool: https://claude.com/docs/connectors/building/submission
it("gives every tool a title of its own, so a picker can tell them apart", () => {
  const titles = TOOL_DEFINITIONS.map((tool) => tool.annotations.title.trim());
  expect(titles).not.toContain("");
  expect(new Set(titles).size).toBe(titles.length);
});

// A stale name in `surfaces.ts` would let the hosted server run the tool that was renamed.
it("keeps from the hosted server only tools that exist", () => {
  const names = TOOL_DEFINITIONS.map((tool) => tool.name);
  expect(names).toEqual(expect.arrayContaining(getLocalOnlyToolNames()));
});

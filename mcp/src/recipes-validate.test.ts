import { describe, expect, it } from "vitest";
import { SAMPLES } from "./samples.js";
import { validateCode } from "./validator.js";

// Every recipe the MCP serves is compiled in CI (`:snippets-check`); `validate_code`
// must agree, or an agent that checks what `get_sample` returned is told it is wrong.
describe("compiled recipes pass validate_code", () => {
  const served = Object.values(SAMPLES).filter((s) => s.compiledInCi);

  it("serves at least one compiled recipe", () => {
    expect(served.length).toBeGreaterThan(0);
  });

  for (const sample of served) {
    it(`${sample.id} has no validate_code error`, () => {
      const errors = validateCode(sample.code).filter((i) => i.severity === "error");
      expect(errors.map((e) => `${e.rule}: ${e.message}`)).toEqual([]);
    });
  }
});

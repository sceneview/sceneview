import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { collectToolAnswers } from "./emit-tool-answers.js";
import { LLMS_TXT } from "../../src/generated/llms-txt.js";
import { validateCode } from "../../src/validator.js";

/**
 * The Kotlin this server answers, and the Kotlin of `llms.txt`, must pass its own validator.
 *
 * It takes a second and needs no Android SDK. The full check, compiling the same blocks, is
 * `:snippets-check` in `mcp-templates-compile.yml` and `snippets-check.yml`.
 */
function kotlinBlocks(markdown: string): string[] {
  return [...markdown.matchAll(/^[ \t]*```kotlin([^\n]*)\n([\s\S]*?)^[ \t]*```/gm)]
    .filter(([, info]) => !info.includes("notest"))
    .map(([, , code]) => code)
    // Counter-examples are labeled, and Kotlin/JS has its own API.
    .filter((code) => !/\bWRONG\b/.test(code) && !/\bXR[A-Z]\w+|WebXR/.test(code));
}

/** Warnings for a user's code, but a mistake in an example. */
const ALSO_REFUSED = new Set(["symbols/missing-import", "api/shared-model-instance"]);

function errorsIn(markdown: string): string[] {
  return kotlinBlocks(markdown).flatMap((code) =>
    validateCode(code)
      .filter(({ severity, rule }) => severity === "error" || ALSO_REFUSED.has(rule))
      .map((issue) => `${issue.rule}: ${issue.message}\n  ${code.split("\n")[(issue.line ?? 1) - 1]}`)
  );
}

describe("published Kotlin passes validate_code", () => {
  it("in every tool answer", async () => {
    const answers = await collectToolAnswers();
    const errors = answers.flatMap((answer) =>
      errorsIn(answer.markdown).map((error) => `${answer.file}: ${error}`)
    );
    expect(errors).toEqual([]);
  });

  it("in llms.txt", () => {
    expect(errorsIn(LLMS_TXT)).toEqual([]);
  });

  it("in the overview served at sceneview.dev/llms.txt", () => {
    const overview = new URL("../../../docs/docs/llms-full.txt", import.meta.url);
    expect(errorsIn(readFileSync(overview, "utf8"))).toEqual([]);
  });
});

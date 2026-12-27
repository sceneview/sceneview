import { readdirSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { collectToolAnswers } from "./emit-tool-answers.js";
import { LLMS_TXT } from "../../src/generated/llms-txt.js";
import { validateCode } from "../../src/validator.js";

/**
 * The Kotlin this server answers, and the Kotlin of every public page, must pass its own validator.
 *
 * It takes a second and needs no Android SDK. The full check is `:snippets-check`, in
 * `.github/checks/snippets.sh`: it compiles the answers and some pages.
 */
function kotlinBlocks(markdown: string): string[] {
  const block =
    /(^[ \t]*<!-- notest legacy [^\n]*\n)?^[ \t]*```kotlin([^\n]*)\n([\s\S]*?)^[ \t]*```/gm;
  return [...markdown.matchAll(block)]
    // Code of the library a page helps to leave is marked "legacy".
    .filter(([, legacy, info]) => !legacy && !info.includes("notest"))
    .map(([, , , code]) => code)
    // Counter-examples are labeled, and Kotlin/JS has its own API.
    .filter((code) => !/\bWRONG\b/.test(code) && !/\bXR[A-Z]\w+|WebXR/.test(code));
}

/** Warnings for a user's code, but a mistake in an example. */
const ALSO_REFUSED = new Set([
  "symbols/missing-import",
  "api/shared-model-instance",
  "api/parameter-read-once",
  "api/ignored-scale",
  "api/hdr-file-must-exist",
  "api/change-without-render",
  "ar/anchor-detached-on-dispose",
  "ar/anchor-replaced",
  "ar/camera-exposure-scale",
]);

const ROOT = new URL("../../../", import.meta.url);

/** These pages show older versions or other libraries on purpose. */
const SHOWS_OTHER_CODE = /(?:migration|upgrading-from-2-3|comparison|changelog)\.md$/;

/** `docs/docs/llms-full.txt` is the overview served at sceneview.dev/llms.txt. */
const PAGES = ["docs/docs", "agents"]
  .flatMap((folder) =>
    readdirSync(new URL(folder, ROOT), { recursive: true }).map((file) => `${folder}/${file}`)
  )
  .concat("README.md", "samples/README.md")
  .filter((page) => /\.(?:md|mdc|txt)$/.test(page) && !SHOWS_OTHER_CODE.test(page));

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
      errorsIn(answer.markdown)
        // `migrate_code` answers with the caller's code: its files, and what it does with them.
        .filter(
          (e) =>
            !answer.file.startsWith("migrate_code") ||
            !/^api\/(?:hdr-file|change-without-render)/.test(e)
        )
        .map((error) => `${answer.file}: ${error}`)
    );
    expect(errors).toEqual([]);
  });

  it("in llms.txt", () => {
    expect(errorsIn(LLMS_TXT)).toEqual([]);
  });

  it("in every public page", () => {
    const errors = PAGES.flatMap((page) =>
      errorsIn(readFileSync(new URL(page, ROOT), "utf8")).map((error) => `${page}: ${error}`)
    );
    expect(errors).toEqual([]);
    expect(PAGES.length).toBeGreaterThan(60);
  });
});

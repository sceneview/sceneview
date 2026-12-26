import { spawnSync } from "node:child_process";
import {
  copyFileSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import type { GeneratedRecipe } from "./generated/recipes.js";

const generator = new URL("../scripts/generate-recipes.js", import.meta.url);
const writer = new URL("../scripts/files.js", import.meta.url);
const GITHUB_BLOB_BASE = "https://github.com/sceneview/sceneview/blob/main/samples/recipes";

const SAMPLE_KOTLIN = [
  "import androidx.compose.runtime.Composable",
  "import io.github.sceneview.SceneView",
  "",
  "@Composable",
  "fun ExampleScreen() {",
  "    SceneView {}",
  "}",
].join("\n");

function extractGeneratedRecipes(tsSource: string): GeneratedRecipe[] {
  const match =
    /^export const GENERATED_RECIPES: readonly GeneratedRecipe\[\] = (\[[\s\S]*\]);$/m.exec(
      tsSource
    );
  expect(match, "Expected GENERATED_RECIPES export in generated module").not.toBeNull();
  if (!match) throw new Error("Missing GENERATED_RECIPES export");
  return JSON.parse(match[1]) as GeneratedRecipe[];
}

describe("generate-recipes", () => {
  let root: string;
  let script: string;
  let recipesDir: string;
  let output: string;

  beforeEach(() => {
    root = mkdtempSync(join(tmpdir(), "sceneview-recipes-"));
    script = join(root, "mcp/scripts/generate-recipes.js");
    recipesDir = join(root, "samples/recipes");
    output = join(root, "mcp/src/generated/recipes.ts");
    mkdirSync(dirname(script), { recursive: true });
    mkdirSync(recipesDir, { recursive: true });
    writeFileSync(join(root, "mcp/package.json"), '{"type":"module"}');
    copyFileSync(generator, script);
    copyFileSync(writer, join(root, "mcp/scripts/files.js"));
  });

  afterEach(() => rmSync(root, { recursive: true, force: true }));

  function writeRecipe(name: string, lines: string[]) {
    writeFileSync(join(recipesDir, `${name}.md`), `${lines.join("\n")}\n`, "utf8");
  }

  function runCli(args: string[] = [], env: Record<string, string> = {}) {
    return spawnSync(process.execPath, [script, ...args], {
      env: { ...process.env, ...env },
      encoding: "utf8",
    });
  }

  it("extracts title, intent, prompt, demo, GitHub URL, first Android Kotlin block, and extra Gradle deps", () => {
    writeRecipe("point-and-ask", [
      "# Recipe: Point & Ask",
      "",
      '**Intent:** "Ask AI about the AR camera feed"',
      "",
      '**Prompt:** "Build an AR screen that sends a frame to Gemini Nano."',
      "",
      "**Demo:** `point-and-ask`",
      "",
      "## Android (Kotlin + Jetpack Compose)",
      "",
      "```gradle",
      'implementation("io.github.sceneview:arsceneview:4.82.0")',
      'implementation("com.google.mlkit:genai-prompt:1.0.0")',
      "```",
      "",
      "```kotlin",
      "import androidx.compose.runtime.Composable",
      "import io.github.sceneview.ar.ARSceneView",
      "",
      "@Composable",
      "fun PointAndAsk() {",
      "    ARSceneView {}",
      "}",
      "```",
      "",
      "### Variation (ignored — only the first Kotlin block under ## Android compiles standalone)",
      "",
      "```kotlin",
      "val ignoredVariation = true",
      "```",
      "",
      "## iOS (SwiftUI)",
      "",
      "```swift",
      "struct Ignored {}",
      "```",
    ]);

    const res = runCli();
    expect(res.status, res.stderr).toBe(0);
    expect(res.stdout).toBe("");

    const recipes = extractGeneratedRecipes(readFileSync(output, "utf8"));
    expect(recipes).toEqual([
      {
        id: "point-and-ask",
        title: "Point & Ask",
        intent: "Ask AI about the AR camera feed",
        prompt: "Build an AR screen that sends a frame to Gemini Nano.",
        demo: "point-and-ask",
        sourceUrl: `${GITHUB_BLOB_BASE}/point-and-ask.md`,
        code: [
          "import androidx.compose.runtime.Composable",
          "import io.github.sceneview.ar.ARSceneView",
          "",
          "@Composable",
          "fun PointAndAsk() {",
          "    ARSceneView {}",
          "}",
        ].join("\n"),
        isAr: true,
        extraDependencies: ["com.google.mlkit:genai-prompt:1.0.0"],
        requirements: [],
      },
    ]);
  });

  it("handles a recipe without a demo (`none` or omitted)", () => {
    writeRecipe("camera-exposure", [
      "# Recipe: Camera Exposure",
      "",
      '**Intent:** "Adjust AR camera exposure"',
      '**Prompt:** "Add a slider for AR camera exposure."',
      "**Demo:** `none`",
      "",
      "## Android (Kotlin + Jetpack Compose)",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);
    writeRecipe("custom-shader", [
      "# Recipe: Custom Shader",
      "",
      '**Prompt:** "Apply a custom shader."',
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);

    const res = runCli();
    expect(res.status, res.stderr).toBe(0);
    const recipes = extractGeneratedRecipes(readFileSync(output, "utf8"));
    expect(recipes.map((r) => [r.id, r.demo])).toEqual([
      ["camera-exposure", null],
      ["custom-shader", null],
    ]);
  });

  it("keeps the version a recipe says it needs", () => {
    writeRecipe("model-parts", [
      "# Recipe: Tap a Part",
      "",
      '**Prompt:** "Tap a part."',
      "**Demo:** `none`",
      "",
      "## Android",
      "",
      "Needs SceneView 4.84 or later: `onPartTap` does not exist before it.",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);
    expect(runCli().status).toBe(0);
    const [recipe] = extractGeneratedRecipes(readFileSync(output, "utf8"));
    expect(recipe.requirements).toEqual([
      "SceneView 4.84 or later: `onPartTap` does not exist before it.",
    ]);
  });

  it("handles a recipe without a prompt (with or without intent)", () => {
    writeRecipe("legacy-sample", [
      "# Recipe: Legacy Sample",
      "",
      '**Intent:** "Fallback intent summary"',
      "**Demo:** `legacy`",
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);
    writeRecipe("bare-sample", [
      "# Recipe: Bare Sample",
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);

    const res = runCli();
    expect(res.status, res.stderr).toBe(0);
    const recipes = extractGeneratedRecipes(readFileSync(output, "utf8"));
    expect(recipes).toEqual([
      expect.objectContaining({
        id: "bare-sample",
        title: "Bare Sample",
        intent: null,
        prompt: null,
        demo: null,
      }),
      expect.objectContaining({
        id: "legacy-sample",
        title: "Legacy Sample",
        intent: "Fallback intent summary",
        prompt: null,
        demo: "legacy",
      }),
    ]);
  });

  it("rejects recipe id collisions (separator or case-insensitive duplicates)", () => {
    writeRecipe("model-viewer", [
      "# Recipe: Model Viewer",
      "",
      '**Prompt:** "First."',
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);
    writeRecipe("model_viewer", [
      "# Recipe: Model Viewer Duplicate",
      "",
      '**Prompt:** "Second."',
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);

    const res = runCli();
    expect(res.status).toBe(1);
    expect(res.stderr).toMatch(/id collision/i);
    expect(existsSync(output)).toBe(false);
  });

  it("fails when a recipe has no Kotlin block under ## Android", () => {
    writeRecipe("broken", [
      "# Recipe: Broken",
      "",
      '**Prompt:** "Missing Android code"',
      "",
      "## iOS",
      "",
      "```swift",
      "struct Broken {}",
      "```",
    ]);

    const res = runCli();
    expect(res.status).toBe(1);
    expect(res.stderr).toContain(
      "broken.md: expected a non-empty ```kotlin block under ## Android"
    );
    expect(existsSync(output)).toBe(false);
  });

  it("writes a deterministic module, logs only to stderr, and detects drift in --check mode", () => {
    writeRecipe("z-second", [
      "# Recipe: Second",
      "",
      '**Prompt:** "Second recipe."',
      "**Demo:** `none`",
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);
    writeRecipe("a-first", [
      "# Recipe: First",
      "",
      '**Intent:** "First intent"',
      "**Demo:** `first-demo`",
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);

    // Missing output fails --check without writing anything.
    const checkMissing = runCli(["--check"]);
    expect(checkMissing.status).toBe(1);
    expect(checkMissing.stderr).toContain("is missing");
    expect(existsSync(output)).toBe(false);

    // Normal generation writes the module and keeps stdout clean for `npm pack --json`.
    const writeRes = runCli();
    expect(writeRes.status, writeRes.stderr).toBe(0);
    expect(writeRes.stdout).toBe("");
    expect(writeRes.stderr).toContain("2 recipes");

    const written = readFileSync(output, "utf8");
    const parsed = extractGeneratedRecipes(written);
    expect(parsed.map((r) => r.id)).toEqual(["a-first", "z-second"]);

    // --check succeeds when up to date.
    const checkFresh = runCli(["--check"]);
    expect(checkFresh.status, checkFresh.stderr).toBe(0);
    expect(checkFresh.stdout).toBe("");

    // Editing a recipe makes --check fail without modifying the generated file.
    writeRecipe("z-second", [
      "# Recipe: Second Updated",
      "",
      '**Prompt:** "Updated prompt."',
      "**Demo:** `none`",
      "",
      "## Android",
      "",
      "```kotlin",
      SAMPLE_KOTLIN,
      "```",
    ]);

    const checkDrifted = runCli(["--check"]);
    expect(checkDrifted.status).toBe(1);
    expect(checkDrifted.stderr).toContain("is out of date");
    expect(readFileSync(output, "utf8")).toBe(written);
  });

  it("exits non-zero on unknown arguments or missing recipes directory", () => {
    const badArg = runCli(["--bogus"]);
    expect(badArg.status).toBe(1);
    expect(badArg.stderr).toContain("Unknown argument");

    rmSync(recipesDir, { recursive: true, force: true });
    const missingDir = runCli();
    expect(missingDir.status).toBe(1);
    expect(missingDir.stderr).toContain("could not locate samples/recipes");
  });
});

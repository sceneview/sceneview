#!/usr/bin/env node
/**
 * Generate `src/generated/recipes.ts` from `samples/recipes/*.md`.
 *
 * `samples/recipes/*.md` is the single source of truth for copyable Android
 * samples: CI compiles the first Kotlin block under `## Android` in every file
 * against the real SceneView library (`:snippets-check`), and
 * `tools/generate-recipes-index.mjs` indexes them into `llms.txt` and the
 * agent skill. Embedding them as a static TypeScript module lets both the
 * stdio npm package and the Cloudflare Workers gateway serve the compiled
 * code with zero runtime filesystem access.
 *
 * Search order for the recipes directory (mirrors generate-llms-txt.js):
 *   1. SCENEVIEW_RECIPES_DIR env var (absolute path)
 *   2. ../samples/recipes (repo root, canonical monorepo layout)
 *   3. ./samples/recipes (standalone package fallback)
 *
 * Usage:
 *   node scripts/generate-recipes.js          # write src/generated/recipes.ts
 *   node scripts/generate-recipes.js --check  # exit non-zero if missing or stale
 *
 * Wired into `prebuild`, `prepare`, and `test` in package.json. The generated
 * file is `.gitignore`d (same no-committed-generated-artefact rule as
 * `llms-txt.ts`, `api-surface.ts`, and `symbols.ts` — #1928, #2760).
 */

import { existsSync, readdirSync, readFileSync, realpathSync } from "node:fs";
import { basename, dirname, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { write } from "./files.js";

export const GITHUB_BLOB_BASE = "https://github.com/sceneview/sceneview/blob/main/samples/recipes";

const __dirname = dirname(fileURLToPath(import.meta.url));
const defaultMcpRoot = resolve(__dirname, "..");

function stripOuterQuotes(value) {
  const trimmed = value.trim();
  if (
    (trimmed.startsWith('"') && trimmed.endsWith('"')) ||
    (trimmed.startsWith("“") && trimmed.endsWith("”"))
  ) {
    return trimmed.slice(1, -1).trim();
  }
  return trimmed;
}

function extractField(text, label) {
  const pattern = new RegExp(`^\\*\\*${label}:\\*\\*\\s*(.+?)\\s*$`, "m");
  const match = text.match(pattern);
  if (!match) return null;
  const cleaned = stripOuterQuotes(match[1]);
  return cleaned.length > 0 ? cleaned : null;
}

function extractDemo(text) {
  const match = text.match(/^\*\*Demo:\*\*\s*(.+?)\s*$/m);
  if (!match) return null;
  const cleaned = match[1].trim().replace(/^`+/, "").replace(/`+$/, "").trim();
  if (!cleaned || /^none$/i.test(cleaned)) return null;
  return cleaned;
}

/**
 * Extract the first ```kotlin block under `## Android` (matching
 * `tools/extract-doc-snippets.js` so the served snippet is byte-for-byte
 * identical to what `:snippets-check` compiles in CI), plus any non-SceneView
 * Gradle `implementation("...")` coordinates declared in an adjacent
 * ```gradle block under the same `## Android` section.
 */
export function extractAndroidBlocks(markdown) {
  const lines = markdown.replace(/\r\n/g, "\n").split("\n");
  let i = 0;
  if (lines[0] !== undefined && lines[0].trim() === "---") {
    const closeIdx = lines.findIndex((line, idx) => idx > 0 && line.trim() === "---");
    if (closeIdx !== -1) i = closeIdx + 1;
  }

  let section = "";
  let inBlock = false;
  let blockLang = "";
  let buf = [];
  let kotlinCode = null;
  const extraDependencies = [];
  const requirements = [];

  for (; i < lines.length; i++) {
    const line = lines[i];
    if (!inBlock && line.startsWith("## ") && !line.startsWith("### ")) {
      section = line;
      continue;
    }

    if (!inBlock) {
      const fence = line.match(/^```([a-zA-Z0-9_-]*)\b/);
      if (fence) {
        inBlock = true;
        blockLang = fence[1].toLowerCase();
        buf = [];
      }
      continue;
    }

    if (line.startsWith("```")) {
      inBlock = false;
      const isAndroidSection = /^## Android\b/.test(section);
      if (isAndroidSection) {
        const body = buf.join("\n");
        if (blockLang === "kotlin" && kotlinCode === null) {
          kotlinCode = body;
        } else if (blockLang === "gradle" && kotlinCode === null) {
          // Setup notes the recipe writes as Gradle comments, e.g. "// minSdk 26+".
          for (const note of body.matchAll(/^\s*\/\/\s*(.*\bminSdk\b.*)$/gm)) {
            requirements.push(note[1].trim());
          }
          for (const depMatch of body.matchAll(/\bimplementation\(\s*["']([^"']+)["']\s*\)/g)) {
            const coord = depMatch[1];
            if (!coord.startsWith("io.github.sceneview:") && !extraDependencies.includes(coord)) {
              extraDependencies.push(coord);
            }
          }
        }
      }
      continue;
    }

    buf.push(line);
  }

  // "Needs SceneView 4.84 or later: …", for code that the versions before do not compile.
  const needs = markdown.match(/^Needs (SceneView \d+\.\d+ or later\b.*)$/m);
  if (needs) requirements.unshift(needs[1]);

  // The snippet-check module provides Material 3; an app may not have it.
  if (kotlinCode && /\bimport\s+androidx\.compose\.material3\./.test(kotlinCode)) {
    requirements.push(
      "Jetpack Compose Material 3 (`androidx.compose.material3:material3`); SceneView does not bring it."
    );
  }

  return { kotlinCode, extraDependencies, requirements };
}

/**
 * Parse a single `samples/recipes/<id>.md` file into a structured recipe.
 */
export function parseRecipeMarkdown(markdown, id) {
  const normalized = markdown.replace(/\r\n/g, "\n");
  const headingMatch = normalized.match(/^#\s+(.+?)\s*$/m);
  const rawTitle = headingMatch ? headingMatch[1].trim() : id;
  const title = rawTitle.replace(/^Recipe:\s*/i, "").trim() || id;

  const intent = extractField(normalized, "Intent");
  const prompt = extractField(normalized, "Prompt");
  const demo = extractDemo(normalized);
  const { kotlinCode, extraDependencies, requirements } = extractAndroidBlocks(normalized);

  if (!kotlinCode?.trim()) {
    throw new Error(`${id}.md: expected a non-empty \`\`\`kotlin block under ## Android`);
  }

  const isAr =
    /\bimport\s+(?:io\.github\.sceneview\.ar\.|com\.google\.ar\.core\.)/.test(kotlinCode) ||
    /\b(?:ARSceneView|AutoPlacementScene)\s*\(/.test(kotlinCode);

  return {
    id,
    title,
    intent,
    prompt,
    demo,
    sourceUrl: `${GITHUB_BLOB_BASE}/${id}.md`,
    code: kotlinCode,
    isAr,
    extraDependencies,
    requirements,
  };
}

/**
 * Validate that no two recipes claim the same normalized ID (case-insensitive,
 * matching `tools/extract-doc-snippets.js`'s slug normalization so two files
 * like `model-viewer.md` and `model_viewer.md` or `Model-Viewer.md` fail fast).
 */
export function assertUniqueRecipeIds(recipes) {
  const seen = new Map();
  for (const recipe of recipes) {
    const key = recipe.id.toLowerCase().replace(/[^a-z0-9]/g, "_");
    const prev = seen.get(key);
    if (prev !== undefined) {
      throw new Error(
        `Recipe id collision: "${recipe.id}" collides with "${prev}" (normalized slug "${key}").`
      );
    }
    seen.set(key, recipe.id);
  }
}

/**
 * Read and parse every `*.md` recipe under `recipesDir` in deterministic order.
 */
export function readRecipes(recipesDir) {
  const files = readdirSync(recipesDir)
    .filter((name) => name.endsWith(".md"))
    .sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

  if (files.length === 0) {
    throw new Error(`No recipe Markdown files found in ${recipesDir}`);
  }

  const recipes = files.map((fileName) => {
    const id = basename(fileName, ".md");
    const content = readFileSync(resolve(recipesDir, fileName), "utf8");
    return parseRecipeMarkdown(content, id);
  });

  assertUniqueRecipeIds(recipes);
  return recipes;
}

/**
 * Render the TypeScript source for `src/generated/recipes.ts`.
 */
export function renderRecipesModule(recipes) {
  assertUniqueRecipeIds(recipes);

  const header = [
    "// Auto-generated by scripts/generate-recipes.js — DO NOT EDIT BY HAND.",
    "//",
    "// Source of truth: samples/recipes/*.md (compiled in CI by :snippets-check).",
    "// Re-run `node scripts/generate-recipes.js` (or `npm run build`) to refresh.",
    "",
    "export interface GeneratedRecipe {",
    "  readonly id: string;",
    "  readonly title: string;",
    "  readonly intent: string | null;",
    "  readonly prompt: string | null;",
    "  readonly demo: string | null;",
    "  readonly sourceUrl: string;",
    "  readonly code: string;",
    "  readonly isAr: boolean;",
    "  readonly extraDependencies: readonly string[];",
    "  readonly requirements?: readonly string[];",
    "}",
    "",
  ].join("\n");

  const body = `export const GENERATED_RECIPES: readonly GeneratedRecipe[] = ${JSON.stringify(recipes, null, 2)};\n`;
  return `${header}\n${body}`;
}

export function locateRecipesDir(mcpRoot = defaultMcpRoot) {
  const candidates = [
    process.env.SCENEVIEW_RECIPES_DIR,
    resolve(mcpRoot, "..", "samples", "recipes"),
    resolve(mcpRoot, "samples", "recipes"),
  ].filter(Boolean);

  for (const candidate of candidates) {
    if (existsSync(candidate)) return candidate;
  }

  throw new Error(
    `[generate-recipes] could not locate samples/recipes directory. Tried:\n  ${candidates.join("\n  ")}`
  );
}

export function syncRecipes({ recipesDir, outFile, check = false }) {
  const recipes = readRecipes(recipesDir);
  const rendered = renderRecipesModule(recipes);

  if (check) {
    if (!existsSync(outFile)) {
      return { recipes, drifted: true, missing: true };
    }
    const current = readFileSync(outFile, "utf8");
    return { recipes, drifted: current !== rendered, missing: false };
  }

  write(outFile, rendered);
  return { recipes, drifted: false, missing: false };
}

function main(argv) {
  const args = new Set(argv);
  const check = args.has("--check");
  args.delete("--check");
  if (args.size > 0) {
    console.error(
      `[generate-recipes] Unknown argument(s): ${[...args].join(" ")}\n` +
        "Usage: node scripts/generate-recipes.js [--check]"
    );
    process.exit(1);
  }

  const recipesDir = locateRecipesDir(defaultMcpRoot);
  const outFile = resolve(
    process.env.SCENEVIEW_RECIPES_OUT || resolve(defaultMcpRoot, "src", "generated", "recipes.ts")
  );

  const { recipes, drifted, missing } = syncRecipes({ recipesDir, outFile, check });

  if (check) {
    if (drifted) {
      const reason = missing ? "is missing" : "is out of date with samples/recipes/*.md";
      console.error(
        `::error::${outFile} ${reason}. Run \`node scripts/generate-recipes.js\` (or \`npm run build\`) in mcp/.`
      );
      process.exit(1);
    }
    // Log to stderr, never stdout (see generate-llms-txt.js / #1113).
    console.error(`[generate-recipes] up to date (${recipes.length} recipes from ${recipesDir})`);
    return;
  }

  // Log to stderr, never stdout (`npm pack --dry-run --json` reads stdout — #1113).
  console.error(
    `[generate-recipes] wrote ${outFile} (${recipes.length} recipes from ${recipesDir})`
  );
}

function isMainModule() {
  if (!process.argv[1]) return false;
  const selfPath = fileURLToPath(import.meta.url);
  try {
    return realpathSync(selfPath) === realpathSync(process.argv[1]);
  } catch {
    return import.meta.url === pathToFileURL(resolve(process.argv[1])).href;
  }
}

if (isMainModule()) {
  try {
    main(process.argv.slice(2));
  } catch (err) {
    console.error(`[generate-recipes] ${err instanceof Error ? err.message : String(err)}`);
    process.exit(1);
  }
}

#!/usr/bin/env node
/**
 * Generate the copyable-samples Markdown index from `samples/recipes/*.md`
 * (the single source of truth) and inject it between markers in:
 *   - agents/sceneview/references/recipes.md
 *   - llms.txt
 * and the recipe pages of the site (see tools/recipe-pages.mjs).
 * It also copies the "next calls" of README.md, in 3D and in AR, to the pages that an assistant reads instead of it,
 * and the 3D file to the rendering tests, which show it on a phone every night.
 *
 * Usage:
 *   node tools/generate-recipes-index.mjs          # update the index and the pages
 *   node tools/generate-recipes-index.mjs --check  # exit non-zero on drift (CI)
 *
 * Pure Node, zero dependencies.
 */

import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { basename, dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { syncRecipePages } from './recipe-pages.mjs';

export const START_MARKER = '<!-- recipes-index:start -->';
export const END_MARKER = '<!-- recipes-index:end -->';
export const GITHUB_BLOB_BASE =
  'https://github.com/sceneview/sceneview/blob/main/samples/recipes';
export const DEFAULT_TARGETS = [
  'agents/sceneview/references/recipes.md',
  'llms.txt',
];
/** The full reference (whence the MCP server and gpt/), sceneview.dev/llms.txt and the skill. */
export const NEXT_CALLS_TARGETS = ['llms.txt', 'docs/docs/llms-full.txt', 'agents/sceneview/SKILL.md'];
/** The 3D file as an app has it, for NextCallsRenderTest. */
export const NEXT_CALLS_FILE = 'sceneview/src/androidTest/java/io/github/sceneview/readme/BikeScreen.kt';

function stripOuterQuotes(value) {
  const trimmed = value.trim();
  if (
    (trimmed.startsWith('"') && trimmed.endsWith('"')) ||
    (trimmed.startsWith('“') && trimmed.endsWith('”'))
  ) {
    return trimmed.slice(1, -1).trim();
  }
  return trimmed;
}

function extractField(text, label) {
  const pattern = new RegExp(`^\\*\\*${label}:\\*\\*\\s*(.+?)\\s*$`, 'm');
  const match = text.match(pattern);
  if (!match) return null;
  const cleaned = stripOuterQuotes(match[1]);
  return cleaned.length > 0 ? cleaned : null;
}

function extractDemo(text) {
  const match = text.match(/^\*\*Demo:\*\*\s*(.+?)\s*$/m);
  if (!match) return null;
  const cleaned = match[1].trim().replace(/^`+/, '').replace(/`+$/, '').trim();
  if (!cleaned || /^none$/i.test(cleaned)) return null;
  return cleaned;
}

export function parseRecipe(markdown, id) {
  const normalized = markdown.replace(/\r\n/g, '\n');
  const headingMatch = normalized.match(/^#\s+(.+?)\s*$/m);
  const rawTitle = headingMatch ? headingMatch[1].trim() : id;
  const title = rawTitle.replace(/^Recipe:\s*/i, '').trim() || id;

  const prompt = extractField(normalized, 'Prompt');
  const intent = extractField(normalized, 'Intent');
  const demo = extractDemo(normalized);
  const url = `${GITHUB_BLOB_BASE}/${id}.md`;

  return { id, title, prompt, intent, demo, url };
}

export function formatRecipeEntry(recipe) {
  const link = `[${recipe.title}](${recipe.url})`;
  const description = recipe.prompt ?? recipe.intent;
  const demoSuffix = recipe.demo ? ` (demo: \`${recipe.demo}\`)` : '';
  return description
    ? `- ${link}: ${description}${demoSuffix}`
    : `- ${link}${demoSuffix}`;
}

export function readRecipes(recipesDir) {
  const files = readdirSync(recipesDir)
    .filter((name) => name.endsWith('.md'))
    .sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

  return files.map((fileName) => {
    const id = basename(fileName, '.md');
    const content = readFileSync(resolve(recipesDir, fileName), 'utf8');
    return parseRecipe(content, id);
  });
}

export function replaceBetweenMarkers(content, lines, fileLabel = 'target', name = 'recipes-index') {
  const start = `<!-- ${name}:start -->`;
  const end = `<!-- ${name}:end -->`;
  const startMatch = content.match(new RegExp(`^([ \\t]*)${start}`, 'm'));
  if (!startMatch) {
    throw new Error(`Missing start marker ${start} in ${fileLabel}`);
  }
  const indent = startMatch[1];
  const startMarkerEnd = startMatch.index + startMatch[0].length;
  const restAfterStart = content.slice(startMarkerEnd);

  if (restAfterStart.includes(start)) {
    throw new Error(`Multiple start markers ${start} in ${fileLabel}`);
  }

  const endMatch = restAfterStart.match(new RegExp(`^[ \\t]*${end}`, 'm'));
  if (!endMatch) {
    throw new Error(`Missing end marker ${end} in ${fileLabel}`);
  }
  const endMarkerEnd = startMarkerEnd + endMatch.index + endMatch[0].length;
  if (content.slice(endMarkerEnd).includes(end)) {
    throw new Error(`Multiple end markers ${end} in ${fileLabel}`);
  }

  const eol = content.includes('\r\n') ? '\r\n' : '\n';
  const body = lines.map((line) => `${indent}${line}`).join(eol);
  const replacement =
    body.length > 0
      ? `${eol}${body}${eol}${indent}${end}`
      : `${eol}${indent}${end}`;

  return content.slice(0, startMarkerEnd) + replacement + content.slice(endMarkerEnd);
}

export function syncRecipesIndex({
  repoRoot,
  check = false,
  recipesDir = resolve(repoRoot, 'samples/recipes'),
  targets = DEFAULT_TARGETS,
} = {}) {
  const recipes = readRecipes(recipesDir);
  const lines = recipes.map(formatRecipeEntry);
  const drifted = [];
  const updated = [];

  for (const relPath of targets) {
    const absPath = resolve(repoRoot, relPath);
    const current = readFileSync(absPath, 'utf8');
    const next = replaceBetweenMarkers(current, lines, relPath);
    if (next !== current) {
      drifted.push(relPath);
      if (!check) {
        writeFileSync(absPath, next, 'utf8');
        updated.push(relPath);
      }
    }
  }

  return { recipes, lines, drifted, updated };
}

export function syncNextCalls({ repoRoot, check = false, targets = NEXT_CALLS_TARGETS, file = NEXT_CALLS_FILE }) {
  const readme = readFileSync(resolve(repoRoot, 'README.md'), 'utf8');
  const blocks = ['next-calls', 'next-calls-ar'].map((name) => {
    const block = readme.match(new RegExp(`<!-- ${name}:start -->\\n([\\s\\S]*?)\\n<!-- ${name}:end -->`));
    if (!block) throw new Error(`README.md: no ${name} markers`);
    return [name, block[1].split('\n')];
  });
  const code = blocks[0][1].join('\n').match(/```kotlin\n([\s\S]*?)```/)[1];
  return [...targets, file].filter((relPath) => {
    const absPath = resolve(repoRoot, relPath);
    const current = readFileSync(absPath, 'utf8');
    const next = relPath === file
      ? `// Copied from README.md by tools/generate-recipes-index.mjs.\npackage io.github.sceneview.readme\n\n${code}`
      : blocks.reduce((text, [name, lines]) => replaceBetweenMarkers(text, lines, relPath, name), current);
    if (next !== current && !check) writeFileSync(absPath, next, 'utf8');
    return next !== current;
  });
}

function main(argv) {
  const args = new Set(argv);
  const check = args.has('--check');
  args.delete('--check');
  if (args.size > 0) {
    console.error(
      `Unknown argument(s): ${[...args].join(' ')}\n` +
        'Usage: node tools/generate-recipes-index.mjs [--check]',
    );
    process.exit(1);
  }

  const scriptDir = dirname(fileURLToPath(import.meta.url));
  const repoRoot = resolve(scriptDir, '..');
  const { recipes, drifted, updated } = syncRecipesIndex({ repoRoot, check });
  const site = syncRecipePages({ repoRoot, recipes, check });
  const copies = syncNextCalls({ repoRoot, check });
  drifted.push(...site.drifted, ...copies);
  if (!check) updated.push(...site.drifted, ...copies);

  if (check) {
    if (drifted.length > 0) {
      for (const file of drifted) {
        console.error(
          `::error::${file} is out of date with ${copies.includes(file) ? 'README.md' : 'samples/recipes/*.md'}`,
        );
      }
      console.error(
        'Run `node tools/generate-recipes-index.mjs` (and `bash tools/sync-antigravity-plugin.sh`) and commit.',
      );
      process.exit(1);
    }
    console.log(
      `Recipes index up to date (${recipes.length} recipes across ${DEFAULT_TARGETS.length} files), and ${site.pages} pages of the site.`,
    );
    return;
  }

  if (updated.length === 0) {
    console.log(`Recipes index already up to date (${recipes.length} recipes).`);
  } else {
    console.log(
      `Updated recipes index (${recipes.length} recipes): ${updated.join(', ')}`,
    );
  }
}

if (
  process.argv[1] &&
  import.meta.url === pathToFileURL(resolve(process.argv[1])).href
) {
  main(process.argv.slice(2));
}

#!/usr/bin/env node
/**
 * Compares the API listings of the AI-first docs with the source.
 *
 * A listing is a `fun` without a body in a ```kotlin block, like the signature of `ModelNode` in
 * llms.txt. `:snippets-check` stubs them with TODO(), so the compiler never sees that a parameter
 * was renamed, that a default changed, or that the listing misses half of the parameters.
 *
 *   node tools/check-doc-signatures.mjs [file…]
 *
 * It reports, for the closest overload in the source: an unknown function, an unknown or a missing
 * parameter, and a default or a type that differs. To shorten a listing on purpose, write `...` as a
 * parameter, or start a comment line of the parameter list with it: missing optional parameters are
 * then accepted. A default written `{ … }` matches any lambda.
 *
 * Types and defaults are compared as text, after removing qualifiers and resolving constants.
 * Blocks under a Swift or Web heading, and ```kotlin notest blocks, are not read.
 *
 * It also wants the import line of every public composable that is not in one of the two packages
 * where llms.txt says to look: an agent guesses the package it does not read. `:snippets-check`
 * cannot see this, because it imports every package itself.
 */
import { readdirSync, readFileSync } from "node:fs";
import { basename, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { declarations } from "./api-surface/kotlin.mjs";

const root = fileURLToPath(new URL("../", import.meta.url));
const SOURCE_DIRS = [
  "sceneview/src/main/java",
  "arsceneview/src/main/java",
  "arsceneview-depth-ml/src/main/java",
  "arsceneview/src/release/java",
  "sceneview-core/src/commonMain/kotlin",
  "sceneview-core/src/androidMain/kotlin",
  "sceneview-compose/src/commonMain/kotlin",
  "sceneview-compose/src/androidMain/kotlin",
];
const DOCS = ["llms.txt", "docs/docs/nodes.md"]; // The other docs hold no listing.
/** Parameters that only keep old calls compiling: the docs leave them out. */
const IGNORED = new Set(["ARSceneView.planeRendererVersion"]);
const OTHER_PLATFORM = /Swift|SceneView Web|\bWeb\b|Kotlin\/JS|Flutter|React Native/;

const kotlinFiles = (dir) =>
  readdirSync(dir, { withFileTypes: true, recursive: true })
    .filter((entry) => entry.isFile() && entry.name.endsWith(".kt"))
    .map((entry) => join(entry.parentPath, entry.name));

// ── Source ───────────────────────────────────────────────────────────────────

/** name → functions; CONSTANT → [{ file, value }]. */
const functions = new Map();
const constants = new Map();
const internal = new Set();
const push = (map, key, value) => map.set(key, [...(map.get(key) ?? []), value]);

for (const file of SOURCE_DIRS.flatMap((dir) => kotlinFiles(join(root, dir)))) {
  const source = readFileSync(file, "utf8");
  for (const item of declarations(source, file, { every: true })) {
    if (!item.args) continue;
    if (item.hidden?.match(/private|protected|internal/)) internal.add(item.name);
    else push(functions, item.name, item);
  }
  for (const [, name, value] of source.matchAll(
    /^\s*(?:public |internal |private )?(?:const )?val (k[A-Z]\w+|[A-Z][A-Z0-9_]+)(?:\s*:\s*[\w.<>?]+)?\s*=\s*(.+?)\s*(?:\/\/.*)?$/gm
  )) {
    push(constants, name, { file: basename(file, ".kt"), value });
  }
}

// ── Text comparison ──────────────────────────────────────────────────────────

/** Drops packages, outer classes, `Impl` aliases and number spelling. */
const simplify = (text) =>
  text
    .replace(/\b(?:[a-z]\w*\.){2,}(?=[A-Za-z])/g, "")
    .replace(/\b([A-Z]\w*?)Impl\b/g, "$1")
    .replace(/\bFilament(Scene|View|Box)\b/g, "$1")
    .replace(/(?<=\d)_(?=\d)/g, "")
    .replace(/\b(\d+)\.(\d*?)0+(?=f\b|\b)/g, (_, whole, rest) => (rest ? `${whole}.${rest}` : whole))
    .replace(/,\)/g, ")")
    .replace(/\s+/g, "");

const type = (text) =>
  simplify(text)
    .replace(/\b(?:[A-Z]\w*\.)+(?=[A-Z])/g, "")
    .replace(/@\w+(?:\([^)]*\))?/g, "")
    // `(frameTimeNanos: Long) -> Unit` and `(Long) -> Unit` are one type.
    .replace(/([(,])\w+:/g, "$1");

/** `Position(x=0f)`, `Position(0f,0f,0f)` and `Position()` are one value. */
const vectors = (text) =>
  text.replace(/\b(Position|Rotation|Direction|Scale|Float3)\(([^()]*)\)/g, (all, name, list) => {
    const parts = list ? list.split(",") : [];
    if (name === "Scale" && parts.length === 1 && !parts[0].includes("=")) return all;
    const xyz = ["0f", "0f", "0f"];
    parts.forEach((part, i) => {
      const [, axis, value] = /^(?:([xyz])=)?(.+)$/.exec(part);
      xyz[axis ? "xyz".indexOf(axis) : i] = value;
    });
    return `${name}(${xyz})`;
  });

function sameDefault(doc, source, depth = 0) {
  const [a, b] = [doc, source].map((text) => vectors(simplify(text)));
  if (a === b || (/^\{(?:…|\.\.\.)\}$/.test(a) && b.startsWith("{"))) return true;
  // A default that calls an internal function cannot be quoted: the doc gives its public equivalent.
  if (internal.has(/^\w+(?=\()/.exec(b)?.[0])) return true;
  const last = (text) => text.split(".").pop();
  if (/^[\w.]+$/.test(a) && /^[\w.]+$/.test(b) && last(a) === last(b) && !/^\d/.test(a)) return true;
  const path = /^(?:([\w.]+)\.)?(k[A-Z]\w+|[A-Z][A-Z0-9_]+)$/.exec(b);
  if (!path || depth > 3) return false;
  const owner = path[1]?.split(".").pop();
  const all = constants.get(path[2]) ?? [];
  const own = all.filter(({ file }) => file === owner);
  return (own.length ? own : all).some(({ value }) => sameDefault(doc, value, depth + 1));
}

function parameter(text) {
  const [, name, rest] =
    /^(?:@[\w.]+(?:\([^)]*\))?\s*|vararg |noinline |crossinline |private |override |va[lr] )*(\w+)\s*:([\s\S]*)$/.exec(
      text
    ) ?? [];
  if (!name) return null;
  // The default starts at the first `=` outside brackets; `->` and `>=` are not one.
  let depth = 0;
  for (let i = 0; i < rest.length; i++) {
    if ("([{".includes(rest[i])) depth++;
    if (")]}".includes(rest[i])) depth--;
    if (rest[i] === "=" && !depth && rest[i + 1] !== "=") {
      return { name, type: rest.slice(0, i).trim(), value: rest.slice(i + 1).trim() };
    }
  }
  return { name, type: rest.trim() };
}

function differences(listing, source, partial) {
  const real = new Map(source.args.map(parameter).map((p) => [p?.name, p]));
  const listed = listing.args.map(parameter).filter(Boolean);
  const result = [];
  for (const p of listed) {
    const r = real.get(p.name);
    if (!r) {
      result.push({ weight: 10, text: `no parameter \`${p.name}\`` });
      continue;
    }
    if (type(p.type) !== type(r.type)) {
      result.push({ weight: 3, text: `\`${p.name}\` is \`${r.type}\`, not \`${p.type}\`` });
    }
    if (p.value === undefined && r.value !== undefined) {
      result.push({ weight: 1, text: `\`${p.name}\` is optional: \`= ${r.value}\`` });
    } else if (p.value !== undefined && r.value === undefined) {
      result.push({ weight: 2, text: `\`${p.name}\` is required: it has no default` });
    } else if (p.value !== undefined && !sameDefault(p.value, r.value)) {
      result.push({ weight: 1, text: `\`${p.name}\` defaults to \`${r.value}\`, not \`${p.value}\`` });
    }
  }
  const names = new Set(listed.map((p) => p.name));
  for (const [name, r] of real) {
    if (names.has(name) || IGNORED.has(`${listing.name}.${name}`)) continue;
    if (r.value === undefined) result.push({ weight: 5, text: `misses the required \`${name}\`` });
    else if (!partial) result.push({ weight: 2, text: `misses \`${name}: ${r.type} = ${r.value}\`` });
  }
  return result;
}

// ── Docs ─────────────────────────────────────────────────────────────────────

function* kotlinBlocks(text) {
  let h2 = "";
  let h3 = "";
  let block;
  for (const [i, line] of text.split("\n").entries()) {
    const fence = /^\s*```(\w*)(.*)$/.exec(line);
    if (block) {
      if (fence) {
        if (block.read) yield block;
        block = undefined;
      } else block.lines.push(line);
    } else if (fence) {
      const read =
        fence[1] === "kotlin" &&
        !fence[2].includes("notest") &&
        !OTHER_PLATFORM.test(h2) &&
        !OTHER_PLATFORM.test(h3);
      block = { read, start: i + 2, lines: [] };
    } else if (/^##? /.test(line)) [h2, h3] = [line, ""];
    else if (/^###+ /.test(line)) h3 = line;
  }
}

const lineOf = (text, index) => text.slice(0, index).split("\n").length;
const problems = [];
let checked = 0;
let parameters = 0;

for (const file of process.argv.length > 2 ? process.argv.slice(2) : DOCS) {
  for (const { start, lines } of kotlinBlocks(readFileSync(join(root, file), "utf8"))) {
    const code = lines.join("\n");
    let listings;
    try {
      listings = declarations(`package doc\n${code}`, "Doc.kt", { every: true });
    } catch {
      continue; // Pseudo-code, such as `SceneView(…)`.
    }
    const read = new Map(); // name → offset after its last listing, for the overloads
    for (const listing of listings) {
      if (!listing.args || listing.name === "<init>") continue;
      const from = read.get(listing.name) ?? 0;
      const match = new RegExp(`\\bfun\\s[^(\\n]*\\b${listing.name}\\s*\\(`).exec(code.slice(from));
      const at = from + (match?.index ?? 0);
      read.set(listing.name, at + (match?.[0].length ?? 0));
      if (listing.body) continue;
      const where = `${relative(root, join(root, file))}:${start + lineOf(code, at) - 1}`;
      const candidates = functions.get(listing.name);
      if (!candidates) {
        problems.push(`${where} \`${listing.name}\` is not in the source`);
        continue;
      }
      checked++;
      parameters += listing.args.length;
      const end = code.indexOf("\n)", at);
      const partial =
        listing.args.some((arg) => /^(?:…|\.\.\.)/.test(arg)) ||
        /^\s*(?:\/\/|\/\*)\s*(?:…|\.\.\.)/m.test(code.slice(at, end < 0 ? undefined : end));
      const best = candidates
        .map((candidate) => differences(listing, candidate, partial))
        .sort((a, b) => sum(a) - sum(b))[0];
      problems.push(...best.map(({ text }) => `${where} \`${listing.name}\`: ${text}`));
    }
  }
}

// ── Imports ──────────────────────────────────────────────────────────────────

const ROOT_PACKAGE = /^io\.github\.sceneview(?:\.ar|\.compose)?$/;
if (process.argv.length === 2) {
  const imported = new Set(
    readFileSync(join(root, "llms.txt"), "utf8").match(/(?<=^import )[\w.]+/gm)
  );
  for (const [name, overloads] of functions) {
    const inScope = overloads.filter(({ owner }) => owner.endsWith("Scope"));
    for (const { args, attrs, owner, pkg } of overloads) {
      if (!attrs.includes("@Composable") || ROOT_PACKAGE.test(pkg)) continue;
      // `SceneView { }` already has it, unless the function to import takes more parameters.
      const names = args.map((arg) => parameter(arg)?.name);
      const covers = (member) => {
        const own = new Set(member.args.map((arg) => parameter(arg)?.name));
        return names.every((each) => own.has(each));
      };
      if (inScope.some(covers)) continue;
      // A function of an `object` is imported through it.
      const path = `${owner.endsWith("Kt") ? pkg : owner}.${name}`;
      if (imported.has(path)) continue;
      imported.add(path); // Once for all the overloads.
      problems.push(`llms.txt "Imports" misses \`import ${path}\``);
    }
  }
}

function sum(list) {
  return list.reduce((total, { weight }) => total + weight, 0);
}

for (const problem of problems) console.error(problem);
console.log(`${checked} listings, ${parameters} parameters, ${problems.length} differences.`);
if (process.argv.length === 2 && checked < 100) {
  console.error("Fewer than 100 listings were read: llms.txt or the parser changed shape.");
  process.exit(1);
}
if (problems.length) process.exit(1);

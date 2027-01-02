#!/usr/bin/env node
/**
 * Compares the API listings of the AI-first docs with the source.
 *
 * A listing is a `fun` without a body in a ```kotlin block, like the signature of `ModelNode` in
 * llms.txt, or a class with the name of one of ours. `:snippets-check` stubs the first with TODO()
 * and lets the second hide the real class, so the compiler never sees that a parameter was renamed,
 * that a default changed, or that the listing misses half of the parameters.
 *
 *   node tools/check-doc-signatures.mjs [file…]
 *
 * It reports, for the closest overload in the source: an unknown function, an unknown or a missing
 * parameter, and a default or a type that differs. To shorten a listing on purpose, write `...` as a
 * parameter, or start a comment line of the parameter list with it: missing optional parameters are
 * then accepted. A default written `{ … }` matches any lambda.
 *
 * A signature quoted in a sentence, such as `stopAnimation(animationIndex: Int)`, must match too,
 * and a type named in a sentence must not be internal.
 *
 * Types and defaults are compared as text, after removing qualifiers and resolving constants.
 * Blocks under an iOS, Swift or Web heading are not read, nor ```kotlin notest blocks, unless the
 * reason says that they are a listing.
 *
 * Under a listing, it wants one line that names the parameters the composable reads only when it
 * creates its node. A slider wired to one of them compiles, runs, and does nothing.
 *
 * In llms.txt it also wants a listing for every composable of the scene DSL, the import line of
 * every public composable that is not in one of the two packages where the file says to look, and
 * the package of every other name of ours that an example uses: an agent invents the parameters and
 * the package it does not read. `:snippets-check` cannot see this, because it imports every package
 * itself.
 */
import { readdirSync, readFileSync } from "node:fs";
import { basename, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { declarations } from "./api-surface/kotlin.mjs";
import { readOnce } from "./api-surface/read-once.mjs";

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
/** The pages an agent reads first. `:snippets-check` compiles them all. */
const DOCS = [
  "llms.txt",
  "docs/docs/llms-full.txt",
  "docs/docs/nodes.md",
  "docs/docs/quickstart.md",
  "docs/docs/recipes.md",
  "README.md",
  "agents/sceneview/SKILL.md",
  ...readdirSync(join(root, "agents/sceneview/references"), { recursive: true })
    .filter((name) => name.endsWith(".md"))
    .sort()
    .map((name) => `agents/sceneview/references/${name}`),
  "agents/cursor/sceneview.mdc",
  "agents/AGENTS-snippet.md",
  ".cursorrules",
  ".windsurfrules",
  ".github/copilot-instructions.md",
];
/** Parameters that only keep old calls compiling: the docs leave them out. */
const IGNORED = new Set(["ARSceneView.planeRendererVersion"]);
/** Read when the ARCore session is created, through references that `readOnce` cannot follow. */
const SESSION_SETUP = new Set([
  "sessionFeatures",
  "playbackDataset",
  "playbackDatasetUri",
  "sessionCameraConfig",
  "sessionConfiguration",
]);
/** We have one too, but the examples mean that of Compose, of Kotlin, or of the package given here. */
const NOT_OURS = new Map([
  ..."Box Path Shape .build .toByteArray .use".split(" ").map((name) => [name]),
  ["HitResult", "com.google.ar.core"],
  ["Plane", "com.google.ar.core"],
  ["Quaternion", "dev.romainguy.kotlin.math"],
  ["Ray", "dev.romainguy.kotlin.math"],
]);
const OTHER_PLATFORM = /Swift|\biOS\b|\bWeb\b|Kotlin\/JS|Flutter|React Native/;

const kotlinFiles = (dir) =>
  readdirSync(dir, { withFileTypes: true, recursive: true })
    .filter((entry) => entry.isFile() && entry.name.endsWith(".kt"))
    .map((entry) => join(entry.parentPath, entry.name));

// ── Source ───────────────────────────────────────────────────────────────────

/** name → functions, classes; CONSTANT → [{ file, value }]. */
const functions = new Map();
const classes = new Map();
const constants = new Map();
const internal = new Set();
const types = { shown: new Set(), hidden: new Set() };
/** What an app imports: `Easing`, `animate`, or `.cameraImage` for an extension → packages. */
const importable = new Map();
/** Those that are not deprecated. */
const current = new Set();
/** The properties of our classes: `node.position` needs no import. */
const properties = new Set();
const EXTENSION_PROPERTY = /^(?:public |inline )*va[lr] (?:<[^>]+> )?[A-Z][\w.<>?]*\.(\w+)/gm;
const MEMBER_PROPERTY = /^ +(?:(?:override|open|final|public|abstract|lateinit) )*va[lr] (\w+)/gm;
const push = (map, key, value) => map.set(key, [...(map.get(key) ?? []), value]);

for (const file of SOURCE_DIRS.flatMap((dir) => kotlinFiles(join(root, dir)))) {
  const source = readFileSync(file, "utf8");
  for (const item of declarations(source, file, { every: true })) {
    // Kept for the apps already compiled, or to say what to write now: a listing of it shows a call
    // that does not compile.
    if (item.attrs.includes("HIDDEN") || item.attrs.includes("ERROR")) continue;
    const shown = !item.hidden?.match(/private|protected|internal/);
    if (item.fields && shown) push(classes, item.name, { ...item, args: item.fields });
    if (item.member === false) types[shown ? "shown" : "hidden"].add(item.name);
    if (item.member !== true && shown) {
      const extension = item.kind === "fun" && item.arity > item.args?.length;
      push(importable, (extension ? "." : "") + item.name, item.pkg);
      if (!item.hidden) current.add(item.name);
    }
    if (!item.args) continue;
    if (shown) push(functions, item.name, item);
    else internal.add(item.name);
  }
  const [, pkg] = /^package ([\w.]+)/m.exec(source) ?? [];
  for (const [, name, value] of source.matchAll(
    /^\s*(?:public |internal |private )?(?:const )?val (k[A-Z]\w+|[A-Z][A-Z0-9_]+)(?:\s*:\s*[\w.<>?]+)?\s*=\s*(.+?)\s*(?:\/\/.*)?$/gm
  )) {
    push(constants, name, { file: basename(file, ".kt"), value });
  }
  for (const [, name] of source.matchAll(
    /^(?:public |inline |const |lateinit )*va[lr] (\w+)(?=\s*(?::|=|by\b|get\b))/gm
  )) {
    if (pkg) {
      push(importable, name, pkg);
      current.add(name);
    }
  }
  for (const [, name] of source.matchAll(EXTENSION_PROPERTY)) push(importable, `.${name}`, pkg);
  for (const [, name] of source.matchAll(MEMBER_PROPERTY)) properties.add(`.${name}`);
}

// ── Text comparison ──────────────────────────────────────────────────────────

/** Drops packages, outer classes, `Impl` aliases and number spelling. */
const simplify = (text) =>
  text
    .replace(/\b(?:[a-z]\w*\.){2,}(?=[A-Za-z])/g, "")
    .replace(/\b([A-Z]\w*?)Impl\b/g, "$1")
    .replace(/\bFilament(Scene|View|Box)\b/g, "$1")
    .replace(/(?<=\d)_(?=\d)/g, "")
    .replace(/(?<=\d)F\b/g, "f")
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
    /^(?:@[\w.]+(?:\([^)]*\))?\s*|vararg |noinline |crossinline |(?:private|internal|public|protected|override|open) |va[lr] )*(\w+)\s*:([\s\S]*)$/.exec(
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

/** The parameters of a listing that its composable reads once. Lambdas are left out: `apply`… */
function readOnceBy(listing, source) {
  if (!source.attrs.includes("@Composable")) return [];
  const values = source.args
    .map(parameter)
    .filter((p) => p && !p.type.includes("->"))
    .map((p) => p.name);
  const once = new Set([...readOnce(values, source.code), ...SESSION_SETUP]);
  return listing.args.map((arg) => parameter(arg)?.name).filter((name) => once.has(name));
}

const readOnceLine = (name, names) =>
  `Read once by \`${name}\`: ${names.map((each) => `\`${each}\``).join(", ")}.`;

// ── Docs ─────────────────────────────────────────────────────────────────────

/** `name(parameter: Type)`. In Swift, what follows the colon is a value: `true`, `.any`, `point`. */
const QUOTED = /`(?:\w+\.)?(\w+)\((\w+: ?[A-Z(][^`]*)\)`/g;

function* kotlinBlocks(text) {
  let h2 = "";
  let h3 = "";
  let section = 0;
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
        (!fence[2].includes("notest") || /\blisting\b/.test(fence[2])) &&
        !OTHER_PLATFORM.test(h2) &&
        !OTHER_PLATFORM.test(h3);
      block = { read, start: i + 2, lines: [], section };
    } else if (/^#+ /.test(line)) {
      if (/^##? /.test(line)) [h2, h3] = [line, ""];
      else h3 = line;
      section = i;
    } else if (!OTHER_PLATFORM.test(h2) && !OTHER_PLATFORM.test(h3)) {
      for (const [, name, args] of line.matchAll(QUOTED)) {
        yield { quoted: true, start: i + 1, lines: [`fun ${name}(${args})`], section };
      }
    }
  }
}

const lineOf = (text, index) => text.slice(0, index).split("\n").length;
const problems = [];
const listed = new Set(); // The names with a listing in llms.txt.
let checked = 0;
let parameters = 0;

for (const file of process.argv.length > 2 ? process.argv.slice(2) : DOCS) {
  const text = readFileSync(join(root, file), "utf8");
  /** `section name` → the line its listings need. Overloads of one section share it. */
  const once = new Map();
  for (const { start, lines, section, quoted } of kotlinBlocks(text)) {
    const code = lines.join("\n");
    let listings;
    try {
      listings = declarations(`package doc\n${code}`, "Doc.kt", { every: true });
    } catch {
      continue; // Pseudo-code, such as `SceneView(…)`.
    }
    const read = new Map(); // name → offset after its last listing, for the overloads
    for (const listing of listings) {
      // The class of an example, like `AnswerPanel`, has no counterpart.
      const ofClass = listing.fields && classes.has(listing.name);
      if (ofClass) listing.args = listing.fields;
      if (!listing.args || listing.name === "<init>") continue;
      const from = read.get(listing.name) ?? 0;
      const match = new RegExp(`\\b(?:fun|class)\\s[^(\\n]*\\b${listing.name}\\s*\\(`).exec(code.slice(from));
      const at = from + (match?.index ?? 0);
      read.set(listing.name, at + (match?.[0].length ?? 0));
      if (listing.body) continue;
      const where = `${relative(root, join(root, file))}:${start + lineOf(code, at) - 1}`;
      const candidates = (ofClass ? classes : functions).get(listing.name);
      if (!candidates) {
        if (!quoted) problems.push(`${where} \`${listing.name}\` is not in the source`);
        continue;
      }
      checked++;
      parameters += listing.args.length;
      if (file === "llms.txt" && !quoted) listed.add(listing.name);
      const end = code.indexOf("\n)", at);
      const partial =
        quoted ||
        listing.args.some((arg) => /^(?:…|\.\.\.)/.test(arg)) ||
        /^\s*(?:\/\/|\/\*)\s*(?:…|\.\.\.)/m.test(code.slice(at, end < 0 ? undefined : end));
      const [best] = candidates
        .map((source) => ({ source, found: differences(listing, source, partial) }))
        .sort((a, b) => sum(a.found) - sum(b.found));
      problems.push(...best.found.map(({ text }) => `${where} \`${listing.name}\`: ${text}`));
      const names = quoted ? [] : readOnceBy(listing, best.source);
      if (!names.length) continue;
      const id = `${section} ${listing.name}`;
      once.set(id, { where, names: new Set([...(once.get(id)?.names ?? []), ...names]) });
    }
  }

  // ── Parameters read once ───────────────────────────────────────────────────
  let section = 0;
  let fenced = false;
  for (const [i, line] of text.split("\n").entries()) {
    if (/^\s*```/.test(line)) fenced = !fenced;
    if (!fenced && /^#+ /.test(line)) section = i;
    for (const [, type] of fenced ? [] : line.matchAll(/`([A-Z]\w+)(?=[`.(])/g)) {
      if (types.hidden.has(type) && !types.shown.has(type) && !functions.has(type)) {
        problems.push(`${file}:${i + 1} \`${type}\` is internal: an app cannot use it`);
      }
    }
    const [, name, list] = /^Read once by `(\w+)`: (.*)\.$/.exec(line) ?? [];
    if (!name) continue;
    const id = `${section} ${name}`;
    const expected = once.get(id) && readOnceLine(name, [...once.get(id).names]);
    once.delete(id);
    if (line === expected) continue;
    const found = expected ? `should be: ${expected}` : `names ${list}, which follow recomposition`;
    problems.push(`${file}:${i + 1} "Read once by \`${name}\`" ${found}`);
  }
  for (const [id, { where, names }] of once) {
    const name = id.split(" ")[1];
    problems.push(`${where} \`${name}\`: add under the listing: ${readOnceLine(name, [...names])}`);
  }
}

// ── Omissions ────────────────────────────────────────────────────────────────

/** Declared in a scene, like `ModelNode`, or a scene itself, like `AutoPlacementScene`. */
const inSceneDsl = ({ owner, signature, args }) =>
  /\.(?:(?:AR)?Scene|Node)Scope$/.test(owner) ||
  /\bfun (?:<[^>]+> ?)?(?:AR)?SceneScope\./.test(signature) ||
  args.some((arg) => /:\s*\(?@Composable (?:AR)?SceneScope\.\(/.test(arg));
if (process.argv.length === 2) {
  for (const [name, overloads] of functions) {
    const usable = overloads.filter(({ attrs, hidden }) => attrs.includes("@Composable") && !hidden);
    if (!listed.has(name) && usable.some(inSceneDsl)) {
      problems.push(`llms.txt has no listing of \`${name}\`: ${usable[0].signature}`);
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

// ── Packages ─────────────────────────────────────────────────────────────────

const PACKAGE_LINE = /^- `((?:io\.github\.sceneview|com\.google|dev\.romainguy)[\w.]*)`[^:]*: (.+)$/gm;
if (process.argv.length === 2) {
  const text = readFileSync(join(root, "llms.txt"), "utf8");
  const stated = new Set(text.match(/(?<=^import )io\.github\.sceneview[\w.]+/gm));
  for (const [, pkg, names] of text.matchAll(PACKAGE_LINE)) {
    for (const [, name] of names.matchAll(/`(\w+)`/g)) {
      stated.add(`${pkg}.${name}`);
      if (!pkg.startsWith("io.github.sceneview")) continue;
      const there = [name, `.${name}`].some((key) => importable.get(key)?.includes(pkg));
      if (!there) problems.push(`llms.txt "Imports" puts \`${name}\` in \`${pkg}\`: it is not there`);
    }
  }
  // The table of the skill says the same, shorter.
  const skill = "agents/sceneview/SKILL.md";
  const row = /^\| `(io\.github\.sceneview[\w.]*)` \| (.+) \|$/gm;
  for (const [, pkg, names] of readFileSync(join(root, skill), "utf8").matchAll(row)) {
    for (const [, name] of names.matchAll(/`(\w+)`/g)) {
      const there = [name, `.${name}`].some((key) => importable.get(key)?.includes(pkg));
      if (!there) problems.push(`${skill} puts \`${name}\` in \`${pkg}\`: it is not there`);
    }
  }
  const members = new Set();
  const inScene = new Set();
  for (const [name, overloads] of functions) {
    if (overloads.some(({ owner }) => owner.endsWith("Scope"))) inScene.add(name);
    // `lookAt(…)` inside `apply { }` is a member too.
    if (overloads.some(({ member }) => member)) members.add(`.${name}`).add(name);
  }
  const missing = new Map(); // package → names
  const words = new Set();
  for (const { lines, quoted } of kotlinBlocks(text)) {
    if (quoted) continue;
    const code = lines.join("\n").replace(/"(?:\\.|[^"\\\n])*"|\/\*[\s\S]*?\*\/|\/\/.*/g, " ");
    for (const word of code.match(/\b[A-Za-z]\w+/g) ?? []) words.add(word);
    const own = new Set();
    let listing = false;
    try {
      for (const item of declarations(`package doc\n${code}`, "Doc.kt", { every: true })) {
        own.add(item.name);
        if (item.args ? !item.body : classes.has(item.name)) listing = true;
      }
    } catch {
      continue;
    }
    if (listing) continue;
    const used = [
      ...code.matchAll(/(?<![.\w@])([A-Z]\w+)/g),
      ...code.matchAll(/(?<![.\w@])([a-z]\w+)(?=\s*[({])/g),
      ...code.matchAll(/(?<=\w\)?\s*\??)(\.[a-z]\w+)/g),
    ].map(([, name]) => name);
    for (const name of new Set(used)) {
      const packages = [...new Set(importable.get(name))];
      if (!packages.length || own.has(name) || inScene.has(name)) continue;
      if (NOT_OURS.has(name)) {
        const theirs = `${NOT_OURS.get(name)}.${name}`;
        if (NOT_OURS.get(name) && !stated.has(theirs) && !code.includes(`import ${theirs}`)) {
          push(missing, NOT_OURS.get(name), name);
        }
        continue;
      }
      if (members.has(name) || properties.has(name)) continue;
      if (packages.some((pkg) => ROOT_PACKAGE.test(pkg))) continue;
      const bare = name.replace(/^\./, "");
      const known = (pkg) => stated.has(`${pkg}.${bare}`) || code.includes(`import ${pkg}.*`);
      if (!packages.some(known)) push(missing, packages[0], bare);
    }
  }
  // `io.github.sceneview` or `.ar`? The section itself answers for every name the blocks show: an
  // agent that reads one example does not see the import line of another.
  const start = text.indexOf("\n### Imports");
  const section = text.slice(start, text.indexOf("\n### ", start + 1));
  for (const [key, packages] of importable) {
    const name = key.replace(/^\./, "");
    const roots = packages.filter((pkg) => ROOT_PACKAGE.test(pkg));
    if (!roots.length || !words.has(name) || !current.has(name)) continue;
    if (!new RegExp(`\\b${name}\\b`).test(section)) push(missing, roots[0], name);
  }
  for (const [pkg, names] of missing) {
    const list = [...new Set(names)].sort().map((name) => `\`${name}\``);
    problems.push(`llms.txt "Imports" misses, in \`${pkg}\`: ${list.join(", ")}`);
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

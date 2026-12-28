/**
 * Symbol-existence lookups over the generated public-API index (#2760).
 *
 * The index (`src/generated/symbols.ts`) is parsed from the committed
 * binary-compatibility `.api` dumps at build time — see
 * `scripts/generate-symbols.js` for the full provenance chain. Everything
 * here answers one question for the validator: "does this identifier exist
 * in the real Android/KMP SceneView API?", with edit-distance suggestions
 * when it doesn't.
 *
 * Scope, stated honestly: the dumps cover `sceneview`, `arsceneview` and
 * `sceneview-core` (Android/KMP). SceneViewSwift and sceneview-web have no
 * committed dump, so Swift/Web snippets are NOT symbol-checked.
 */

import { SYMBOLS } from "./generated/symbols.js";

export const SCENEVIEW_NAMESPACE = "io.github.sceneview";

const manualPlacementReplacements = new Map([
  ["PlacementScene", "AutoPlacementScene"],
  ["WallPlacementScene", "AutoPlacementScene(surface = PlacementSurface.WALL, …)"],
]);

/** Keep legacy names in the index so a deprecation never looks like a missing symbol. */
export function manualPlacementReplacement(name: string): string | undefined {
  return manualPlacementReplacements.get(name);
}

// ─── Lazily-built lookup sets ────────────────────────────────────────────────

let typeNamesCache: Set<string> | null = null;
let classBySimpleNameCache: Map<string, string[]> | null = null;

/**
 * Every PascalCase identifier a Kotlin user can legitimately reference as a
 * type or declarative factory:
 *  - class simple names (`ModelNode`, `WallPlacement`, …),
 *  - PascalCase top-level functions — the composables (`SceneView`,
 *    `ARSceneView`, `WallPlacementScene`, `DynamicSkyNode`, …),
 *  - PascalCase members of the `*Scope` classes — the declarative node
 *    factories (`SceneScope.ModelNode`, `ARSceneScope.…`).
 */
export function knownTypeNames(): Set<string> {
  if (typeNamesCache) return typeNamesCache;
  const names = new Set<string>();
  for (const fqcn of Object.keys(SYMBOLS.classes)) {
    const simple = fqcn.slice(fqcn.lastIndexOf(".") + 1);
    if (/^[A-Z]/.test(simple)) names.add(simple);
  }
  for (const name of Object.keys(SYMBOLS.topLevel)) {
    if (/^[A-Z]/.test(name)) names.add(name);
  }
  for (const [fqcn, entry] of Object.entries(SYMBOLS.classes)) {
    if (!fqcn.endsWith("Scope")) continue;
    for (const member of entry.members) {
      if (/^[A-Z]/.test(member)) names.add(member);
    }
  }
  typeNamesCache = names;
  return names;
}

/** Class simple name → the FQCNs that declare it (usually exactly one). */
function classBySimpleName(): Map<string, string[]> {
  if (classBySimpleNameCache) return classBySimpleNameCache;
  const map = new Map<string, string[]>();
  for (const fqcn of Object.keys(SYMBOLS.classes)) {
    const simple = fqcn.slice(fqcn.lastIndexOf(".") + 1);
    const list = map.get(simple);
    if (list) list.push(fqcn);
    else map.set(simple, [fqcn]);
  }
  classBySimpleNameCache = map;
  return map;
}

export function isKnownTypeName(name: string): boolean {
  return knownTypeNames().has(name);
}

/** Top-level function (any case) — composables and extension helpers. */
export function isKnownTopLevelFunction(name: string): boolean {
  return Object.hasOwn(SYMBOLS.topLevel, name);
}

/** A member of `SceneScope`, `ARSceneScope`…: callable in the scene block without an import. */
export function isScopeMember(name: string): boolean {
  return Object.entries(SYMBOLS.classes).some(
    ([fqcn, { members }]) => fqcn.endsWith("Scope") && members.includes(name)
  );
}

/** Every import path the public API has for this simple name: functions, classes, typealiases. */
export function importsOf(name: string): string[] {
  const packages = Object.hasOwn(SYMBOLS.topLevel, name) ? SYMBOLS.topLevel[name] : [];
  return [
    ...new Set([
      ...packages.map((pkg) => `${pkg}.${name}`),
      ...(classBySimpleName().get(name) ?? []),
    ]),
  ];
}

const MAX_OWNERS = 6;

/**
 * The Kotlin signatures of `name` as a block of code, each under its package or class. A class comes
 * with its members; an enum entry or a constructor property with its class. Empty when SceneView
 * does not declare the name.
 */
export function signaturesOf(name: string): string {
  if (!/^\w+$/.test(name)) return "";
  const owners = Object.entries(SYMBOLS.signatures)
    .filter(([, declared]) => Object.hasOwn(declared, name))
    .map(([owner]) => owner)
    // Top-level declarations first, then the members of the classes with the shortest names.
    .sort((a, b) => Number(isClass(a)) - Number(isClass(b)) || a.length - b.length);
  const blocks = owners.slice(0, MAX_OWNERS).map((owner) => {
    const members = Object.values(SYMBOLS.signatures[`${owner}.${name}`] ?? {}).flat();
    const own = SYMBOLS.signatures[owner][name].join("\n");
    const body = members.length ? ` {\n${members.map((each) => `  ${each}`).join("\n")}\n}` : "";
    return `// ${owner}\n${own}${body}`;
  });
  if (owners.length > MAX_OWNERS) blocks.push(`// and ${owners.length - MAX_OWNERS} more`);
  if (blocks.length) return blocks.join("\n\n");
  const word = new RegExp(`\\b${name}\\b`);
  return Object.entries(SYMBOLS.signatures)
    .flatMap(([owner, declared]) =>
      Object.entries(declared)
        .filter(([each, signatures]) => isClass(`${owner}.${each}`) && word.test(signatures[0]))
        .map(([, signatures]) => `// ${owner}\n${signatures[0]}`)
    )
    .slice(0, MAX_OWNERS)
    .join("\n\n");
}

const isClass = (name: string) => name in SYMBOLS.classes;

/** The packages that declare something. `SYMBOLS.packages` also holds the outer classes. */
export const packageNames = (): string[] =>
  Object.keys(SYMBOLS.signatures).filter((owner) => !isClass(owner));

/** Declared for apps: neither deprecated nor reserved to the SDK. */
export const isCurrent = (signature: string): boolean =>
  !/^@(?:Deprecated|RestrictTo)\b/.test(signature);

/** Package → the names an app can use there, without the deprecated ones. */
function currentNames(): [string, string[]][] {
  return packageNames().map((owner) => {
    const declared = SYMBOLS.signatures[owner];
    return [owner, Object.keys(declared).filter((name) => declared[name].some(isCurrent))];
  });
}

/** Package → its types, composables and `remember*` functions. */
export function publicNames(): [string, string[]][] {
  return currentNames().map(([owner, names]) => [
    owner,
    names.filter((name) => /^(?:[A-Z][a-z]|[A-Z]+[a-z]|remember)/.test(name)),
  ]);
}

/** Public functions and classes whose name holds `word`, shortest first: "record" → `ARRecorder`. */
export function namesWith(word: string, limit = 12): string[] {
  const needle = word.toLowerCase();
  if (needle.length < 3) return [];
  return currentNames()
    .flatMap(([, names]) => names)
    .filter((name) => name.toLowerCase().includes(needle))
    .sort((a, b) => a.length - b.length || a.localeCompare(b))
    .slice(0, limit);
}

/** Every real `remember*` composable helper — suggestion pool for typos. */
export function rememberHelperNames(): string[] {
  return Object.keys(SYMBOLS.topLevel).filter((name) => name.startsWith("remember"));
}

/**
 * Resolve an `io.github.sceneview.*` import target.
 *
 * Returns "class" for an exact class FQCN, "package" for a package that
 * exists (covers `import io.github.sceneview.node.*`), "member" for a
 * `Class.member` or package-level function import, and null when nothing
 * in the index matches. Callers must only pass SceneView-namespace paths —
 * other namespaces are out of index scope.
 */
export function resolveImport(path: string): "class" | "package" | "member" | null {
  if (path in SYMBOLS.classes) return "class";
  if (SYMBOLS.packages.includes(path)) return "package";
  const lastDot = path.lastIndexOf(".");
  if (lastDot === -1) return null;
  const parent = path.slice(0, lastDot);
  const leaf = path.slice(lastDot + 1);
  // `import io.github.sceneview.ar.rememberARCameraStream` — a top-level
  // function, imported from the package that declares it.
  if (Object.hasOwn(SYMBOLS.topLevel, leaf) && SYMBOLS.topLevel[leaf].includes(parent)) {
    return "member";
  }
  // A nested class member — accept when the parent class exists and
  // declares it.
  const parentClass = SYMBOLS.classes[parent];
  if (parentClass?.members.includes(leaf)) return "member";
  // `import io.github.sceneview.node.ModelNode.Companion` — the generator
  // folds companion members into the host class and drops the `.Companion`
  // entry, so resolve the companion itself through its host.
  if (leaf === "Companion" && parent in SYMBOLS.classes) return "member";
  return null;
}

/** Union of member/property names declared by classes with this simple name. */
export function membersOfClass(simpleName: string): Set<string> | null {
  const fqcns = classBySimpleName().get(simpleName);
  if (!fqcns) return null;
  const members = new Set<string>();
  for (const fqcn of fqcns) {
    for (const m of SYMBOLS.classes[fqcn].members) members.add(m);
  }
  return members;
}

/** The one top-level class called `name`, or `undefined` if there are none or several. */
function topLevelClass(name: string): string | undefined {
  const [fqcn, ...others] = (classBySimpleName().get(name) ?? []).filter(
    (each) => !isClass(each.slice(0, each.lastIndexOf(".")))
  );
  return others.length ? undefined : fqcn;
}

/**
 * The choices declared by a top-level enum, sealed type or abstract base with nested variants.
 */
export function choicesOf(name: string): string[] {
  const fqcn = topLevelClass(name);
  if (!fqcn) return [];
  const signature = SYMBOLS.signatures[fqcn.slice(0, fqcn.lastIndexOf("."))]?.[name]?.[0] ?? "";
  const entries = /\benum class \w+(?:\([^)]*\))? ?\{ ([^}]*) \}/.exec(signature);
  if (entries) return entries[1].split(/, */);
  if (!/\b(?:sealed (?:interface|class)|abstract class) /.test(signature)) return [];
  return Object.keys(SYMBOLS.classes)
    .filter((each) => each.startsWith(`${fqcn}.`))
    .map((each) => each.slice(fqcn.length + 1))
    .filter((each) => !each.includes(".") && each !== "Companion")
    .filter(
      (each) =>
        !signature.includes("abstract class") ||
        SYMBOLS.signatures[fqcn]?.[each]?.some((nested) => nested.endsWith(` : ${name}`))
    );
}

/** `maxFps:Int?=null` for `FrameRatePolicy.Continuous`, a class to call. Objects have none. */
export function choiceParameters(name: string, choice: string): string | undefined {
  const [signature = ""] = SYMBOLS.signatures[topLevelClass(name) ?? ""]?.[choice] ?? [];
  const parameters = /^(?:data )?class \w+\((.*)\) :/.exec(signature)?.[1];
  return parameters?.replace(/\b(?:(?:override|public) )*va[lr] /g, "");
}

/**
 * How to write each choice: `PlacementSize.RealWorld`, but `PlacementSize.FitInto(meters:Float)`.
 * Without its parentheses a class does not compile.
 */
export function choiceForms(name: string): string[] {
  const choices = choicesOf(name).map((choice) => [choice, choiceParameters(name, choice)]);
  // `ARSessionFailure` has 28 of them, that an app receives and never builds.
  const short = choices.length < 10;
  return choices.map(([choice, parameters]) => {
    const call = parameters === undefined ? "" : `(${short ? parameters : "…"})`;
    return `${name}.${choice}${call}`;
  });
}

// ─── Edit-distance suggestions ───────────────────────────────────────────────

/** Classic Levenshtein with a band cutoff — returns Infinity past `max`. */
export function editDistance(a: string, b: string, max: number): number {
  if (Math.abs(a.length - b.length) > max) return Number.POSITIVE_INFINITY;
  const la = a.length;
  const lb = b.length;
  let prev = Array.from({ length: lb + 1 }, (_, i) => i);
  let curr = new Array<number>(lb + 1);
  for (let i = 1; i <= la; i++) {
    curr[0] = i;
    let rowMin = i;
    for (let j = 1; j <= lb; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      curr[j] = Math.min(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost);
      if (curr[j] < rowMin) rowMin = curr[j];
    }
    if (rowMin > max) return Number.POSITIVE_INFINITY;
    [prev, curr] = [curr, prev];
  }
  return prev[lb] <= max ? prev[lb] : Number.POSITIVE_INFINITY;
}

/** camelCase identifier → lowercased token set (`loadModelAsync` → load,model,async). */
function camelTokens(name: string): Set<string> {
  return new Set(
    name
      .split(/(?=[A-Z])/)
      .map((t) => t.toLowerCase())
      .filter((t) => t.length > 0)
  );
}

/** Jaccard similarity of the camelCase token sets of two identifiers. */
export function tokenSimilarity(a: string, b: string): number {
  const ta = camelTokens(a);
  const tb = camelTokens(b);
  let inter = 0;
  for (const t of ta) if (tb.has(t)) inter++;
  const union = ta.size + tb.size - inter;
  return union === 0 ? 0 : inter / union;
}

/**
 * Closest candidates to `name`, nearest first, by a hybrid metric:
 *  - Levenshtein within a length-scaled band (2 for short names, 3 for long)
 *    catches character typos (`ModellNode` → `ModelNode`);
 *  - camelCase token overlap (Jaccard ≥ 0.5) catches structural
 *    hallucinations that raw edit distance can't reach —
 *    `createModelInstanceAsync` → `loadModelInstanceAsync` is distance 5,
 *    but shares 3 of 5 camelCase tokens.
 * Token matches are scored `10 × (1 − similarity)` so an exact-ish edit
 * match always outranks a merely structural one.
 */
export function suggestClosest(name: string, candidates: Iterable<string>, limit = 3): string[] {
  const max = name.length < 12 ? 2 : 3;
  const lower = name.toLowerCase();
  const scored: Array<[string, number]> = [];
  for (const candidate of candidates) {
    const d = editDistance(lower, candidate.toLowerCase(), max);
    if (d !== Number.POSITIVE_INFINITY) {
      scored.push([candidate, d]);
      continue;
    }
    const similarity = tokenSimilarity(name, candidate);
    if (similarity >= 0.5) scored.push([candidate, 10 * (1 - similarity)]);
  }
  scored.sort((x, y) => x[1] - y[1] || x[0].localeCompare(y[0]));
  return scored.slice(0, limit).map(([candidate]) => candidate);
}

/** Human-readable " Did you mean …?" suffix, or "" when nothing is close. */
export function didYouMean(name: string, candidates: Iterable<string>): string {
  const close = suggestClosest(name, candidates);
  if (close.length === 0) return "";
  return ` Did you mean ${close.map((c) => `\`${c}\``).join(", ")}?`;
}

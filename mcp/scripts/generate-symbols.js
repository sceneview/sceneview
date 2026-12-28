/**
 * Generates `src/generated/symbols.ts`, the public Android and common Kotlin API that
 * `validate_code` and `get_api_surface` look names up in.
 *
 * Classes, members and top-level functions come from the committed `.api` dumps, which the
 * `apiCheck` Gradle task keeps equal to the code. The dumps have no type alias and no parameter
 * name: the type aliases and the Kotlin signatures come from the sources. Swift and the web have
 * no dump, so they are not indexed.
 */

import { declarations } from "../../tools/api-surface/kotlin.mjs";
import { list, read, readFirst, write } from "./files.js";

/** Module → its source sets. */
const MODULES = {
  sceneview: ["main"],
  arsceneview: ["main"],
  "sceneview-core": ["androidMain", "commonMain"],
};

const classes = {}; // name → { module, members: Set }
const topLevel = Object.create(null); // function → Set of packages
const facades = new Set(); // packages with top-level functions
const signatures = {}; // package or class → declaration → Kotlin signatures
const visible = {}; // package-level declaration → is one of its overloads public?

const packageOf = (name) => name.slice(0, name.lastIndexOf("."));

// ─── The dumps ───────────────────────────────────────────────────────────────
//   public [final |abstract ][interface ][annotation ]class a/b/C[$Inner] [: supers] {
//   \tpublic [static ][final |abstract ][synthetic ]fun name (desc)ret
//   \tpublic [static ][final ]field name desc
//   }

/** Classes that the compiler makes and no app can name. */
const NOISE = /ComposableSingletons\$|\$WhenMappings|\$DefaultImpls$|\/BuildConfig$|\$\d/;

for (const module of Object.keys(MODULES)) {
  const overrides = process.env.SCENEVIEW_API_DUMPS;
  const dump = readFirst(overrides && `${overrides}/${module}.api`, [
    `${module}/api/${module}.api`,
    `mcp/api-dumps/${module}.api`,
  ]);
  let add;
  for (const line of dump.split("\n")) {
    const binaryName =
      /^public (?:(?:final|abstract|open|interface|annotation) )*class ([\w/$]+)/.exec(line)?.[1];
    if (binaryName) {
      const name = binaryName.replace(/[/$]/g, ".");
      if (NOISE.test(binaryName)) add = undefined;
      else if (name.endsWith("Kt")) {
        // The top-level functions of a file. An app imports the package, never this class.
        const pkg = packageOf(name);
        facades.add(pkg);
        add = (member) => {
          topLevel[member] ??= new Set();
          topLevel[member].add(pkg);
        };
      } else {
        classes[name] ??= { module, members: new Set() };
        add = (member) => classes[name].members.add(member);
      }
    }
    // Neither a `synthetic` member nor `foo$default` matches. An inline-class parameter (Dp,
    // Color…) adds a 7-character hash to the name, `PlacementScene-O_N-pM8`: Kotlin omits it.
    const [, kind, member] =
      /^\tpublic (?:static )?(?:final |abstract |open )?(fun|field) (\w+)(?:-[\w-]{7})? /.exec(
        line
      ) ?? [];
    if (line === "}") add = undefined;
    if (!add || !member) continue;
    add(member);
    // A Kotlin property is in the dump as `getFoo` and `setFoo`.
    if (kind === "fun" && /^[gs]et[A-Z]/.test(member)) {
      add(member[3].toLowerCase() + member.slice(4));
    }
  }
}

// An app calls `ModelLoader.foo()`, not `ModelLoader.Companion.foo()`.
for (const name of Object.keys(classes).filter((each) => each.endsWith(".Companion"))) {
  const host = classes[packageOf(name)];
  if (!host) continue;
  for (const member of classes[name].members) host.members.add(member);
  delete classes[name];
}

// ─── The sources ─────────────────────────────────────────────────────────────

const isHidden = (item) => /^(?:private|protected|internal)$/.test(item.hidden ?? "");
const isClass = ({ kind }) => /^(?:class|interface|object|typealias)$/.test(kind);

for (const [module, sourceSets] of Object.entries(MODULES)) {
  const items = sourceSets
    .flatMap((sourceSet) => list(`${module}/src/${sourceSet}`, ".kt"))
    .flatMap((file) => declarations(read(file), file, { every: true, deep: true }));
  const hiddenClasses = new Set(
    items.filter((item) => isHidden(item) && isClass(item)).map((item) => item.owner)
  );
  for (const item of items) {
    const path = `${item.pkg}.${item.name}`;
    if (!item.member) visible[path] ||= !isHidden(item);
    // `HIDDEN` and `ERROR` are kept for the apps already compiled: no source can call them.
    if (isHidden(item) || item.attrs.some((each) => /^(?:override|HIDDEN|ERROR)$/.test(each)))
      continue;
    if (hiddenClasses.has(item.owner)) continue;
    if (item.kind === "typealias") classes[path] ??= { module, members: new Set() };
    // getLocalRenderQuality could be localRenderQuality or LocalRenderQuality. Use the
    // declaration's spelling, but only when the JVM getter made it into the public dump.
    if (
      !item.member &&
      (item.kind === "val" || item.kind === "var") &&
      /^[A-Z]/.test(item.name) &&
      topLevel[`get${item.name}`]?.has(item.pkg)
    ) {
      topLevel[item.name] ??= new Set();
      topLevel[item.name].add(item.pkg);
      const guessed = item.name[0].toLowerCase() + item.name.slice(1);
      topLevel[guessed]?.delete(item.pkg);
      if (!topLevel[guessed]?.size) delete topLevel[guessed];
    }
    const holder = isClass(item) ? item.owner.replace(/[.$]\w+$/, "") : item.owner;
    const owner = (item.member ? holder : item.pkg).replaceAll("$", ".");
    const name = item.name === "<init>" ? owner.split(".").pop() : item.name;
    signatures[owner] ??= {};
    // What is left of `hidden`: `@Deprecated`, or `@RestrictTo` for the SDK's own modules.
    const marks = [item.hidden, item.companion && "companion"].filter(Boolean).map((m) => `${m} `);
    const signature = marks.join("") + item.signature.replaceAll("\n", " ");
    signatures[owner][name] = [...new Set([...(signatures[owner][name] ?? []), signature])];
  }
}

// ─── The public API only ─────────────────────────────────────────────────────

const packages = new Set([...Object.keys(classes).map(packageOf), ...facades]);

// The dumps keep `@PublishedApi internal`: an app cannot name it.
for (const path of Object.keys(visible).filter((path) => !visible[path])) {
  for (const name of Object.keys(classes)) {
    if (`${name}.`.startsWith(`${path}.`)) delete classes[name];
  }
  const name = path.slice(path.lastIndexOf(".") + 1);
  topLevel[name]?.delete(packageOf(path));
  if (!topLevel[name]?.size) delete topLevel[name];
}
for (const [owner, declared] of Object.entries(signatures)) {
  const members = classes[owner]?.members;
  for (const name of Object.keys(declared)) {
    const isPublic =
      members?.has(name) ||
      // The dump only has the accessor of a property: `getNone` is `none` or `None`.
      members?.has(name[0].toLowerCase() + name.slice(1)) ||
      topLevel[name]?.has(owner) ||
      classes[`${owner}.${name}`] ||
      owner.endsWith(`.${name}`);
    if (!isPublic) delete declared[name];
  }
  // A class that the dumps leave out is not public.
  if ((!members && !packages.has(owner)) || !Object.keys(declared).length) delete signatures[owner];
}

// ─── The module ──────────────────────────────────────────────────────────────

const sorted = (values) => [...values].sort();
const sortedObject = (object, value) =>
  Object.fromEntries(sorted(Object.keys(object)).map((key) => [key, value(object[key])]));

const index = {
  generatedFrom: Object.keys(MODULES).map((module) => `${module}.api`),
  packages: sorted(packages),
  classes: sortedObject(classes, ({ module, members }) => ({ module, members: sorted(members) })),
  topLevel: sortedObject(topLevel, sorted),
  signatures,
};

write(
  "mcp/src/generated/symbols.ts",
  `// Auto-generated by scripts/generate-symbols.js — DO NOT EDIT BY HAND.
//
// Parsed from the committed binary-compatibility \`.api\` dumps (kept in
// sync with the public API by the blocking \`apiCheck\` CI gate). Re-run
// \`node scripts/generate-symbols.js\` (or \`npm run build\`) to refresh.

/** Public-API symbol index for the Android/KMP SceneView surface. */
export interface SymbolsIndex {
  /** The \`.api\` dump files this index was generated from. */
  generatedFrom: string[];
  /** Every package that contains at least one public class. */
  packages: string[];
  /** Dotted FQCN → owning module + callable member/property names. */
  classes: Record<string, { module: string; members: string[] }>;
  /** Top-level function name → packages that declare it. */
  topLevel: Record<string, string[]>;
  /** Package or class → declaration name → its Kotlin signatures. Empty without the sources. */
  signatures: Record<string, Record<string, string[]>>;
}

export const SYMBOLS: SymbolsIndex = ${JSON.stringify(index)};
`
);

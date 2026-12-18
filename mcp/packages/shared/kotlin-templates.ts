/**
 * Collects the Kotlin the five vertical MCP packages hand to an agent, as
 * compile units for `:snippets-check` (#4441).
 *
 * #4425 found 5,763 compiler errors in these templates: the vitest suites only
 * check strings, so a stale SceneView call could sit in a generator for months.
 * Its compile proof was a throwaway script. This module is that script, kept:
 * `emit-kotlin-templates.ts` writes what it returns to disk and the
 * `MCP templates compile` workflow compiles it against the library sources.
 *
 * It goes through each package's public `TOOL_DEFINITIONS` + `dispatchTool`,
 * not the `generate*` functions, so it compiles exactly the Markdown an agent
 * receives and picks up a new tool or option without being edited. Argument
 * variants come from the tool's input schema: required arguments only, every
 * enum value in turn, every boolean flipped, every array-of-enum item alone and
 * all together, and one "everything on" call with sample values for free-form
 * strings and numbers — each in 3D and in AR when the tool has an `ar` flag.
 */

import * as automotive from "../automotive/src/tools.js";
import * as gaming from "../gaming/src/tools.js";
import * as healthcare from "../healthcare/src/tools.js";
import * as interior from "../interior/src/tools.js";
import * as rerun from "../rerun/src/tools.js";

export interface PropertySchema {
  type?: string;
  enum?: readonly unknown[];
  items?: { type?: string; enum?: readonly unknown[] };
}

export interface InputSchema {
  properties?: Record<string, unknown>;
  required?: string[];
}

interface VerticalToolModule {
  TOOL_DEFINITIONS: ReadonlyArray<{ name: string; inputSchema: InputSchema }>;
  dispatchTool(
    toolName: string,
    rawArgs: Record<string, unknown> | undefined,
  ): Promise<{ content: ReadonlyArray<{ text: string }>; isError?: boolean }>;
}

export const VERTICAL_PACKAGES: Readonly<Record<string, VerticalToolModule>> = {
  automotive,
  gaming,
  healthcare,
  interior,
  rerun,
};

/**
 * Values for the free-form arguments, used in the "everything on" variant so the
 * code paths behind them (custom colours, paths, network endpoints) are compiled
 * too. A property missing from this map is simply left to its default.
 */
export const SAMPLE_VALUES: Readonly<Record<string, unknown>> = {
  baseColorHex: "#B22222",
  colorHex: "#4A90D9",
  colors: ["#FFFFFF", "#87CEEB"],
  texturePaths: ["textures/oak.ktx", "textures/marble.ktx"],
  modelPath: "models/custom/item.glb",
  roomModel: "models/room/custom_room.glb",
  pdbId: "1CRN",
  bodyRegion: "knee",
  host: "192.168.1.10",
  port: 9877,
  rateHz: 10,
  targetDir: "./rerun-demo",
  metallic: 0.9,
  roughness: 0.25,
  clearcoat: 1,
  clearcoatRoughness: 0.05,
  gridSize: 12,
  bounciness: 0.6,
  particleCount: 500,
  columns: 3,
  widthMeters: 3.5,
  lengthMeters: 4.5,
  heightMeters: 2.4,
  windows: 3,
  doors: 2,
  waypoints: 6,
};

function property(schema: InputSchema, name: string): PropertySchema {
  return (schema.properties?.[name] ?? {}) as PropertySchema;
}

function requiredValue(name: string, prop: PropertySchema): unknown {
  if (prop.enum?.length) return prop.enum[0];
  if (prop.type === "array") {
    if (prop.items?.enum?.length) return [prop.items.enum[0]];
    return SAMPLE_VALUES[name] ?? ["sample"];
  }
  if (name in SAMPLE_VALUES) return SAMPLE_VALUES[name];
  if (prop.type === "number" || prop.type === "integer") return 1;
  if (prop.type === "boolean") return true;
  return "sample";
}

function stableKey(args: Record<string, unknown>): string {
  return JSON.stringify(Object.keys(args).sort().map((key) => [key, args[key]]));
}

/** Every argument set worth compiling for one tool, deterministic and de-duplicated. */
export function argumentVariants(schema: InputSchema): Record<string, unknown>[] {
  const names = Object.keys(schema.properties ?? {});
  const variants = new Map<string, Record<string, unknown>>();
  const add = (args: Record<string, unknown>) => variants.set(stableKey(args), args);
  const arModes = names.includes("ar") ? [false, true] : [undefined];

  for (const ar of arModes) {
    const base: Record<string, unknown> = {};
    for (const name of schema.required ?? []) base[name] = requiredValue(name, property(schema, name));
    if (ar !== undefined) base.ar = ar;
    add(base);

    const everythingOn: Record<string, unknown> = { ...base };
    const everythingOff: Record<string, unknown> = { ...base };
    for (const name of names) {
      if (name === "ar") continue;
      const prop = property(schema, name);
      if (prop.enum?.length) {
        for (const value of prop.enum) add({ ...base, [name]: value });
      } else if (prop.type === "array" && prop.items?.enum?.length) {
        for (const value of prop.items.enum) add({ ...base, [name]: [value] });
        everythingOn[name] = [...prop.items.enum];
        add({ ...base, [name]: everythingOn[name] });
      } else if (prop.type === "boolean") {
        add({ ...base, [name]: true });
        add({ ...base, [name]: false });
        everythingOn[name] = true;
        everythingOff[name] = false;
      } else if (name in SAMPLE_VALUES) {
        everythingOn[name] = SAMPLE_VALUES[name];
      }
    }
    add(everythingOn);
    add(everythingOff);
  }
  return [...variants.values()];
}

/**
 * The complete Kotlin files in a tool's Markdown answer: ```kotlin fences whose
 * body declares a `package` or an `import`. The two-line Gradle dependency
 * blocks and `build.gradle.kts` excerpts are fenced as kotlin too and are left
 * out. Fences are matched on unindented lines only, so a ```kotlin example
 * nested inside a template's KDoc (` *    ```kotlin`) does not cut the file short.
 */
export function extractKotlinFiles(markdown: string): string[] {
  const files: string[] = [];
  let current: string[] | null = null;
  for (const line of markdown.split("\n")) {
    if (current === null) {
      if (/^```kotlin\s*$/.test(line)) current = [];
    } else if (/^```\s*$/.test(line)) {
      const body = current.join("\n");
      if (/^(package|import)\s/m.test(body)) files.push(`${body}\n`);
      current = null;
    } else {
      current.push(line);
    }
  }
  return files;
}

/**
 * Moves a template into its own package so hundreds of variants declaring the
 * same composable can sit in one source set. Replaces the template's `package`
 * line in place (line numbers are kept), or inserts one before the first import.
 */
export function withPackage(source: string, packageName: string): string {
  if (/^package\s+\S+/m.test(source)) {
    return source.replace(/^package\s+\S+.*$/m, `package ${packageName}`);
  }
  const lines = source.split("\n");
  const firstImport = lines.findIndex((line) => /^import\s/.test(line));
  lines.splice(Math.max(firstImport, 0), 0, `package ${packageName}`, "");
  return lines.join("\n");
}

export interface KotlinTemplate {
  /** Unique, filesystem-safe id, also the last segment of the Kotlin package. */
  id: string;
  vertical: string;
  tool: string;
  args: Record<string, unknown>;
  /** Kotlin package the file was moved to. */
  kotlinPackage: string;
  /** Index of the file within the tool's answer (a few answers carry several). */
  fileIndex: number;
  source: string;
}

export interface KotlinTemplateCollection {
  templates: KotlinTemplate[];
  /** `vertical/tool` names that produced no Kotlin file for any variant. */
  toolsWithoutKotlin: string[];
  /** Argument sets tried, before de-duplication of identical answers. */
  variantCount: number;
}

function identifier(value: string): string {
  return value.toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_|_$/g, "");
}

export async function collectKotlinTemplates(): Promise<KotlinTemplateCollection> {
  const templates: KotlinTemplate[] = [];
  const toolsWithoutKotlin: string[] = [];
  let variantCount = 0;

  for (const [vertical, module] of Object.entries(VERTICAL_PACKAGES)) {
    for (const tool of module.TOOL_DEFINITIONS) {
      const seen = new Set<string>();
      let toolFiles = 0;
      for (const args of argumentVariants(tool.inputSchema)) {
        variantCount++;
        const result = await module.dispatchTool(tool.name, args);
        if (result.isError) continue;
        const files = extractKotlinFiles(result.content.map((part) => part.text).join("\n"));
        const key = files.join("\n// ---\n");
        if (files.length === 0 || seen.has(key)) continue;
        seen.add(key);

        // As in tools/extract-doc-snippets.js, isolate complete examples by package
        // and keep their own imports. Files in one answer may reference each other.
        const id = `${identifier(vertical)}_${identifier(tool.name)}_v${String(seen.size).padStart(3, "0")}`;
        const kotlinPackage = `io.github.sceneview.mcptemplates.${id}`;
        files.forEach((source, fileIndex) => {
          templates.push({
            id,
            vertical,
            tool: tool.name,
            args,
            kotlinPackage,
            fileIndex,
            source: withPackage(source, kotlinPackage),
          });
        });
        toolFiles += files.length;
      }
      if (toolFiles === 0) toolsWithoutKotlin.push(`${vertical}/${tool.name}`);
    }
  }
  return { templates, toolsWithoutKotlin, variantCount };
}

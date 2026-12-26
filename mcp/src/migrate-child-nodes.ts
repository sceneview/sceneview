/**
 * `Scene(childNodes = rememberNodes { add(ModelNode(…)) })` → `SceneView { … ModelNode(…) }`.
 *
 * The deprecated `Scene` and `ARScene` take the node list of 2.x; `SceneView` and `ARSceneView` do
 * not. To rename a call without moving its nodes into the block breaks code that compiles.
 */

import {
  blankCommentsAndStrings,
  closingBracket,
  findCalls,
  type KotlinCall,
  lineOf,
  splitArguments,
} from "./kotlin-scan.js";
import type { MigrationChange } from "./migrate-code.js";
import { composableOverloads } from "./signatures.js";

export function declareChildNodes(
  code: string,
  changes: MigrationChange[],
  warnings: string[]
): { code: string; kept: Set<string> } {
  const kept = new Set<string>();
  const blanked = blankCommentsAndStrings(code);
  let result = code;
  // Last call first, so that the offsets of the others stay valid.
  for (const call of findCalls(blanked, "(?:AR)?Scene(?:View)?").reverse()) {
    const list = splitArguments(blanked, call.open, call.close).find(({ start, end }) =>
      /^\s*childNodes\s*=(?!=)/.test(blanked.slice(start, end))
    );
    if (!list) continue;
    const target = call.name.startsWith("AR") ? "ARSceneView" : "SceneView";
    const value = code
      .slice(list.start, list.end)
      .replace(/^\s*childNodes\s*=\s*/, "")
      .trim();
    const nodes = call.lambda ? [] : (listedNodes(value) ?? []).map(declaredModelNode);
    const lines = nodes.flatMap((node) => node ?? []);
    if (!lines.length || nodes.includes(undefined)) {
      kept.add(call.name);
      warnings.push(byHand(code, call, target));
      continue;
    }
    const indent = /^[ \t]*/.exec(code.slice(code.lastIndexOf("\n", call.start) + 1))?.[0] ?? "";
    const before = code.slice(call.open, list.start);
    const rest =
      code[list.end] === ","
        ? code.slice(list.end + 1, call.close)
        : (/\s*$/.exec(code.slice(list.start, list.end))?.[0] ?? "");
    const args = before === "(" ? before + rest.replace(/^ +/, "") : before + rest;
    const block = lines.map((line) => `${indent}    ${line}`.trimEnd()).join("\n");
    const after = `${target}${args}) {\n${block}\n${indent}}`;
    changes.push({
      line: lineOf(code, call.start),
      before: code.slice(call.start, call.close + 1),
      after,
      rule: "declare-child-nodes",
      explanation:
        "4.x declares each node in the block of `SceneView { }`: there is no `childNodes` list. `rememberModelInstance` returns `null` while the model loads.",
    });
    result = result.slice(0, call.start) + after + result.slice(call.close + 1);
  }
  return { code: result === code ? code : updateImports(result, kept), kept };
}

/** The expressions of `rememberNodes { add(…) }`, or of `listOf(rememberNode { … })`. */
function listedNodes(list: string): string[] | undefined {
  const blanked = blankCommentsAndStrings(list);
  const block = /^rememberNodes\s*\{/.exec(blanked)?.[0].length;
  if (block === undefined) {
    const [call] = findCalls(blanked, "listOf");
    if (call?.start !== 0 || blanked.slice(call.close + 1).trim()) return undefined;
    return splitArguments(blanked, call.open, call.close).map(({ start, end }) =>
      list
        .slice(start, end)
        .trim()
        .replace(/^rememberNode\s*\{\s*([\s\S]*?)\s*\}$/, "$1")
    );
  }
  const close = closingBracket(blanked, block - 1);
  const body = blanked.slice(block, close);
  const adds = findCalls(body, "add");
  const others = adds.reduceRight(
    (text, add) => text.slice(0, add.start) + text.slice(add.close + 1),
    body
  );
  if (others.trim() || blanked.slice(close + 1).trim()) return undefined;
  return adds.map((add) => list.slice(block + add.open + 1, block + add.close).trim());
}

/** The lines that declare `ModelNode(…)` in a scene, or `undefined` when only a person can tell. */
function declaredModelNode(expression: string): string[] | undefined {
  const blanked = blankCommentsAndStrings(expression);
  const [node] = findCalls(blanked, "ModelNode");
  if (node?.start !== 0 || node.lambda || blanked.slice(node.close + 1).trim()) return undefined;

  const accepted = new Set(
    composableOverloads("ModelNode")
      ?.flat()
      .map(({ name }) => name)
  );
  let instance: { start: number; end: number; prefix: string } | undefined;
  for (const [i, { start, end }] of splitArguments(blanked, node.open, node.close).entries()) {
    const arg = blanked.slice(start, end);
    const name = /^\s*(\w+)\s*=(?!=)/.exec(arg);
    if (name ? !accepted.has(name[1]) : i > 0) return undefined;
    if (name && name[1] !== "modelInstance") {
      if (/\bit\b/.test(arg)) return undefined;
      continue;
    }
    const lead = /^\s*(?:modelInstance\s*=\s*)?/.exec(arg)?.[0].length ?? 0;
    const prefix = name ? "" : "modelInstance = ";
    instance = { start: start + lead, end: start + arg.trimEnd().length, prefix };
  }
  if (!instance) return undefined;
  const { start, end, prefix } = instance;
  const withInstance = (text: string) =>
    (expression.slice(0, start) + prefix + text + expression.slice(end)).split("\n");

  const value = expression.slice(start, end);
  // Created above the scene: `ModelNode(modelInstance = chair)` is the same call in the block.
  if (/^\w+$/.test(value)) return dedent(withInstance(value));
  const load = /^(\w+)\.createModelInstance\(\s*(?:assetFileLocation\s*=\s*)?([^,()]+?)\s*\)$/.exec(
    value
  );
  // Not a raw resource: `rememberModelInstance` takes a path.
  if (!load || !/^"|path|file|url|asset|location/i.test(load[2])) return undefined;
  return [
    `rememberModelInstance(${load[1]}, ${load[2]})?.let {`,
    ...dedent(withInstance("it")).map((line) => `    ${line}`),
    "}",
  ];
}

/** Removes the indentation of the closing parenthesis. */
function dedent(lines: string[]): string[] {
  const base = /^\s*/.exec(lines[lines.length - 1])?.[0] ?? "";
  return lines.map((line, i) => (i > 0 && line.startsWith(base) ? line.slice(base.length) : line));
}

function byHand(code: string, call: KotlinCall, target: string): string {
  const state =
    call.name === target
      ? `\`${target}\` has no \`childNodes\` parameter: the call on line ${lineOf(code, call.start)} does not compile.`
      : `\`${call.name}(childNodes = …)\` (line ${lineOf(code, call.start)}) keeps its 2.x name. It compiles, with a deprecation warning, while \`${target}\` has no \`childNodes\` parameter.`;
  const form =
    target === "ARSceneView"
      ? "To finish by hand, keep what the user placed in state and declare its nodes in the block: `var anchor by remember { mutableStateOf<Anchor?>(null) }`, `anchor = hit.createAnchorOrNull()` on a tap, then `ARSceneView(…) { anchor?.let { AnchorNode(anchor = it) { instance?.let { ModelNode(modelInstance = it) } } } }`, with `val instance = rememberModelInstance(modelLoader, path)`. To place one product, `AutoPlacementScene` does all of it."
      : "To finish by hand, declare each node of the list in the block: `SceneView(…) { rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) } }`.";
  return `${state} ${form}`;
}

/** The declared form needs `rememberModelInstance`, and neither `rememberNodes` nor the node class. */
function updateImports(code: string, kept: Set<string>): string {
  const body = blankCommentsAndStrings(code).replace(/^\s*import\s.*$/gm, "");
  const line = (name: string) => new RegExp(`^import io\\.github\\.sceneview\\.${name}\\n`, "m");
  let result = code;
  if (!/\brememberNodes\b/.test(body)) result = result.replace(line("rememberNodes"), "");
  // Only `ModelNode(…)` in a block is left when no call builds its instance.
  if (!/\bModelNode\b(?!\()|\bModelNode\([^)]*createModelInstance/.test(body)) {
    result = result.replace(line("node\\.ModelNode"), "");
  }
  const add = (name: string, after: string) => {
    if (line(name).test(result) || /^import io\.github\.sceneview\.\*/m.test(result)) return;
    // The loader can be a parameter, with no `rememberModelLoader` in the file.
    const place = [line(after), /^(?:import .*\n)(?![\s\S]*^import )/m].find((each) =>
      each.test(result)
    );
    if (place) result = result.replace(place, `$&import io.github.sceneview.${name}\n`);
  };
  if (/\brememberModelInstance\b/.test(body)) add("rememberModelInstance", "rememberModelLoader");
  // Another call keeps the old name, so its import stays beside the new one.
  if (kept.has("Scene") && /\bSceneView\s*\(/.test(body)) add("SceneView", "Scene");
  if (kept.has("ARScene") && /\bARSceneView\s*\(/.test(body)) add("ar.ARSceneView", "ar\\.ARScene");
  return result;
}

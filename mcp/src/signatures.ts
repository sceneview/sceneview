import { SYMBOLS } from "./generated/symbols.js";
import { closingBracket, splitArguments } from "./kotlin-scan.js";
import { isCurrent } from "./symbols.js";

export interface Parameter {
  name: string;
  type: string;
  /** A call may leave it out: it has a default value, or is a `vararg`. */
  optional: boolean;
}

let composables: Map<string, Parameter[][]> | undefined;
let deprecated: Map<string, Parameter[][]> | undefined;

/**
 * The parameters of the composable `name`, one list for each overload, or `undefined` when SceneView
 * does not declare it. Read from the sources, like every other name the validator knows: the surface
 * `get_api_surface` starts from is that of the last release, without the less common composables.
 */
export function composableOverloads(name: string): Parameter[][] | undefined {
  composables ??= readComposables((signatures) => {
    const current = signatures.filter(isCurrent);
    return current.length ? current : signatures;
  });
  return composables.get(name);
}

/** The deprecated overloads of a composable that has current ones: they compile, with a warning. */
export function deprecatedOverloads(name: string): Parameter[][] {
  deprecated ??= readComposables((signatures) =>
    signatures.some(isCurrent) ? signatures.filter((each) => each.startsWith("@Deprecated")) : []
  );
  return deprecated.get(name) ?? [];
}

/** The 2.x names, and their replacement. */
export const DEPRECATED_SCENES: Record<string, string> = {
  Scene: "SceneView",
  ARScene: "ARSceneView",
};

/** Name → the parameters of the overloads that `pick` keeps, among those of one package or class. */
function readComposables(pick: (signatures: string[]) => string[]): Map<string, Parameter[][]> {
  const result = new Map<string, Parameter[][]>();
  const declared = Object.values(SYMBOLS.signatures).flatMap((each) => Object.values(each));
  for (const line of declared.flatMap(pick)) {
    const match =
      /@Composable\s+(?:@\w+\s+)*(?:inline\s+)?fun\s+(?:<[^>]+>\s+)?(?:[\w.<>]+\.)?(\w+)\(/.exec(
        line
      );
    if (!match) continue;
    const open = match.index + match[0].length - 1;
    const close = closingBracket(line, open);
    if (close < 0) continue;
    const parameters: string[] = [];
    for (const { start, end } of splitArguments(line, open, close)) {
      const text = line.slice(start, end).replace(/^(?:@\w+(?:\([^)]*\))?\s*)*/, "");
      // `Map<String,Int>` is split at its comma: the second half has no `name:`.
      if (/^(?:(?:vararg|crossinline|noinline)\s+)?\w+\s*:/.test(text)) parameters.push(text);
      else if (parameters.length) parameters[parameters.length - 1] += `,${text}`;
    }
    const overload = parameters.map((text) => {
      const [, modifier, name, rest] = /^(?:(\w+)\s+)?(\w+)\s*:\s*([\s\S]*)$/.exec(text) ?? [];
      const [type, value] = rest.split(/(?<![<>!=])=(?![=>])/, 2);
      return { name, type: type.trim(), optional: modifier === "vararg" || value !== undefined };
    });
    result.set(match[1], [...(result.get(match[1]) ?? []), overload]);
  }
  return result;
}

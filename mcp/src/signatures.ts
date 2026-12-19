import { API_SURFACE } from "./generated/api-surface.js";
import { closingBracket, splitArguments } from "./kotlin-scan.js";

let composables: Map<string, Set<string>> | undefined;

/**
 * Parameter names of the composable `name`, over all its overloads, or `undefined` when the
 * generated API surface does not hold it. Read from the surface `get_api_surface` serves, so the
 * list cannot drift from the source.
 */
export function composableParameters(name: string): Set<string> | undefined {
  composables ??= readComposables(API_SURFACE);
  return composables.get(name);
}

function readComposables(surface: string): Map<string, Set<string>> {
  const result = new Map<string, Set<string>>();
  for (const line of surface.split("\n")) {
    const match = /@Composable\s+fun\s+(?:<[^>]+>\s+)?(?:[\w.]+\.)?(\w+)\(/.exec(line);
    if (!match) continue;
    const open = match.index + match[0].length - 1;
    const close = closingBracket(line, open);
    if (close < 0) continue;
    const names = result.get(match[1]) ?? new Set<string>();
    for (const { start, end } of splitArguments(line, open, close)) {
      // `Map<String,Int>` is split at its comma: the second half has no `name:` and is skipped.
      const name = /^(?:@\w+(?:\([^)]*\))?\s*)*(?:vararg\s+)?(\w+)\s*:/.exec(
        line.slice(start, end)
      );
      if (name) names.add(name[1]);
    }
    result.set(match[1], names);
  }
  return result;
}

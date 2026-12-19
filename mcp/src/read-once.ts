import { LLMS_TXT } from "./generated/llms-txt.js";

let byComposable: Map<string, Set<string>> | undefined;

/**
 * The parameters that the composable `name` reads only when it creates its node: it ignores a later
 * value without an error. They come from the "Read once by" lines of llms.txt, which
 * `tools/check-doc-signatures.mjs` compares with the source in CI. Overloads are merged.
 */
export function readOnceParameters(name: string): Set<string> | undefined {
  if (!byComposable) {
    byComposable = new Map();
    for (const [, composable, list] of LLMS_TXT.matchAll(/^Read once by `(\w+)`: (.*)\.$/gm)) {
      const names = byComposable.get(composable) ?? new Set<string>();
      for (const [, parameter] of list.matchAll(/`(\w+)`/g)) names.add(parameter);
      byComposable.set(composable, names);
    }
  }
  return byComposable.get(name);
}

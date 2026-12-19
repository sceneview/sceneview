/**
 * Minimal Kotlin scanning for the validator and the code migrator: both need to know where a
 * call or a block ends, which a regular expression cannot tell once brackets nest.
 */

const CLOSING: Record<string, string> = { "(": ")", "{": "}", "[": "]" };

/**
 * Replaces the content of comments and string literals with spaces, so that brackets and names
 * inside them are not read as code. Offsets and line numbers are unchanged.
 */
export function blankCommentsAndStrings(code: string): string {
  return code.replace(
    /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+'|\/\*[\s\S]*?\*\/|\/\/[^\n]*/g,
    (literal) => literal.replace(/[^\n]/g, " ")
  );
}

/**
 * Index of the bracket that closes the one at `open`, or -1 when the snippet stops before it.
 * `blanked` is the output of {@link blankCommentsAndStrings}.
 */
export function closingBracket(blanked: string, open: number): number {
  const stack: string[] = [];
  for (let i = open; i < blanked.length; i++) {
    const c = blanked[i];
    if (CLOSING[c]) {
      stack.push(CLOSING[c]);
    } else if (c === ")" || c === "}" || c === "]") {
      if (stack.pop() !== c) return -1;
      if (stack.length === 0) return i;
    }
  }
  return -1;
}

export interface KotlinCall {
  name: string;
  /** Offset of the name. */
  start: number;
  /** Offsets of the opening and closing parentheses. */
  open: number;
  close: number;
  /** Offsets of the braces of the trailing lambda, when there is one. */
  lambda?: { open: number; close: number };
}

/** Complete calls of `name(…)`, with their trailing lambda. `name` is a regular expression. */
export function findCalls(blanked: string, name: string): KotlinCall[] {
  const calls: KotlinCall[] = [];
  for (const match of blanked.matchAll(new RegExp(`(?<![\\w.])(${name})\\s*\\(`, "g"))) {
    const start = match.index ?? 0;
    if (/\b(?:fun|class|object|import)\s+$/.test(blanked.slice(Math.max(0, start - 16), start))) {
      continue;
    }
    const open = start + match[0].length - 1;
    const close = closingBracket(blanked, open);
    if (close < 0) continue;
    const call: KotlinCall = { name: match[1], start, open, close };
    const next = blanked.slice(close + 1).match(/^\s*\{/);
    if (next) {
      const lambdaOpen = close + next[0].length;
      const lambdaClose = closingBracket(blanked, lambdaOpen);
      if (lambdaClose > 0) call.lambda = { open: lambdaOpen, close: lambdaClose };
    }
    calls.push(call);
  }
  return calls;
}

/** The arguments between two parentheses, split at the top-level commas, with their offsets. */
export function splitArguments(
  blanked: string,
  open: number,
  close: number
): Array<{ start: number; end: number }> {
  const args: Array<{ start: number; end: number }> = [];
  let start = open + 1;
  for (let i = open + 1; i <= close; i++) {
    const c = blanked[i];
    if (CLOSING[c]) {
      const end = closingBracket(blanked, i);
      if (end < 0) break;
      i = end;
    } else if (c === "," || i === close) {
      if (blanked.slice(start, i).trim()) args.push({ start, end: i });
      start = i + 1;
    }
  }
  return args;
}

export function lineOf(code: string, offset: number): number {
  return code.slice(0, offset).split("\n").length;
}

/** Filament light settings. They belong to `apply`, not to the block that declares child nodes. */
export const LIGHT_BUILDER_CALL =
  /\b(?:intensity|intensityCandela|color|direction|position|castShadows|castLight|falloff|spotLightCone|sunAngularRadius|sunHaloSize|sunHaloFalloff|shadowOptions|lightChannel)\s*\(/;

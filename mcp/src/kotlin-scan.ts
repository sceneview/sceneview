/**
 * Minimal Kotlin scanning for the validator and the code migrator: both need to know where a
 * call or a block ends, which a regular expression cannot tell once brackets nest.
 */

const CLOSING: Record<string, string> = { "(": ")", "{": "}", "[": "]" };

/** Strings first: a `"https://…"` literal is not a line comment. */
const COMMENT_OR_STRING =
  /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+'|\/\*[\s\S]*?\*\/|\/\/[^\n]*/g;

const blank = (text: string) => text.replace(/[^\n]/g, " ");

/** Replaces comments with spaces. Offsets and line numbers are unchanged. */
export function blankComments(code: string): string {
  return code.replace(COMMENT_OR_STRING, (text) => (text.startsWith("/") ? blank(text) : text));
}

/**
 * Replaces comments and the content of string literals with spaces, so that brackets and names
 * inside them are not read as code. The quotes stay: `ImageNode("a.png")` still has an argument.
 * Offsets and line numbers are unchanged.
 */
export function blankCommentsAndStrings(code: string): string {
  return code.replace(COMMENT_OR_STRING, (text) => {
    if (text.startsWith("/")) return blank(text);
    const quote = text.startsWith('"""') ? 3 : 1;
    return text.slice(0, quote) + blank(text.slice(quote, -quote)) + text.slice(-quote);
  });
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

/** Offset of the bracket that closes the block around `offset`, or the end of the snippet. */
export function enclosingBlockEnd(blanked: string, offset: number): number {
  let depth = 0;
  for (let i = offset; i < blanked.length; i++) {
    if (CLOSING[blanked[i]]) depth++;
    else if (")}]".includes(blanked[i]) && --depth < 0) return i;
  }
  return blanked.length;
}

/** Index of the bracket that opens the one at `close`, or 0 when the snippet starts after it. */
export function openingBracket(blanked: string, close: number): number {
  let depth = 0;
  for (let i = close; i >= 0; i--) {
    if (")}]".includes(blanked[i])) depth++;
    else if (CLOSING[blanked[i]] && --depth === 0) return i;
  }
  return 0;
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
  return splitTopLevel(blanked, open, close, ",");
}

function splitTopLevel(blanked: string, open: number, close: number, separators: string) {
  const args: Array<{ start: number; end: number }> = [];
  let start = open + 1;
  for (let i = open + 1; i <= close; i++) {
    const c = blanked[i];
    if (CLOSING[c]) {
      const end = closingBracket(blanked, i);
      if (end < 0) break;
      i = end;
    } else if (separators.includes(c) || i === close) {
      if (blanked.slice(start, i).trim()) args.push({ start, end: i });
      start = i + 1;
    }
  }
  return args;
}

/** The text of the named argument `name` of a call, or `undefined`. */
export function argumentOf(blanked: string, call: KotlinCall, name: string): string | undefined {
  for (const { start, end } of splitArguments(blanked, call.open, call.close)) {
    const match = new RegExp(`^\\s*${name}\\s*=(?!=)`).exec(blanked.slice(start, end));
    if (match) return blanked.slice(start + match[0].length, end);
  }
  return undefined;
}

/** What runs its block on the spot, unlike the callback that `onClick = { … }` keeps for later. */
const RUNS_NOW =
  /(?:^|[^\w@])(?:also|apply|else|filter\w*|find|first\w*|for\w*|if|let|map\w*|onEach|repeat|run|when|with)\s*$/;

/** The lambda `{ … }` without the callbacks inside it, which read a value each time they run. */
export function withoutCallbacks(lambda: string): string {
  let text = lambda;
  for (let i = lambda.indexOf("{") + 1; i > 0 && i < text.length; i++) {
    if (text[i] !== "{") continue;
    let before = text.slice(0, i).trimEnd();
    if (before.endsWith(")")) before = before.slice(0, openingBracket(before, before.length - 1));
    const close = closingBracket(text, i);
    if (RUNS_NOW.test(before) || close < 0) continue;
    text = text.slice(0, i) + blank(text.slice(i, close + 1)) + text.slice(close + 1);
  }
  return text;
}

export interface ComposeState {
  name: string;
  /** Whether `text` reads it. */
  readBy(text: string): boolean;
  /** Whether `text` reads it, or a state that its value comes from. */
  drives(text: string): boolean;
}

/**
 * The values of the snippet that change over time: `var size by remember { mutableFloatStateOf(1f) }`,
 * `val size = remember { … }` read as `size.value`, and `val half = size / 2`, which follows them.
 */
export function composeStates(blanked: string): ComposeState[] {
  const states: ComposeState[] = [];
  const source =
    /\b(?:mutable(?:Int|Long|Float|Double)?StateOf|derivedStateOf|produceState|collectAsState\w*|observeAsState|animate[A-Z]\w*)\b/;
  for (const match of blanked.matchAll(/\bva[lr]\s+(\w+)\s*(?::[^=\n]*?)?\s*(=|\bby\b)(?!=)/g)) {
    const [, name, operator] = match;
    const value = blanked.slice(
      match.index + match[0].length,
      endOfStatement(blanked, match.index + match[0].length)
    );
    const isState = source.test(value);
    const parents = isState ? [] : states.filter((state) => state.readBy(value));
    // `remember { }` keeps its first value.
    if (!isState && (!parents.length || operator === "by" || /\bremember\w*\b/.test(value)))
      continue;
    const property = isState && operator === "=" ? "\\s*\\.\\s*(?:\\w+V|v)alue" : "";
    // Not an assignment, nor the name of an argument.
    const read = new RegExp(`(?<![\\w.])${name}${property}\\b(?!\\s*=(?!=))`);
    const readBy = (text: string) => read.test(text);
    const drives = (text: string) => readBy(text) || parents.some((parent) => parent.drives(text));
    states.push({ name, readBy, drives });
  }
  return states;
}

/** Offset where the statement at `from` ends, brackets closed. A chained `.call()` goes on. */
export function endOfStatement(blanked: string, from: number): number {
  let i = from;
  for (; i < blanked.length; i++) {
    if (blanked[i] === "\n" && !/^\s*\??\./.test(blanked.slice(i, i + 80))) break;
    // The end of the block that holds the statement: `{ anchor = it }`.
    if (")}]".includes(blanked[i])) break;
    if (!CLOSING[blanked[i]]) continue;
    const close = closingBracket(blanked, i);
    if (close < 0) break;
    i = close;
  }
  return i;
}

/**
 * What opens each block around `offset`, like `key(size)` or `model?.let`, and what comes before
 * the call itself on its line, like `if (ready)`. Without the lambdas they are given.
 */
export function headersAround(blanked: string, offset: number): string[] {
  const headers: string[] = [];
  let header = "";
  let open = true;
  for (let i = offset - 1, depth = 0, braces = 0; i >= 0; i--) {
    const c = blanked[i];
    if (c === ")" || c === "}" || c === "]") {
      depth++;
      if (c === "}") braces++;
    } else if (CLOSING[c] && depth > 0) {
      depth--;
      if (c === "{") braces--;
    } else if (depth === 0 && (c === "\n" || c === ";" || CLOSING[c])) {
      // The statement starts here: the brackets it spans several lines with are closed.
      if (open) headers.push(header);
      open = c === "{";
      header = "";
      continue;
    }
    if (open && braces === 0) header = c + header;
  }
  if (open) headers.push(header);
  return headers;
}

export function lineOf(code: string, offset: number): number {
  return code.slice(0, offset).split("\n").length;
}

// Symbols the snippet declares itself (`fun MyShowcaseScene(…)`, `class ShelfNode(…) :
// Node(engine)`) exist by definition — they are the caller's own wrappers, not calls into
// SceneView, and the SDK's naming idiom (`WallPlacementScene`, `PhysicsNode`) makes such
// suffixes natural. The optional parts skip a generic parameter list and a receiver type.
export function locallyDeclaredNames(code: string): Set<string> {
  const declaration =
    /\bfun\s+(?:<[^>]*>\s+)?(?:[^(=\n]*\.)?(\w+)\s*\(|\b(?:class|interface|object|typealias)\s+(\w+)/g;
  return new Set([...code.matchAll(declaration)].map(([, fun, type]) => fun ?? type));
}

/** The names above and those that an import takes from another package than SceneView's. */
export function namesFromElsewhere(code: string): Set<string> {
  const names = locallyDeclaredNames(code);
  for (const [, path, alias] of code.matchAll(
    /^\s*import\s+(?!io\.github\.sceneview\.|com\.google\.ar\.sceneform\.)([\w.]+)(?:\s+as\s+(\w+))?\s*$/gm
  )) {
    names.add(alias ?? path.slice(path.lastIndexOf(".") + 1));
  }
  return names;
}

export const ENGINE_ARGUMENT = /^(?:engine\s*=(?!=)|(?:\w+\.)*engine$)/;

/** Filament light settings. They belong to `apply`, not to the block that declares child nodes. */
const LIGHT_BUILDER_CALL =
  /^(intensity|intensityCandela|color|direction|position|castShadows|castLight|falloff|spotLightCone|sunAngularRadius|sunHaloSize|sunHaloFalloff|shadowOptions|lightChannel)\s*\(/;
const LIGHT_TYPE = /^(?:type\s*=(?!=)|(?:com\.google\.android\.filament\.)?LightManager\.Type\.)/;

/** Only standalone settings belong to the builder. A child can call e.g. pose.position(). */
export function misplacedLightBlocks(
  code: string,
  onUncertain?: (line: number) => void
): KotlinCall[] {
  if (!code.includes("LightNode")) return [];
  const blanked = blankCommentsAndStrings(code);
  const otherNames = namesFromElsewhere(blanked);
  // A local callback or a function parameter can have the same name as a builder method.
  for (const [, local, parameter] of blanked.matchAll(/\b(?:val|var)\s+(\w+)|\b(\w+)\s*:\s*\(/g)) {
    otherNames.add(local ?? parameter);
  }
  if (otherNames.has("LightNode")) return [];
  const text = (part: { start: number; end: number }) => blanked.slice(part.start, part.end).trim();
  return findCalls(blanked, "LightNode").filter(({ start, open, close, lambda }) => {
    if (!lambda || blanked.slice(0, start).trimEnd().endsWith(".")) return false;
    const args = splitArguments(blanked, open, close).map(text);
    // The constructor takes (engine, type, ...), whatever the engine expression is called.
    const named = /^\w+\s*=(?!=)/;
    if (
      args.some((arg) => ENGINE_ARGUMENT.test(arg)) ||
      (args.length > 1 && !named.test(args[0]) && LIGHT_TYPE.test(args[1]))
    ) {
      return false;
    }

    const statements = splitTopLevel(blanked, lambda.open, lambda.close, ";\n").map(text);
    const settings = statements.filter((statement) => {
      const match = LIGHT_BUILDER_CALL.exec(statement);
      return match && !otherNames.has(match[1]);
    });
    if (!settings.length) return false;
    // A computed argument may itself call a composable, which cannot run in the builder.
    if (
      !args.some((arg) => LIGHT_TYPE.test(arg)) ||
      args.some((arg, index) => !named.test(arg) && (index > 0 || !LIGHT_TYPE.test(arg))) ||
      args.some((arg) => /^(?:apply|content)\s*=/.test(arg)) ||
      settings.length !== statements.length ||
      settings.some((s) => {
        const open = s.indexOf("(");
        const value = s.slice(open + 1, -1).trim();
        return closingBracket(s, open) !== s.length - 1 || !value || /[(){}]/.test(value);
      })
    ) {
      onUncertain?.(lineOf(code, start));
      return false;
    }
    return true;
  });
}

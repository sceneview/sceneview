import {
  blankCommentsAndStrings,
  type ComposeState,
  composeStates,
  endOfStatement,
  openingBracket,
} from "./kotlin-scan.js";

/** A named function of the snippet, or a lambda that it keeps in a `val`. */
interface LocalFunction {
  name: string;
  open: number;
  close: number;
  /** For `@Composable fun Shoe(color: Color)`, what it takes. It runs again, nobody calls it. */
  parameters?: string;
}

/** The block that runs some code: a click, an effect, a function of the snippet. */
export interface Runner {
  /** `other` runs once, when a node is created, or while the scene is awake. */
  kind: "event" | "effect" | "frame" | "function" | "other";
  open: number;
  close: number;
  /** For an effect: its keys, and whether a loop repeats the code. */
  keys?: string;
  loops?: boolean;
  /** For a function. */
  local?: LocalFunction;
}

/** What opens a block: `onClick = {` of `Button`, `LaunchedEffect(size) {`, `if (ready) {`. */
interface Opener {
  name: string;
  /** Offset of the name. */
  start: number;
  /** The text between the parentheses before the brace. */
  args?: string;
  /** For the named argument `name = {`, the function that takes it. */
  callee?: string;
  isArgument: boolean;
}

/** What runs its callbacks from ARCore, or from a touch on the scene, which wakes it. */
const SCENE_CALLBACKS = /^(?:(?:AR)?Scene(?:View)?|\w*PlacementScene|\w*Node|remember\w+)$/;
const EFFECT = /^(?:Launched|Disposable|Side)Effect$/;
const CLICK_MODIFIER = /^(?:clickable|combinedClickable|selectable|toggleable|triStateToggleable)$/;

/** Which click, effect or function runs each part of a snippet, and what follows its states. */
export class KotlinSnippet {
  readonly blanked: string;
  readonly states: ComposeState[];
  readonly functions: LocalFunction[] = [];
  /** The closest bracket still open at each offset, or -1. */
  private readonly openAt: Int32Array;
  private readonly closeOf = new Map<number, number>();
  private readonly declarations = new Map<string, { start: number; end: number }>();
  private readonly reads = new Map<ComposeState, ComposeState[]>();
  private readonly writes = new Map<ComposeState, number[]>();
  private readonly calls = new Map<string, number[]>();

  constructor(code: string) {
    this.blanked = blankCommentsAndStrings(code);
    this.openAt = new Int32Array(this.blanked.length + 1).fill(-1);
    const open: number[] = [];
    for (let i = 0; i < this.blanked.length; i++) {
      this.openAt[i] = open.at(-1) ?? -1;
      if ("({[".includes(this.blanked[i])) open.push(i);
      else if (")}]".includes(this.blanked[i])) this.closeOf.set(open.pop() ?? -1, i);
    }
    this.openAt[this.blanked.length] = open.at(-1) ?? -1;
    this.states = composeStates(this.blanked);
    this.findFunctions();
  }

  /** The end of the block, or of the snippet when it stops before. */
  end(open: number): number {
    return this.closeOf.get(open) ?? this.blanked.length;
  }

  /** The brackets still open at `offset`, the closest first. */
  bracketsAround(offset: number): number[] {
    const around: number[] = [];
    for (let at = this.openAt[offset]; at >= 0; at = this.openAt[at]) around.push(at);
    return around;
  }

  blocksAround(offset: number): number[] {
    return this.bracketsAround(offset).filter((open) => this.blanked[open] === "{");
  }

  private findFunctions() {
    const { blanked } = this;
    for (const match of blanked.matchAll(
      /\bfun\s+(?:<[^>\n]*>\s*)?(?:[\w.<>?, ]+\.)?(\w+)\s*\(/g
    )) {
      const paren = match.index + match[0].length - 1;
      const end = this.end(paren);
      const body = /^\)\s*(?::\s*[\w.<>?, ]+)?\s*\{/.exec(blanked.slice(end, end + 200));
      if (!body) continue;
      const open = end + body[0].length - 1;
      const before = blanked.slice(Math.max(0, match.index - 200), match.index);
      const parameters = /@Composable\b[^{}()]*$/.test(before)
        ? blanked.slice(paren + 1, end)
        : undefined;
      this.functions.push({ name: match[1], open, close: this.end(open), parameters });
    }
    for (const match of blanked.matchAll(/\bval\s+(\w+)\s*(?::[^=\n]+)?=\s*\{/g)) {
      const open = match.index + match[0].length - 1;
      this.functions.push({ name: match[1], open, close: this.end(open) });
    }
  }

  openerOf(open: number): Opener {
    const { blanked } = this;
    const from = Math.max(0, open - 2000);
    const head = blanked
      .slice(from, open)
      .replace(/\w+@\s*$/, "")
      .trimEnd();
    if (head.endsWith(")")) {
      const paren = openingBracket(head, head.length - 1);
      const word = /(\w+)\s*(?:<[^<>{}()]*>)?\s*$/.exec(head.slice(0, paren));
      const args = head.slice(paren + 1, -1);
      return { name: word?.[1] ?? "", start: from + (word?.index ?? 0), args, isArgument: false };
    }
    const argument = /(\w+)\s*=$/.exec(head);
    if (argument) {
      const start = from + argument.index;
      const call = this.openAt[start];
      const callee = blanked[call] === "(" ? /(\w+)\s*$/.exec(blanked.slice(0, call)) : null;
      return { name: argument[1], start, callee: callee?.[1], isArgument: true };
    }
    const word = /(\w+)$/.exec(head);
    return { name: word?.[1] ?? "", start: from + (word?.index ?? 0), isArgument: false };
  }

  /** What runs the code at `offset`, `undefined` for the body of a class or of a file. */
  runnerOf(offset: number): Runner | undefined {
    for (const open of this.blocksAround(offset)) {
      const block = { open, close: this.end(open) };
      const local = this.functions.find((one) => one.open === open);
      if (local) return { ...block, kind: "function", local };
      const { name, args, callee, start, isArgument } = this.openerOf(open);
      if (EFFECT.test(name)) {
        const loops = this.conditions("while", open, offset).some(({ end }) => offset < end);
        return { ...block, kind: "effect", keys: args, loops };
      }
      if (/^remember/.test(name) || (isArgument && /^(?:apply|nodeApply)$/.test(name))) {
        return { ...block, kind: "other" };
      }
      // `loader.createInstance().apply { … }` configures what it has just created.
      const created = /\b(?:create|remember)\w*\([^\n]*\)\s*\.\s*$/;
      if (name === "apply" && created.test(this.blanked.slice(Math.max(0, start - 300), start))) {
        return { ...block, kind: "other" };
      }
      if (isArgument && name === "onFrame") {
        return { ...block, kind: /^Scene(?:View)?$/.test(callee ?? "") ? "frame" : "other" };
      }
      if (isArgument && /^on[A-Z]/.test(name)) {
        const isEvent = callee !== undefined && !SCENE_CALLBACKS.test(callee);
        return { ...block, kind: isEvent ? "event" : "other" };
      }
      if (CLICK_MODIFIER.test(name)) return { ...block, kind: "event" };
    }
    return undefined;
  }

  /** The `if (…)` or the `while (…)` between two offsets, with the end of what they hold. */
  conditions(word: "if" | "while", from: number, to: number) {
    const { blanked } = this;
    const heads = blanked.slice(from, to).matchAll(new RegExp(`\\b${word}\\s*\\(`, "g"));
    return [...heads].map((match) => {
      const open = from + match.index + match[0].length - 1;
      const close = this.end(open);
      const block = /^\s*\{/.exec(blanked.slice(close + 1, close + 200));
      const end = block ? this.end(close + block[0].length) : endOfStatement(blanked, close + 1);
      return { text: blanked.slice(open + 1, close), close, end };
    });
  }

  /** The places that call a function of the snippet, by its name. */
  callsOf({ name }: LocalFunction): number[] {
    const known = this.calls.get(name);
    if (known) return known;
    const found = [...this.blanked.matchAll(new RegExp(`(?<!\\w)${name}\\s*\\(`, "g"))]
      .map((match) => match.index)
      .filter((at) => !/\bfun\s[^(){}\n]*$/.test(this.blanked.slice(Math.max(0, at - 200), at)));
    this.calls.set(name, found);
    return found;
  }

  /** Offsets of the statement that declares `state`. */
  declarationOf({ name }: ComposeState): { start: number; end: number } {
    const known = this.declarations.get(name);
    if (known) return known;
    const found = this.blanked.search(new RegExp(`\\bva[lr]\\s+${name}\\s*(?:[:=]|by\\b)`));
    const start = Math.max(0, found);
    const declaration = { start, end: endOfStatement(this.blanked, start) };
    this.declarations.set(name, declaration);
    return declaration;
  }

  /** The type of `state`, as its declaration writes it: `mutableStateOf<Anchor?>(null)`. */
  isDeclaredWith(state: ComposeState, pattern: RegExp): boolean {
    const { start, end } = this.declarationOf(state);
    return pattern.test(this.blanked.slice(start, end));
  }

  /** The states that `state` comes from, itself included. */
  sourcesOf(state: ComposeState): ComposeState[] {
    const found = new Set([state]);
    // A set also visits what is added on the way.
    for (const one of found) for (const source of this.readsOf(one)) found.add(source);
    return [...found];
  }

  /** The states that the declaration of `state` reads. */
  private readsOf(state: ComposeState): ComposeState[] {
    const known = this.reads.get(state);
    if (known) return known;
    const { start, end } = this.declarationOf(state);
    const value = this.blanked.slice(start, end).replace(/^va[lr]\s+\w+/, "");
    const found = this.states.filter((other) => other.readBy(value));
    this.reads.set(state, found);
    return found;
  }

  /** Where the snippet gives a new value to `state`. */
  writesOf(state: ComposeState): number[] {
    const known = this.writes.get(state);
    if (known) return known;
    const write = `(?<![\\w.])(?<!\\bva[lr]\\s+)${state.name}(?:\\s*\\.\\s*\\w*[vV]alue)?\\s*(?:=(?!=)|[-+*/]=|\\+\\+|--)`;
    const found = [...this.blanked.matchAll(new RegExp(write, "g"))]
      .map((match) => match.index)
      // `AnchorNode(anchor = placed)` names an argument.
      .filter((at) => this.blanked[this.openAt[at]] !== "(");
    this.writes.set(state, found);
    return found;
  }
}

import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import {
  argumentOf,
  blankComments,
  type ComposeState,
  endOfStatement,
  findCalls,
  type KotlinCall,
  lineOf,
  splitArguments,
} from "./kotlin-scan.js";
import { KotlinSnippet, type Runner } from "./kotlin-snippet.js";

/**
 * Code that compiles and loses a change on screen: a write that does not wake a scene at rest, and
 * an anchor replaced under its content. Both rules stay silent when they are not sure.
 */

/** Since this release, `SceneView` stops drawing about half a second after the last change. */
const SLEEPS_SINCE = "4.38.0";

/**
 * The first release where `playAnimation`, a new `animationName` and SceneView's own material
 * setters wake the scene, and where the content of an `AnchorNode` survives a new anchor
 * (https://github.com/sceneview/sceneview/pull/6061). Filament's `setParameter` and `animator`
 * still need `requestRender()` there. If it ships under another number, change this line only.
 */
const FIXED_SINCE = "4.83.1";

/** More than a screen: these checks compare every part of the code with the others. */
const LONGEST = 30_000;
/** How many functions of the snippet, one calling the other, are followed up to a click. */
const DEEPEST = 3;

export interface LostChange {
  message: string;
  line: number;
}

/** The version that a dependency of the snippet names, or the one this server describes. */
function versionOf(source: string): string {
  const dependency = /["']io\.github\.sceneview:(?:ar)?sceneview:(\d+\.\d+\.\d+)/;
  return dependency.exec(blankComments(source))?.[1] ?? LATEST_SCENEVIEW_RELEASE;
}

function isOlder(version: string, than: string): boolean {
  const [one, other] = [version, than].map((text) => text.split(".").map(Number));
  const at = one.findIndex((part, i) => part !== other[i]);
  return at >= 0 && one[at] < other[at];
}

// ─── A write that a scene at rest does not show ──────────────────────────────

/** SceneView's own setters, in `io.github.sceneview.material`. */
const MATERIAL_SETTER =
  /\.\s*(set(?:\w+(?:Factor|Index|Map|UvMatrix)|NormalScale|AoStrength|EmissiveStrength|Color|Metallic|Roughness|Reflectance|Texture))\s*\(/g;

/** The members of SceneView's types that ask for a frame themselves. */
const WAKING_WRITE =
  /\.\s*(?:position|quaternion|rotation|scale|transform|world\w+|isVisible|materialInstance|intensity|color|lightDirection)\s*(?:=(?!=)|[-+*/]=)|\bset(?:MaterialInstance|Geometry)\w*\s*\(/;

/** What moves by itself, or an `onAnimationFrame` that draws every frame. */
const ALWAYS_AWAKE =
  /\bonAnimationFrame\b|\bContinuous\s*\(|\brememberInfiniteTransition\b|\bautoAnimate\s*=\s*true\b|(?<![\w.])(?:VideoNode|PhysicsNode)\s*[({]/;

type Written = "material" | "clip" | "pose";

const wakesItself = (text: string) => /\brequestRender\b/.test(text) || WAKING_WRITE.test(text);
const calledIn = (text: string) => [...text.matchAll(/(\w+)\s*\(/g)].map(([, name]) => name);

class SleepingScene extends KotlinSnippet {
  /** What the scene draws from: its arguments and its nodes, without its effects and callbacks. */
  private readonly drawn: string;
  /** The states that change what the scene draws. */
  private readonly drawnStates: Set<ComposeState>;
  private waking?: Set<string>;

  constructor(
    code: string,
    private readonly version: string
  ) {
    super(code);
    this.drawn = this.drawnText();
    const read = this.states.filter((state) => state.readBy(this.drawn));
    this.drawnStates = new Set(read.flatMap((state) => this.sourcesOf(state)));
  }

  private drawnText(): string {
    const { blanked } = this;
    let drawn = blanked;
    const cut = (from: number, to: number) => {
      drawn = drawn.slice(0, from) + " ".repeat(to - from) + drawn.slice(to);
    };
    // `val color = swatches[index]` draws only where something reads `color`.
    for (const state of this.states) {
      const { start, end } = this.declarationOf(state);
      cut(start, end);
    }
    // A new clip wakes nothing.
    for (const { open, close } of findCalls(blanked, "ModelNode")) {
      const args = splitArguments(blanked, open, close);
      const clip = args.find(({ start }) =>
        /^\s*animationName\b/.test(blanked.slice(start, close))
      );
      if (clip) cut(clip.start, clip.end);
    }
    const quiet = /\b(?:\w+Effect|remember)\s*[({]|\b(?:on[A-Z]\w*|apply)\s*=\s*\{/g;
    for (const match of blanked.matchAll(quiet)) {
      const open = match.index + match[0].length - 1;
      const close = this.end(open);
      const lambda = blanked[open] === "(" && /^\)\s*\{/.exec(blanked.slice(close, close + 100));
      cut(open, lambda ? this.end(close + lambda[0].length - 1) : close);
    }
    return [...blanked.matchAll(/(?<![\w.])Scene(?:View)?\s*([({])/g)]
      .map((match) => {
        const open = match.index + match[0].length - 1;
        const close = this.end(open);
        const lambda = match[1] === "(" && /^\)\s*\{/.exec(blanked.slice(close, close + 100));
        return drawn.slice(open, lambda ? this.end(close + lambda[0].length - 1) : close);
      })
      .join("\n");
  }

  /** Whether something in the snippet draws the scene all the time. */
  staysAwake(): boolean {
    const { blanked } = this;
    if (ALWAYS_AWAKE.test(blanked)) return true;
    // A clip that nothing stops, like `animationName = if (walks) "Walk" else "Idle"`.
    const names = findCalls(blanked, "ModelNode").map(
      (call) => argumentOf(blanked, call, "animationName") ?? "null"
    );
    if (names.some((name) => !/\bnull\b/.test(name))) return true;
    const stops =
      /\bplayingAnimations\s*\??\.\s*(?:clear|remove)\b|\bstopAnimation\s*\(|\bloop\s*=\s*false\b/;
    const starts = [...blanked.matchAll(/\bplayAnimation\s*\(/g)];
    if (!stops.test(blanked) && starts.some((at) => this.runnerOf(at.index)?.kind === "other")) {
      return true;
    }
    // A loop that moves a node, by itself or through a state.
    for (const match of blanked.matchAll(/\b(?:while\s*\(|onFrame\s*=\s*\{)/g)) {
      const open = blanked.indexOf("{", match.index);
      if (open < 0) continue;
      const isLoop = match[0].startsWith("while");
      // `node.onFrame = { … }` is a driver: the scene draws as long as it is set.
      if (!isLoop && !/^Scene(?:View)?$/.test(this.openerOf(open).callee ?? "")) return true;
      const block = { open, close: this.end(open) };
      if (WAKING_WRITE.test(blanked.slice(block.open, block.close)) || this.redraws(block)) {
        return true;
      }
    }
    return false;
  }

  /** Whether the block sets a state that the scene draws from. */
  private redraws({ open, close }: { open: number; close: number }): boolean {
    return [...this.drawnStates].some((state) =>
      this.writesOf(state).some((at) => open < at && at < close)
    );
  }

  /** The writes that SceneView does not see. */
  unseenWrites(): Array<{ at: number; what: Written; runner: Runner }> {
    const { blanked } = this;
    const all = (pattern: RegExp, what: Written) =>
      [...blanked.matchAll(pattern)].map((match) => ({ at: match.index, what, name: match[1] }));
    const imports = new Set(
      [...blanked.matchAll(/^\s*import\s+io\.github\.sceneview\.material\.(\w+|\*)\s*$/gm)].map(
        ([, name]) => name
      )
    );
    const isOwn = (name: string) => imports.has(name) || imports.has("*");
    const seesItsOwn = !isOlder(this.version, FIXED_SINCE);
    const writes = all(/\.\s*(setParameter)\s*\(/g, "material");
    // A query or a request has a `setParameter` too. SceneView has its own, for vectors.
    const hasMaterial = /(?<!compose\.)\bmaterials?\b|\bmaterialInstance|\bMaterialInstance/.test(
      blanked
    );
    if (!hasMaterial || (seesItsOwn && isOwn("setParameter"))) writes.length = 0;
    if (!seesItsOwn) {
      const setters = all(MATERIAL_SETTER, "material");
      writes.push(...setters.filter(({ name }) => isOwn(name) || name.endsWith("Factor")));
    }
    // Without `autoAnimate = false`, the clips of the model already keep the scene awake.
    if (/\bautoAnimate\s*=\s*false\b/.test(blanked)) {
      writes.push(...all(/\b(applyAnimation)\s*\(/g, "pose"));
      if (!seesItsOwn) {
        writes.push(...all(/\b(playAnimation)\s*\(/g, "clip"));
        writes.push(...all(/\b(playingAnimations)\s*\[[^\]\n]*\]\s*=(?!=)/g, "clip"));
      }
    }
    return writes
      .filter(({ name }) => !this.functions.some((local) => local.name === name))
      .sort((one, other) => one.at - other.at)
      .flatMap(({ at, what }) => {
        const runner = this.runnerOf(at);
        return runner ? [{ at, what, runner }] : [];
      });
  }

  /** Whether the code at `offset` runs while the scene is at rest, and leaves it there. */
  leavesAsleep(offset: number, depth = 0): boolean {
    const runner = this.runnerOf(offset);
    if (!runner || runner.kind === "other") return false;
    const text = this.textRunWith(runner, offset);
    if (this.wakes(text) || this.redraws(runner)) return false;
    if (runner.kind === "effect") return runner.loops || this.runsAgain(runner, text);
    const { local } = runner;
    if (!local) return true;
    if (local.parameters !== undefined || depth > DEEPEST) return false;
    return this.callsOf(local).some((at) => this.leavesAsleep(at, depth + 1));
  }

  /** The text of `runner`, without the `else` of the blocks around `offset`, or their `if`. */
  private textRunWith(runner: Runner, offset: number): string {
    const { blanked } = this;
    let text = blanked;
    const cut = (from: number, to: number) => {
      if (to > from) text = text.slice(0, from) + " ".repeat(to - from) + text.slice(to);
    };
    for (const open of this.blocksAround(offset)) {
      if (open <= runner.open) break;
      const close = this.end(open);
      const after = /^\}\s*else\b/.exec(blanked.slice(close, close + 100));
      if (after) cut(close + 1, endOfStatement(blanked, close + after[0].length));
      const before = /\}\s*else\b[^{}]*$/.exec(blanked.slice(runner.open, open));
      if (before) {
        const end = runner.open + before.index;
        cut(this.bracketsAround(end)[0], end);
      }
    }
    return text.slice(runner.open, runner.close);
  }

  /** Whether `text` wakes the scene, or calls a function of the snippet that does. */
  private wakes(text: string): boolean {
    this.waking ??= this.wakingFunctions();
    return wakesItself(text) || calledIn(text).some((name) => this.waking?.has(name));
  }

  private wakingFunctions(): Set<string> {
    const bodies = this.functions.map(({ name, open, close }) => {
      const text = this.blanked.slice(open, close);
      return { name, calls: calledIn(text), wakes: wakesItself(text) };
    });
    const waking = new Set<string>();
    for (let size = -1; size < waking.size; ) {
      size = waking.size;
      for (const { name, calls, wakes } of bodies) {
        if (wakes || calls.some((called) => waking.has(called))) waking.add(name);
      }
    }
    return waking;
  }

  /** Whether a click changes a key of the effect, and nothing that the scene draws from. */
  private runsAgain({ keys, open }: Runner, text: string): boolean {
    // A `SideEffect` has no key.
    const read = keys === undefined || /\bsnapshotFlow\b/.test(text) ? `${keys} ${text}` : keys;
    const follows = this.states.some(
      (state) => state.readBy(read) && !this.drawnStates.has(state) && this.changesLater(state)
    );
    if (follows) return true;
    // `@Composable fun Shoe(color: Color)`: the caller changes it.
    const owner = this.functions.find(
      (one) => one.parameters !== undefined && one.open < open && open < one.close
    );
    const values = (owner?.parameters ?? "").matchAll(/(\w+)\s*:\s*(?:Color|Float|Boolean)\b/g);
    return [...values].some(([, name]) => {
      const reads = new RegExp(`(?<![\\w.])${name}\\b`);
      return reads.test(read) && !reads.test(this.drawn);
    });
  }

  /** Whether a click, or a flow from outside, changes `state` while the scene may be at rest. */
  changesLater(state: ComposeState): boolean {
    return this.sourcesOf(state).some((source) => {
      // A node or a model that arrives has just changed the scene.
      if (this.isDeclaredWith(source, /(?:Node|Model|Instance|Animator|Material)\w*\s*\??\s*>/)) {
        return false;
      }
      const flow = /\b(?:collectAsState\w*|observeAsState|animate[A-Z]\w*AsState)\b/;
      if (this.isDeclaredWith(source, flow)) return true;
      return this.writesOf(source).some((at) => this.runsOnClick(at));
    });
  }

  private runsOnClick(offset: number, depth = 0): boolean {
    const runner = this.runnerOf(offset);
    if (!runner || this.redraws(runner)) return false;
    const { kind, local } = runner;
    if (!local) return kind === "event";
    if (local.parameters !== undefined || depth > DEEPEST) return false;
    return this.callsOf(local).some((at) => this.runsOnClick(at, depth + 1));
  }
}

const STILL = "once the scene has been still for half a second";
const WAKE =
  "Call `node.requestRender()` right after: keep the node with `apply = { nodeRef = this }`, or pass a `rememberRenderInvalidator()` to `SceneView(renderInvalidator = …)`.";

const ASLEEP: Record<Written | "every frame", string> = {
  material: `This changes a material and nothing asks for a frame: ${STILL}, the new value stays off screen until something else moves. ${WAKE}`,
  clip: `This starts a clip and nothing asks for a frame: ${STILL}, after a pause for example, the model stays frozen. ${WAKE}`,
  pose: `This writes a pose and nothing asks for a frame: ${STILL}, the model stays frozen. ${WAKE}`,
  "every frame": `This writes a pose on every frame, and nothing asks for one: ${STILL}, the model freezes. Move the loop to \`SceneView(onAnimationFrame = { frameTimeNanos -> … })\`, which keeps the scene awake (\`onFrame\` does not). Or let the node play the clip: \`node.playAnimation(index)\`, then \`node.requestRender()\`.`,
};

/** The changes of a material, a clip or a pose that a scene at rest does not show. */
export function changesAsleep(code: string, source: string): LostChange[] {
  const version = versionOf(source);
  if (code.length > LONGEST || isOlder(version, SLEEPS_SINCE)) return [];
  // `ARSceneView` draws all the time.
  if (!/(?<!\w)Scene(?:View)?\s*[({]/.test(code) || /\bARScene|PlacementScene\b/.test(code)) {
    return [];
  }
  const scene = new SleepingScene(code, version);
  if (scene.staysAwake()) return [];
  const issues: LostChange[] = [];
  const writes = scene.unseenWrites();
  const reported = new Set<number>();
  for (const { at, what, runner } of writes) {
    // One report per click or effect, on its first write.
    if (reported.has(runner.open) || !scene.leavesAsleep(at)) continue;
    reported.add(runner.open);
    const repeats = writes.some(
      (one) =>
        one.what === "pose" &&
        one.runner.open === runner.open &&
        (one.runner.loops || one.runner.kind === "frame")
    );
    issues.push({ message: ASLEEP[repeats ? "every frame" : what], line: lineOf(code, at) });
  }
  if (!isOlder(version, FIXED_SINCE) || /\brequestRender\b/.test(scene.blanked)) return issues;
  for (const call of findCalls(scene.blanked, "ModelNode")) {
    const name = argumentOf(scene.blanked, call, "animationName") ?? "";
    const auto = argumentOf(scene.blanked, call, "autoAnimate") ?? "";
    if (!/\bnull\b/.test(name) || auto.trim() !== "false") continue;
    const state = scene.states.find((one) => one.readBy(name) && scene.changesLater(one));
    if (!state) continue;
    issues.push({
      message: `Half a second after \`animationName\` becomes \`null\`, the scene sleeps, and a new name does not wake it: the clip does not start again. Give \`SceneView\` \`frameRatePolicy = if (${state.name}) FrameRatePolicy.Continuous() else FrameRatePolicy.OnDemand()\`, with the condition of the clip, or call \`node.requestRender()\` when it starts.`,
      line: lineOf(code, call.start),
    });
  }
  return issues;
}

// ─── An anchor replaced under its content ────────────────────────────────────

/** The `mutableStateOf<Anchor?>` that gives `call` its anchor. */
function anchorStateOf(snippet: KotlinSnippet, call: KotlinCall): ComposeState | undefined {
  const { blanked } = snippet;
  const [first] = splitArguments(blanked, call.open, call.close);
  const positional = first ? blanked.slice(first.start, first.end) : "";
  const anchor = (argumentOf(blanked, call, "anchor") ?? positional).replace("!!", "").trim();
  const holding = (name: string) =>
    /^\w+(?:\.value)?$/.test(name)
      ? snippet.states.find(
          (state) => state.readBy(name) && snippet.isDeclaredWith(state, /\bAnchor\?/)
        )
      : undefined;
  for (const open of snippet.blocksAround(call.start)) {
    // `anchor?.let { placed -> AnchorNode(anchor = placed) }`
    const receiver = /(\w+(?:\.value)?)\s*\?\.\s*(?:let|also|run)\s*$/.exec(blanked.slice(0, open));
    if (receiver && lambdaParameters(blanked, open)[0] === anchor) return holding(receiver[1]);
  }
  // `val placed = anchor`
  const alias = new RegExp(`\\bval\\s+${anchor.replace(/\W.*/, "")}\\s*=\\s*([^\\n]*)`);
  const value = alias.exec(blanked.slice(0, call.start))?.[1].trim();
  return holding(value && !value.includes("mutableStateOf") ? value : anchor);
}

function lambdaParameters(blanked: string, open: number): string[] {
  const list = /^\{\s*([\w\s,:.?<>]+?)\s*->/.exec(blanked.slice(open, open + 200))?.[1];
  return list ? list.split(",").map((one) => one.split(":")[0].trim()) : ["it"];
}

/** Whether a tap can run the write at `offset` when `state` already holds an anchor. */
function replaces(snippet: KotlinSnippet, state: ComposeState, offset: number, depth = 0): boolean {
  const { blanked } = snippet;
  // `anchor = null`, or `anchor = anchor ?: …`
  const value = blanked.slice(offset, endOfStatement(blanked, offset)).replace(/^[^=]*=/, "");
  if (/^\s*null\b/.test(value) || state.readBy(value)) return false;
  // The callback or the function that writes it, and the parameters of the lambdas inside.
  const parameters: string[] = [];
  let root = -1;
  for (const open of snippet.blocksAround(offset)) {
    parameters.push(...lambdaParameters(blanked, open));
    const { name } = snippet.openerOf(open);
    if (/^on[A-Z]/.test(name) || snippet.functions.some((one) => one.open === open)) {
      if (name !== "onAnchorChanged") root = open;
      break;
    }
    if (/Effect$|^remember/.test(name)) return false;
  }
  if (root < 0) return false;
  // Any test on the state, or on something the code keeps, may mean "only the first time".
  const before = blanked.slice(root, offset);
  const isTested = new RegExp(`(?<![\\w.])${state.name}(?:\\.value)?\\s*[!=]=\\s*null`);
  if (isTested.test(before) || /\bwhen\b/.test(before)) return false;
  const isKept = (one: ComposeState) =>
    !snippet.sourcesOf(one).some((from) => snippet.isDeclaredWith(from, /\b(?:Frame|Session)\?/));
  for (const { text: condition, close, end } of snippet.conditions("if", root, offset)) {
    const leaves = /^\)\s*(?:\{\s*)?return\b/.test(blanked.slice(close, close + 200));
    if (!leaves && end < offset) continue;
    // `if (hit != null) { … }` and `if (hit == null) return` say nothing of the anchor.
    const text = condition.replace(leaves ? /[\w.]+\s*==\s*null/g : /[\w.]+\s*!=\s*null/g, "");
    const nulls = [...text.matchAll(/(\w+)(?:\([^()]*\))?\s*[!=]=\s*null/g)];
    if (nulls.some(([, name]) => !parameters.includes(name))) return false;
    if (/!\s*\w|[pP]laced/.test(text)) return false;
    if (snippet.states.some((one) => one.readBy(text) && isKept(one))) return false;
  }
  // The gesture or the button may be off once the anchor is there.
  const around = snippet.bracketsAround(root);
  const [call] = around;
  const besides =
    blanked[call] === "("
      ? blanked.slice(call, root) + blanked.slice(snippet.end(root), snippet.end(call))
      : "";
  const heads = around.map(
    (at) => blanked.slice(blanked.lastIndexOf("\n", at) + 1, at) + (snippet.openerOf(at).args ?? "")
  );
  if ([besides, ...heads].some((text) => state.readBy(text))) return false;
  const local = snippet.functions.find((one) => one.open === root);
  if (!local) return true;
  if (local.parameters !== undefined || depth > DEEPEST) return false;
  return snippet.callsOf(local).some((at) => replaces(snippet, state, at, depth + 1));
}

/** The nodes of an anchor that lose their content when the anchor changes. */
export function anchorsReplaced(code: string, source: string): LostChange[] {
  if (code.length > LONGEST || !code.includes("AnchorNode")) return [];
  if (!isOlder(versionOf(source), FIXED_SINCE)) return [];
  const snippet = new KotlinSnippet(code);
  const { blanked } = snippet;
  return findCalls(blanked, "AnchorNode").flatMap((call): LostChange[] => {
    // Without content, a new node at the new anchor is all there is.
    const state = call.lambda && anchorStateOf(snippet, call);
    if (!call.lambda || !state) return [];
    const { name } = state;
    const line = lineOf(code, call.start);
    const changed = argumentOf(blanked, call, "onAnchorChanged") ?? "";
    const writesBack = new RegExp(`(?<![\\w.])${name}(?:\\.value)?\\s*=(?!=)`).test(changed);
    const isDragged = /\bis(?:Position)?Editable\s*=\s*true\b/;
    if (writesBack && isDragged.test(argumentOf(blanked, call, "apply") ?? "")) {
      return [
        {
          message: `\`onAnchorChanged\` writes \`${name}\`, which this \`AnchorNode\` is built from: when a drag ends, the node is created again, it detaches the new anchor, and its content disappears. Remove \`onAnchorChanged\`: the node keeps its new anchor by itself.`,
          line,
        },
      ];
    }
    const isKeyed =
      /\bkey\s*\(/.test(blanked.slice(call.lambda.open, call.lambda.close)) ||
      snippet.blocksAround(call.start).some((open) => snippet.openerOf(open).name === "key");
    if (isKeyed || !snippet.writesOf(state).some((at) => replaces(snippet, state, at))) return [];
    return [
      {
        message: `A second tap gives \`${name}\` another anchor: this \`AnchorNode\` is created again, and its content, still attached to the first one, disappears. Wrap it in \`key(${name}) { AnchorNode(…) { … } }\`, with \`import androidx.compose.runtime.key\`. To place once, test \`${name} == null\` before you create the anchor.`,
        line,
      },
    ];
  });
}

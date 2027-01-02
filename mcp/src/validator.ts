import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import {
  argumentOf,
  blankComments,
  blankCommentsAndStrings,
  closingBracket,
  composeStates,
  enclosingBlockEnd,
  findCalls,
  headersAround,
  LIGHT_BUILDER_CALL,
  lineOf,
  openingBracket,
  SCENE_VIEW_AS_VIEW,
  splitArguments,
  withoutCallbacks,
} from "./kotlin-scan.js";
import { anchorsReplaced, changesAsleep } from "./lost-changes.js";
import { readOnceParameters } from "./read-once.js";
import {
  composableOverloads,
  DEPRECATED_SCENES,
  deprecatedOverloads,
  type Parameter,
} from "./signatures.js";
import {
  choiceForms,
  choiceParameters,
  choicesOf,
  didYouMean,
  importsOf,
  isKnownTopLevelFunction,
  isKnownTypeName,
  isScopeMember,
  knownTypeNames,
  manualPlacementReplacement,
  membersOfClass,
  rememberHelperNames,
  resolveImport,
} from "./symbols.js";

export interface ValidationIssue {
  severity: "error" | "warning" | "info";
  rule: string;
  message: string;
  line?: number;
}

interface Rule {
  id: string;
  severity: ValidationIssue["severity"];
  /** `code` comes without its comments when it is Kotlin, `source` is what was sent. */
  check: (code: string, lines: string[], source: string) => ValidationIssue[];
}

function findLines(lines: string[], pattern: RegExp): number[] {
  return lines.map((l, i) => (pattern.test(l) ? i + 1 : -1)).filter((n) => n !== -1);
}

interface ComposableCall {
  name: string;
  overloads: Parameter[][];
  /** Arguments with comments and string contents blanked, excluding the trailing lambda. */
  args: string[];
  /** How many arguments come without a name, then the names of the others. */
  positional: number;
  names: string[];
  /** The trailing lambda, braces included. */
  lambda?: string;
  lambdaClose?: number;
  passesEngine: boolean;
  inScene: boolean;
  /** Offsets of the name and of the closing parenthesis, or of the name's end without one. */
  start: number;
  end: number;
  line: number;
}

/** The calls of SceneView's composables, without those of the node class of the same name. */
function composableCalls(code: string): ComposableCall[] {
  const blanked = blankCommentsAndStrings(code);
  const otherNames = namesFromElsewhere(code);
  const inside = (blocks: Array<{ open: number; close: number }>, offset: number) =>
    blocks.some((block) => offset > block.open && offset < block.close);
  // `ViewNode { … }`, without parentheses.
  const bare = [...blanked.matchAll(/(?<![\w.@]|:\s{0,4})([A-Za-z]\w*)\s*\{/g)].flatMap((match) => {
    const start = match.index ?? 0;
    if (/\b(?:class|object|interface)\s+$/.test(blanked.slice(Math.max(0, start - 16), start))) {
      return [];
    }
    const open = start + match[0].length - 1;
    return [{ name: match[1], start, lambda: { open, close: closingBracket(blanked, open) } }];
  });
  const lambdasOf = (name: string) => [
    ...findCalls(blanked, name).flatMap((call) => (call.lambda ? [call.lambda] : [])),
    ...bare.flatMap((call) => (new RegExp(`^(?:${name})$`).test(call.name) ? [call.lambda] : [])),
  ];
  const sceneBlocks = lambdasOf("(?:AR)?Scene(?:View)?|AutoPlacementScene|ModelNode");
  const rememberBlocks = lambdasOf("remember\\w*");

  const calls: ComposableCall[] = [];
  for (const call of [...findCalls(blanked, "[A-Za-z]\\w*"), ...bare]) {
    let overloads = composableOverloads(call.name);
    if (!overloads || otherNames.has(call.name)) continue;
    // `fun create(): Scene {` returns Filament's own.
    if (DEPRECATED_SCENES[call.name] && /:\s*$/.test(blanked.slice(0, call.start))) continue;
    const inScene = inside(sceneBlocks, call.start) && !inside(rememberBlocks, call.start);
    // `Node` is too common a name to judge outside a scene.
    if (call.name === "Node" && !inScene) continue;
    const args =
      "open" in call
        ? splitArguments(blanked, call.open, call.close).map(({ start, end }) =>
            blanked.slice(start, end).trim()
          )
        : [];
    const names = args.flatMap((arg) => /^(\w+)\s*=(?!=)/.exec(arg)?.[1] ?? []);
    // Narrow only when the caller identifies the overload. A variable could hold either
    // a path or an instance. A string literal identifies the file overload.
    if (FILE_CALLS.has(call.name)) {
      const path = names.includes("fileLocation") || /^"+\s*"+$/.test(args[0] ?? "");
      const legacy =
        names.some((name) => ["modelInstance", "splatCloud", "assetReady"].includes(name)) ||
        (call.name === "AutoPlacementScene" && /^(true|false)$/.test(args[0] ?? ""));
      if (path || legacy) {
        overloads = overloads.filter((params) => (params[0]?.name === "fileLocation") === path);
      }
    }
    // `Scene(id = 3)` can be a type of the app.
    if (
      call.name === "Scene" &&
      "open" in call &&
      !/^\s*import\s+io\.github\.sceneview\.(?:Scene|\*)\s*$/m.test(code) &&
      ![...overloads, ...(composableOverloads(DEPRECATED_SCENES.Scene) ?? [])]
        .flat()
        .some(({ name }) => names.includes(name))
    ) {
      continue;
    }
    const passesEngine = args.some((arg) => /^(?:engine\s*=(?!=)|(?:\w+\.)*engine$)/.test(arg));
    // `remember(engine) { SphereNode(engine, …) }` is the node class, not the composable. So is
    // `ImageNode(materialLoader, …)`.
    const isClass =
      passesEngine || args.some((arg) => /^(?:\w+\.)*materialLoader(?:$|\s*=(?!=))/.test(arg));
    if (call.name.endsWith("Node") && isClass && !inScene) continue;
    calls.push({
      name: call.name,
      overloads,
      args,
      positional: args.length - names.length,
      names,
      lambda: call.lambda && blanked.slice(call.lambda.open, call.lambda.close + 1),
      lambdaClose: call.lambda?.close,
      passesEngine,
      inScene,
      start: call.start,
      end: "close" in call ? call.close : call.start + call.name.length,
      line: lineOf(code, call.start),
    });
  }
  return calls;
}

/** A positional first argument is either a position (4.87) or the legacy manager. */
function viewNodeCalls(code: string, blanked: string) {
  const managers = new Set(["windowManager", "manager"]);
  for (const [, name] of blanked.matchAll(/\bval\s+(\w+)\s*=\s*rememberViewNodeManager\s*\(/g)) {
    managers.add(name);
  }
  return composableCalls(code)
    .filter((call) => call.name === "ViewNode" && !call.passesEngine)
    .map((call) => {
      const first = call.args[0] ?? "";
      const legacy =
        call.names.includes("windowManager") ||
        managers.has(first) ||
        /^(?:rememberViewNodeManager|ViewNode\.WindowManager)\s*\(/.test(first);
      return { call, legacy };
    });
}

/** Keep every plausible overload, even when a variable hides the type of the first argument. */
function matchingOverloads(call: ComposableCall, overloads: Parameter[][]) {
  return overloads.filter(
    (parameters) =>
      call.positional <= parameters.length &&
      call.names.every((name) => parameters.some((parameter) => parameter.name === name))
  );
}

/** What each overload that has room for the arguments of the call still requires. */
function missingFrom(call: ComposableCall, overloads: Parameter[][]): Parameter[][] {
  return matchingOverloads(call, overloads).map((parameters) =>
    parameters.filter(
      ({ name, optional }, i) =>
        !optional &&
        i >= call.positional &&
        !call.names.includes(name) &&
        !(call.lambda !== undefined && i === parameters.length - 1)
    )
  );
}

function trailingParameters(call: ComposableCall) {
  const candidates = matchingOverloads(call, [
    ...call.overloads,
    ...deprecatedOverloads(call.name),
  ]);
  return candidates.map((parameters) => parameters.at(-1));
}

/** A block that gives no `it` to what it holds. After another one, an `it` can be the outer one. */
const GIVES_NO_IT =
  /(?:\bfun\s+(?:\w+\.)?\w+|(?:^|[^\w.])(?:else|if|for|while|when|key|with|(?:AR)?SceneView|\w*Node|Column|Row|Box|Surface|setContent|\w*Theme))\s*$/;

/**
 * `Hotspot(point, "Crown") { notes += it }`, written for the note that opens. Only `Hotspot` once
 * had such a block: elsewhere an `it` is the one of a lambda that the fragment leaves out, as it
 * is in `Hotspot(it.point, it.name) { select(it) }`.
 */
function readsMissingIt(code: string, call: ComposableCall): boolean {
  if (call.name !== "Hotspot" || /\bit\b/.test(call.args.join())) return false;
  let own = call.lambda?.slice(1, -1) ?? "";
  while (/\{[^{}]*\}/.test(own)) own = own.replace(/\{[^{}]*\}/g, "");
  if (!/(?<![\w.@])it\b(?!\s*(?:\(|=(?!=)))/.test(own)) return false;
  const blanked = blankCommentsAndStrings(code);
  // `for (it in parts)`, `val it = …`, `fun show(it: Part)`: a name like any other.
  if (/\bva[lr]\s+it\b|\bit\s*(?::|->|in\b)/.test(blanked)) return false;
  const [, ...around] = headersAround(blanked, call.start);
  return around.every((header) => {
    const text = header.trimEnd();
    return GIVES_NO_IT.test(
      text.endsWith(")") ? text.slice(0, openingBracket(text, text.length - 1)) : text
    );
  });
}

/** What the closest overload still requires, `undefined` when one takes the call as it is. */
function missingArguments(call: ComposableCall): Parameter[] | undefined {
  const current = missingFrom(call, call.overloads);
  const deprecated = missingFrom(call, deprecatedOverloads(call.name));
  if ([...current, ...deprecated].some((missing) => !missing.length)) return undefined;
  return (current.length ? current : deprecated).sort((a, b) => a.length - b.length)[0];
}

/** `node: Node`. The sources import some types under another name, `NodeImpl`. */
const declared = ({ name, type }: Parameter) => `${name}: ${type.replace(/Impl\b/g, "")}`;

/** `TubeNode(points: List<Position>, …)`, the current overload that takes the rest of the call. */
function currentForm(call: ComposableCall, dropped: string): string {
  const others = call.names.filter((name) => name !== dropped);
  const form =
    call.overloads.find((overload) =>
      others.every((name) => overload.some((parameter) => parameter.name === name))
    ) ?? call.overloads[0];
  return `\`${call.name}(${form.map(declared).join(", ")})\``;
}

const FILE_CALLS = new Set(["ModelNode", "SplatNode", "AutoPlacementScene"]);

const DECLARE_NODES =
  "Declare each node in the block. From 4.88 use `SceneView { ModelNode(path) }`.";

const VERTEX_COLOR_HINT =
  " For vertex data, write `vertexColor = …, materialInstance = paint` or pass `materialInstance = null` for the default flat material.";

/** Composables whose missing argument has a rule of its own, with a longer answer. */
const MISSING_ELSEWHERE = new Set(["AnchorNode", "rememberModelInstance"]);

/** Where the argument comes from, when its name and its type do not say it. */
const ARGUMENT_SOURCE: Record<string, string> = {
  assetReady: "Pass `instance != null`, with `instance` the result of `rememberModelInstance(…)`.",
  engine: "Pass `rememberEngine()`, hoisted at screen level and shared.",
  environmentLoader: "Pass `rememberEnvironmentLoader(engine)`.",
  materialLoader: "Pass `rememberMaterialLoader(engine)`.",
  modelInstance: "Load it with `rememberModelInstance(modelLoader, path)?.let { … }`.",
  modelLoader: "Pass `rememberModelLoader(engine)`.",
  viewContent: 'Use a trailing lambda, e.g. `ViewNode { Text("Hello") }`.',
};

/** The nodes that ARCore poses. They have no collision shape of their own. */
const ARCORE_NODE =
  /^(?:\w*Anchor|Pose|HitResult|DepthHitResult|Augmented(?:Image|Face)|Trackable)Node$/;

/** Vector types of `io.github.sceneview.math` that a scene writes as calls: `Position(y = 1f)`. */
const VECTORS = new Set(["Direction", "Position", "Rotation", "Scale", "Size"]);

/** The composables that run `apply` once. `SpatialAudioNode` runs it at every recomposition. */
const APPLY_ONCE =
  /^(?:(?!SpatialAudio)[A-Z]\w*Node|SecondaryCamera|ContactShadow|ShadowReceiverPlane|PlacementReticle|remember(?:AR)?CameraNode)$/;

/** The parameters that move or light the node in place. */
const LIVE = new Set(
  "position rotation scale isVisible isEditable intensity direction color".split(" ")
);

/** What to write instead, for the parameters that a screen most often drives. */
const READ_ONCE_FIXES: Record<string, string> = {
  apply:
    "Pass the value as a parameter when there is one, such as `intensity` and `color` of `LightNode`. Otherwise keep the node, `apply = { nodeRef = this }`, set it from a `LaunchedEffect`, and call its `requestRender()` after a change of material or clip.",
  scaleToUnits:
    "Scale a parent: `Node(scale = Scale(factor)) { ModelNode(modelInstance = it, scaleToUnits = 1f) }`.",
  autoAnimate:
    'For one clip, pass `animationName = "Walk", animationSpeed = if (playing) 1f else 0f`: it pauses and resumes at the same pose.',
  sessionConfiguration:
    "Use the typed parameter instead, such as `planeFindingMode`, `focusMode` or `flashMode`: those follow state.",
};

// Symbols the snippet declares itself (`fun MyShowcaseScene(…)`, `class ShelfNode(…) :
// Node(engine)`) exist by definition — they are the caller's own wrappers, not calls into
// SceneView, and the SDK's naming idiom (`WallPlacementScene`, `PhysicsNode`) makes such
// suffixes natural. The optional parts skip a generic parameter list and a receiver type.
function locallyDeclaredNames(code: string): Set<string> {
  const declaration =
    /\bfun\s+(?:<[^>]*>\s+)?(?:[^(=\n]*\.)?(\w+)\s*\(|\b(?:class|interface|object|typealias)\s+(\w+)/g;
  return new Set([...code.matchAll(declaration)].map(([, fun, type]) => fun ?? type));
}

/** The names above and those that an import takes from another package than SceneView's. */
function namesFromElsewhere(code: string): Set<string> {
  const names = locallyDeclaredNames(code);
  // A local value or a function parameter can itself be callable, including a composable.
  for (const [, value, parameter] of code.matchAll(
    /\b(?:val|var)\s+([A-Z]\w*)\b|[(,]\s*([A-Z]\w*)\s*:(?!:)/g
  )) {
    names.add(value ?? parameter);
  }
  for (const [, path, alias] of code.matchAll(
    /^\s*import\s+(?!io\.github\.sceneview\.|com\.google\.ar\.sceneform\.)([\w.]+)(?:\s+as\s+(\w+))?\s*$/gm
  )) {
    names.add(alias ?? path.slice(path.lastIndexOf(".") + 1));
  }
  return names;
}

function outdatedSceneViewVersionIssue(
  artifact: string,
  version: string,
  line: number
): ValidationIssue | undefined {
  const coordinate = `io.github.sceneview:${artifact}`;
  const [major, minor, patch] = version.split(/[.-]/).map(Number);
  const [latestMajor, latestMinor, latestPatch] = LATEST_SCENEVIEW_RELEASE.split(".").map(Number);
  if (major >= 4) {
    const behind = major - latestMajor || (minor || 0) - latestMinor || (patch || 0) - latestPatch;
    if (behind >= 0) return undefined;
    return {
      severity: "info",
      rule: "setup/outdated-sceneview-version",
      message: `\`${coordinate}:${version}\` is older than ${LATEST_SCENEVIEW_RELEASE}, the version that this check and \`llms.txt\` describe: what was added since does not compile there. Use \`${coordinate}:${LATEST_SCENEVIEW_RELEASE}\`.`,
      line,
    };
  }
  // 2.3.5 is the free 16 KB upgrade of an existing 2.x app: right there, wrong for new code.
  if ((version === "2.3.4" || version === "2.3.5") && artifact !== "sceneview-compose") {
    return {
      severity: "info",
      rule: "setup/outdated-sceneview-version",
      message: `\`${coordinate}:${version}\` has 16 KB pages and the 2.x API: right for an existing 2.x app, without new features.${version === "2.3.4" ? ` Change it to \`${coordinate}:2.3.5\`: 2.3.4 can crash when a screen with an \`ImageNode\` closes.` : ""} New code goes on \`${coordinate}:${LATEST_SCENEVIEW_RELEASE}\` (\`get_migration_guide\`).`,
      line,
    };
  }
  // It still has the API of 2.0.1. 2.0.0 was closer to 1.x.
  const keepsItsCode =
    artifact !== "sceneview-compose" && major === 2 && minor < 3 && (minor > 0 || patch > 0);
  const shortPath = keepsItsCode
    ? ` An existing app that only needs 16 KB pages can change the version to \`${coordinate}:2.3.5\` instead, for free, and keep its 2.x code: https://sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22.`
    : "";
  return {
    severity: "error",
    rule: "setup/outdated-sceneview-version",
    message: `\`${coordinate}:${version}\` is a pre-4.x release whose API no longer exists. Use \`${coordinate}:${LATEST_SCENEVIEW_RELEASE}\`, which also ships 16 KB page-size aligned native libraries (required by Google Play from February 1, 2027); if the app cannot move to compileSdk 37 / AGP 9 yet, use \`${coordinate}:4.18.0\`, the newest release that builds on AGP 8 / compileSdk 36. See the migration guide (\`get_migration_guide\`).${shortPath}`,
    line,
  };
}

const RULES: Rule[] = [
  // ─── Outdated SceneView dependency ──────────────────────────────────────
  {
    id: "setup/outdated-sceneview-version",
    severity: "error",
    check(_code, lines) {
      const issues: ValidationIssue[] = [];
      const directDependency =
        /io\.github\.sceneview:(sceneview|arsceneview|sceneview-compose):(\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)(?=["'])/;
      const directDependencies = new RegExp(directDependency.source, "g");
      findLines(lines, directDependency).forEach((lineNumber) => {
        for (const match of lines[lineNumber - 1].matchAll(directDependencies)) {
          const issue = outdatedSceneViewVersionIssue(match[1], match[2], lineNumber);
          if (issue) issues.push(issue);
        }
      });

      const catalogSections: string[] = [];
      let catalogSection = "";
      lines.forEach((line) => {
        const sectionMatch = line.match(/^\s*\[([^\]]+)]\s*(?:#.*)?$/);
        if (sectionMatch) {
          catalogSection = sectionMatch[1];
        }
        catalogSections.push(catalogSection);
      });

      // Version catalogs: resolve each SceneView entry of [libraries] to its
      // literal version or to the [versions] key it references.
      const versionValue = /(\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)/.source;
      const catalogVersions = new Map<string, { version: string; line: number }>();
      lines.forEach((line, index) => {
        if (catalogSections[index] !== "versions") return;
        const m = line.match(
          new RegExp(`^\\s*([A-Za-z0-9_.-]+)\\s*=\\s*["']${versionValue}["']\\s*(?:#.*)?$`)
        );
        if (m) catalogVersions.set(m[1], { version: m[2], line: index + 1 });
      });
      const reported = new Set(issues.map((issue) => issue.line));
      lines.forEach((line, index) => {
        if (catalogSections[index] !== "libraries") return;
        const artifactMatch =
          line.match(
            /\bmodule\s*=\s*["']io\.github\.sceneview:(sceneview|arsceneview|sceneview-compose)["']/
          ) ??
          (/\bgroup\s*=\s*["']io\.github\.sceneview["']/.test(line)
            ? line.match(/\bname\s*=\s*["'](sceneview|arsceneview|sceneview-compose)["']/)
            : null);
        if (!artifactMatch) return;
        let found: { version: string; line: number } | undefined;
        const inline = line.match(new RegExp(`\\bversion\\s*=\\s*["']${versionValue}["']`));
        if (inline) {
          found = { version: inline[1], line: index + 1 };
        } else {
          const ref = line.match(/\bversion\.ref\s*=\s*["']([^"']+)["']/);
          if (ref) found = catalogVersions.get(ref[1]);
        }
        if (!found || reported.has(found.line)) return;
        const issue = outdatedSceneViewVersionIssue(artifactMatch[1], found.version, found.line);
        if (!issue) return;
        reported.add(found.line);
        issues.push(issue);
      });

      return issues;
    },
  },

  // ─── Compose Multiplatform dependency with Android API ──────────────────
  {
    id: "setup/sceneview-compose-android-api",
    severity: "error",
    check(code, lines) {
      const composeDependency = /io\.github\.sceneview:sceneview-compose(?::[^\s"')]+)?/;
      if (!composeDependency.test(code)) return [];
      // A KMP module can declare the façade for commonMain AND the Android
      // artifact for androidMain: the Android API is then on the classpath.
      if (/io\.github\.sceneview:(?:sceneview|arsceneview)(?::|["'\s)]|$)/m.test(code)) return [];

      // A string literal is not API usage.
      const codeOnly = blankCommentsAndStrings(code);
      const localNames = locallyDeclaredNames(codeOnly);
      const androidImport = /\bimport\s+io\.github\.sceneview\.(?!compose(?:\.|\b))/;
      const androidNames = [
        "Scene",
        "SceneView",
        "ARScene",
        "ARSceneView",
        "PlacementScene",
        "AutoPlacementScene",
        "rememberEngine",
        "rememberModelLoader",
        "rememberModelInstance",
        "rememberEnvironmentLoader",
        "rememberMaterialLoader",
        "rememberView",
        "rememberARView",
        "ModelNode",
        "AnchorNode",
        "CubeNode",
        "LightNode",
      ];
      // A call (`Name(` or `Name {`) to an Android name the snippet does not declare itself.
      const calledAndroidNames = androidNames.filter(
        (name) => !localNames.has(name) && new RegExp(`\\b${name}\\s*[({]`).test(codeOnly)
      );
      if (!androidImport.test(codeOnly) && calledAndroidNames.length === 0) return [];

      const arNames = new Set([
        "ARScene",
        "ARSceneView",
        "PlacementScene",
        "AutoPlacementScene",
        "rememberARView",
        "AnchorNode",
      ]);
      const isAr =
        /\bimport\s+io\.github\.sceneview\.ar(?:\.|\b)/.test(codeOnly) ||
        calledAndroidNames.some((name) => arNames.has(name));
      const coordinate = isAr ? "io.github.sceneview:arsceneview" : "io.github.sceneview:sceneview";
      return findLines(lines, composeDependency).map((line) => ({
        severity: "error",
        rule: "setup/sceneview-compose-android-api",
        message: `\`sceneview-compose\` is the Compose Multiplatform \`SceneViewer\` façade and does not expose the Android \`io.github.sceneview.*\` API. Use \`${coordinate}\` instead.`,
        line,
      }));
    },
  },

  // ─── Threading ────────────────────────────────────────────────────────────
  {
    id: "threading/filament-off-main-thread",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      // `loadModelInstance` and the other suspend loaders switch to the main thread themselves.
      const calls =
        /\b(?:modelLoader|materialLoader|environmentLoader)\.create\w*|\bTexture\.Builder\b|\bengine\.create\w+/g;
      for (const block of blanked.matchAll(/\bDispatchers\.(?:IO|Default)\b[^{}]*\{/g)) {
        const open = (block.index ?? 0) + block[0].length - 1;
        const close = closingBracket(blanked, open);
        let body = blanked.slice(open, close < 0 ? undefined : close);
        // A nested withContext(Dispatchers.Main) is back on the main thread.
        for (const main of body.matchAll(/\bDispatchers\.Main(?:\.immediate)?\b[^{}]*\{/g)) {
          const mainOpen = (main.index ?? 0) + main[0].length - 1;
          const mainClose = closingBracket(body, mainOpen);
          if (mainClose < 0) continue;
          const inner = body.slice(mainOpen, mainClose).replace(/[^\n]/g, " ");
          body = body.slice(0, mainOpen) + inner + body.slice(mainClose);
        }
        for (const call of body.matchAll(calls)) {
          issues.push({
            severity: "error",
            rule: "threading/filament-off-main-thread",
            message: `\`${call[0]}\` runs on a background dispatcher here. Filament JNI calls must run on the **main thread**. Use \`rememberModelInstance\` in composables, the suspend function \`modelLoader.loadModelInstance(path)\` in a coroutine, or wrap the call in \`withContext(Dispatchers.Main)\`.`,
            line: lineOf(code, open + (call.index ?? 0)),
          });
        }
      }
      return issues;
    },
  },

  // ─── AR: plain Node worldPosition instead of AnchorNode ──────────────────
  {
    id: "ar/node-not-anchor",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (!code.includes("ARScene") && !code.includes("AnchorNode")) return issues;
      if (/\.worldPosition\s*=/.test(code)) {
        findLines(lines, /\.worldPosition\s*=/).forEach((line) => {
          issues.push({
            severity: "warning",
            rule: "ar/node-not-anchor",
            message:
              "Manually setting `worldPosition` inside an AR scene causes drift — ARCore remaps coordinates during tracking and plain nodes don't compensate. Use `AnchorNode(anchor = anchor)` instead, with `anchor` from `ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } })`.",
            line,
          });
        });
      }
      return issues;
    },
  },

  // ─── Missing null-check on rememberModelInstance ──────────────────────────
  {
    id: "composable/model-instance-null-check",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      // The first composition always gets `null`, while the file loads: `!!` crashes at every launch.
      const crash = (name: string, offset: number) =>
        issues.push({
          severity: "error",
          rule: "composable/model-instance-null-check",
          message: `\`rememberModelInstance\` returns \`null\` on the first composition, while the file loads: \`!!\` throws a NullPointerException each time the screen opens. Guard it: \`${name}?.let { ModelNode(modelInstance = it, ...) }\`.`,
          line: lineOf(code, offset),
        });
      for (const call of blanked.matchAll(/\brememberModelInstance\(/g)) {
        const close = closingBracket(blanked, call.index + call[0].length - 1);
        if (close > 0 && /^\s*!!/.test(blanked.slice(close + 1))) {
          crash("rememberModelInstance(…)", call.index);
        }
      }
      if (issues.length) return issues;
      const assignMatch = /val\s+(\w+)\s*=\s*rememberModelInstance\(/.exec(blanked);
      if (!assignMatch) return issues;
      const varName = assignMatch[1];
      const end = closingBracket(blanked, assignMatch.index + assignMatch[0].length - 1);
      const after = end > 0 ? blanked.slice(end + 1) : "";
      // `?: return` on the call itself leaves a non-null value.
      if (/^\s*\?:/.test(after)) return issues;
      // After `if (x != null)` or `if (x == null) return`, the `!!` is only useless.
      if (!new RegExp(`\\b${varName}\\s*[!=]=\\s*null`).test(blanked)) {
        const asserted = new RegExp(`\\bmodelInstance\\s*=\\s*${varName}\\s*!!`).exec(blanked);
        if (asserted) {
          crash(varName, asserted.index);
          return issues;
        }
      }
      // A smart cast or a shadowing lambda parameter makes the same name non-null.
      const guarded = new RegExp(
        `\\b${varName}\\s*!=\\s*null|\\b${varName}\\s*==\\s*null|\\b${varName}\\s*\\?:|\\b${varName}\\s*\\?\\.(?:let|also|run|apply)\\b`
      );
      if (guarded.test(code)) return issues;
      // Flag ModelNode uses where the variable is passed without null-guard (no ?. or ?: )
      const unsafe = `modelInstance\\s*=\\s*${varName}\\b(?!\\s*[?!])`;
      if (new RegExp(`ModelNode\\s*\\([^)]*${unsafe}`).test(code)) {
        findLines(lines, new RegExp(unsafe)).forEach((line) => {
          issues.push({
            severity: "error",
            rule: "composable/model-instance-null-check",
            message: `\`${varName}\` from \`rememberModelInstance\` is \`null\` while the asset loads. Guard it: \`${varName}?.let { ModelNode(modelInstance = it, ...) }\`.`,
            line,
          });
        });
      }
      return issues;
    },
  },

  // ─── One ModelInstance handed to several nodes by a loop ──────────────────
  {
    id: "api/shared-model-instance",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      const loops = [
        ...blanked.matchAll(
          /(?:\bfor\s*\([^{}]*\)|\.forEach(?:Indexed)?|\brepeat\s*\([^{}]*\))\s*\{/g
        ),
      ].map((loop) => {
        const open = loop.index + loop[0].length - 1;
        return { open, close: closingBracket(blanked, open) };
      });
      for (const found of blanked.matchAll(/\bval\s+(\w+)\s*(?:=|by)\s*rememberModelInstance\(/g)) {
        const name = found[1];
        for (const { open, close } of loops) {
          if (open < found.index || close < 0) continue;
          const body = blanked.slice(open, close);
          const use = body.search(
            new RegExp(`\\b${name}\\s*\\?\\.let\\b|\\bmodelInstance\\s*=\\s*${name}\\b`)
          );
          // Behind a condition, the loop may well show it once.
          if (
            use < 0 ||
            !body.includes("ModelNode(") ||
            /\b(?:if|when)\b/.test(body.slice(0, use))
          ) {
            continue;
          }
          issues.push({
            severity: "warning",
            rule: "api/shared-model-instance",
            message: `This loop gives \`${name}\`, one \`ModelInstance\`, to several \`ModelNode\`s. They move the same entities and draw a ghost. Load one per node inside the loop. From 4.88 use \`ModelNode(path)\`. Earlier versions use \`rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) }\`.`,
            line: lineOf(code, open + use),
          });
          break;
        }
      }
      return issues;
    },
  },

  // ─── A state in a parameter that the composable reads once ───────────────
  {
    // It compiles, and the slider or the toggle does nothing.
    id: "api/parameter-read-once",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      const states = composeStates(blanked);
      if (!states.length) return issues;
      const localNames = locallyDeclaredNames(code);
      // What a `key` reads, or what loads something else, `rememberModelInstance(modelLoader,
      // paths[index])`, creates the node again.
      const keysIn = (names: string) =>
        findCalls(blanked, names).map(({ open, close }) => blanked.slice(open, close));
      const keys = keysIn("remember\\w*|key");
      const nodeKeys = keysIn("remember\\w+|key");
      for (const call of findCalls(blanked, "[A-Za-z]\\w*")) {
        if (localNames.has(call.name)) continue;
        const readOnce = new Set(readOnceParameters(call.name));
        if (APPLY_ONCE.test(call.name)) readOnce.add("apply");
        if (!readOnce.size) continue;
        const args = splitArguments(blanked, call.open, call.close).map(({ start, end }) => {
          const text = blanked.slice(start, end);
          const name = /^\s*(\w+)\s*=(?!=)/.exec(text);
          const value = text.slice(name?.[0].length ?? 0);
          // A callback set in `apply` reads the state each time it runs. An `apply` that keeps the
          // node, `nodeRef = this`, gives it its first look: the rest of the screen changes it.
          const isKept = /=\s*this\b(?!\s*[.@])|\(\s*this\s*\)/.test(value);
          return {
            name: name?.[1] ?? "",
            value: name?.[1] !== "apply" ? value : isKept ? "" : withoutCallbacks(value),
          };
        });
        // `rememberCameraNode(engine) { … }`: for a node, the trailing block declares children.
        if (call.lambda && /^remember\w*CameraNode$/.test(call.name)) {
          const block = blanked.slice(call.lambda.open, call.lambda.close + 1);
          args.push({ name: "apply", value: withoutCallbacks(block) });
        }
        const headers = headersAround(blanked, call.start);
        const valuesOf = (kept: (name: string) => boolean) =>
          args.filter(({ name }) => kept(name)).map(({ value }) => value);
        for (const { name, value } of args) {
          if (!readOnce.has(name)) continue;
          // So does a state that another argument follows. A new position does not run `apply` again.
          const rebuilds =
            name === "apply"
              ? [
                  ...nodeKeys,
                  ...headers,
                  ...valuesOf((other) => !readOnce.has(other) && !LIVE.has(other)),
                ]
              : [...keys, ...headers, ...valuesOf((other) => !readOnce.has(other))];
          for (const state of states) {
            if (!state.readBy(value) || rebuilds.some(state.drives)) continue;
            // `onHosted = { id, _ -> cloudAnchorId = id }`: the call sets it, nobody drives it.
            const set = new RegExp(`(?<![\\w.])${state.name}(?:\\.\\w+)?\\s*=(?!=)`);
            if (args.some((arg) => set.test(arg.value))) continue;
            issues.push({
              severity: "warning",
              rule: "api/parameter-read-once",
              message: `\`${call.name}\` reads \`${name}\` once, when it is created: changing \`${state.name}\` later has no effect. ${READ_ONCE_FIXES[name] ?? `Rebuild it: \`key(${state.name}) { ${call.name}(…) }\`.`}`,
              line: lineOf(code, call.start),
            });
          }
        }
      }
      return issues;
    },
  },

  // ─── A change that a scene at rest does not show ─────────────────────────
  {
    // It compiles, and works until the scene has been still for half a second.
    id: "api/change-without-render",
    severity: "warning",
    check: (code, _lines, source) =>
      changesAsleep(code, source).map((change) => ({
        severity: "warning",
        rule: "api/change-without-render",
        ...change,
      })),
  },

  // ─── An anchor replaced under its content ────────────────────────────────
  {
    id: "ar/anchor-replaced",
    severity: "warning",
    check: (code, _lines, source) =>
      anchorsReplaced(code, source).map((change) => ({
        severity: "warning",
        rule: "ar/anchor-replaced",
        ...change,
      })),
  },

  // ─── `scale` beside `scaleToUnits` ───────────────────────────────────────
  {
    id: "api/ignored-scale",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const call of findCalls(blanked, "ModelNode")) {
        const units = argumentOf(blanked, call, "scaleToUnits");
        if (!units || /\bnull\b/.test(units) || !argumentOf(blanked, call, "scale")) continue;
        issues.push({
          severity: "warning",
          rule: "api/ignored-scale",
          message:
            "`ModelNode` ignores `scale` while `scaleToUnits` is set. Choose the size with `scaleToUnits` alone, which is read once. For a scale that changes, scale a parent: `Node(scale = Scale(factor)) { ModelNode(…) }`.",
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  // ─── LightNode trailing lambda instead of named `apply =` ────────────────
  {
    id: "api/light-node-trailing-lambda",
    severity: "error",
    check(code) {
      const issues: ValidationIssue[] = [];
      for (const call of composableCalls(code)) {
        // A trailing lambda that only declares child nodes is correct.
        if (call.name !== "LightNode" || !LIGHT_BUILDER_CALL.test(call.lambda ?? "")) continue;
        issues.push({
          severity: "error",
          rule: "api/light-node-trailing-lambda",
          message:
            "The trailing lambda of `LightNode` declares child nodes: light settings do not resolve there. Use the parameters, `LightNode(type = LightManager.Type.DIRECTIONAL, intensity = 10_000f, direction = Direction(y = -1f))`, or the named one, `apply = { castShadows(true) }`. Inside `SceneView { }` there is no `engine` parameter.",
          line: call.line,
        });
      }
      return issues;
    },
  },

  // ─── `return@onSessionUpdated` ───────────────────────────────────────────
  {
    id: "api/label-of-parameter",
    severity: "error",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const match of blanked.matchAll(/\breturn@(\w+)/g)) {
        const name = match[1];
        const argument = blanked.search(new RegExp(`\\b${name}\\s*=\\s*\\{`));
        // `name { }`, `name() { }` and `name@ { }` do give that label.
        if (argument < 0 || new RegExp(`\\b${name}(?:@|\\s*[({])`).test(blanked)) continue;
        // The call that takes the lambda: its bracket is the first one left open before it.
        let open = argument - 1;
        for (let depth = 0; open >= 0; open--) {
          if (")]}".includes(blanked[open])) depth++;
          else if ("([{".includes(blanked[open]) && depth-- === 0) break;
        }
        const callee = blanked[open] === "(" && /(\w+)\s*$/.exec(blanked.slice(0, open))?.[1];
        issues.push({
          severity: "error",
          rule: "api/label-of-parameter",
          message: `\`return@${name}\` does not compile: a lambda given to a parameter takes the label of the function that receives it. ${
            callee ? `Write \`return@${callee}\`` : "Use the name of that function"
          }, or name the lambda yourself: \`${name} = ${name}@{ … }\`.`,
          line: lineOf(code, match.index),
        });
      }
      return issues;
    },
  },

  // ─── Engine created manually in composable ────────────────────────────────
  {
    id: "lifecycle/manual-engine-create",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      findLines(lines, /Engine\.create\(/).forEach((line) => {
        issues.push({
          severity: "error",
          rule: "lifecycle/manual-engine-create",
          message:
            "`Engine.create()` called directly. In composables use `rememberEngine()` — it ties the Engine to the composition lifecycle and destroys it automatically on disposal, preventing leaks and double-destroy SIGABRTs.",
          line,
        });
      });
      return issues;
    },
  },

  // ─── Manual engine.destroy() alongside rememberEngine ────────────────────
  {
    id: "lifecycle/manual-engine-destroy",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (!code.includes("rememberEngine")) return issues;
      findLines(lines, /engine\.(safeD|d)estroy\(\)/).forEach((line) => {
        issues.push({
          severity: "warning",
          rule: "lifecycle/manual-engine-destroy",
          message:
            "`engine.destroy()` called manually alongside `rememberEngine()`. The engine is already destroyed on composition disposal — calling it again triggers a SIGABRT. Remove the manual call.",
          line,
        });
      });
      return issues;
    },
  },

  // ─── Texture destroy order (issue #630) ──────────────────────────────────
  {
    id: "lifecycle/texture-destroy-order",
    severity: "error",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const match of blanked.matchAll(
        /(\bfun\s+\w+)?\.(?:safeDestroy|destroy)Texture\s*\(/g
      )) {
        const start = match.index ?? 0;
        const rest = blanked.slice(start, enclosingBlockEnd(blanked, start));
        if (match[1] || !/\bdestroyMaterialInstance\s*\(/.test(rest)) continue;
        issues.push({
          severity: "error",
          rule: "lifecycle/texture-destroy-order",
          message:
            'Texture destroyed **before** the MaterialInstance that references it → SIGABRT ("Invalid texture still bound to MaterialInstance"). Destroy the MaterialInstance first: `materialLoader.destroyMaterialInstance(instance)`, then `engine.safeDestroyTexture(texture)`.',
          line: lineOf(code, start),
        });
      }
      return issues;
    },
  },

  // ─── createModelInstance in composable (should be rememberModelInstance) ──
  {
    id: "composable/prefer-remember-model-instance",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const { index } of blanked.matchAll(/\bmodelLoader\.createModelInstance\s*\(/g)) {
        // A suspend function that already holds the bytes of the model is no composable.
        if (headersAround(blanked, index).some((header) => /\bsuspend\s+fun\b/.test(header)))
          continue;
        issues.push({
          severity: "warning",
          rule: "composable/prefer-remember-model-instance",
          message:
            "`modelLoader.createModelInstance()` blocks the main thread. From 4.88 use `ModelNode(path)` in the scene. For the instance use `rememberModelInstance(modelLoader, path)` and guard the result with `?.let`.",
          line: lineOf(code, index),
        });
      }
      return issues;
    },
  },

  {
    id: "ar/deprecated-manual-placement",
    severity: "warning",
    check(code) {
      const codeOnly = blankCommentsAndStrings(code);
      const localNames = locallyDeclaredNames(codeOnly);
      const issues: ValidationIssue[] = [];
      codeOnly.split("\n").forEach((line, index) => {
        for (const match of line.matchAll(/\b(\w*PlacementScene)\s*\(/g)) {
          const name = match[1];
          const replacement = manualPlacementReplacement(name);
          if (!replacement || localNames.has(name)) continue;
          issues.push({
            severity: "warning",
            rule: "ar/deprecated-manual-placement",
            message: `\`${name}\` is deprecated. Use \`${replacement}\` with \`AutoPlacementModel\` for new model placement. Keep the manual scene if the product needs to place several objects by tap.`,
            line: index + 1,
          });
        }
      });
      return issues;
    },
  },

  // ─── Empty AnchorNode() ────────────────────────────────────────────────────
  {
    id: "ar/anchor-node-missing-anchor",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      findLines(lines, /(?<![\w.]|:\s{0,4})AnchorNode\s*(?:\(\s*\)|\{)/).forEach((line) => {
        issues.push({
          severity: "error",
          rule: "ar/anchor-node-missing-anchor",
          message:
            "`AnchorNode` requires an `anchor`. For model placement, use `AutoPlacementScene` with `AutoPlacementModel` to manage the anchor. For explicit placement use `ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } })` and `anchor?.let { a -> key(a) { AnchorNode(anchor = a) { … } } }`.",
          line,
        });
      });
      return issues;
    },
  },

  // ─── Renamed/removed APIs ─────────────────────────────────────
  {
    id: "migration/old-api",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const renames: Array<[RegExp, string]> = [
        [/\bArSceneView\s*\(/, "`ArSceneView(…)` is now the `ARSceneView(…)` composable"],
        [
          /(?<![\w.])(?:AR)?SceneView\s*\(\s*(?:\w*[cC]ontext(?:\(\))?|this)\s*[,)]/,
          "`SceneView` is no Android `View` in 4.x: it is a composable. In a View, show it with `ComposeView(context).apply { setContent { SceneView { } } }`",
        ],
        [
          SCENE_VIEW_AS_VIEW,
          "`SceneView` and `ARSceneView` are composables in 4.x: no class has these names, so a field of that type, `findViewById` and an XML layout do not compile. Declare the nodes in `SceneView { }`, shown from a View with `ComposeView(context).apply { setContent { SceneView { } } }`",
        ],
        [
          /\bPlacementNode\b/,
          "`PlacementNode` removed → use `AutoPlacementScene` with `AutoPlacementModel`, or `AnchorNode`",
        ],
        [
          /\bTransformableNode\b/,
          "`TransformableNode` removed → set `isEditable = true` on `ModelNode`",
        ],
        [
          /\bViewRenderable\b/,
          "`ViewRenderable` removed → use `ViewNode` with a `@Composable` content lambda",
        ],
        [
          /\brememberDebugStats\s*\(/,
          "`rememberDebugStats()` removed in 4.88 → write `DebugOverlay()` inside `SceneView { }`, without `stats` nor `onFrame`: the scene counts its own frames",
        ],
      ];
      const localNames = locallyDeclaredNames(code);
      for (const [pat, msg] of renames) {
        // `enum class Scene { … }` is the app's own.
        if (localNames.has(/\w+/.exec(msg)?.[0] ?? "")) continue;
        if (pat.test(code)) {
          findLines(lines, pat).forEach((line) => {
            issues.push({ severity: "error", rule: "migration/old-api", message: msg, line });
          });
        }
      }
      for (const call of composableCalls(code)) {
        const replacement = DEPRECATED_SCENES[call.name];
        if (!replacement) continue;
        issues.push({
          severity: "warning",
          rule: "migration/old-api",
          message: `\`${call.name}\` is the 2.x name of \`${replacement}\` and only compiles with a deprecation warning.${call.names.includes("childNodes") ? ` ${DECLARE_NODES}` : ""}`,
          line: call.line,
        });
      }
      return issues;
    },
  },

  // ─── FogNode missing view parameter ──────────────────────────────────────
  {
    id: "api/fog-node-missing-view",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const call of findCalls(blanked, "FogNode")) {
        const args = splitArguments(blanked, call.open, call.close).map(({ start, end }) =>
          blanked.slice(start, end).trim()
        );
        // Named, or positional: `view` is the first parameter.
        if (/^view\b/.test(args[0] ?? "") || args.some((arg) => /^view\s*=/.test(arg))) continue;
        if (args[0] && !/^\w+\s*=(?!=)/.test(args[0])) continue;
        issues.push({
          severity: "error",
          rule: "api/fog-node-missing-view",
          message:
            "`FogNode` requires a `view` parameter — the same Filament View passed to `SceneView(view = view)`. Create one with `val view = rememberView(engine)` and pass it to both `SceneView` and `FogNode`.",
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  {
    id: "api/screen-to-plane-depth",
    severity: "error",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      if (!/\bimport\s+io\.github\.sceneview\.utils\.(?:screenToPlane\b|\*)/.test(blanked))
        return [];
      const issues: ValidationIssue[] = [];
      for (const match of blanked.matchAll(/\.\s*screenToPlane\s*\(/g)) {
        const open = match.index + match[0].length - 1;
        const close = closingBracket(blanked, open);
        if (close < 0 || splitArguments(blanked, open, close).length !== 2) continue;
        issues.push({
          rule: "api/screen-to-plane-depth",
          severity: "error",
          message:
            "Choose a point on the plane. Pass `through = node.worldPosition` for the node's depth or `through = Position()` for a centered 3D sketch.",
          line: lineOf(code, match.index),
        });
      }
      return issues;
    },
  },

  {
    id: "api/camera-path-clock",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return findCalls(blanked, "SceneView").flatMap((call): ValidationIssue[] => {
        const player = argumentOf(blanked, call, "cameraPath")?.trim();
        if (!player || !/^[A-Za-z_]\w*$/.test(player)) return [];
        const advance = /(?<![.\w])(\w+)\s*\.\s*advance(?:Frame)?\s*\(/g;
        for (const name of ["onFrame", "onAnimationFrame"]) {
          const callback = argumentOf(blanked, call, name);
          if (!callback || ![...callback.matchAll(advance)].some((m) => m[1] === player)) continue;
          return [
            {
              rule: "api/camera-path-clock",
              severity: "warning",
              message: `\`cameraPath = ${player}\` already advances the player. Remove the manual advance in \`${name}\` and read \`${player}.seconds\` to synchronize other animation.`,
              line: lineOf(code, call.start),
            },
          ];
        }
        return [];
      });
    },
  },

  // ─── ReflectionProbeNode missing cameraPosition ────────────────────────
  {
    id: "api/reflection-probe-missing-camera",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const call of findCalls(blanked, "ReflectionProbeNode")) {
        // Without a `radius`, the probe lights the whole scene wherever the camera is.
        if (argumentOf(blanked, call, "radius") === undefined) continue;
        if (argumentOf(blanked, call, "cameraPosition") !== undefined) continue;
        issues.push({
          severity: "warning",
          rule: "api/reflection-probe-missing-camera",
          message:
            "`ReflectionProbeNode` with a `radius` needs `cameraPosition` to detect when the camera enters its zone: the default is the origin, not the camera. Track it in `onFrame`: `onFrame = { cameraPosition = cameraNode.worldPosition }` and pass it to the probe.",
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  {
    id: "api/view-node-window-manager",
    severity: "warning",
    check(code) {
      if (!code.includes("ViewNode")) return [];
      const blanked = blankCommentsAndStrings(code);
      const issues: ValidationIssue[] = [];
      for (const { call, legacy } of viewNodeCalls(code, blanked)) {
        if (!legacy) continue;
        issues.push({
          severity: "warning",
          rule: "api/view-node-window-manager",
          message:
            "From 4.87, use `ViewNode { … }` without `windowManager`. It inherits the theme, ignores scene lighting and faces the camera unless you set `rotation`. At scale 1, `SceneView` uses 250 dp per meter and `ARSceneView` uses 600 dp per meter, including under anchors. To match the old 250 pixels per meter, remove the `1f / density` factor or multiply a fixed scale by the test phone's density. In AR, multiply the result by 2.4. `cameraPositionProvider` no longer takes `null`: keep the provider and pass `rotation = if (faceCamera) null else Rotation(y = 30f)`. At the `ARSceneView` root, a panel without `position` appears one meter in front of the camera: pass `position = Position(z = 0f)` for the world origin of the old form.",
          line: call.line,
        });
      }
      return issues;
    },
  },

  {
    id: "api/view-node-ar-depth",
    severity: "warning",
    check(code) {
      if (!code.includes("ARSceneView") || !code.includes("ViewNode")) return [];
      const blanked = blankCommentsAndStrings(code);
      const issues: ValidationIssue[] = [];
      for (const { call, legacy } of viewNodeCalls(code, blanked)) {
        if (legacy) continue;
        const parent = headersAround(blanked, call.start).find((header) =>
          /\b(?:\w*Node|(?:AR)?SceneView)\s*(?:\([\s\S]*\))?\s*$/.test(header)
        );
        if (!parent || !/\bARSceneView\b/.test(parent)) continue;
        const position =
          call.args.find((arg) => /^position\s*=/.test(arg))?.replace(/^position\s*=\s*/, "") ??
          call.args[0];
        if (!position) continue;
        const [point] = findCalls(position, "Position");
        if (
          point?.start !== 0 ||
          point.close !== position.length - 1 ||
          argumentOf(position, point, "z")
        )
          continue;
        const coords = splitArguments(position, point.open, point.close);
        if (!coords.length || coords.length > 2) continue;
        // Position(value) fills all three axes. Position(y = value) leaves z at zero.
        if (coords.length === 1 && !/^\s*[xy]\s*=/.test(position.slice(point.open + 1))) continue;
        issues.push({
          severity: "warning",
          rule: "api/view-node-ar-depth",
          message:
            "At the `ARSceneView` root, an explicit `position` sets all three world coordinates, with `z` defaulting to zero. Omit `position` to place the panel one meter in front of the camera on its first tracked frame.",
          line: call.line,
        });
      }
      return issues;
    },
  },

  // ─── BillboardNode that never turns ──────────────────────────────────────
  {
    id: "api/billboard-missing-camera",
    severity: "warning",
    check(code) {
      return composableCalls(code).flatMap((call): ValidationIssue[] =>
        call.name !== "BillboardNode" || call.names.includes("cameraPositionProvider")
          ? []
          : [
              {
                severity: "warning",
                rule: "api/billboard-missing-camera",
                message:
                  "This `BillboardNode` never turns: it faces the camera only with `cameraPositionProvider = { cameraNode.worldPosition }`, where `val cameraNode = rememberCameraNode(engine)` is also passed to `SceneView(cameraNode = cameraNode)`. For a fixed image, use `ImageNode`.",
                line: call.line,
              },
            ]
      );
    },
  },

  // ─── A drag without a surface to slide on ────────────────────────────────
  {
    // It compiles, the node takes the touch from the camera, and it does not move.
    id: "api/drag-without-surface",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      if (!/\bisPositionEditable\s*=\s*true\b/.test(blanked)) return issues;
      const NODE = "\\w*Node|(?:AR)?Scene(?:View)?";
      const calls = findCalls(blanked, NODE);
      // The blocks that declare nodes, `SceneView { … }` without parentheses included.
      const blocks = [
        ...calls.flatMap(({ name, lambda }) => (lambda ? [{ name, ...lambda }] : [])),
        ...[...blanked.matchAll(new RegExp(`(?<![\\w.])(${NODE})\\s*\\{`, "g"))].map((match) => {
          const open = match.index + match[0].length - 1;
          return { name: match[1], open, close: closingBracket(blanked, open) };
        }),
      ].sort((one, other) => other.open - one.open);
      for (const call of calls) {
        // An anchor follows the planes that ARCore finds, not its parent.
        if (ARCORE_NODE.test(call.name)) continue;
        const apply = argumentOf(blanked, call, "apply");
        if (!apply || !/\bisPositionEditable\s*=\s*true\b/.test(apply)) continue;
        const parent = blocks.find(({ open, close }) => open < call.start && call.start < close);
        const onAnchor = parent && ARCORE_NODE.test(parent.name);
        if (!parent || !(onAnchor || parent.name === "Node" || /Scene/.test(parent.name))) {
          continue;
        }
        issues.push({
          severity: "warning",
          rule: "api/drag-without-surface",
          message: `This \`${call.name}\` takes the drag and does not move: \`isPositionEditable = true\` slides a node over the collision shape of its parent, and \`${parent.name}\` has none. ${
            onAnchor
              ? `Remove it here and set \`apply = { isEditable = true }\` on the \`${parent.name}\`: its drag follows the detected planes.`
              : "Declare it inside a floor: `PlaneNode(size = Size(x = 4f, z = 4f)) { … }`."
          }`,
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  // ─── A shape takes a Compose color, including ShapeNode since 4.88 ───────
  {
    id: "api/shape-color-type",
    severity: "error",
    check(code) {
      if (!/\b(?:color|backgroundColor)\s*=/.test(code)) return [];
      const wrongImport =
        /^\s*import (?:android\.graphics|io\.github\.sceneview\.math)\.Color\s*$/m.test(code);
      const issues: ValidationIssue[] = [];
      for (const call of composableCalls(code)) {
        if (call.names.includes("materialInstance")) continue;
        const params = call.overloads.flat().map((p) => p.name);
        const label = call.name === "TextNode";
        if (!label && !(params.includes("materialInstance") && params.includes("color"))) continue;
        const name = (label ? ["color", "backgroundColor"] : ["color"]).find((name) => {
          const prefix = new RegExp(`^${name}\\s*=\\s*`);
          const color = call.args.find((arg) => prefix.test(arg))?.replace(prefix, "");
          if (color === "null") {
            // A positional engine could select the node class, whose vertex color is nullable.
            if (call.positional || call.passesEngine) return false;
            const types = [...call.overloads, ...deprecatedOverloads(call.name)]
              .flat()
              .filter((p) => p.name === name);
            return types.length > 0 && types.every((p) => p.type === "Color");
          }
          return (
            color !== undefined &&
            (/^(?:io\.github\.sceneview\.math\.)?colorOf\s*\(/.test(color) ||
              /^(?:android\.graphics|io\.github\.sceneview\.math)\.Color\b/.test(color) ||
              /^0x[\da-fA-F_]+(?:[uUL]*|\.toInt\(\))$/.test(color) ||
              (wrongImport && /^Color\b/.test(color)))
          );
        });
        if (!name) continue;
        const migration = params.includes("vertexColor") ? VERTEX_COLOR_HINT : "";
        issues.push({
          severity: "error",
          rule: "api/shape-color-type",
          message: `\`${call.name}\` takes \`androidx.compose.ui.graphics.Color\`. Write \`${name} = Color.Red\` or \`${name} = Color(0xFFFF0000)\`.${migration}`,
          line: call.line,
        });
      }
      return issues;
    },
  },

  // ─── An sRGB color where a material factor is linear ─────────────────────
  {
    // It compiles, and paints a paler color than the swatch next to it.
    id: "api/srgb-material-factor",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      // `colorOf(composeColor)` and `colorOf(0xFF…)` keep sRGB. `colorOf(r, g, b)` is up to the app.
      const isSrgb = (value: string): boolean => {
        const open = /^\s*colorOf\s*\((?!\s*(?:rgb\s*=|[\d.]+f?\s*\)))/.exec(value)?.[0].length;
        if (!open) return false;
        const close = closingBracket(value, open - 1);
        return (
          !value.slice(close + 1).trim() && splitArguments(value, open - 1, close).length === 1
        );
      };
      const issues: ValidationIssue[] = [];
      for (const match of blanked.matchAll(/\b(set(?:BaseColor|Emissive)Factor)\s*\(/g)) {
        const [start, open] = [match.index ?? 0, (match.index ?? 0) + match[0].length - 1];
        const argument = blanked.slice(open + 1, closingBracket(blanked, open));
        const name = /^\s*(\w+)\s*$/.exec(argument)?.[1];
        const value = name
          ? new RegExp(`\\bval\\s+${name}\\b[^=\\n]*=([^\\n]*)`).exec(blanked)?.[1]
          : argument;
        if (!value || !isSrgb(value)) continue;
        issues.push({
          severity: "warning",
          rule: "api/srgb-material-factor",
          message: `\`${match[1]}\` takes a linear color and \`colorOf(…)\` keeps the sRGB of a Compose color, so the model looks paler than the swatch. Write \`${match[1]}(colorOf(color).toLinearSpace())\`, with \`import io.github.sceneview.math.toLinearSpace\`.`,
          line: lineOf(code, start),
        });
      }
      return issues;
    },
  },

  // ─── An HDR file that the project may not have ───────────────────────────
  {
    // `?: createEnvironment(…)` reads like a fallback, but a missing asset throws before it.
    id: "api/hdr-file-must-exist",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      const calls = blanked.matchAll(
        /\bcreateHDREnvironment\s*\(\s*(?:assetFileLocation\s*=\s*)?"/g
      );
      return [...calls].map(({ index, 0: call }): ValidationIssue => {
        const quote = index + call.length - 1;
        const path = code.slice(quote, blanked.indexOf('"', quote + 1) + 1);
        return {
          severity: "warning",
          rule: "api/hdr-file-must-exist",
          message: `\`createHDREnvironment(${path})\` throws when that file is not in \`src/main/assets/\`, before any \`?:\`, and the app closes. \`SceneView\` has a built-in environment: leave \`environment\` out. With your own file, write \`rememberHDREnvironment(environmentLoader, ${path}) ?: rememberEnvironment(environmentLoader)\`, with \`import io.github.sceneview.environment.rememberHDREnvironment\`.`,
          line: lineOf(code, index),
        };
      });
    },
  },

  // ─── An anchor detached after its session ────────────────────────────────
  {
    // Compose forgets effects in reverse order: `ARSceneView` has closed its session by then.
    id: "ar/anchor-detached-on-dispose",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return [...blanked.matchAll(/\bonDispose\s*\{/g)].flatMap(({ index }): ValidationIssue[] => {
        const open = blanked.indexOf("{", index);
        const block = blanked.slice(open, closingBracket(blanked, open));
        if (!/[aA]nchor\w*\s*\??\.\s*detach\s*\(/.test(block)) return [];
        return [
          {
            severity: "warning",
            rule: "ar/anchor-detached-on-dispose",
            message:
              "Remove this `detach()`: `ARSceneView` closes its session first when the screen leaves, and detaching an anchor of a closed session can crash the app in native code. An `AnchorNode` detaches its own anchor, and closing the session releases the others.",
            line: lineOf(code, index),
          },
        ];
      });
    },
  },

  // ─── The camera exposure that turns lit objects white ───────────────────
  {
    // Our own docs advised 0.5 and 2 up to 4.84: assistants still write them.
    id: "ar/camera-exposure-scale",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return findCalls(blanked, "AR(?:Scene|SceneView)").flatMap((call): ValidationIssue[] => {
        const value = argumentOf(blanked, call, "cameraExposure")?.trim();
        const mixed =
          value !== undefined && argumentOf(blanked, call, "objectExposure") !== undefined;
        // A wrapper that passes its own parameter on decides nothing.
        if (!mixed && (!value || value === "null" || value === "cameraExposure")) return [];
        return [
          {
            severity: mixed ? "error" : "warning",
            rule: "ar/camera-exposure-scale",
            message: mixed
              ? "Remove `cameraExposure`. Only the overload with `objectExposure` takes stops."
              : "`cameraExposure` uses Filament's absolute scale and can turn lit objects white. In 4.86+, start with `ARSceneView(objectExposure = 0f)` in stops. Try `1f` for twice the exposure or `-1f` for half. The camera image stays the same.",
            line: lineOf(code, call.start),
          },
        ];
      });
    },
  },

  // ─── A lamp too far from what it lights ──────────────────────────────────
  {
    // Filament's default reach is 1 m: it compiles and lights nothing.
    id: "api/light-out-of-reach",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return findCalls(blanked, "LightNode").flatMap((call): ValidationIssue[] => {
        const args = blanked.slice(call.open, call.close);
        const position = argumentOf(blanked, call, "position");
        const far = position?.match(/\d+(?:\.\d+)?/g)?.some((meters) => Number(meters) > 1);
        if (!far || !/\b(?:POINT|(?:FOCUSED_)?SPOT)\b/.test(args) || /\bfalloff\b/.test(args))
          return [];
        return [
          {
            severity: "warning",
            rule: "api/light-out-of-reach",
            message:
              "A `POINT` or `SPOT` light reaches 1 meter unless told otherwise. Add `falloff(meters)` to its `apply = { … }`, larger than the distance to what it lights.",
            line: lineOf(code, call.start),
          },
        ];
      });
    },
  },

  {
    id: "api/adaptive-quality",
    severity: "warning",
    check(code) {
      if (!code.includes("Adaptive")) return [];
      const blanked = blankCommentsAndStrings(code);
      const other = namesFromElsewhere(blanked);
      if (other.has("RenderQuality")) return [];
      const calls = findCalls(blanked, "ARSceneView|(?:\\w+\\.)?applyRenderQuality");
      return calls.flatMap((call): ValidationIssue[] => {
        if (other.has(call.name.split(".").pop() ?? "")) return [];
        const value =
          call.name === "ARSceneView"
            ? argumentOf(blanked, call, "renderQuality")
            : blanked.slice(call.open + 1, call.close).replace(/^\s*quality\s*=/, "");
        if (
          !/^\s*(?:io\.github\.sceneview\.)?RenderQuality\s*\.\s*Adaptive\s*,?\s*$/.test(
            value ?? ""
          )
        )
          return [];
        return [
          {
            severity: "warning",
            rule: "api/adaptive-quality",
            message:
              "Only Android `SceneView(renderQuality = RenderQuality.Adaptive)` learns from touches (4.89+, `@OptIn(ExperimentalSceneViewApi::class)`). `ARSceneView` and direct `applyRenderQuality` calls apply a fixed preset. Omit `renderQuality` in AR to keep its camera defaults.",
            line: lineOf(code, call.start),
          },
        ];
      });
    },
  },

  // ─── A transparent scene on the surface that covers what is in front of it ────
  {
    // Filament puts a see-through SurfaceView over the window, in front of what Compose draws there.
    id: "api/transparent-scene-surface",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return findCalls(blanked, "Scene(?:View)?").flatMap((call): ValidationIssue[] => {
        if (argumentOf(blanked, call, "isOpaque")?.trim() !== "false") return [];
        const surface = argumentOf(blanked, call, "surfaceType")?.trim();
        const positional = /\bTextureSurface\b/.test(blanked.slice(call.open, call.close));
        if (positional || (surface && surface !== "SurfaceType.Surface")) return [];
        // On a stage, a scene that names no surface has a `TextureView` already (4.88).
        const stage = argumentOf(blanked, call, "stage")?.trim();
        if (!surface && stage && !/\bNone$/.test(stage)) return [];
        return [
          {
            severity: "warning",
            rule: "api/transparent-scene-surface",
            message:
              "`isOpaque = false` on the default `SurfaceType.Surface` puts the scene over the window: the model covers the buttons and labels drawn in front of it. If there are any, add `surfaceType = SurfaceType.TextureSurface` (`import io.github.sceneview.SurfaceType`).",
            line: lineOf(code, call.start),
          },
        ];
      });
    },
  },

  // ─── A shadow of the app's own next to the one of the stage ─────────────────
  {
    id: "api/stage-and-own-shadow",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      return findCalls(blanked, "SceneView").flatMap((call): ValidationIssue[] => {
        const stage = argumentOf(blanked, call, "stage") ?? "";
        if (!/\bSceneStage(?:\.Studio\b|\s*\()/.test(stage)) return [];
        if (/\bgroundShadow\s*=\s*false\b/.test(stage)) return [];
        const content = call.lambda ? blanked.slice(call.lambda.open, call.lambda.close) : "";
        const own = /(?<![\w.])(ShadowGround|ContactShadow)\s*\(/.exec(content)?.[1];
        if (!own) return [];
        return [
          {
            severity: "warning",
            rule: "api/stage-and-own-shadow",
            message: `The \`stage\` already lays a shadow under each object, so \`${own}\` draws a second one. Remove it, or pass \`stage = SceneStage(groundShadow = false)\` to keep yours.`,
            line: lineOf(code, call.start),
          },
        ];
      });
    },
  },

  // ─── PhysicsNode without radius offset ──────────────────────────────────
  {
    id: "api/physics-node-missing-radius",
    severity: "info",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (!code.includes("PhysicsNode")) return issues;
      const physicsLines = findLines(lines, /PhysicsNode\s*\(/);
      physicsLines.forEach((line) => {
        const block = lines.slice(line - 1, line + 8).join("\n");
        if (!block.includes("radius")) {
          issues.push({
            severity: "info",
            rule: "api/physics-node-missing-radius",
            message:
              "`PhysicsNode` defaults to `radius = 0f` — the collision point is the node centre, not the surface. For spheres, set `radius` to match the sphere radius so the surface touches the floor.",
            line,
          });
        }
      });
      return issues;
    },
  },

  // ─── DynamicSkyNode outside SceneScope ──────────────────────────────────
  {
    id: "api/dynamic-sky-outside-scene",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (!code.includes("DynamicSkyNode")) return issues;
      // If DynamicSkyNode appears but SceneView { } doesn't, it's likely wrong
      if (!/\bSceneView\s*[({]|\bSceneScope\b/.test(code)) {
        findLines(lines, /DynamicSkyNode\s*\(/).forEach((line) => {
          issues.push({
            severity: "warning",
            rule: "api/dynamic-sky-outside-scene",
            message:
              "`DynamicSkyNode` is a `SceneScope` extension composable — it must be declared inside a `SceneView { }` content block, not at the top level.",
            line,
          });
        });
      }
      return issues;
    },
  },

  // ─── Deprecated Sceneform imports ───────────────────────────────────────
  {
    id: "migration/sceneform-import",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      findLines(lines, /import\s+com\.google\.ar\.sceneform/).forEach((line) => {
        issues.push({
          severity: "error",
          rule: "migration/sceneform-import",
          message:
            "Sceneform imports detected (`com.google.ar.sceneform.*`). Google no longer maintains Sceneform. Use `io.github.sceneview.*` imports instead: SceneView is its successor.",
          line,
        });
      });
      return issues;
    },
  },

  // ─── Node.destroy() called manually ────────────────────────────────────
  {
    id: "lifecycle/manual-node-destroy",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (!code.includes("SceneView(") && !code.includes("SceneView {")) return issues;
      lines.forEach((content, i) => {
        // A texture, a collider or a recognizer also has a `destroy()`, and it is the app's to call.
        const name = /\b(\w*[nN]ode\w*)(?:\?|!!)?\.destroy\(\)/.exec(content)?.[1];
        if (!name) return;
        // So is a node that the app built itself: `val ball = remember(engine) { SphereNode(engine) }`.
        if (new RegExp(`\\bval\\s+${name}\\s*=\\s*remember\\s*[({]`).test(code)) return;
        issues.push({
          severity: "warning",
          rule: "lifecycle/manual-node-destroy",
          message:
            "Manual `destroy()` on a node inside a composable Scene. Compose manages node lifecycle automatically — nodes are destroyed when they leave composition. Remove the manual call to avoid double-destroy crashes.",
          line: i + 1,
        });
      });
      return issues;
    },
  },

  // ─── rememberModelInstance without modelLoader ────────────────────────────
  {
    id: "api/remember-model-missing-loader",
    severity: "error",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      if (namesFromElsewhere(code).has("rememberModelInstance")) return issues;
      for (const call of findCalls(blanked, "rememberModelInstance")) {
        const args = splitArguments(blanked, call.open, call.close).map(({ start, end }) =>
          blanked.slice(start, end).trim()
        );
        // A first argument that is a path leaves no place for the loader.
        const hasLoader =
          args.some((arg) => /^modelLoader\s*=(?!=)/.test(arg)) ||
          (args.length > 1 && !/^(?:"|\w+\s*=(?!=))/.test(args[0]));
        if (hasLoader) continue;
        issues.push({
          severity: "error",
          rule: "api/remember-model-missing-loader",
          message:
            "`rememberModelInstance` requires a `ModelLoader`. Use `rememberModelInstance(modelLoader, path)` in the scene, or simply `ModelNode(path)` from 4.88. Outside the scene use `val modelLoader = rememberModelLoader(engine)`.",
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  // ─── GLB path with leading slash ────────────────────────────────────────
  {
    id: "api/asset-path-leading-slash",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // Matches rememberModelInstance or loadModel with "/models/..." (leading slash)
      const patterns = [
        /rememberModelInstance\s*\([^,]+,\s*"\/[^"]+"/,
        /loadModel\w*\s*\(\s*"\/[^"]+"/,
        /createHDREnvironment\s*\(\s*"\/[^"]+"/,
      ];
      for (const pat of patterns) {
        findLines(lines, pat).forEach((line) => {
          issues.push({
            severity: "warning",
            rule: "api/asset-path-leading-slash",
            message:
              'Asset path starts with `/`. Android asset paths are relative to `src/main/assets/` — use `"models/file.glb"` without a leading slash.',
            line,
          });
        });
      }
      return issues;
    },
  },

  // ─── Scene without a size in a scrolling parent ─────────────────────────
  {
    // Elsewhere a scene fills its parent. A scrolling one offers no size in its direction, so
    // `fillMaxSize()` does not help either.
    id: "api/scene-zero-size",
    severity: "warning",
    check(code) {
      const issues: ValidationIssue[] = [];
      const blanked = blankCommentsAndStrings(code);
      for (const call of findCalls(blanked, "(?:AR)?SceneView")) {
        const around = headersAround(blanked, call.start).join("\n");
        const direction = /\b(?:LazyColumn|LazyVertical\w+)\b|\.verticalScroll\(/.test(around)
          ? "height"
          : /\b(?:LazyRow|LazyHorizontal\w+)\b|\.horizontalScroll\(/.test(around)
            ? "width"
            : undefined;
        if (!direction) continue;
        const modifier = argumentOf(blanked, call, "modifier") ?? "";
        const sized = new RegExp(
          `\\.(?:${direction}\\w*|(?:required)?[sS]ize\\w*|aspectRatio|fillParentMax\\w+)\\(`
        );
        // A modifier built elsewhere is not judged.
        if (sized.test(modifier) || /^\s*[a-z]\w*\s*$/.test(modifier)) continue;
        issues.push({
          severity: "warning",
          rule: "api/scene-zero-size",
          message: `A scrolling parent gives \`${call.name}\` no ${direction}: it stays invisible, even with \`Modifier.fillMaxSize()\`. Set one, like \`modifier = ${direction === "height" ? "Modifier.fillMaxWidth().height(300.dp)" : "Modifier.fillMaxHeight().width(300.dp)"}\`.`,
          line: lineOf(code, call.start),
        });
      }
      return issues;
    },
  },

  // ─── Symbol existence (#2760) — backed by the generated .api index ────────
  //
  // These rules answer "does this API actually exist?", the #1 failure mode
  // of AI-generated snippets. The index covers the Android/KMP surface
  // (sceneview, arsceneview, sceneview-core) — see `symbols.ts`. Each rule is
  // deliberately narrow so its false-positive space is ~zero.

  {
    // `import io.github.sceneview.…` that resolves to nothing. Our own
    // namespace: nothing outside the index can legitimately live there.
    // Known tolerated false NEGATIVE: aliased imports (`import … as MN`)
    // don't match the end-of-line anchor and are silently skipped — an
    // unchecked alias can never become a false positive.
    id: "symbols/unknown-import",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const importRe = /^\s*import\s+(io\.github\.sceneview(?:\.\w+)*)(\.\*)?\s*$/;
      lines.forEach((content, i) => {
        const m = importRe.exec(content);
        if (!m) return;
        const path = m[1];
        // `sceneview-compose`, the multiplatform artifact, is not in the Android index.
        if (path.startsWith("io.github.sceneview.compose")) return;
        const isWildcard = m[2] !== undefined;
        const resolved = resolveImport(path);
        const ok = isWildcard ? resolved === "package" : resolved !== null;
        if (ok) return;
        const leaf = path.slice(path.lastIndexOf(".") + 1);
        const real = isWildcard
          ? []
          : ["SceneViewer", "ModelSource"].includes(leaf)
            ? [`io.github.sceneview.compose.${leaf}`]
            : importsOf(leaf);
        const suggestion =
          isScopeMember(leaf) && !isKnownTopLevelFunction(leaf)
            ? ` Remove it: inside \`SceneView { }\`, \`${leaf}\` needs no import.`
            : real.length
              ? ` Write ${real.map((fqn) => `\`import ${fqn}\``).join(" or ")}.`
              : `${didYouMean(leaf, knownTypeNames())} Check the class name and package against \`llms.txt\`.`;
        issues.push({
          severity: "error",
          rule: "symbols/unknown-import",
          message: `\`import ${path}${isWildcard ? ".*" : ""}\` does not exist in the SceneView public API.${suggestion}`,
          line: i + 1,
        });
      });
      return issues;
    },
  },

  {
    // A whole file that calls a SceneView function without importing it. Only a warning: the
    // name may come from another file of the same package.
    id: "symbols/missing-import",
    severity: "warning",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      // An excerpt leaves imports out. A file with a composable cannot leave this one out.
      if (!/^\s*import androidx\.compose\.runtime\.(?:Composable|\*)\s*$/m.test(blanked)) return [];
      const imports = [
        ...blanked.matchAll(/^\s*import\s+([\w.]+?)(\.\*)?(?:\s+as\s+(\w+))?\s*$/gm),
      ];
      const named = new Set(
        imports.map(([, path, , alias]) => alias ?? path.slice(path.lastIndexOf(".") + 1))
      );
      const packages = new Set(imports.flatMap(([, path, all]) => (all ? [path] : [])));
      packages.add(/^\s*package\s+([\w.]+)/m.exec(blanked)?.[1] ?? "");
      const localNames = locallyDeclaredNames(blanked);
      const missing = new Map<string, number>();
      for (const match of blanked.matchAll(
        /(?<![\w.@]|:\s{0,4})([A-Z]\w*|remember[A-Z]\w*)\s*[({]/g
      )) {
        const name = match[1];
        if (missing.has(name) || named.has(name) || localNames.has(name)) continue;
        if (isScopeMember(name) || manualPlacementReplacement(name)) continue;
        const candidates =
          isKnownTopLevelFunction(name) || VECTORS.has(name) ? importsOf(name) : [];
        if (candidates.length !== 1) continue;
        if (packages.has(candidates[0].slice(0, candidates[0].lastIndexOf(".")))) continue;
        missing.set(candidates[0], lineOf(code, match.index ?? 0));
      }
      if (!missing.size) return [];
      const list = [...missing.keys()].sort().map((fqn) => `\`import ${fqn}\``);
      return [
        {
          severity: "warning",
          rule: "symbols/missing-import",
          message: `SceneView names used without their import. Add ${list.join(", ")}.`,
          line: Math.min(...missing.values()),
        },
      ];
    },
  },

  {
    // A made-up `…Node(` / `…Node {` / `…Scene(` type or declarative factory.
    id: "symbols/unknown-type",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // Names already handled (with a better, migration-specific message) by
      // `migration/old-api` — don't double-report them here.
      const migrationCovered = new Set([
        "Scene",
        "ARScene",
        "ArSceneView",
        "PlacementNode",
        "TransformableNode",
      ]);
      const callRe = /\b([A-Z]\w*(?:Node|Scene))\s*[({]/g;
      const otherNames = namesFromElsewhere(code);
      const seen = new Set<string>();
      for (const match of blankCommentsAndStrings(code).matchAll(callRe)) {
        const name = match[1];
        if (seen.has(name)) continue;
        seen.add(name);
        if (migrationCovered.has(name)) continue;
        if (otherNames.has(name)) continue;
        if (isKnownTypeName(name)) continue;
        const suggestion = didYouMean(name, knownTypeNames());
        findLines(lines, new RegExp(`\\b${name}\\s*[({]`)).forEach((line) => {
          issues.push({
            severity: "error",
            rule: "symbols/unknown-type",
            message: `\`${name}\` does not exist in the SceneView public API.${suggestion} Node types and declarative factories are listed in \`llms.txt\`. Ignore this if another file of the project declares it.`,
            line,
          });
        });
      }
      return issues;
    },
  },

  {
    // A nonexistent member called on a canonically-named loader variable —
    // e.g. `modelLoader.createModelInstanceAsync(...)` (the real API is
    // `loadModelInstanceAsync`). Heuristic on the receiver NAME, which the
    // docs and every sample use consistently.
    id: "symbols/unknown-member",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const receivers: Record<string, string> = {
        modelLoader: "ModelLoader",
        materialLoader: "MaterialLoader",
        environmentLoader: "EnvironmentLoader",
      };
      // Kotlin stdlib scope/extension functions callable on any receiver.
      const stdlib = new Set([
        "apply",
        "also",
        "let",
        "run",
        "takeIf",
        "takeUnless",
        "to",
        "use",
        "toString",
      ]);
      // A snippet may rebind a canonical name to its own type
      // (`val modelLoader = MyRepository()`) — member-checking that variable
      // against the SceneView loader would be a false positive
      // (adversarial-review finding #3 on PR #2814). Keep checking only when
      // the declaration is recognizably the real loader: a `remember<Class>`
      // call, a direct constructor, a `: <Class>` type annotation, or a
      // `.<receiver>` property access — or when there is no local
      // declaration at all (the scope provides it, the canonical case).
      const rebound = new Set<string>();
      for (const [receiver, className] of Object.entries(receivers)) {
        const decl = new RegExp(
          `\\b(?:val|var)\\s+${receiver}\\s*(?::\\s*([^=\\n]+?))?\\s*=\\s*(.+)`
        ).exec(code);
        if (!decl) continue;
        const [, typeAnnotation, rhs] = decl;
        const looksReal =
          (typeAnnotation?.includes(className) ?? false) ||
          rhs.includes(`remember${className}`) ||
          rhs.includes(`${className}(`) ||
          rhs.trimEnd().endsWith(`.${receiver}`);
        if (!looksReal) rebound.add(receiver);
      }
      const callRe = /\b(modelLoader|materialLoader|environmentLoader)\.(\w+)\s*\(/g;
      const otherNames = namesFromElsewhere(code);
      const reported = new Set<string>();
      for (const match of code.matchAll(callRe)) {
        const [, receiver, member] = match;
        const key = `${receiver}.${member}`;
        if (reported.has(key)) continue;
        reported.add(key);
        if (rebound.has(receiver)) continue;
        // `fun ModelLoader.loadHero()` is an extension of the app.
        if (stdlib.has(member) || otherNames.has(member)) continue;
        const members = membersOfClass(receivers[receiver]);
        if (!members || members.has(member)) continue;
        const suggestion = didYouMean(member, members);
        findLines(lines, new RegExp(`\\b${receiver}\\.${member}\\s*\\(`)).forEach((line) => {
          issues.push({
            severity: "error",
            rule: "symbols/unknown-member",
            message: `\`${receivers[receiver]}.${member}()\` does not exist.${suggestion} The full member list is in \`llms.txt\`.`,
            line,
          });
        });
      }
      return issues;
    },
  },

  {
    // `SurfaceType.TextureView`: an entry that sounds right and does not exist.
    id: "symbols/unknown-choice",
    severity: "error",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      const otherNames = namesFromElsewhere(blanked);
      const issues = new Map<string, ValidationIssue>();
      for (const match of blanked.matchAll(/(?<![\w.])([A-Z]\w*)\.([A-Z]\w*)\b/g)) {
        const [written, type, entry] = match;
        if (issues.has(written) || otherNames.has(type)) continue;
        const choices = choicesOf(type);
        const members = membersOfClass(type);
        if (!choices.length || choices.includes(entry) || members?.has(entry)) continue;
        // `ThreeMfUnit.Default`: the index does not name every constant of a companion.
        if (members?.has("Companion")) continue;
        issues.set(written, {
          severity: "error",
          rule: "symbols/unknown-choice",
          message: `\`${written}\` does not exist. \`${type}\` has ${choiceForms(type)
            .map((each) => `\`${each}\``)
            .join(", ")}.`,
          line: lineOf(code, match.index ?? 0),
        });
      }
      return [...issues.values()];
    },
  },

  {
    // `frameRatePolicy = FrameRatePolicy.Continuous`: a class where its instance goes.
    id: "symbols/class-as-value",
    severity: "error",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      const otherNames = namesFromElsewhere(blanked);
      const value = /(?<![=!<>])=\s*(([A-Z]\w*)\.([A-Z]\w*))[^\S\n]*(?=[,)}\n]|$)/g;
      const issues = [...blanked.matchAll(value)].flatMap(
        ([whole, written, type, entry], index, all) => {
          const at = all[index]?.index ?? 0;
          const parameters = otherNames.has(type) ? undefined : choiceParameters(type, entry);
          const isAlias = /\btypealias\s+\w+\s*$/.test(blanked.slice(0, at));
          if (parameters === undefined || isAlias || !choicesOf(type).includes(entry)) return [];
          return {
            severity: "error" as const,
            rule: "symbols/class-as-value",
            message: `\`${written}\` is a class, not a value: create one with \`${written}(${parameters})\`.`,
            line: lineOf(code, at + whole.indexOf(written)),
          };
        }
      );
      if (!otherNames.has("AssetLoadState")) {
        const check =
          /(?:[!=]==?\s*AssetLoadState\.Failed(?=\s*(?:[)}&|;]|$))|(?:^|[\n{;,])\s*AssetLoadState\.Failed\s*->)/g;
        for (const match of blanked.matchAll(check)) {
          issues.push({
            severity: "error",
            rule: "symbols/class-as-value",
            message:
              "Match failures with `is AssetLoadState.Failed` and read `state.error`. Include `else` in a `when` expression for future states.",
            line: lineOf(code, match.index + match[0].indexOf("AssetLoadState")),
          });
        }
      }
      return issues;
    },
  },

  {
    // Written by an assistant for an optional name: `const val PAINT: String? = null`.
    id: "kotlin/const-val-nullable",
    severity: "error",
    check(code) {
      const nullable = /\bconst\s+val\s+(\w+)\s*:\s*[\w.]+\?/g;
      return [...blankCommentsAndStrings(code).matchAll(nullable)].map((match) => ({
        severity: "error" as const,
        rule: "kotlin/const-val-nullable",
        message: `A \`const val\` cannot be nullable: write \`val ${match[1]}\` without \`const\`.`,
        line: lineOf(code, match.index ?? 0),
      }));
    },
  },

  {
    // `Modifier.weight` is a member of `RowScope` and `ColumnScope`: the import finds an internal one.
    id: "compose/scope-member-import",
    severity: "error",
    check(code) {
      const imported =
        /^\s*import androidx\.compose\.foundation\.layout\.(weight|align|alignByBaseline|matchParentSize)\s*$/gm;
      return [...blankCommentsAndStrings(code).matchAll(imported)].map((match) => ({
        severity: "error" as const,
        rule: "compose/scope-member-import",
        message: `Remove this import: \`Modifier.${match[1]}\` comes from the \`Row\`, \`Column\` or \`Box\` around it, and the import does not compile.`,
        line: lineOf(code, (match.index ?? 0) + match[0].search(/\S/)),
      }));
    },
  },

  {
    // The collision package has a `Quaternion` of its own, which no node accepts.
    id: "symbols/collision-quaternion",
    severity: "error",
    check(code) {
      const blanked = blankCommentsAndStrings(code);
      const imported = /^\s*import io\.github\.sceneview\.collision\.Quaternion\s*$/m.exec(blanked);
      if (!imported || !/\b(?:quaternion|worldQuaternion)\s*=(?!=)/.test(blanked)) return [];
      return [
        {
          severity: "error",
          rule: "symbols/collision-quaternion",
          message:
            "Nodes take the `Quaternion` of kotlin-math, not the one of the collision package: write `import dev.romainguy.kotlin.math.Quaternion`, and build it with `Quaternion.fromAxisAngle(axis, degrees)` or `Rotation(…).toQuaternion()`.",
          line: lineOf(code, imported.index + imported[0].search(/\S/)),
        },
      ];
    },
  },

  {
    // `remember<SceneView-ish>` helper that isn't a real top-level function —
    // e.g. an invented `rememberModelInstanceAsync`. Warning, not error: a
    // snippet may legitimately mix non-SceneView Compose libraries whose
    // helpers match the keyword net (e.g. Maps `rememberCameraPositionState`).
    id: "symbols/unknown-remember-helper",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      const sceneViewish =
        /^(Engine|Model|Material|Environment|Scene|Node|Collision|Render|Skybox|View|AR|Camera|Splat)/;
      const callRe = /\bremember([A-Z]\w*)\s*\(/g;
      const otherNames = namesFromElsewhere(code);
      // `sceneview-compose`, the multiplatform artifact, is not in the Android index.
      if (/\bSceneViewer\s*\(|\bio\.github\.sceneview\.compose\b/.test(code)) {
        otherNames.add("rememberCameraState").add("rememberUnsavedCameraState");
      }
      const seen = new Set<string>();
      for (const match of code.matchAll(callRe)) {
        const fullName = `remember${match[1]}`;
        if (seen.has(fullName)) continue;
        seen.add(fullName);
        if (!sceneViewish.test(match[1])) continue;
        if (otherNames.has(fullName)) continue;
        if (isKnownTopLevelFunction(fullName)) continue;
        const suggestion = didYouMean(fullName, rememberHelperNames());
        findLines(lines, new RegExp(`\\b${fullName}\\s*\\(`)).forEach((line) => {
          issues.push({
            severity: "warning",
            rule: "symbols/unknown-remember-helper",
            message: `\`${fullName}\` is not a SceneView composable helper.${suggestion} If it comes from another library, add its import; otherwise check \`llms.txt\`.`,
            line,
          });
        });
      }
      return issues;
    },
  },

  {
    // Two spellings that assistants give to a tap in AR.
    id: "api/on-tap",
    severity: "error",
    check(code) {
      if (!code.includes("onTap")) return [];
      const blanked = blankCommentsAndStrings(code);
      return ["SceneView", "ARSceneView"].flatMap((name) =>
        findCalls(blanked, name).flatMap((call) => {
          const lambda = argumentOf(blanked, call, "onTap") ?? "";
          const messages: string[] = [];
          if (/^\s*\{\s*(?:\w+|\(.*?\))(?:\s*:[^,{}>]+)?\s*,[^{}>]*->/.test(lambda))
            messages.push(
              name === "ARSceneView"
                ? "`onTap` receives one `ARTap`: `onTap = { hit -> … }`, with `hit.node`, `hit.worldPosition` and `hit.plane`. For the ARCore hit and its plane, write `onPlaneTap = { hit, plane -> … }`."
                : "`onTap` receives one `SceneTap`: `onTap = { hit -> … }`, with `hit.x`, `hit.y`, `hit.node` and `hit.worldPosition`."
            );
          if (name === "ARSceneView" && /\.createAnchor\s*\(\s*\)/.test(lambda))
            messages.push(
              "Call `hit.createAnchorOrNull()?.let { … }`. An `ARTap` has no `createAnchor()`, and the one of an ARCore hit throws when tracking stops."
            );
          return messages.map((message) => ({
            severity: "error" as const,
            rule: "api/on-tap",
            message,
            line: lineOf(code, call.start),
          }));
        })
      );
    },
  },

  {
    id: "api/model-node-apply",
    severity: "error",
    check(code) {
      if (!code.includes("ModelNode") || !code.includes("apply")) return [];
      const blanked = blankCommentsAndStrings(code);
      return composableCalls(code)
        .filter(
          (call) =>
            call.name === "ModelNode" &&
            call.inScene &&
            !call.passesEngine &&
            /^\s*\.\s*apply\s*[{(]/.test(blanked.slice(call.end + 1))
        )
        .map((call) => ({
          severity: "error" as const,
          rule: "api/model-node-apply",
          message:
            "The ModelNode composable returns Unit. From 4.88 use `ModelNode(path, isEditable = true, apply = { isScaleEditable = false })`. The instance form also takes `apply`.",
          line: call.line,
        }));
    },
  },

  {
    id: "api/hotspot-scope",
    severity: "error",
    check(code) {
      if (!code.includes("Hotspot")) return [];
      const blanked = blankCommentsAndStrings(code);
      const calls = composableCalls(code);
      return calls.flatMap((call): ValidationIssue[] => {
        if (call.name !== "Hotspot" || /\.\s*$/.test(blanked.slice(0, call.start))) return [];
        // Only judge a direct, known receiver. An intervening with(scope), an extension or a
        // named content argument may itself supply a ModelScope.
        const close = enclosingBlockEnd(blanked, call.start);
        const parent = calls.find((outer) => outer.lambdaClose === close);
        if (!parent) return [];
        const blocks = trailingParameters(parent);
        const excludesHotspot = (p?: Parameter) => {
          const scope = /^\(?@Composable (\w+Scope)\.\(/.exec(p?.type ?? "")?.[1];
          return scope && membersOfClass(scope)?.has(call.name) === false;
        };
        if (!blocks.length || !blocks.every(excludesHotspot)) return [];
        return [
          {
            severity: "error",
            rule: "api/hotspot-scope",
            message:
              "`Hotspot` needs a `ModelScope`. Declare it directly inside `ModelNode(…) { }` or `AutoPlacementScene(fileLocation = path) { }`.",
            line: call.line,
          },
        ];
      });
    },
  },

  {
    // `ModelNode(onTap = …)`: a named argument that no overload of a SceneView composable has, or
    // that only a deprecated one has.
    id: "symbols/unknown-parameter",
    severity: "error",
    check(code) {
      const issues: ValidationIssue[] = [];
      if (code.includes("colorOf") && !namesFromElsewhere(code).has("colorOf")) {
        const blanked = blankCommentsAndStrings(code);
        for (const call of findCalls(blanked, "colorOf")) {
          if (!["red", "green", "blue", "alpha"].some((name) => argumentOf(blanked, call, name)))
            continue;
          issues.push({
            severity: "error",
            rule: "symbols/unknown-parameter",
            message:
              "Use `colorOf(r = 1f, g = 0f, b = 0f, a = 1f)` with `import io.github.sceneview.math.colorOf`, or pass a Compose color to `colorOf(Color.Red)`.",
            line: lineOf(code, call.start),
          });
        }
      }
      for (const call of composableCalls(code)) {
        const parameters = new Set(call.overloads.flat().map(({ name }) => name));
        const list = `Parameters: ${[...parameters].join(", ")}.`;
        const report = (message: string) =>
          issues.push({
            severity: "error",
            rule: "symbols/unknown-parameter",
            message: `${message} ${list}`,
            line: call.line,
          });
        const isNode = call.name.endsWith("Node");
        if (
          /^\{\s*\w+\s*(?::\s*[\w.]+\??\s*)?(?:,\s*\w+\s*)*->/.test(call.lambda ?? "") ||
          readsMissingIt(code, call)
        ) {
          const blocks = trailingParameters(call);
          if (
            blocks[0] &&
            blocks.every((p) => /^\(*(?:@Composable )?(?:\w+\.)?\(\)->/.test(p?.type ?? ""))
          ) {
            const hint =
              (parameters.has("onState")
                ? " Observe loading with `onState = { state -> … }`."
                : "") +
              (parameters.has("onPartTap")
                ? " Handle a part tap with `onPartTap = { hit -> … }`."
                : "") +
              (parameters.has("onOpenChange")
                ? " Run code on a tap with `onClick = { … }`. Hear a note open and close with `onOpenChange = { open -> … }`."
                : "");
            report(
              `The trailing block of \`${call.name}\` takes no parameter (\`${declared(blocks[0])}\`).${hint}`
            );
          }
        }
        if (
          FILE_CALLS.has(call.name) &&
          call.args.some(
            (arg, index) =>
              (index === 0 && arg === "null") ||
              /^(fileLocation|modelInstance|splatCloud|assetReady)\s*=\s*null$/.test(arg)
          )
        ) {
          report(
            `\`${call.name}\` requires a non-null argument. Guard a nullable value with \`?.let\`.`
          );
        }
        if (isNode && call.passesEngine && !parameters.has("engine")) {
          report(
            `The \`${call.name}\` composable takes no \`engine\`: \`SceneView { }\` provides it.`
          );
        }
        if (isNode && parameters.has("materialInstance") && parameters.has("color")) {
          const finish = call.names.find(
            (name) => ["color", "metallic", "roughness"].includes(name) && parameters.has(name)
          );
          if (
            finish &&
            (call.names.includes("materialInstance") || call.names.includes("vertexColor"))
          ) {
            const migration = parameters.has("vertexColor") ? VERTEX_COLOR_HINT : "";
            report(
              `Use \`color = Color.Red\` on \`${call.name}\` or pass a custom \`materialInstance\` without \`${finish}\`.${migration}`
            );
          }
        }
        const fixedLabel = (name: string) =>
          call.name === "TextNode" &&
          ["fontSize", "textColor", "heightMeters", "widthMeters"].includes(name);
        if (
          call.names.some(fixedLabel) ||
          (call.name === "TextNode" && call.positional > 1 && /^[\d.]+f?$/.test(call.args[1]))
        ) {
          report(
            '`TextNode` fits its text since 4.88. Write `TextNode("Hi", color = Color.Red, height = 0.2f)`, with a Compose color for `textColor` and `backgroundColor`, and meters for `height` and `maxWidth`, which replace `fontSize`, `heightMeters` and `widthMeters`.'
          );
        }
        for (const name of call.names) {
          if (parameters.has(name) || (isNode && name === "engine") || fixedLabel(name)) continue;
          // Only deprecated overloads take these arguments. Their own rules explain the migration.
          if (name === "windowManager" && call.name === "ViewNode") continue;
          if (name === "cameraExposure" && /^(ARScene|ARSceneView)$/.test(call.name)) continue;
          const deprecated = deprecatedOverloads(call.name);
          if (deprecated.flat().some((parameter) => parameter.name === name)) {
            const compiles = missingFrom(call, deprecated).length > 0;
            issues.push({
              severity: compiles ? "warning" : "error",
              rule: "symbols/deprecated-parameter",
              message: `Only a deprecated overload of \`${call.name}\` has \`${name}\`${compiles ? ": it compiles with a warning" : ", and it does not take the rest of this call"}. The current form is ${currentForm(call, name)}.`,
              line: call.line,
            });
            continue;
          }
          const hint =
            call.name === "ModelNode" && name === "onTap"
              ? " To tap a part, use `onPartTap = { hit -> hit.part.setColor(Color.Red) }` with a path (4.88+) or an instance."
              : call.name === "SplatNode" &&
                  parameters.has("fileLocation") &&
                  ["splatCount", "shownSplats", "apply", "cameraPositionProvider"].includes(name)
                ? " Use `rememberSplatCloud(path)?.let { SplatNode(it, centerOrigin = Position(0f), …) }` to keep the path form's centering."
                : name === "childNodes"
                  ? ` ${DECLARE_NODES}`
                  : name === "planeDetection" && call.name === "ARSceneView"
                    ? " Plane detection is on by default. Use `planeFindingMode = Config.PlaneFindingMode.HORIZONTAL` for horizontal surfaces or `Config.PlaneFindingMode.DISABLED` to turn it off. `planeRenderer = false` only hides the grid."
                    : didYouMean(name, parameters);
          report(`\`${call.name}\` has no parameter \`${name}\`.${hint}`);
        }
      }
      return issues;
    },
  },

  {
    // `ViewNode()`, `rememberModelLoader()`: an argument without a default is left out, and no
    // overload takes the call.
    id: "symbols/missing-argument",
    severity: "error",
    check(code, _lines, source) {
      const issues: ValidationIssue[] = [];
      for (const call of composableCalls(code)) {
        if (MISSING_ELSEWHERE.has(call.name)) continue;
        // `ModelNode(…)`, `ModelNode(/* ... */)`: arguments were cut on purpose.
        if (/\.\.\.|…/.test(source.slice(call.start, call.end))) continue;
        const missing = missingArguments(call);
        if (!missing?.length) continue;
        if (
          FILE_CALLS.has(call.name) &&
          missingFrom(call, call.overloads).some(
            (args) => args.length === 1 && args[0].name === "fileLocation"
          )
        ) {
          const full = call.overloads.find(
            (params) =>
              params[0].name !== "fileLocation" &&
              call.names.every((name) => params.some((p) => p.name === name))
          );
          const alternative = full
            ? " The full form takes " +
              full
                .filter((p) => !p.optional)
                .map((p) => `\`${declared(p)}\``)
                .join(" and ") +
              "."
            : "";
          issues.push({
            severity: "error",
            rule: "symbols/missing-argument",
            message: `Missing \`fileLocation: String\`. From 4.88 use \`${call.name}(fileLocation = path)\`.${alternative}`,
            line: call.line,
          });
          continue;
        }
        const list = missing.map((parameter) => `\`${declared(parameter)}\``);
        const hint = missing.map(({ name }) => ARGUMENT_SOURCE[name]).find(Boolean);
        issues.push({
          severity: "error",
          rule: "symbols/missing-argument",
          message: `\`${call.name}\` needs ${list.join(", ")}: the call does not compile without.${hint ? ` ${hint}` : ""}`,
          line: call.line,
        });
      }
      return issues;
    },
  },
];

// ─── Swift Validation Rules ──────────────────────────────────────────────────

const SWIFT_RULES: Rule[] = [
  // ─── Missing @MainActor for async model loading ────────────────────────────
  {
    id: "swift/missing-main-actor",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // If there's an async function that loads models but no @MainActor annotation
      if (/func\s+\w+.*async/.test(code) && /ModelNode\.load\(/.test(code)) {
        if (!code.includes("@MainActor")) {
          findLines(lines, /func\s+\w+.*async/).forEach((line) => {
            issues.push({
              severity: "warning",
              rule: "swift/missing-main-actor",
              message:
                "Async function that loads RealityKit models should be annotated with `@MainActor` or called from a `@MainActor` context. RealityKit entity operations are main-thread-bound. Using `.task { }` in SwiftUI is already `@MainActor`-isolated, but standalone functions should be annotated.",
              line,
            });
          });
        }
      }
      return issues;
    },
  },

  // ─── Missing async/await for ModelNode.load ────────────────────────────────
  {
    id: "swift/model-load-not-async",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // ModelNode.load is async throws — must use try await
      if (/ModelNode\.load\(/.test(code)) {
        findLines(lines, /ModelNode\.load\(/).forEach((line) => {
          const lineContent = lines[line - 1];
          if (lineContent && !lineContent.includes("await") && !lineContent.includes("try")) {
            issues.push({
              severity: "error",
              rule: "swift/model-load-not-async",
              message:
                '`ModelNode.load()` is `async throws` — you must call it with `try await ModelNode.load("model.usdz")` inside a `.task { }` block or async function.',
              line,
            });
          }
        });
      }
      return issues;
    },
  },

  // ─── Missing import statements ─────────────────────────────────────────────
  {
    id: "swift/missing-imports",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // Check if SceneViewSwift types are used but not imported
      const svTypes = [
        "SceneView",
        "ARSceneView",
        "ModelNode",
        "GeometryNode",
        "LightNode",
        "TextNode",
        "VideoNode",
        "PhysicsNode",
        "BillboardNode",
        "AnchorNode",
        "AugmentedImageNode",
        "ImageNode",
        "CameraNode",
        "PathNode",
        "LineNode",
        "MeshNode",
        "FogNode",
        "DynamicSkyNode",
        "ReflectionProbeNode",
      ];
      const usesSceneView = svTypes.some((t) => code.includes(t));
      if (usesSceneView && !code.includes("import SceneViewSwift")) {
        issues.push({
          severity: "warning",
          rule: "swift/missing-imports",
          message:
            "SceneViewSwift types used but `import SceneViewSwift` not found. Add `import SceneViewSwift` at the top of the file.",
          line: 1,
        });
      }
      // Check for RealityKit types without import
      const rkTypes = [
        "Entity",
        "ModelEntity",
        "AnchorEntity",
        "RealityView",
        "MeshResource",
        "SimpleMaterial",
      ];
      const usesRK = rkTypes.some((t) => new RegExp(`\\b${t}\\b`).test(code));
      if (usesRK && !code.includes("import RealityKit")) {
        issues.push({
          severity: "warning",
          rule: "swift/missing-imports",
          message:
            "RealityKit types used but `import RealityKit` not found. Add `import RealityKit` at the top of the file.",
          line: 1,
        });
      }
      return issues;
    },
  },

  // ─── Common RealityKit mistakes: using addChild on non-Entity ──────────────
  {
    id: "swift/add-child-wrong-type",
    severity: "error",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // Common mistake: passing ModelNode instead of ModelNode.entity
      const patterns: [RegExp, string][] = [
        [/addChild\(\s*model\s*\)/, "model"],
        [/addChild\(\s*cube\s*\)/, "cube"],
        [/addChild\(\s*sphere\s*\)/, "sphere"],
        [/addChild\(\s*light\s*\)/, "light"],
        [/addChild\(\s*text\s*\)/, "text"],
      ];
      for (const [pat, name] of patterns) {
        // Only flag if the variable is likely a SceneViewSwift node wrapper, not a raw Entity
        if (
          pat.test(code) &&
          new RegExp(
            `(ModelNode|GeometryNode|LightNode|TextNode|VideoNode|BillboardNode).*\\b${name}\\b`
          ).test(code)
        ) {
          findLines(lines, pat).forEach((line) => {
            issues.push({
              severity: "error",
              rule: "swift/add-child-wrong-type",
              message: `\`addChild(${name})\` — SceneViewSwift node wrappers are not \`Entity\` subclasses. Use \`addChild(${name}.entity)\` to add the underlying RealityKit entity.`,
              line,
            });
          });
        }
      }
      return issues;
    },
  },

  // ─── ARSceneView used on macOS or visionOS ─────────────────────────────────
  {
    id: "swift/ar-platform-check",
    severity: "info",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      if (code.includes("ARSceneView")) {
        if (code.includes("macOS") || code.includes("visionOS")) {
          findLines(lines, /ARSceneView/).forEach((line) => {
            issues.push({
              severity: "info",
              rule: "swift/ar-platform-check",
              message:
                "`ARSceneView` uses `ARView` which is only available on iOS. For macOS use `SceneView` (3D only). For visionOS, use RealityKit's `RealityView` with `ARKitSession` directly.",
              line,
            });
          });
        }
      }
      return issues;
    },
  },

  // ─── Missing error handling on model load ──────────────────────────────────
  {
    id: "swift/unhandled-model-load-error",
    severity: "warning",
    check(code, lines) {
      const issues: ValidationIssue[] = [];
      // Using try? silently swallows errors — warning but not error
      if (/try\?\s+await\s+ModelNode\.load/.test(code)) {
        findLines(lines, /try\?\s+await\s+ModelNode\.load/).forEach((line) => {
          issues.push({
            severity: "warning",
            rule: "swift/unhandled-model-load-error",
            message:
              "`try?` on `ModelNode.load()` silently swallows load failures. Consider using `do { try await ... } catch { print(error) }` to at least log failures, or show a loading indicator.",
            line,
          });
        });
      }
      return issues;
    },
  },
];

type Language = "kotlin" | "swift" | "web";

function detectLanguage(source: string): Language {
  const code = blankComments(source);
  if (code.includes("io.github.sceneview.web") || code.includes("kotlinx.browser")) {
    return "web";
  }
  // An Android import settles it: `document.id` and `construct` are ordinary words there.
  if (/^\s*import\s+(?:androidx?|com\.google\.ar|io\.github\.sceneview)\./m.test(code)) {
    return "kotlin";
  }
  if (
    code.includes("HTMLCanvasElement") ||
    code.includes("SceneView.create(") ||
    /["']sceneview-web(?:\/\w+)?["']|<script\b|<model-viewer\b|\bdocument\.\w+|\bSceneView\.\w+Viewer\(|\bsceneview\.create\w+\(|\bconst\s+\w+\s*=/.test(
      code
    )
  ) {
    return "web";
  }
  // Heuristic: if the code has Swift markers, validate as Swift
  if (
    code.includes("import SwiftUI") ||
    code.includes("import RealityKit") ||
    code.includes("import SceneViewSwift") ||
    /\bstruct\s+\w+[^{]*:[^{]*\bView\b/.test(code) ||
    code.includes("@State private var") ||
    /SceneView\s*\{\s*\w+\s+in\b/.test(code)
  ) {
    return "swift";
  }
  // Calls on the web viewer with nothing else around them. Kotlin declares with `val` or `fun`.
  if (/^\s*(?:await\s+)?viewer\.\w+\(/m.test(code) && !/\b(?:val|var|fun)\s/.test(code)) {
    return "web";
  }
  return "kotlin";
}

// ─── Web rules, for the published JavaScript package ─────────────────────────

const WEB_RULES: Rule[] = [
  {
    id: "web/kotlin-not-published",
    severity: "error",
    check(code, lines) {
      const line = lines.findIndex((text) =>
        /io\.github\.sceneview\.web|kotlinx\.browser/.test(text)
      );
      if (line < 0) return [];
      return [
        {
          severity: "error",
          rule: "web/kotlin-not-published",
          message:
            'The Kotlin/JS classes of SceneView are on no registry: an app cannot depend on them. Write JavaScript or TypeScript with the npm package `sceneview-web`: `import { modelViewer } from "sceneview-web/viewer"`, or `ModelViewer` from `sceneview-web/react`. See `get_web_setup`.',
          line: line + 1,
        },
      ];
    },
  },
  {
    id: "web/ar-not-supported",
    severity: "error",
    check(code, lines) {
      return findLines(lines, /\bARScene/).map((line) => ({
        severity: "error" as const,
        rule: "web/ar-not-supported",
        message:
          'The published `sceneview-web` package has no AR. For "view in your space" from a page, use `<model-viewer>` with `ar ar-modes="webxr quick-look"`.',
        line,
      }));
    },
  },
  {
    id: "web/no-start-rendering",
    severity: "error",
    check(code, lines) {
      // Only the main entry of the package has it, and its factories already start the loop.
      if (!/\bSceneView\.\w+\(|["']sceneview-web\/\w+["']/.test(code)) return [];
      return findLines(lines, /\.startRendering\(/).map((line) => ({
        severity: "error" as const,
        rule: "web/no-start-rendering",
        message:
          "This viewer has no `startRendering()`: it draws by itself as soon as it is created. Remove the call.",
        line,
      }));
    },
  },
];

export function validateCode(source: string): ValidationIssue[] {
  const lang = detectLanguage(source);
  if (lang !== "kotlin") {
    const text = lang === "web" ? blankComments(source) : source;
    const rules = lang === "swift" ? SWIFT_RULES : WEB_RULES;
    return rules.flatMap((rule) => rule.check(text, text.split("\n"), source));
  }
  // An old name in a comment is not used.
  const code = blankComments(source);
  return RULES.flatMap((rule) => rule.check(code, code.split("\n"), source));
}

/** What a clean report does and does not prove: a pattern check is easily read as a compiler. */
const CHECKED_SCOPE: Record<Language, string> = {
  kotlin: `This is a pattern check, not a compiler: SceneView ${LATEST_SCENEVIEW_RELEASE} names, imports, and which arguments its composables take and require are checked, types are not. The proof is a build of your project: \`./gradlew :app:compileDebugKotlin\`, with the name of your module.`,
  swift:
    "This is a pattern check, not a compiler: SceneViewSwift names and signatures are not checked.",
  web: "This is a pattern check, not a compiler: JavaScript and `sceneview-web` names are not checked.",
};

export function formatValidationReport(issues: ValidationIssue[], code = ""): string {
  if (issues.length === 0) {
    return `✅ No issues found. ${CHECKED_SCOPE[detectLanguage(code)]}`;
  }

  const errors = issues.filter((i) => i.severity === "error");
  const warnings = issues.filter((i) => i.severity === "warning");
  const infos = issues.filter((i) => i.severity === "info");

  const icon: Record<ValidationIssue["severity"], string> = {
    error: "🔴",
    warning: "🟡",
    info: "🔵",
  };

  const header = `Found **${issues.length} issue(s)**: ${errors.length} error(s), ${warnings.length} warning(s), ${infos.length} info(s).\n`;
  const body = issues
    .map((issue, i) => {
      const loc = issue.line ? ` (line ${issue.line})` : "";
      return [
        `### ${i + 1}. ${icon[issue.severity]} ${issue.severity.toUpperCase()}${loc}`,
        `**Rule:** \`${issue.rule}\``,
        issue.message,
      ].join("\n");
    })
    .join("\n\n");

  return header + "\n" + body;
}

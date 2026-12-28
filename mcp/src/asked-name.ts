/**
 * What an assistant means by the name it asks for.
 *
 * It asks for `ModelNode`, but also for `io.github.sceneview.node.ModelNode`, `ModelNode()`,
 * `ModelNode.playAnimation`, `ModelNodeImpl` (as our own signatures write it) or
 * `ModelNode, AnchorNode`. Read as one word, each of these is a name that SceneView does not have,
 * and "it does not exist" is the one answer that must never be wrong.
 */
import { API_SURFACE } from "./generated/api-surface.js";
import { SYMBOLS } from "./generated/symbols.js";
import {
  choiceForms,
  choicesOf,
  didYouMean,
  isCurrent,
  isKnownTopLevelFunction,
  isKnownTypeName,
  isScopeMember,
  packageNames,
  signaturesOf,
} from "./symbols.js";

export interface AskedName {
  name: string;
  /** `ModelNode` in `ModelNode.playAnimation`. */
  owner?: string;
  /** The SceneView package the question names, in full. */
  pkg?: string;
}

/** More names than this in one call is a dump of the API, not a question. */
const MAX_NAMES = 10;

const isClass = (fqcn: string) => fqcn in SYMBOLS.classes;
const simpleName = (fqcn: string) => fqcn.slice(fqcn.lastIndexOf(".") + 1);
const parentOf = (fqcn: string) => fqcn.slice(0, fqcn.lastIndexOf("."));

// ─── Names of the other libraries ────────────────────────────────────────────

/** Types that SceneView code uses and that agents look up here. The signatures import the others. */
const OTHER_LIBRARIES: Record<string, string> = {
  "com.google.android.filament":
    "Box Camera Colors Engine EntityManager IndirectLight LightManager Material MaterialInstance RenderableManager Renderer Skybox Texture TextureSampler TransformManager View Viewport",
  "com.google.android.filament.gltfio": "Animator FilamentAsset FilamentInstance",
  "com.google.ar.core":
    "ArCoreApk AugmentedFace AugmentedImage AugmentedImageDatabase Camera Config DepthPoint Earth Frame GeospatialPose InstantPlacementPoint LightEstimate Plane Point PointCloud Pose Session StreetscapeGeometry",
  "dev.romainguy.kotlin.math": "Float2 Float3 Float4 Mat3 Mat4 Quaternion Ray",
};

const LIBRARY_NAMES: [prefix: string, library: string][] = [
  ["com.google.ar.core", "ARCore"],
  ["com.google.android.filament", "Filament"],
  ["dev.romainguy.kotlin.math", "kotlin-math"],
  ["androidx.compose", "Jetpack Compose"],
];

/** How to get one, for the type whose homonym was the easiest to take. */
const HOW_TO_BUILD: Record<string, string> = {
  Quaternion:
    "// Build one: Quaternion.fromAxisAngle(Float3(y = 1f), 90f) or Rotation(y = 90f).toQuaternion(), in degrees. A node also takes `rotation` directly.",
};

const foreignImports = new Map<string, Set<string>>();
for (const fqn of [
  ...[...API_SURFACE.matchAll(/^import ([\w.]+\.[A-Z]\w*)$/gm)].map(([, path]) => path),
  ...Object.entries(OTHER_LIBRARIES).flatMap(([pkg, names]) =>
    names.split(" ").map((name) => `${pkg}.${name}`)
  ),
]) {
  if (!LIBRARY_NAMES.some(([prefix]) => fqn.startsWith(`${prefix}.`))) continue;
  const paths = foreignImports.get(simpleName(fqn));
  if (paths) paths.add(fqn);
  else foreignImports.set(simpleName(fqn), new Set([fqn]));
}

/** `HitResult` and `Plane` exist in ARCore and in SceneView. `Position` is ours alone. */
function declaredInSurface(name: string): boolean {
  return new RegExp(
    `^(?:@\\w+ )*(?:[a-z]+ )*(?:class|interface|object|typealias) ${name}\\b`,
    "m"
  ).test(API_SURFACE);
}

/** The public top-level functions and properties on `type`, or that return one. */
function extensionsOn(type: string, limit = 12): string[] {
  const about = new RegExp(`^(?:fun|val|var|suspend fun) ${type}\\.|\\):${type}\\??$`);
  const own = importsOfOwn(type).map(parentOf);
  const found = Object.entries(SYMBOLS.signatures)
    .filter(([owner]) => !isClass(owner) && !own.includes(owner))
    .flatMap(([owner, declared]) =>
      Object.values(declared)
        .flat()
        .filter((signature) => isCurrent(signature) && about.test(signature))
        .map((signature) => `${signature} // ${owner}`)
    );
  return found.length > limit
    ? [...found.slice(0, limit), `// and ${found.length - limit} more`]
    : found;
}

/** SceneView's own top-level classes with this simple name. */
function importsOfOwn(name: string): string[] {
  return Object.keys(SYMBOLS.classes).filter(
    (fqcn) => simpleName(fqcn) === name && !isClass(parentOf(fqcn))
  );
}

/**
 * The answer for a type of ARCore, Filament, Compose or kotlin-math, with the import to write and
 * what SceneView adds to it. `undefined` for a name that is SceneView's.
 *
 * It comes before SceneView's homonyms: `Quaternion` used to answer with the class of the
 * collision package, which no node accepts.
 */
export function otherLibrary(name: string): string | undefined {
  const paths = [...(foreignImports.get(name) ?? [])];
  if (!paths.length || declaredInSurface(name)) return undefined;
  const lines = paths.map((path) => {
    const library = LIBRARY_NAMES.find(([prefix]) => path.startsWith(prefix))?.[1];
    return `import ${path} // ${library}`;
  });
  if (HOW_TO_BUILD[name]) lines.push(HOW_TO_BUILD[name]);
  const extensions = extensionsOn(name);
  if (extensions.length)
    lines.push("", `// What SceneView adds to it, or returns as one:`, ...extensions);
  const own = importsOfOwn(name);
  if (own.length) {
    lines.push(
      "",
      `// SceneView also has a different type of that name: ${own.join(", ")}. Ask for that full name if you need it. The two do not convert.`
    );
  }
  return [
    `// \`${name}\` is not declared by SceneView. Its members are in the documentation of the library.`,
    ...lines,
  ].join("\n");
}

// ─── Names of the older APIs ─────────────────────────────────────────────────

const PLACE_IN_AR =
  'AutoPlacementScene { AutoPlacementModel(…) } finds the surface and places the model, and AnchorNode(anchor) { ModelNode(…) } uses an anchor of yours. Whole screens: get_sample("ar-model-viewer") and get_sample("ar-surface-cursor").';

/** SceneView 0.x to 2.x and Sceneform → what replaces it in 4.x. */
const FORMER_NAMES: Record<string, string> = {
  ArFragment: `the ARSceneView composable, which asks for the camera permission itself. ${PLACE_IN_AR}`,
  ArModelNode: PLACE_IN_AR,
  ArNode: PLACE_IN_AR,
  BaseArFragment: "the ARSceneView composable.",
  EditableTransform:
    "isEditable on ModelNode, with isPositionEditable, isRotationEditable and isScaleEditable in its apply block.",
  MaterialFactory:
    "SphereNode(color = Color.Red) for shapes from 4.88, or materialLoader.createColorInstance(color) for a custom material.",
  ModelRenderable: "rememberModelInstance(modelLoader, path), then ModelNode(modelInstance = …).",
  PlacementMode: `automatic. ${PLACE_IN_AR}`,
  PlacementNode: PLACE_IN_AR,
  Renderable: "rememberModelInstance(modelLoader, path), then ModelNode(modelInstance = …).",
  ShapeFactory: "the CubeNode, SphereNode and CylinderNode composables.",
  TransformableNode: "ModelNode(isEditable = true): pinch scales, a two-finger twist rotates.",
  TransformationSystem: "isEditable = true on the node.",
  ViewRenderable: "ViewNode { … }, which holds Compose content in 3D or AR from 4.87.",
  loadModelGlbAsync: "rememberModelInstance(modelLoader, path), then ModelNode(modelInstance = …).",
  onTapArPlane: `ARSceneView(onTapOnPlane = { hit, plane -> … }) on Android 4.88. ${PLACE_IN_AR}`,
};

/** What replaces a name of an older API, or `undefined`. */
export function formerName(name: string): string | undefined {
  if (!Object.hasOwn(FORMER_NAMES, name)) return undefined;
  return `// \`${name}\` belongs to an older API (SceneView 2.x or Sceneform) and does not compile on 4.x.\n// Now: ${FORMER_NAMES[name]}\n// \`migrate_code\` converts a whole file.`;
}

/** The names of an older API that `code` still uses, each with what replaces it. */
export function formerNamesIn(code: string): string[] {
  return Object.entries(FORMER_NAMES)
    .filter(([name]) => new RegExp(`\\b${name}\\b`).test(code))
    .map(
      ([name, now]) =>
        `\`${name}\` belongs to an older API (SceneView 2.x or Sceneform) and does not compile on 4.x. Now: ${now}`
    );
}

// ─── Members ─────────────────────────────────────────────────────────────────

function classSignature(fqcn: string): string {
  return SYMBOLS.signatures[parentOf(fqcn)]?.[simpleName(fqcn)]?.[0] ?? "";
}

/** The SceneView class that `fqcn` extends: `ModelNode` → `Node`. */
function superClass(fqcn: string): string | undefined {
  // Constructor parameters have types too: only the text after the last parenthesis counts.
  // `GestureDetector.OnGestureListener` is Android's, not ours: a path is never a SceneView class.
  const name = /^[^:]*:\s*(\w+)(?![\w.])/.exec(classSignature(fqcn).replace(/^.*\)/, "X"))?.[1];
  return name ? importsOfOwn(name).find((each) => each !== fqcn) : undefined;
}

function ownMembers(fqcn: string): [name: string, signatures: string[]][] {
  return Object.entries(SYMBOLS.signatures[fqcn] ?? {})
    .map(([name, all]): [string, string[]] => [
      name,
      all.filter((each) => isCurrent(each) && !each.startsWith("constructor")),
    ])
    .filter(([, all]) => all.length);
}

/** The class and those it extends, closest first. */
function lineage(fqcn: string): string[] {
  const seen: string[] = [];
  for (let each: string | undefined = fqcn; each && !seen.includes(each); each = superClass(each)) {
    seen.push(each);
  }
  return seen;
}

/**
 * The public members of the class `name`: its own with their signature, the inherited ones by
 * name. Without them an agent asks for `isEditable`, `requestRender`, `extents`… one by one, or
 * guesses.
 */
export function classMembers(name: string, pkg?: string): string {
  const [fqcn] = importsOfOwn(name).filter((each) => !pkg || parentOf(each) === pkg);
  if (!fqcn) return "";
  const [own, ...inherited] = lineage(fqcn);
  const members = ownMembers(own).flatMap(([, all]) => all);
  const lines: string[] = [];
  if (members.length) {
    const receiver = isScopeMember(name) ? ", the class that `apply = { }` receives" : "";
    lines.push(
      `// Members of ${own}${receiver}`,
      `class ${name} {`,
      ...members.map((member) => `  ${member}`),
      "}"
    );
  }
  for (const parent of inherited) {
    const names = ownMembers(parent).flatMap(([member]) =>
      SYMBOLS.signatures[own]?.[member] ? [] : [member]
    );
    if (names.length) lines.push(`// From ${simpleName(parent)}: ${names.join(", ")}`);
  }
  return lines.join("\n");
}

/** The declaration of `owner.name`, inherited or an extension included. */
function memberOf(owner: string, name: string): string | undefined {
  const [fqcn] = importsOfOwn(owner);
  for (const each of fqcn ? lineage(fqcn) : []) {
    const found = ownMembers(each).find(([member]) => member === name)?.[1];
    if (found)
      return `// ${each}\nclass ${simpleName(each)} {\n${found.map((s) => `  ${s}`).join("\n")}\n}`;
  }
  const extension = new RegExp(
    `^(?:@\\w+ )*(?:suspend )?(?:fun|val|var) (?:<[^>]+> )?${owner}\\.${name}\\b`
  );
  const found = Object.entries(SYMBOLS.signatures).flatMap(([pkg, declared]) =>
    (Object.hasOwn(declared, name) ? declared[name] : [])
      .filter((signature) => extension.test(signature))
      .map((signature) => `import ${pkg}.${name}\n${signature}`)
  );
  return found.length ? [...new Set(found)].join("\n") : undefined;
}

/** A callback parameter or a guessed spelling has no top-level declaration to look up. */
export function callExample({ owner, name }: AskedName): string | undefined {
  if (
    (owner === "RenderQuality" && name === "Adaptive") ||
    (name === "renderQuality" && (!owner || owner === "SceneView"))
  ) {
    return [
      "// Android 4.88+. A slow drag can lower resolution on the next touch. Release restores full detail.",
      "// Default stays the default. ARSceneView and view.applyRenderQuality do not adapt.",
      "import androidx.compose.runtime.Composable",
      "import io.github.sceneview.ExperimentalSceneViewApi",
      "import io.github.sceneview.RenderQuality",
      "import io.github.sceneview.SceneView",
      "",
      "@OptIn(ExperimentalSceneViewApi::class)",
      "@Composable fun Viewer() { SceneView(renderQuality = RenderQuality.Adaptive) { } }",
      "// For several 3D scenes, provide io.github.sceneview.LocalRenderQuality above them.",
    ].join("\n");
  }
  if (name === "onTap" && (!owner || owner === "SceneView" || owner === "ARSceneView")) {
    return [
      "// Android 4.88. A confirmed single tap, including a miss. x and y are pixels at finger down.",
      "SceneView(onTap = { hit -> println(hit.node?.name to hit.worldPosition) })",
      "ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } })",
      "// A touchable node blocks a plane behind it. hit.plane?.type tells a floor from a wall. For no wall at all: planeFindingMode = Config.PlaneFindingMode.HORIZONTAL.",
    ].join("\n");
  }
  if (name === "onTapOnPlane" && (!owner || owner === "ARSceneView")) {
    return [
      "// Android 4.88. A tracked plane inside its polygon within five meters, on a confirmed tap beside a node.",
      "import com.google.ar.core.Plane",
      "import io.github.sceneview.ar.arcore.createAnchorOrNull",
      "ARSceneView(onTapOnPlane = { hit, plane ->",
      "    if (plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING) hit.createAnchorOrNull()?.let { anchors.add(it) }",
      "})",
    ].join("\n");
  }
  if (name === "planeDetection" && (!owner || owner === "ARSceneView")) {
    return "// Android detects both orientations by default. For horizontal surfaces use ARSceneView(planeFindingMode = Config.PlaneFindingMode.HORIZONTAL).";
  }
  if (
    ["variantCount", "getVariantName", "applyVariant"].includes(name) &&
    (!owner || ["ModelInstance", "FilamentInstance", "FilamentAsset"].includes(owner))
  ) {
    return "// On the loaded ModelInstance use instance.materialVariantNames.size, instance.materialVariantNames[index] and instance.applyMaterialVariant(index).";
  }
  if (owner === "ModelNode" && name === "apply") {
    return "// In the scene block ModelNode returns Unit. Use ModelNode(modelInstance = model, isEditable = true, apply = { isScaleEditable = false }).";
  }
  return undefined;
}

/** The answer for `ModelNode.playAnimation`, `Frame.hitTest`…, or `undefined`. */
export function memberAnswer({ owner, name }: AskedName): string | undefined {
  if (!owner) return undefined;
  const member = memberOf(owner, name);
  if (member) return member;
  // An enum entry is no member: `ModelFormat.STL` exists, and the reference answers for it.
  const choices = choicesOf(owner);
  if (choices.includes(name)) return undefined;
  if (choices.length) {
    return `// ${owner} has no \`${name}\`.${didYouMean(name, choices)} It has ${choiceForms(owner).join(", ")}.`;
  }
  const foreign = otherLibrary(owner);
  if (foreign) return `// \`${owner}.${name}\`: see ${owner}.\n${foreign}`;
  const members = importsOfOwn(owner)
    .flatMap(lineage)
    .flatMap((fqcn) => ownMembers(fqcn).map(([each]) => each));
  if (!members.length) return undefined;
  return `// ${owner} has no \`${name}\`.${didYouMean(name, members)}\n${classMembers(owner)}`;
}

// ─── Reading the question ────────────────────────────────────────────────────

let byLowerCase: Map<string, string> | undefined;

/**
 * `modelnode` → `ModelNode`. Only for names of several words: "light", "plane" and "record" are
 * topics, and the reference answers those with what it says about them.
 */
function withRightCase(name: string): string | undefined {
  if (!byLowerCase) {
    byLowerCase = new Map();
    const names = [
      ...Object.keys(SYMBOLS.topLevel),
      ...Object.entries(SYMBOLS.classes).flatMap(([fqcn, { members }]) => [
        ...(isClass(parentOf(fqcn)) ? [] : [simpleName(fqcn)]),
        ...(fqcn.endsWith("Scope") ? members : []),
      ]),
    ];
    for (const each of names) {
      if (/[a-z\d][A-Z]/.test(each) && !byLowerCase.has(each.toLowerCase())) {
        byLowerCase.set(each.toLowerCase(), each);
      }
    }
  }
  return byLowerCase.get(name.toLowerCase());
}

function isDeclared(name: string): boolean {
  return (
    isKnownTypeName(name) ||
    isKnownTopLevelFunction(name) ||
    foreignImports.has(name) ||
    Object.hasOwn(FORMER_NAMES, name) ||
    (/^\w+$/.test(name) && signaturesOf(name) !== "")
  );
}

/** The declared name behind one word, or `undefined`. */
function declaredName(word: string): string | undefined {
  if (!/^\w+$/.test(word)) return undefined;
  if (isDeclared(word)) return word;
  // Our signatures write the class behind a composable as `ModelNodeImpl`, an import alias.
  const composable = word.replace(/Impl$/, "");
  return composable !== word && isDeclared(composable) ? composable : withRightCase(word);
}

function readPath(path: string): AskedName | undefined {
  const words = path.replace(/^\.+|[.*]+$/g, "").split(".");
  const name = declaredName(words[words.length - 1]);
  if (words.length === 1) return name ? { name } : undefined;
  const before = words.slice(0, -1).join(".");
  // `io.github.sceneview.node.ModelNode`, or `node.ModelNode`
  const pkg = packageNames().find(
    (each) =>
      (each === before || each.endsWith(`.${before}`)) &&
      name !== undefined &&
      Object.hasOwn(SYMBOLS.signatures[each], name)
  );
  if (pkg && name) return { name, pkg };
  // `com.google.ar.core.Anchor`: the package says that it is not ours.
  if (!/[A-Z]/.test(before)) return name ? { name } : undefined;
  const owner = declaredName(words[words.length - 2]);
  if (!owner) return name ? { name } : undefined;
  // Called as `ModelNode(…)` in the scene block, never as `SceneScope.ModelNode(…)`.
  if (owner.endsWith("Scope") && name) return { name };
  return { owner, name: words[words.length - 1] };
}

/**
 * The names in `text`, in order. A name that nothing declares comes back as it was written, so the
 * caller can say so.
 */
export function readNames(text: string): AskedName[] {
  const bare = text
    .replace(/[`'"@]/g, "")
    .replace(/\([^()]*\)|<[^<>]*>/g, "")
    // `ModelNode(`, cut from a call: the name is before the bracket.
    .replace(/[({<[][^\n]*/g, "")
    .replace(/[^\w\s.,;-]/g, " ")
    .replace(/\bimport\s+/g, "");
  const names = bare.split(/[,;\n]+/).flatMap((piece): AskedName[] => {
    const words = piece.trim().split(/\s+/).filter(Boolean);
    if (!words.length) return [];
    // "Model Node", "model-node"
    const joined = words.join("").replace(/-/g, "");
    const whole = readPath(joined);
    if (whole) return [whole];
    // "ModelNode class", "signature of ModelNode": a name has a capital, the words around do not.
    const inside = words
      .filter((word) => /[A-Z]/.test(word))
      .flatMap((word) => readPath(word) ?? []);
    return inside.length ? inside : [{ name: piece.trim() }];
  });
  const seen = new Set<string>();
  return names
    .filter((each) => {
      const key = `${each.pkg ?? ""}:${each.owner ?? ""}.${each.name}`;
      return !seen.has(key) && seen.add(key);
    })
    .slice(0, MAX_NAMES);
}

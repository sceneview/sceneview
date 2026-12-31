import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { latestTag, readSource, root } from "./source.mjs";
import { isExtraCall, key, parseDumps } from "./dump.mjs";

export const output = join(root, "api-surface", "sceneview-api.kt");
const types = new Set(
  `SceneScope ARSceneScope NodeScope ModelScope SurfaceType SceneCameraState SceneTap ARTap PlacementReticleStyle FrameRatePolicy RenderQuality FitMode ModelUnit
AutoPlacementState AutoPlacementResult PlacementSurface PlacementSize
Position Position2 Size Direction Rotation Scale Color ModelInstance ModelLoadState AssetLoadState
Node ModelNode CameraNode AnchorNode ARCameraNode
io.github.sceneview.loaders.MaterialLoader io.github.sceneview.loaders.EnvironmentLoader`.split(/\s+/)
);
const calls = new Set(
  `SceneView ARSceneView AutoPlacementScene AutoPlacementModel AutoPlacementNode rememberAutoPlacementState
rememberHDREnvironment rememberKTXEnvironment rememberEquirectEnvironment rememberEngine rememberModelInstance rememberModelLoadState
rememberModelLoader rememberEnvironment rememberMaterialLoader rememberEnvironmentLoader rememberView rememberARView
rememberARCameraNode rememberARCameraStream rememberAREnvironment rememberCameraNode rememberMainLightNode
rememberCameraManipulator rememberSceneCameraState rememberOnGestureListener rememberNode rememberRenderInvalidator
rememberRenderer rememberScene rememberCollisionSystem rememberFillLightNode rememberViewNodeManager
rememberSplatCloud ModelThumbnail`.split(
    /\s+/
  )
);
// Reproduce pre-deprecation snapshots such as v4.79.0. The source scanner
// hides this call wherever @Deprecated is present, including at WARNING.
calls.add("PlacementScene");

// Early releases predate the list of exclusions.
function excludedCalls(source) {
  const rules = source.exclusions ?? readFileSync(new URL("exclusions.txt", import.meta.url), "utf8");
  return rules
    .split("\n")
    .filter((line) => line && !line.startsWith("#"))
    .map((line) => "io.github.sceneview." + line);
}

const primitives = {
  B: "Byte",
  C: "Char",
  D: "Double",
  F: "Float",
  I: "Int",
  J: "Long",
  S: "Short",
  Z: "Boolean",
};

export function kotlinReturn(descriptor) {
  if (descriptor === "V") return "Unit";
  if (Object.hasOwn(primitives, descriptor)) return primitives[descriptor];
  if (descriptor.startsWith("[")) {
    const element = descriptor.slice(1);
    if (Object.hasOwn(primitives, element)) return primitives[element] + "Array";
    const type = kotlinReturn(element);
    return type && "Array<" + type + ">";
  }
  return descriptor.match(/^L(.+);$/)?.[1].split("/").pop().replaceAll("$", ".");
}

function select(source, exclusions) {
  const { methods } = parseDumps(source.dumps);
  const items = [];
  for (const x of source.items) {
    if (x.hidden) continue;
    if (x.kind === "fun") {
      if (!calls.has(x.name) && !/(Scene|Node|Model)Scope$/.test(x.owner) && !isExtraCall(x.owner, x.name))
        continue;
      if (exclusions.includes(key(x))) continue;
      // The inline reified overload has no JVM ABI entry to verify, nor to read its type from.
      if (x.attrs.includes("inline") && x.name === "rememberNode") {
        items.push({ ...x, signature: x.signature + ":T" });
        continue;
      }
      const method = methods.find((m) => key(m) === key(x) && !m.synthetic);
      if (!method) throw Error("Missing JVM signature: " + key(x));
      if (x.inferred && method.returns !== "V") {
        const type = kotlinReturn(method.returns);
        if (type) x.signature += ":" + type;
        else console.warn("Unknown inferred return:", key(x), method.returns);
      }
    } else {
      const owner = x.parent ?? x.owner;
      // Use qualified names for loaders to avoid the same-named rendering interfaces.
      if (!types.has(owner) && !types.has(owner.split(".").pop())) continue;
    }
    items.push(x);
  }
  return items;
}

function section(pkg, items) {
  const imports = new Set();
  const lines = [];
  for (const x of items) {
    // Qualified class members (ViewNode.WindowManager) need no second
    // import. Lowercase extensions such as 0.dp still need their imports.
    const words = new Set(x.signature.match(/(?<!\.)\b\w+|(?<=\.)[a-z]\w*/g));
    for (const path of x.imports) {
      // The header explains the SDK's node class aliases once for all scopes.
      if (/^io\.github\.sceneview\.(ar\.)?node\.\w*Node( as \w+Impl)?$/.test(path)) continue;
      if (words.has(path.split(/[. ]/).pop())) imports.add(path);
    }
    if (x.member) continue;
    const body = items
      .filter((y) => y.member && (y.parent ?? y.owner) === x.owner)
      .map((y) => y.signature);
    if (x.name.endsWith("Scope") || x.name === "SceneTap" || x.name === "ARTap")
      body.unshift(...x.properties);
    lines.push(body.length ? x.signature + " {\n  " + body.join("\n  ") + "\n}" : x.signature);
  }
  return ["package " + pkg, ...[...imports].sort().map((p) => "import " + p), ...lines].join("\n");
}

export function generate(ref, version) {
  const source = readSource(ref);
  const exclusions = excludedCalls(source);
  const items = select(source, exclusions);
  const packages = [...new Set(items.map((x) => x.pkg))].sort();
  const header = [
    "// SceneView v" + (version ?? source.version),
    "// Generated by node tools/api-surface/generate.mjs — do not edit.",
    "// Android excerpts by package. Bodies omitted. Defaults may reference SDK internals.",
    "// Use SceneView { ModelNode(...) } or ARSceneView { AnchorNode(...) }. Do not import node classes for scope calls.",
    "// Types only: XxxNodeImpl = io.github.sceneview.node.XxxNode (io.github.sceneview.ar.node.XxxNode for AR nodes).",
    "// Import top-level functions and extensions such as io.github.sceneview.ar.AutoPlacementModel.",
  ].join("\n");
  // ARCore and SceneView both define HitResult. Keep their source imports
  // in separate excerpts so neither can resolve to the wrong class.
  const sections = packages.flatMap((pkg) => {
    const group = items.filter((x) => x.pkg === pkg);
    const arScope = (x) => x.file.endsWith("/ARSceneScope.kt");
    return [group.filter(arScope), group.filter((x) => !arScope(x))]
      .filter((part) => part.length)
      .map((part) => section(pkg, part));
  });
  return { text: [header, ...sections].join("\n\n") + "\n", items, source, exclusions };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const { values } = parseArgs({
    options: { ref: { type: "string" }, check: { type: "boolean" }, version: { type: "string" } },
  });
  const ref = values.ref ?? latestTag();
  const { text } = generate(ref, values.version);
  if (values.check) {
    if (readFileSync(output, "utf8") !== text)
      throw Error("Stale API surface. Run node tools/api-surface/generate.mjs");
  } else {
    mkdirSync(join(root, "api-surface"), { recursive: true });
    writeFileSync(output, text);
  }
  console.log(ref, Buffer.byteLength(text), "bytes");
}

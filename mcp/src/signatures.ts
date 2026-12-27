import { API_SURFACE } from "./generated/api-surface.js";
import { closingBracket, splitArguments } from "./kotlin-scan.js";

export interface Parameter {
  name: string;
  type: string;
  /** A call may leave it out: it has a default value, or is a `vararg`. */
  optional: boolean;
}

/**
 * What the guide and the recipes already use, and the surface gets at the next release: it is that of
 * the last one. The parameters come right after the one named by `after`, in the overloads that have
 * it. An entry the surface holds does nothing, and can go.
 */
const NEXT_RELEASE: Record<string, { after: string; parameters: Parameter[] }> = {
  ARSceneView: {
    after: "planeDepthOcclusion",
    parameters: [{ name: "objectExposure", type: "Float", optional: true }],
  },
  AutoPlacementScene: {
    after: "sceneContent",
    parameters: [
      { name: "surfaceMirrorer", type: "SurfaceMirrorer?", optional: true },
      { name: "objectExposure", type: "Float", optional: true },
    ],
  },
  SceneView: {
    after: "stage",
    parameters: [{ name: "cameraState", type: "SceneCameraState?", optional: true }],
  },
  SplatNode: {
    after: "shownSplats",
    parameters: [
      { name: "scaleToUnits", type: "Float?", optional: true },
      { name: "centerOrigin", type: "Position?", optional: true },
    ],
  },
};

let composables: Map<string, Parameter[][]> | undefined;

/**
 * The parameters of the composable `name`, one list for each overload, or `undefined` when the
 * generated API surface does not hold it. Read from the surface `get_api_surface` serves, so the
 * lists cannot drift from the source.
 */
export function composableOverloads(name: string): Parameter[][] | undefined {
  composables ??= readComposables(API_SURFACE);
  // Until the 4.87 snapshot, the surface has only the overload that takes a manager.
  // Keep that signature intact, including its required first argument.
  if (name === "ViewNode") {
    const [legacy] = composables.get(name) ?? [];
    if (legacy?.[0]?.name === "windowManager") {
      const [, unlit, winding, position, rotation, scale, visible, provider, ...rest] = legacy;
      return [
        [
          position,
          { ...rotation, type: "Rotation?" },
          scale,
          visible,
          unlit,
          winding,
          { ...provider, type: "()->Position" },
          ...rest,
        ],
        legacy,
      ];
    }
  }
  const next = NEXT_RELEASE[name];
  if (next) {
    const overloads = composables.get(name);
    // Leave compatibility overloads alone once the new signature ships.
    if (
      overloads?.some((args) => next.parameters.every((p) => args.some((a) => a.name === p.name)))
    )
      return overloads;
    return overloads?.map((overload) => {
      const at = overload.findIndex(({ name }) => name === next.after) + 1;
      if (!at) return overload;
      const args = [...overload];
      next.parameters.forEach((p, index) => {
        if (!args.some((a) => a.name === p.name)) args.splice(at + index, 0, p);
      });
      return args;
    });
  }
  if (!DEPRECATED_SCENES[name]) return composables.get(name);
  const childNodes = { name: "childNodes", type: "List<Node>", optional: true };
  return composables.get(DEPRECATED_SCENES[name])?.map((overload) => [childNodes, ...overload]);
}

/**
 * The 2.x names. The surface leaves deprecated calls out, and these take the parameters of their
 * replacement, plus the list of nodes.
 */
export const DEPRECATED_SCENES: Record<string, string> = {
  Scene: "SceneView",
  ARScene: "ARSceneView",
};

function readComposables(surface: string): Map<string, Parameter[][]> {
  const result = new Map<string, Parameter[][]>();
  for (const line of surface.split("\n")) {
    const match =
      /@Composable\s+(?:@\w+\s+)*(?:inline\s+)?fun\s+(?:<[^>]+>\s+)?(?:[\w.]+\.)?(\w+)\(/.exec(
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

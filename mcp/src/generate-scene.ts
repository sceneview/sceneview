import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { kotlinImports } from "./kotlin-imports.js";
/**
 * generate-scene.ts
 *
 * Generates a SceneView or AutoPlacementScene composable from a text description.
 * Maps common objects/concepts to SceneView node types and builds compilable code.
 *
 * CI compiles what it returns for the descriptions in packages/shared/emit-tool-answers.ts.
 */

export interface SceneElement {
  type: "model" | "light" | "geometry" | "text" | "environment" | "camera" | "ar-anchor";
  nodeType: string;
  properties: Record<string, string>;
  comment?: string;
}

export interface GeneratedScene {
  code: string;
  description: string;
  elements: SceneElement[];
  isAR: boolean;
  dependencies: string[];
  notes: string[];
}

// ── Object-to-node mapping ──────────────────────────────────────────────────

interface ObjectMapping {
  keywords: string[];
  nodeType: string;
  geometryType?: "cube" | "sphere" | "cylinder" | "plane";
  defaultScale: number;
  /** Width, height and depth in meters, for a cube that stands for something else. */
  size?: [number, number, number];
  defaultPosition: [number, number, number];
  /** For geometry nodes: color name from Compose Color */
  color?: string;
  comment: string;
}

/** The objects that are a shape. The others with a `geometryType` are a shape that stands for them. */
const DRAWN_AS_THEY_ARE = new Set(["box", "sphere", "cylinder", "plane", "wall"]);

const OBJECT_MAPPINGS: ObjectMapping[] = [
  // Furniture
  {
    keywords: ["table"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.0,
    size: [1.2, 0.05, 0.7],
    defaultPosition: [0, 0.75, 0],
    color: "Color(0.55f, 0.35f, 0.17f)",
    comment: "Table top",
  },
  {
    keywords: ["chair"],
    nodeType: "ModelNode",
    defaultScale: 0.8,
    defaultPosition: [0, 0, -1],
    comment: "Chair (use GLB model)",
  },
  {
    keywords: ["desk"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.2,
    size: [1.4, 0.05, 0.7],
    defaultPosition: [0, 0.75, 0],
    color: "Color(0.55f, 0.35f, 0.17f)",
    comment: "Desk",
  },
  {
    keywords: ["shelf", "bookshelf"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.5,
    size: [1, 1.5, 0.3],
    defaultPosition: [2, 0.75, 0],
    color: "Color(0.55f, 0.35f, 0.17f)",
    comment: "Shelf",
  },
  {
    keywords: ["bed"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 2.0,
    size: [1.6, 0.5, 2],
    defaultPosition: [0, 0.25, 0],
    color: "Color.White",
    comment: "Bed",
  },
  {
    keywords: ["sofa", "couch"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.8,
    size: [1.8, 0.7, 0.9],
    defaultPosition: [0, 0.35, 0],
    color: "Color(0.3f, 0.3f, 0.6f)",
    comment: "Sofa",
  },

  // Basic shapes
  {
    keywords: ["box", "cube", "crate"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 0.5,
    defaultPosition: [0, 0.25, 0],
    color: "Color.Red",
    comment: "Box",
  },
  {
    keywords: ["sphere", "ball", "globe", "orb", "planet", "moon"],
    nodeType: "SphereNode",
    geometryType: "sphere",
    defaultScale: 0.5,
    defaultPosition: [0, 0.5, 0],
    color: "Color.Blue",
    comment: "Sphere",
  },
  {
    keywords: ["cylinder", "pillar", "column"],
    nodeType: "CylinderNode",
    geometryType: "cylinder",
    defaultScale: 0.5,
    defaultPosition: [0, 0.5, 0],
    color: "Color.Green",
    comment: "Cylinder",
  },
  {
    keywords: ["plane", "floor", "ground"],
    nodeType: "PlaneNode",
    geometryType: "plane",
    defaultScale: 5.0,
    defaultPosition: [0, 0, 0],
    color: "Color.DarkGray",
    comment: "Ground plane",
  },
  {
    keywords: ["wall"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 3.0,
    size: [4, 3, 0.1],
    defaultPosition: [0, 1.5, -3],
    color: "Color.LightGray",
    comment: "Wall",
  },

  // Environment
  {
    keywords: ["tree", "plant"],
    nodeType: "ModelNode",
    defaultScale: 2.0,
    defaultPosition: [2, 0, 2],
    comment: "Tree (use GLB model)",
  },
  {
    keywords: ["car", "vehicle"],
    nodeType: "ModelNode",
    defaultScale: 2.0,
    defaultPosition: [0, 0, 0],
    comment: "Car (use GLB model)",
  },
  {
    keywords: ["house", "building"],
    nodeType: "ModelNode",
    defaultScale: 5.0,
    defaultPosition: [0, 0, -5],
    comment: "Building (use GLB model)",
  },

  // People / characters
  {
    keywords: ["person", "character", "human", "avatar"],
    nodeType: "ModelNode",
    defaultScale: 1.7,
    defaultPosition: [0, 0, 0],
    comment: "Character (use GLB model)",
  },
  {
    keywords: ["robot", "android"],
    nodeType: "ModelNode",
    defaultScale: 1.5,
    defaultPosition: [0, 0, 0],
    comment: "Robot (use GLB model)",
  },

  // Animals
  {
    keywords: ["dog", "puppy"],
    nodeType: "ModelNode",
    defaultScale: 0.6,
    defaultPosition: [1, 0, 0],
    comment: "Dog (use GLB model)",
  },
  {
    keywords: ["cat", "kitten"],
    nodeType: "ModelNode",
    defaultScale: 0.4,
    defaultPosition: [-1, 0, 0],
    comment: "Cat (use GLB model)",
  },
  {
    keywords: ["bird"],
    nodeType: "ModelNode",
    defaultScale: 0.2,
    defaultPosition: [0, 2, 0],
    comment: "Bird (use GLB model)",
  },
  {
    keywords: ["horse"],
    nodeType: "ModelNode",
    defaultScale: 2.5,
    defaultPosition: [0, 0, 2],
    comment: "Horse (use GLB model)",
  },
  {
    keywords: ["fish"],
    nodeType: "ModelNode",
    defaultScale: 0.3,
    defaultPosition: [0, 0.5, 0],
    comment: "Fish (use GLB model)",
  },
  {
    keywords: ["dinosaur", "dino", "t-rex"],
    nodeType: "ModelNode",
    defaultScale: 5.0,
    defaultPosition: [0, 0, -3],
    comment: "Dinosaur (use GLB model)",
  },
  {
    keywords: ["dragon"],
    nodeType: "ModelNode",
    defaultScale: 4.0,
    defaultPosition: [0, 2, -3],
    comment: "Dragon (use GLB model)",
  },

  // More vehicles
  {
    keywords: ["airplane", "plane", "jet"],
    nodeType: "ModelNode",
    defaultScale: 5.0,
    defaultPosition: [0, 5, 0],
    comment: "Airplane (use GLB model)",
  },
  {
    keywords: ["boat", "ship"],
    nodeType: "ModelNode",
    defaultScale: 4.0,
    defaultPosition: [0, 0, -3],
    comment: "Boat (use GLB model)",
  },
  {
    keywords: ["bicycle", "bike"],
    nodeType: "ModelNode",
    defaultScale: 1.2,
    defaultPosition: [2, 0, 0],
    comment: "Bicycle (use GLB model)",
  },
  {
    keywords: ["motorcycle", "motorbike"],
    nodeType: "ModelNode",
    defaultScale: 1.5,
    defaultPosition: [2, 0, 0],
    comment: "Motorcycle (use GLB model)",
  },
  {
    keywords: ["truck"],
    nodeType: "ModelNode",
    defaultScale: 3.0,
    defaultPosition: [0, 0, -2],
    comment: "Truck (use GLB model)",
  },

  // More environment
  {
    keywords: ["flower", "rose"],
    nodeType: "ModelNode",
    defaultScale: 0.3,
    defaultPosition: [1, 0, 1],
    comment: "Flower (use GLB model)",
  },
  {
    keywords: ["rock", "stone", "boulder"],
    nodeType: "SphereNode",
    geometryType: "sphere",
    defaultScale: 0.8,
    defaultPosition: [1, 0.4, 1],
    color: "Color.Gray",
    comment: "Rock",
  },
  {
    keywords: ["mountain", "hill"],
    nodeType: "ModelNode",
    defaultScale: 10.0,
    defaultPosition: [0, 0, -10],
    comment: "Mountain (use GLB model)",
  },
  {
    keywords: ["fence"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 2.0,
    size: [2, 1, 0.05],
    defaultPosition: [3, 0.5, 0],
    color: "Color(0.55f, 0.35f, 0.17f)",
    comment: "Fence",
  },
  {
    keywords: ["bridge"],
    nodeType: "ModelNode",
    defaultScale: 5.0,
    defaultPosition: [0, 0, 0],
    comment: "Bridge (use GLB model)",
  },

  // More furniture / objects
  {
    keywords: ["lamp", "light fixture"],
    nodeType: "ModelNode",
    defaultScale: 0.5,
    defaultPosition: [1, 0.8, 0],
    comment: "Lamp (use GLB model)",
  },
  {
    keywords: ["tv", "television", "screen", "monitor"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.2,
    size: [1.2, 0.7, 0.05],
    defaultPosition: [0, 0.8, -2],
    color: "Color.Black",
    comment: "TV/Screen (flat cube)",
  },
  {
    keywords: ["door", "gate"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 2.0,
    size: [0.9, 2, 0.05],
    defaultPosition: [0, 1, -3],
    color: "Color(0.55f, 0.35f, 0.17f)",
    comment: "Door",
  },
  {
    keywords: ["window"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 1.0,
    size: [1, 1, 0.05],
    defaultPosition: [2, 1.5, -3],
    color: "Color(0.7f, 0.85f, 1f)",
    comment: "Window",
  },
  {
    keywords: ["stairs", "staircase"],
    nodeType: "ModelNode",
    defaultScale: 2.0,
    defaultPosition: [3, 0, 0],
    comment: "Stairs (use GLB model)",
  },
  {
    keywords: ["book", "books"],
    nodeType: "CubeNode",
    geometryType: "cube",
    defaultScale: 0.2,
    defaultPosition: [0, 0.5, 0],
    color: "Color(0.6f, 0.1f, 0.1f)",
    comment: "Book",
  },
  {
    keywords: ["bottle", "vase"],
    nodeType: "CylinderNode",
    geometryType: "cylinder",
    defaultScale: 0.2,
    defaultPosition: [0, 0.3, 0],
    color: "Color(0.2f, 0.6f, 0.3f)",
    comment: "Bottle/Vase",
  },
  {
    keywords: ["trophy", "cup"],
    nodeType: "ModelNode",
    defaultScale: 0.3,
    defaultPosition: [0, 0.5, 0],
    comment: "Trophy (use GLB model)",
  },

  // Food
  {
    keywords: ["pizza"],
    nodeType: "CylinderNode",
    geometryType: "cylinder",
    defaultScale: 0.3,
    defaultPosition: [0, 0.5, 0],
    color: "Color(0.9f, 0.7f, 0.2f)",
    comment: "Pizza (flat cylinder)",
  },
  {
    keywords: ["cake"],
    nodeType: "CylinderNode",
    geometryType: "cylinder",
    defaultScale: 0.3,
    defaultPosition: [0, 0.5, 0],
    color: "Color(1f, 0.85f, 0.7f)",
    comment: "Cake (cylinder)",
  },
  {
    keywords: ["apple", "fruit"],
    nodeType: "SphereNode",
    geometryType: "sphere",
    defaultScale: 0.08,
    defaultPosition: [0, 0.5, 0],
    color: "Color.Red",
    comment: "Apple/Fruit",
  },
];

// ── Text keywords ───────────────────────────────────────────────────────────
const TEXT_KEYWORDS = ["label", "text", "sign", "title", "name", "caption", "annotation"];
const LIGHT_KEYWORDS = ["sun", "sunlight", "daylight", "bright", "lit", "sunny", "well-lit"];
const INDOOR_KEYWORDS = ["room", "indoor", "inside", "interior"];
const OUTDOOR_KEYWORDS = ["outdoor", "outside", "garden", "park", "street"];
const AR_KEYWORDS = [
  "ar",
  "arcore",
  "augmented",
  "real world",
  "real room",
  "camera feed",
  "phone camera",
  "place in room",
  "place on",
];
const DARK_KEYWORDS = ["night", "dark", "dim", "mood", "candlelight"];
const ANIMATED_KEYWORDS = ["animated", "spinning", "rotating", "orbiting", "moving", "bouncing"];

/** Whole words only: "ar" is not in "car", nor "text" in "texture". */
function mentions(text: string, keywords: string[]): boolean {
  return keywords.some((keyword) => new RegExp(`\\b${keyword}s?\\b`).test(text));
}

/** The colors a description can ask for, as Compose writes them. */
const COLORS: Record<string, string> = {
  red: "Color.Red",
  green: "Color.Green",
  blue: "Color.Blue",
  yellow: "Color.Yellow",
  cyan: "Color.Cyan",
  magenta: "Color.Magenta",
  black: "Color.Black",
  white: "Color.White",
  gray: "Color.Gray",
  grey: "Color.Gray",
  orange: "Color(1f, 0.5f, 0f)",
  pink: "Color(1f, 0.41f, 0.71f)",
  purple: "Color(0.5f, 0f, 0.5f)",
  brown: "Color(0.55f, 0.35f, 0.17f)",
  gold: "Color(1f, 0.84f, 0f)",
  silver: "Color(0.75f, 0.75f, 0.75f)",
  turquoise: "Color(0.25f, 0.88f, 0.82f)",
};
const COLOR = Object.keys(COLORS).join("|");

/**
 * What can stand between the number and the object: "three blue spinning cubes". Any single word
 * does, but not the unit of "a 2 m cube". Several do only when none can name another object.
 */
const DESCRIPTION = `(?:${COLOR}|dark|light|bright|small|big|large|tiny|huge|little|shiny|metallic|wooden|\\w+ing|animated)`;
const ADJECTIVE = `(?:${DESCRIPTION},?\\s+){0,4}(?:(?!(?:[cm]?m|met(?:er|re)s?|x|of|and)\\b)\\w+\\s+)?`;

/** The color in "blue spinning cubes" or in "the cubes are blue", or undefined. */
function askedColor(text: string, keyword: string): string | undefined {
  const before = `\\b(${COLOR})\\s+(?:${DESCRIPTION},?\\s+){0,3}${keyword}(?:e?s)?\\b`;
  const after = `\\b${keyword}(?:e?s)?\\s+(?:(?:that|which)\\s+)?(?:is|are|in|painted|colou?red)\\s+(${COLOR})\\b`;
  const color = text.match(new RegExp(before))?.[1] ?? text.match(new RegExp(after))?.[1];
  return color && COLORS[color];
}

function parseDescription(description: string): {
  objects: { mapping: ObjectMapping; count: number; position?: [number, number, number] }[];
  isAR: boolean;
  isIndoor: boolean;
  isOutdoor: boolean;
  needsSky: boolean;
  isDark: boolean;
  hasText: boolean;
  isAnimated: boolean;
  hasCustomLight: boolean;
  scaleToUnits: number | undefined;
} {
  const lower = description.toLowerCase();
  const isAR = mentions(lower, AR_KEYWORDS);
  const objects: { mapping: ObjectMapping; count: number }[] = [];
  const requestedScale =
    lower.match(/\bscaletounits\s*=\s*(\d*\.?\d+)f?\b(?!\.\d)/) ??
    lower.match(/\bfit\s+(?:it\s+)?(?:into|within)\s+(\d*\.?\d+)\s*(?:m|meters?|metres?)\b/);
  const scaleToUnits = Number(requestedScale?.[1]);

  // Parse quantity + object patterns
  for (const mapping of OBJECT_MAPPINGS) {
    for (const keyword of mapping.keywords) {
      // In AR these words describe the placement surface. "plane" also aliases "airplane".
      if (isAR && (mapping.geometryType === "plane" || keyword === "plane")) continue;
      // Match "two chairs", "3 tables", "three red cubes", "a chair", "boxes"
      const countPatterns = [
        new RegExp(`(\\d+)\\s+${ADJECTIVE}${keyword}(?:e?s)?\\b`, "i"),
        new RegExp(
          `\\b(one|two|three|four|five|six|seven|eight|nine|ten)\\s+${ADJECTIVE}${keyword}(?:e?s)?\\b`,
          "i"
        ),
        new RegExp(`(a|an)\\s+${keyword}\\b`, "i"),
        new RegExp(`\\b${keyword}e?s\\b`, "i"), // plural without number = 2
        new RegExp(`\\b${keyword}\\b`, "i"), // singular without article = 1
      ];

      for (const pat of countPatterns) {
        const match = lower.match(pat);
        if (match) {
          let count = 1;
          if (match[1]) {
            const numWords: Record<string, number> = {
              one: 1,
              two: 2,
              three: 3,
              four: 4,
              five: 5,
              six: 6,
              seven: 7,
              eight: 8,
              nine: 9,
              ten: 10,
              a: 1,
              an: 1,
            };
            count = numWords[match[1].toLowerCase()] || parseInt(match[1]) || 1;
          }
          if (pat.source.includes("s\\b") && !match[1]) count = 2; // plural default
          const color = askedColor(lower, keyword);
          objects.push({ mapping: color ? { ...mapping, color } : mapping, count });
          break;
        }
      }
    }
  }

  // Deduplicate
  const seen = new Set<string>();
  const unique = objects.filter((o) => {
    const key = o.mapping.keywords[0];
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });

  return {
    objects: unique,
    isAR,
    isIndoor: mentions(lower, INDOOR_KEYWORDS),
    isOutdoor: mentions(lower, OUTDOOR_KEYWORDS),
    needsSky: mentions(lower, [...OUTDOOR_KEYWORDS, "sky"]),
    isDark: mentions(lower, DARK_KEYWORDS),
    hasText: mentions(lower, TEXT_KEYWORDS),
    isAnimated: mentions(lower, ANIMATED_KEYWORDS),
    hasCustomLight: mentions(lower, LIGHT_KEYWORDS),
    scaleToUnits: Number.isFinite(scaleToUnits) && scaleToUnits > 0 ? scaleToUnits : undefined,
  };
}

function spreadPositions(
  count: number,
  basePos: [number, number, number],
  spacing: number
): [number, number, number][] {
  if (count === 1) return [basePos];
  const positions: [number, number, number][] = [];
  const halfSpan = ((count - 1) * spacing) / 2;
  for (let i = 0; i < count; i++) {
    positions.push([basePos[0] + i * spacing - halfSpan, basePos[1], basePos[2]]);
  }
  return positions;
}

/** Small shapes stand side by side, on the table or desk when there is one, else on the ground. */
function standsInRow(mapping: ObjectMapping): boolean {
  return !!mapping.geometryType && !mapping.size && mapping.defaultScale <= 0.5;
}

/** Generate a material variable name from a color expression */
function colorToVarName(color: string): string {
  return (
    color
      .replace("Color.", "")
      .replace(/Color\(.*\)/, "custom")
      .replace(/[^a-zA-Z0-9]/g, "")
      .toLowerCase() + "Mat"
  );
}

export function generateScene(description: string): GeneratedScene {
  const parsed = parseDescription(description);
  const elements: SceneElement[] = [];
  const notes: string[] = [];
  const dependencies: string[] = [];
  let hasModel = false;
  let hasGeometry = false;

  const table = parsed.objects.find(({ mapping }) => /^(table|desk)$/.test(mapping.keywords[0]));
  const support = table ? table.mapping.defaultPosition[1] + table.mapping.size![1] / 2 : 0;
  const rowCount = parsed.objects
    .filter(({ mapping }) => standsInRow(mapping))
    .reduce((total, { count }) => total + count, 0);
  let rowIndex = 0;

  // Generate elements for each parsed object
  for (const obj of parsed.objects) {
    const positions = spreadPositions(obj.count, obj.mapping.defaultPosition, 1.5);
    for (let i = 0; i < obj.count; i++) {
      const pos: [number, number, number] = standsInRow(obj.mapping)
        ? [(rowIndex++ - (rowCount - 1) / 2) * 0.6, support + obj.mapping.defaultScale / 2, 0]
        : positions[i];
      if (obj.mapping.nodeType === "ModelNode") {
        hasModel = true;
        elements.push({
          type: "model",
          nodeType: "ModelNode",
          properties: {
            modelPath: `models/${obj.mapping.keywords[0]}.glb`,
            ...(parsed.scaleToUnits === undefined
              ? {}
              : { scaleToUnits: String(parsed.scaleToUnits) }),
            position: `Position(${pos[0].toFixed(1)}f, ${pos[1].toFixed(1)}f, ${pos[2].toFixed(1)}f)`,
          },
          comment: obj.mapping.comment,
        });
      } else {
        hasGeometry = true;
        const color = obj.mapping.color || "Color.Gray";
        elements.push({
          type: "geometry",
          nodeType: obj.mapping.nodeType,
          properties: {
            size: String(obj.mapping.defaultScale),
            ...(obj.mapping.size ? { sizes: obj.mapping.size.map((v) => `${v}f`).join(", ") } : {}),
            color,
            geometryType: obj.mapping.geometryType || "cube",
            position: `Position(${pos.map((v) => `${Number(v.toFixed(3))}f`).join(", ")})`,
          },
          comment: obj.mapping.comment,
        });
      }
      // element added
    }
  }

  // Add text node if description mentions text/labels
  if (parsed.hasText) {
    elements.push({
      type: "text",
      nodeType: "TextNode",
      properties: {
        text: "Label",
        position: "Position(0f, 1.5f, 0f)",
      },
      comment: "3D text label",
    });
  }

  // AR uses ARCore light estimation unless the description asks for custom lighting. In 3D the
  // sun is `mainLightNode`: Filament lights a scene with one directional light.
  if (parsed.isAR && (parsed.hasCustomLight || parsed.isOutdoor) && !parsed.isDark) {
    elements.push({
      type: "light",
      nodeType: "LightNode",
      properties: {
        type: "LightManager.Type.SUN",
        intensity: "30_000f",
        castShadows: "true",
      },
      comment: parsed.isOutdoor ? "Sunlight" : "Main directional light",
    });
  } else if (parsed.isDark) {
    elements.push({
      type: "light",
      nodeType: "LightNode",
      properties: {
        type: "LightManager.Type.POINT",
        intensity: "50_000f",
        position: "Position(0f, 2f, 0f)",
        castShadows: "false",
        falloff: "10.0f",
      },
      comment: "Dim ambient light",
    });
  }

  // Add ground plane if not already present
  const hasGround = elements.some(
    (e) => e.nodeType === "PlaneNode" || (e.comment && e.comment.toLowerCase().includes("ground"))
  );
  if (!hasGround && !parsed.isAR) {
    hasGeometry = true;
    elements.push({
      type: "geometry",
      nodeType: "PlaneNode",
      properties: {
        size: "10.0",
        color: "Color.DarkGray",
        geometryType: "plane",
        position: "Position(0f, 0f, 0f)",
      },
      comment: "Ground plane",
    });
  }

  // Build the code
  const isAR = parsed.isAR;
  dependencies.push(
    isAR
      ? `io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}`
      : `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`
  );

  // Build model instance declarations
  const modelElements = elements.filter((e) => e.type === "model");
  const autoPlaceModel = isAR && modelElements.length === 1 && !hasGeometry && !parsed.hasText;
  // One ModelInstance per ModelNode: two nodes on one instance move the same entities.
  const instances = new Map<SceneElement, string>();
  for (const e of modelElements) {
    const path = e.properties.modelPath;
    const name = path.replace(/^models\/|\.glb$/g, "").replace(/[^a-zA-Z0-9]/g, "");
    const copies = modelElements.filter((other) => other.properties.modelPath === path);
    const number = copies.length > 1 ? String(copies.indexOf(e) + 1) : "";
    instances.set(e, `${name}${number}Instance`);
  }

  // Collect unique material colors for geometry nodes
  const uniqueColors = new Map<string, string>();
  const geometryElements = elements.filter((e) => e.type === "geometry");
  for (const e of geometryElements) {
    const color = e.properties.color || "Color.Gray";
    if (!uniqueColors.has(color)) {
      // Two custom colors need two names.
      const name = colorToVarName(color);
      const taken = [...uniqueColors.values()].filter((each) => each.startsWith(name)).length;
      uniqueColors.set(color, taken ? `${name}${taken + 1}` : name);
    }
  }

  // Generate Kotlin code
  const lines: string[] = [];
  lines.push("@Composable");
  lines.push(`fun GeneratedScene() {`);
  lines.push("    val engine = rememberEngine()");

  if (hasModel) {
    lines.push("    val modelLoader = rememberModelLoader(engine)");
  }
  if (hasGeometry) {
    lines.push("    val materialLoader = rememberMaterialLoader(engine)");
  }
  lines.push("");

  // Model instance declarations
  for (const [element, varName] of instances) {
    lines.push(
      `    val ${varName} = rememberModelInstance(modelLoader, "${element.properties.modelPath}")`
    );
  }
  if (instances.size > 0) lines.push("");

  // Animation state if needed
  const spins =
    parsed.isAnimated &&
    geometryElements.some((e) => e.nodeType !== "PlaneNode" && !e.properties.sizes);
  if (spins) {
    lines.push("    var rotationAngle by remember { mutableFloatStateOf(0f) }");
    lines.push("    LaunchedEffect(Unit) {");
    lines.push("        while (true) {");
    lines.push("            withFrameNanos { _ -> rotationAngle += 0.5f }");
    lines.push("        }");
    lines.push("    }");
    lines.push("");
  }

  // SceneView or automatic AR placement
  if (isAR) {
    const assetReady = [...instances.values()].map((name) => `${name} != null`).join(" && ");
    lines.push("    val placementState = rememberAutoPlacementState()");
    lines.push("");
    lines.push("    AutoPlacementScene(");
    lines.push(`        assetReady = ${assetReady || "true"},`);
    lines.push("        modifier = Modifier.fillMaxSize(),");
    lines.push("        state = placementState,");
    lines.push("        engine = engine,");
    if (hasModel) lines.push("        modelLoader = modelLoader,");
    if (hasGeometry) lines.push("        materialLoader = materialLoader,");
    lines.push("    ) { placement ->");
    if (!autoPlaceModel) lines.push("        AutoPlacementNode(placement, placementState) {");
  } else {
    lines.push("    SceneView(");
    lines.push("        modifier = Modifier.fillMaxSize(),");
    lines.push("        engine = engine,");
    if (hasModel) lines.push("        modelLoader = modelLoader,");
    lines.push("        cameraManipulator = rememberCameraManipulator(),");
    // SceneView brings its own key light and environment. An HDR file that the project does not
    // have would close the app when the scene opens.
    if (parsed.isDark) {
      lines.push("        mainLightNode = null, // the dim light below replaces the default sun");
    } else if (parsed.isOutdoor || parsed.hasCustomLight) {
      lines.push("        mainLightNode = rememberMainLightNode(engine) { intensity = 30_000f },");
    }
    lines.push("    ) {");
  }

  const indent = isAR && !autoPlaceModel ? "            " : "        ";

  // Declare material instances for geometry nodes
  if (hasGeometry) {
    for (const [color, varName] of uniqueColors) {
      const roughness = !isAR && color.includes("DarkGray") ? "0.9f" : "0.6f";
      lines.push(`${indent}val ${varName} = remember(materialLoader) {`);
      lines.push(
        `${indent}    materialLoader.createColorInstance(${color}, roughness = ${roughness})`
      );
      lines.push(`${indent}}`);
    }
    lines.push("");
  }

  // Generate nodes
  for (const elem of elements) {
    lines.push(`${indent}// ${elem.comment}`);

    switch (elem.type) {
      case "model": {
        const varName = instances.get(elem)!;
        const scaleToUnits = elem.properties.scaleToUnits;
        const scaleArgument = scaleToUnits ? `, scaleToUnits = ${scaleToUnits}f` : "";
        lines.push(`${indent}${varName}?.let { instance ->`);
        if (!scaleToUnits) {
          const limit = autoPlaceModel ? " Models over 10 m initially fit into 1 m." : "";
          lines.push(`${indent}    // Use the model's authored size in meters.${limit}`);
        }
        if (autoPlaceModel) {
          lines.push(
            `${indent}    AutoPlacementModel(placement, placementState, instance${scaleArgument})`
          );
          lines.push(`${indent}}`);
          break;
        }
        lines.push(`${indent}    ModelNode(`);
        lines.push(`${indent}        modelInstance = instance,`);
        if (scaleToUnits) lines.push(`${indent}        scaleToUnits = ${scaleToUnits}f,`);
        if (elem.properties.position !== "Position(0.0f, 0.0f, 0.0f)") {
          lines.push(`${indent}        position = ${elem.properties.position},`);
        }
        if (parsed.isAnimated) {
          lines.push(`${indent}        autoAnimate = true`);
        }
        lines.push(`${indent}    )`);
        lines.push(`${indent}}`);
        break;
      }
      case "geometry": {
        const nodeType = elem.nodeType;
        const matVar = uniqueColors.get(elem.properties.color || "Color.Gray") || "grayMat";
        const size = parseFloat(elem.properties.size);
        const transform: string[] = [];
        if (elem.properties.position !== "Position(0f, 0f, 0f)") {
          transform.push(`position = ${elem.properties.position}`);
        }
        // `sizes` marks furniture: the cubes on a desk spin, the desk does not.
        if (spins && nodeType !== "PlaneNode" && !elem.properties.sizes)
          transform.push("rotation = Rotation(y = rotationAngle)");
        const sized = (...shape: string[]) =>
          lines.push(
            `${indent}${nodeType}(`,
            [...shape, `materialInstance = ${matVar}`, ...transform]
              .map((argument) => `${indent}    ${argument}`)
              .join(",\n"),
            `${indent})`
          );

        if (nodeType === "PlaneNode") {
          // x and z: a quad in x and y stands upright, whatever its normal.
          sized(`size = Size(x = ${size.toFixed(1)}f, z = ${size.toFixed(1)}f)`);
        } else if (nodeType === "SphereNode") {
          sized(`radius = ${(size / 2).toFixed(2)}f`);
        } else if (nodeType === "CylinderNode") {
          sized(`radius = ${(size / 2).toFixed(2)}f`, `height = ${size.toFixed(1)}f`);
        } else {
          sized(`size = Size(${elem.properties.sizes ?? `${size.toFixed(1)}f`})`);
        }
        break;
      }
      case "text": {
        lines.push(`${indent}TextNode(`);
        lines.push(`${indent}    text = "${elem.properties.text}",`);
        lines.push(`${indent}    fontSize = 48f,`);
        lines.push(`${indent}    textColor = android.graphics.Color.WHITE,`);
        lines.push(`${indent}    backgroundColor = 0xCC000000.toInt(),`);
        lines.push(`${indent}    widthMeters = 0.6f,`);
        lines.push(`${indent}    heightMeters = 0.2f,`);
        lines.push(`${indent}    position = ${elem.properties.position}`);
        lines.push(`${indent})`);
        break;
      }
      case "light": {
        lines.push(`${indent}LightNode(`);
        lines.push(`${indent}    type = ${elem.properties.type},`);
        if (elem.properties.position) {
          lines.push(`${indent}    position = ${elem.properties.position},`);
        }
        lines.push(`${indent}    apply = {`);
        lines.push(`${indent}        intensity(${elem.properties.intensity})`);
        lines.push(`${indent}        castShadows(${elem.properties.castShadows})`);
        if (elem.properties.falloff) {
          lines.push(`${indent}        falloff(${elem.properties.falloff})`);
        }
        lines.push(`${indent}    }`);
        lines.push(`${indent})`);
        break;
      }
    }
    lines.push("");
  }

  // Close braces
  if (isAR && !autoPlaceModel) lines.push("        }");
  lines.push("    }");
  lines.push("}");

  // Notes
  if (hasModel) {
    notes.push(
      "This scene references GLB model files. You need to provide actual .glb files in `src/main/assets/models/`."
    );
    notes.push("Free 3D models: https://sketchfab.com/features/free-3d-models (download as GLB)");
  }
  const standIns = parsed.objects
    .filter(({ mapping }) => mapping.geometryType && !DRAWN_AS_THEY_ARE.has(mapping.keywords[0]))
    .map(({ mapping }) => mapping.keywords[0]);
  if (standIns.length) {
    const first = standIns[0];
    notes.push(
      `Drawn as a plain shape of its size, not as the object: ${standIns.join(", ")}. For the real one, \`search_models("${first}")\` gives a file, loaded with \`rememberModelInstance(modelLoader, url)\`.`
    );
  }
  if (isAR) {
    notes.push(
      'AR requires camera permission and ARCore. See `get_platform_setup("android", "ar")` for setup and `get_sample("ar-model-viewer")` for the single-model example.'
    );
  }
  if (parsed.objects.length === 0 && !parsed.hasText) {
    notes.push(
      "The description matches no known object, so the scene is empty. Try mentioning specific objects like 'table', 'chair', 'sphere', 'cube', etc."
    );
  }
  if (spins) {
    notes.push("The shapes spin on themselves: `rotationAngle` grows on each frame.");
  }
  if (parsed.isAnimated && hasModel) {
    notes.push("A model plays the animations of its GLB file, if it has any.");
  }

  return {
    code: [...kotlinImports(lines.join("\n")), ...lines].join("\n"),
    description,
    elements,
    isAR,
    dependencies,
    notes,
  };
}

export function formatGeneratedScene(result: GeneratedScene): string {
  const parts: string[] = [];

  parts.push(`## Generated Scene\n`);
  parts.push(`**Description:** "${result.description}"`);
  parts.push(`**Mode:** ${result.isAR ? "AR (AutoPlacementScene)" : "3D (SceneView)"}`);
  parts.push(`**Elements:** ${result.elements.length} nodes\n`);

  parts.push(`### Dependency\n`);
  parts.push("```kotlin");
  result.dependencies.forEach((d) => {
    parts.push(`implementation("${d}")`);
  });
  parts.push("```\n");

  parts.push(`### Code\n`);
  parts.push("```kotlin");
  parts.push(result.code);
  parts.push("```\n");

  if (result.notes.length > 0) {
    parts.push(`### Notes\n`);
    result.notes.forEach((n, i) => {
      parts.push(`${i + 1}. ${n}`);
    });
  }

  return parts.join("\n");
}

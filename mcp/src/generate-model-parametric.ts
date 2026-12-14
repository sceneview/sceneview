/**
 * Parametric mode of `generate_3d_model`: a deterministic GLB built from a
 * structured list of primitives. No provider, no API key, no network — the
 * same description always produces the same bytes.
 *
 * The model is an assembly of primitives (box, cylinder, cone, sphere,
 * torus), each with its own size, position, rotation and PBR colour. Parts
 * are combined by union-by-composition (one glTF node per part); there is no
 * boolean subtraction. This mirrors the approach of the TWS printable-parts
 * kernel: explicit closed surfaces, outward normals, sizes in real units.
 *
 * Every dimension is given in `units` (metres by default) and baked into the
 * vertex data in metres, glTF's unit, so the output is real-world scale.
 */

import { type GltfDocument, writeGlb } from "./glb.js";

// ─── Public types ───────────────────────────────────────────────────────────

export type ParametricShape = "box" | "cylinder" | "cone" | "sphere" | "torus";

export type LengthUnit = "m" | "cm" | "mm" | "in" | "ft";

/** Metres per unit. */
export const UNIT_TO_METERS: Record<LengthUnit, number> = {
  m: 1,
  cm: 0.01,
  mm: 0.001,
  in: 0.0254,
  ft: 0.3048,
};

export interface ParametricPart {
  shape: ParametricShape;
  name?: string;
  /** box: [width (x), height (y), depth (z)]. */
  size?: number[];
  /** cylinder / cone / sphere: radius. torus: ring radius (centre of the tube). */
  radius?: number;
  /** cylinder only: top radius (defaults to `radius`; 0 makes a cone). */
  radiusTop?: number;
  /** cylinder / cone: height along y. */
  height?: number;
  /** torus: tube radius. */
  tube?: number;
  /** Centre of the part, [x, y, z]. y is up. */
  position?: number[];
  /** Euler rotation in degrees, [x, y, z], applied in X→Y→Z order. */
  rotation?: number[];
  /** "#rrggbb" base colour. Default light grey. */
  color?: string;
  /** 0..1, default 0. */
  metallic?: number;
  /** 0..1, default 0.8. */
  roughness?: number;
}

export interface ParametricDescription {
  parts: ParametricPart[];
  /** Unit of every size and position in `parts`. Default "m". */
  units?: LengthUnit;
  /** Optional name of the root node. */
  name?: string;
}

export type ParametricResult =
  | { ok: true; glb: Uint8Array; partCount: number; triangleCount: number }
  | { ok: false; message: string };

// ─── Limits ─────────────────────────────────────────────────────────────────

export const MAX_PARTS = 64;
/** Largest accepted extent of a single dimension, in metres. */
const MAX_EXTENT_METERS = 1000;
const SEGMENTS = 32;
const SPHERE_RINGS = 16;
const TORUS_TUBE_SEGMENTS = 16;

const SHAPES = new Set<ParametricShape>(["box", "cylinder", "cone", "sphere", "torus"]);

// ─── Geometry ───────────────────────────────────────────────────────────────

interface Geometry {
  positions: number[];
  normals: number[];
  indices: number[];
}

function emptyGeometry(): Geometry {
  return { positions: [], normals: [], indices: [] };
}

function pushVertex(g: Geometry, p: number[], n: number[]): number {
  g.positions.push(p[0], p[1], p[2]);
  g.normals.push(n[0], n[1], n[2]);
  return g.positions.length / 3 - 1;
}

/** Axis-aligned box centred on the origin; flat-shaded (4 vertices per face). */
function boxGeometry(w: number, h: number, d: number): Geometry {
  const g = emptyGeometry();
  const x = w / 2;
  const y = h / 2;
  const z = d / 2;
  // Each face: normal, then 4 corners counter-clockwise seen from outside.
  const faces: [number[], number[][]][] = [
    [
      [1, 0, 0],
      [
        [x, -y, z],
        [x, -y, -z],
        [x, y, -z],
        [x, y, z],
      ],
    ],
    [
      [-1, 0, 0],
      [
        [-x, -y, -z],
        [-x, -y, z],
        [-x, y, z],
        [-x, y, -z],
      ],
    ],
    [
      [0, 1, 0],
      [
        [-x, y, z],
        [x, y, z],
        [x, y, -z],
        [-x, y, -z],
      ],
    ],
    [
      [0, -1, 0],
      [
        [-x, -y, -z],
        [x, -y, -z],
        [x, -y, z],
        [-x, -y, z],
      ],
    ],
    [
      [0, 0, 1],
      [
        [-x, -y, z],
        [x, -y, z],
        [x, y, z],
        [-x, y, z],
      ],
    ],
    [
      [0, 0, -1],
      [
        [x, -y, -z],
        [-x, -y, -z],
        [-x, y, -z],
        [x, y, -z],
      ],
    ],
  ];
  for (const [normal, corners] of faces) {
    const [a, b, c, e] = corners.map((p) => pushVertex(g, p, normal));
    g.indices.push(a, b, c, a, c, e);
  }
  return g;
}

/** Capped frustum along y, centred on the origin. `top = 0` gives a cone. */
function cylinderGeometry(bottom: number, top: number, h: number): Geometry {
  const g = emptyGeometry();
  const half = h / 2;
  const slope = (bottom - top) / h; // normal tilt for a frustum side
  const len = Math.hypot(1, slope);
  const side: number[] = [];
  for (let i = 0; i <= SEGMENTS; i++) {
    const a = (i / SEGMENTS) * Math.PI * 2;
    const cx = Math.cos(a);
    const sz = Math.sin(a);
    const n = [cx / len, slope / len, sz / len];
    side.push(pushVertex(g, [bottom * cx, -half, bottom * sz], n));
    side.push(pushVertex(g, [top * cx, half, top * sz], n));
  }
  for (let i = 0; i < SEGMENTS; i++) {
    const b0 = side[i * 2];
    const t0 = side[i * 2 + 1];
    const b1 = side[i * 2 + 2];
    const t1 = side[i * 2 + 3];
    g.indices.push(b0, t0, t1, b0, t1, b1);
  }
  const cap = (radius: number, y: number, up: boolean) => {
    if (radius <= 0) return;
    const n = [0, up ? 1 : -1, 0];
    const centre = pushVertex(g, [0, y, 0], n);
    const ring: number[] = [];
    for (let i = 0; i <= SEGMENTS; i++) {
      const a = (i / SEGMENTS) * Math.PI * 2;
      ring.push(pushVertex(g, [radius * Math.cos(a), y, radius * Math.sin(a)], n));
    }
    for (let i = 0; i < SEGMENTS; i++) {
      if (up) g.indices.push(centre, ring[i + 1], ring[i]);
      else g.indices.push(centre, ring[i], ring[i + 1]);
    }
  };
  cap(top, half, true);
  cap(bottom, -half, false);
  return g;
}

function sphereGeometry(r: number): Geometry {
  const g = emptyGeometry();
  for (let ring = 0; ring <= SPHERE_RINGS; ring++) {
    const phi = (ring / SPHERE_RINGS) * Math.PI; // 0 at the top
    for (let seg = 0; seg <= SEGMENTS; seg++) {
      const theta = (seg / SEGMENTS) * Math.PI * 2;
      const n = [Math.sin(phi) * Math.cos(theta), Math.cos(phi), Math.sin(phi) * Math.sin(theta)];
      pushVertex(g, [n[0] * r, n[1] * r, n[2] * r], n);
    }
  }
  const row = SEGMENTS + 1;
  for (let ring = 0; ring < SPHERE_RINGS; ring++) {
    for (let seg = 0; seg < SEGMENTS; seg++) {
      const a = ring * row + seg;
      const b = a + row;
      g.indices.push(a, a + 1, b + 1, a, b + 1, b);
    }
  }
  return g;
}

/** Torus lying in the xz plane (hole along y). */
function torusGeometry(ringRadius: number, tube: number): Geometry {
  const g = emptyGeometry();
  for (let i = 0; i <= SEGMENTS; i++) {
    const u = (i / SEGMENTS) * Math.PI * 2;
    for (let j = 0; j <= TORUS_TUBE_SEGMENTS; j++) {
      const v = (j / TORUS_TUBE_SEGMENTS) * Math.PI * 2;
      const n = [Math.cos(v) * Math.cos(u), Math.sin(v), Math.cos(v) * Math.sin(u)];
      const centre = [ringRadius * Math.cos(u), 0, ringRadius * Math.sin(u)];
      pushVertex(g, [centre[0] + tube * n[0], tube * n[1], centre[2] + tube * n[2]], n);
    }
  }
  const row = TORUS_TUBE_SEGMENTS + 1;
  for (let i = 0; i < SEGMENTS; i++) {
    for (let j = 0; j < TORUS_TUBE_SEGMENTS; j++) {
      const a = i * row + j;
      const b = a + row;
      g.indices.push(a, a + 1, b + 1, a, b + 1, b);
    }
  }
  return g;
}

// ─── Validation helpers ─────────────────────────────────────────────────────

function positive(value: unknown, label: string, scale: number): number | string {
  if (typeof value !== "number" || !Number.isFinite(value) || value <= 0) {
    return `${label} must be a positive number.`;
  }
  const meters = value * scale;
  if (meters > MAX_EXTENT_METERS) return `${label} exceeds ${MAX_EXTENT_METERS} m.`;
  return meters;
}

function vector3(value: unknown, label: string, fallback: number[]): number[] | string {
  if (value === undefined) return fallback;
  if (
    !Array.isArray(value) ||
    value.length !== 3 ||
    !value.every((v) => typeof v === "number" && Number.isFinite(v))
  ) {
    return `${label} must be an array of three finite numbers.`;
  }
  return value as number[];
}

function unit01(value: unknown, label: string, fallback: number): number | string {
  if (value === undefined) return fallback;
  if (typeof value !== "number" || !Number.isFinite(value) || value < 0 || value > 1) {
    return `${label} must be a number between 0 and 1.`;
  }
  return value;
}

function parseColor(value: unknown, label: string): number[] | string {
  if (value === undefined) return [0.8, 0.8, 0.8, 1];
  if (typeof value !== "string" || !/^#[0-9a-f]{6}$/i.test(value)) {
    return `${label} must be a "#rrggbb" hex colour.`;
  }
  // sRGB hex → linear, as glTF baseColorFactor is linear.
  const toLinear = (c: number) => {
    const s = c / 255;
    return s <= 0.04045 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  };
  const rgb = [1, 3, 5].map((i) => toLinear(Number.parseInt(value.slice(i, i + 2), 16)));
  return [...rgb.map((c) => Math.round(c * 10_000) / 10_000), 1];
}

/** Euler XYZ (degrees) → quaternion [x, y, z, w]. */
function eulerToQuaternion(deg: number[]): number[] {
  const [x, y, z] = deg.map((d) => (d * Math.PI) / 360); // half angles
  const cx = Math.cos(x);
  const sx = Math.sin(x);
  const cy = Math.cos(y);
  const sy = Math.sin(y);
  const cz = Math.cos(z);
  const sz = Math.sin(z);
  // q = qz * qy * qx (rotate around X first, then Y, then Z)
  return [
    sx * cy * cz - cx * sy * sz,
    cx * sy * cz + sx * cy * sz,
    cx * cy * sz - sx * sy * cz,
    cx * cy * cz + sx * sy * sz,
  ];
}

function round6(v: number): number {
  return Math.round(v * 1e6) / 1e6;
}

// ─── Builder ────────────────────────────────────────────────────────────────

/**
 * Validate a parametric description and build it into a GLB. Pure and
 * deterministic: no I/O, no randomness.
 */
export function buildParametricGlb(description: ParametricDescription): ParametricResult {
  const parts = description?.parts;
  if (!Array.isArray(parts) || parts.length === 0) {
    return { ok: false, message: "Parametric mode needs a non-empty `parts` array." };
  }
  if (parts.length > MAX_PARTS) {
    return { ok: false, message: `Too many parts (${parts.length}); the limit is ${MAX_PARTS}.` };
  }
  const units = description.units ?? "m";
  const scale = UNIT_TO_METERS[units as LengthUnit];
  if (scale === undefined) {
    return {
      ok: false,
      message: `Unknown \`units\` "${String(units)}". Use one of: ${Object.keys(UNIT_TO_METERS).join(", ")}.`,
    };
  }

  const json: GltfDocument = {
    asset: { version: "2.0", generator: "sceneview-mcp generate_3d_model (parametric)" },
    scene: 0,
    scenes: [{ nodes: [0] }],
    nodes: [{ name: description.name?.slice(0, 64) || "parametric_model", children: [] }],
    meshes: [],
    materials: [],
    accessors: [],
    bufferViews: [],
    buffers: [],
  };
  const chunks: Uint8Array[] = [];
  let byteLength = 0;
  let triangleCount = 0;

  const addView = (data: Uint8Array, target: number): number => {
    const views = json.bufferViews as Record<string, unknown>[];
    views.push({ buffer: 0, byteOffset: byteLength, byteLength: data.length, target });
    chunks.push(data);
    byteLength += data.length;
    const pad = (4 - (data.length % 4)) % 4;
    if (pad) {
      chunks.push(new Uint8Array(pad));
      byteLength += pad;
    }
    return views.length - 1;
  };

  for (let i = 0; i < parts.length; i++) {
    const part = parts[i];
    const label = `parts[${i}]`;
    if (!part || typeof part !== "object" || !SHAPES.has(part.shape)) {
      return {
        ok: false,
        message: `${label}.shape must be one of: ${[...SHAPES].join(", ")}.`,
      };
    }

    let geometry: Geometry;
    if (part.shape === "box") {
      if (!Array.isArray(part.size) || part.size.length !== 3) {
        return { ok: false, message: `${label}.size must be [width, height, depth] for a box.` };
      }
      const dims = part.size.map((v, axis) => positive(v, `${label}.size[${axis}]`, scale));
      const bad = dims.find((d) => typeof d === "string");
      if (bad) return { ok: false, message: bad as string };
      const [w, h, d] = dims as number[];
      geometry = boxGeometry(w, h, d);
    } else if (part.shape === "cylinder" || part.shape === "cone") {
      const r = positive(part.radius, `${label}.radius`, scale);
      if (typeof r === "string") return { ok: false, message: r };
      const h = positive(part.height, `${label}.height`, scale);
      if (typeof h === "string") return { ok: false, message: h };
      let top = part.shape === "cone" ? 0 : r;
      if (part.shape === "cylinder" && part.radiusTop !== undefined) {
        if (
          typeof part.radiusTop !== "number" ||
          !Number.isFinite(part.radiusTop) ||
          part.radiusTop < 0
        ) {
          return { ok: false, message: `${label}.radiusTop must be a number ≥ 0.` };
        }
        top = part.radiusTop * scale;
      }
      geometry = cylinderGeometry(r, top, h);
    } else if (part.shape === "sphere") {
      const r = positive(part.radius, `${label}.radius`, scale);
      if (typeof r === "string") return { ok: false, message: r };
      geometry = sphereGeometry(r);
    } else {
      const r = positive(part.radius, `${label}.radius`, scale);
      if (typeof r === "string") return { ok: false, message: r };
      const t = positive(part.tube, `${label}.tube`, scale);
      if (typeof t === "string") return { ok: false, message: t };
      geometry = torusGeometry(r, t);
    }

    const position = vector3(part.position, `${label}.position`, [0, 0, 0]);
    if (typeof position === "string") return { ok: false, message: position };
    const rotation = vector3(part.rotation, `${label}.rotation`, [0, 0, 0]);
    if (typeof rotation === "string") return { ok: false, message: rotation };
    const color = parseColor(part.color, `${label}.color`);
    if (typeof color === "string") return { ok: false, message: color };
    const metallic = unit01(part.metallic, `${label}.metallic`, 0);
    if (typeof metallic === "string") return { ok: false, message: metallic };
    const roughness = unit01(part.roughness, `${label}.roughness`, 0.8);
    if (typeof roughness === "string") return { ok: false, message: roughness };

    // Positions/normals/indices → buffer views + accessors.
    const pos = new Float32Array(geometry.positions);
    const nrm = new Float32Array(geometry.normals);
    const idx = new Uint16Array(geometry.indices);
    const min = [Infinity, Infinity, Infinity];
    const max = [-Infinity, -Infinity, -Infinity];
    for (let v = 0; v < pos.length; v += 3) {
      for (let axis = 0; axis < 3; axis++) {
        if (pos[v + axis] < min[axis]) min[axis] = pos[v + axis];
        if (pos[v + axis] > max[axis]) max[axis] = pos[v + axis];
      }
    }
    const accessors = json.accessors as Record<string, unknown>[];
    const posView = addView(new Uint8Array(pos.buffer), 34962);
    accessors.push({
      bufferView: posView,
      componentType: 5126,
      count: pos.length / 3,
      type: "VEC3",
      min,
      max,
    });
    const nrmView = addView(new Uint8Array(nrm.buffer), 34962);
    accessors.push({
      bufferView: nrmView,
      componentType: 5126,
      count: nrm.length / 3,
      type: "VEC3",
    });
    const idxView = addView(new Uint8Array(idx.buffer), 34963);
    accessors.push({ bufferView: idxView, componentType: 5123, count: idx.length, type: "SCALAR" });
    const base = accessors.length - 3;

    const materials = json.materials as Record<string, unknown>[];
    materials.push({
      name: `${part.shape}_${i}_material`,
      pbrMetallicRoughness: {
        baseColorFactor: color,
        metallicFactor: metallic,
        roughnessFactor: roughness,
      },
    });
    const meshes = json.meshes ?? [];
    meshes.push({
      name: `${part.shape}_${i}`,
      primitives: [
        {
          attributes: { POSITION: base, NORMAL: base + 1 },
          indices: base + 2,
          material: materials.length - 1,
          mode: 4,
        } as { attributes: Record<string, number> },
      ],
    });
    json.meshes = meshes;

    const nodes = json.nodes ?? [];
    const node: Record<string, unknown> = {
      name:
        typeof part.name === "string" && part.name ? part.name.slice(0, 64) : `${part.shape}_${i}`,
      mesh: meshes.length - 1,
    };
    if (position.some((v) => v !== 0)) node.translation = position.map((v) => round6(v * scale));
    if (rotation.some((v) => v !== 0)) node.rotation = eulerToQuaternion(rotation).map(round6);
    nodes.push(node);
    nodes[0].children?.push(nodes.length - 1);
    triangleCount += idx.length / 3;
  }

  const bin = new Uint8Array(byteLength);
  let offset = 0;
  for (const chunk of chunks) {
    bin.set(chunk, offset);
    offset += chunk.length;
  }
  (json.buffers as Record<string, unknown>[]).push({ byteLength });

  return { ok: true, glb: writeGlb(json, bin), partCount: parts.length, triangleCount };
}

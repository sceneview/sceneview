/**
 * Minimal, dependency-free GLB (binary glTF 2.0) helpers used by
 * `generate_3d_model`: write a GLB from a JSON document + binary buffer,
 * parse one back, measure its world-space bounding box, and rescale it
 * uniformly without touching the vertex data.
 *
 * Measurement reads only the `POSITION` accessor `min`/`max` that the glTF
 * spec makes mandatory, transformed by each node's TRS/matrix. It never
 * decodes vertex buffers, so it also works on quantized or Draco-compressed
 * meshes. Skins and morph targets are not evaluated (bind pose only).
 *
 * glTF's unit is the metre (spec §3.4), so every size reported here is in
 * metres.
 */

const GLB_MAGIC = 0x46546c67; // "glTF"
const CHUNK_JSON = 0x4e4f534a; // "JSON"
const CHUNK_BIN = 0x004e4942; // "BIN\0"

/** The subset of a glTF JSON document these helpers read or write. */
export interface GltfDocument {
  asset: { version: string; generator?: string };
  scene?: number;
  scenes?: { nodes?: number[]; name?: string }[];
  nodes?: GltfNode[];
  meshes?: { primitives: { attributes: Record<string, number> }[]; name?: string }[];
  accessors?: { min?: number[]; max?: number[]; type?: string }[];
  [key: string]: unknown;
}

export interface GltfNode {
  name?: string;
  mesh?: number;
  children?: number[];
  translation?: number[];
  rotation?: number[];
  scale?: number[];
  matrix?: number[];
  [key: string]: unknown;
}

export interface ParsedGlb {
  json: GltfDocument;
  /** The BIN chunk, when present. */
  bin: Uint8Array | null;
}

export interface Bounds {
  min: [number, number, number];
  max: [number, number, number];
}

/** Width (x), height (y), depth (z) of a bounding box, in metres. */
export interface Dimensions {
  width: number;
  height: number;
  depth: number;
}

export class GlbError extends Error {}

function pad4(length: number): number {
  return (4 - (length % 4)) % 4;
}

/** Serialize a glTF JSON document and an optional binary buffer as a GLB. */
export function writeGlb(json: GltfDocument, bin: Uint8Array | null): Uint8Array {
  const jsonBytes = new TextEncoder().encode(JSON.stringify(json));
  const jsonPad = pad4(jsonBytes.length);
  const binPad = bin ? pad4(bin.length) : 0;
  const jsonChunk = 8 + jsonBytes.length + jsonPad;
  const binChunk = bin ? 8 + bin.length + binPad : 0;
  const total = 12 + jsonChunk + binChunk;

  const out = new Uint8Array(total);
  const view = new DataView(out.buffer);
  view.setUint32(0, GLB_MAGIC, true);
  view.setUint32(4, 2, true);
  view.setUint32(8, total, true);

  view.setUint32(12, jsonBytes.length + jsonPad, true);
  view.setUint32(16, CHUNK_JSON, true);
  out.set(jsonBytes, 20);
  out.fill(0x20, 20 + jsonBytes.length, 20 + jsonBytes.length + jsonPad); // spaces

  if (bin) {
    const at = 12 + jsonChunk;
    view.setUint32(at, bin.length + binPad, true);
    view.setUint32(at + 4, CHUNK_BIN, true);
    out.set(bin, at + 8); // padding bytes are already zero
  }
  return out;
}

/** Parse a GLB container. Throws `GlbError` on anything that is not GLB 2.0. */
export function parseGlb(bytes: Uint8Array): ParsedGlb {
  if (bytes.length < 20) throw new GlbError("File is too small to be a GLB.");
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  if (view.getUint32(0, true) !== GLB_MAGIC) throw new GlbError("Not a GLB file (bad magic).");
  if (view.getUint32(4, true) !== 2) throw new GlbError("Only glTF 2.0 GLB files are supported.");
  const declared = view.getUint32(8, true);
  if (declared > bytes.length) throw new GlbError("GLB header length exceeds the file size.");

  let json: GltfDocument | null = null;
  let bin: Uint8Array | null = null;
  let offset = 12;
  while (offset + 8 <= declared) {
    const length = view.getUint32(offset, true);
    const type = view.getUint32(offset + 4, true);
    const start = offset + 8;
    if (start + length > declared) throw new GlbError("GLB chunk overruns the file.");
    const chunk = bytes.subarray(start, start + length);
    if (type === CHUNK_JSON && json === null) {
      try {
        json = JSON.parse(new TextDecoder("utf-8").decode(chunk)) as GltfDocument;
      } catch {
        throw new GlbError("GLB JSON chunk is not valid JSON.");
      }
    } else if (type === CHUNK_BIN && bin === null) {
      bin = chunk;
    }
    offset = start + length;
  }
  if (!json || typeof json !== "object" || !json.asset) {
    throw new GlbError("GLB has no glTF JSON chunk.");
  }
  return { json, bin };
}

// ─── Matrix math (column-major 4×4, as glTF stores it) ──────────────────────

type Mat4 = number[];

const IDENTITY: Mat4 = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];

function multiply(a: Mat4, b: Mat4): Mat4 {
  const out = new Array<number>(16).fill(0);
  for (let col = 0; col < 4; col++) {
    for (let row = 0; row < 4; row++) {
      let sum = 0;
      for (let k = 0; k < 4; k++) sum += a[k * 4 + row] * b[col * 4 + k];
      out[col * 4 + row] = sum;
    }
  }
  return out;
}

function localMatrix(node: GltfNode): Mat4 {
  if (Array.isArray(node.matrix) && node.matrix.length === 16) return node.matrix;
  const [tx, ty, tz] = node.translation ?? [0, 0, 0];
  const [qx, qy, qz, qw] = node.rotation ?? [0, 0, 0, 1];
  const [sx, sy, sz] = node.scale ?? [1, 1, 1];
  const xx = qx * qx;
  const yy = qy * qy;
  const zz = qz * qz;
  const xy = qx * qy;
  const xz = qx * qz;
  const yz = qy * qz;
  const wx = qw * qx;
  const wy = qw * qy;
  const wz = qw * qz;
  return [
    (1 - 2 * (yy + zz)) * sx,
    2 * (xy + wz) * sx,
    2 * (xz - wy) * sx,
    0,
    2 * (xy - wz) * sy,
    (1 - 2 * (xx + zz)) * sy,
    2 * (yz + wx) * sy,
    0,
    2 * (xz + wy) * sz,
    2 * (yz - wx) * sz,
    (1 - 2 * (xx + yy)) * sz,
    0,
    tx,
    ty,
    tz,
    1,
  ];
}

function transformPoint(m: Mat4, p: number[]): [number, number, number] {
  return [
    m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12],
    m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13],
    m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14],
  ];
}

/** Root node indices of the default scene (or every node that is no one's child). */
function sceneRoots(json: GltfDocument): number[] {
  const scenes = json.scenes ?? [];
  const sceneIndex = typeof json.scene === "number" ? json.scene : 0;
  const scene = scenes[sceneIndex];
  if (scene?.nodes) return scene.nodes;
  const nodes = json.nodes ?? [];
  const children = new Set(nodes.flatMap((n) => n.children ?? []));
  return nodes.map((_, i) => i).filter((i) => !children.has(i));
}

/**
 * World-space axis-aligned bounding box of the default scene, in metres.
 * Returns `null` when no mesh primitive carries `POSITION` min/max.
 */
export function measureGlb(json: GltfDocument): Bounds | null {
  const nodes = json.nodes ?? [];
  const meshes = json.meshes ?? [];
  const accessors = json.accessors ?? [];
  const min: [number, number, number] = [Infinity, Infinity, Infinity];
  const max: [number, number, number] = [-Infinity, -Infinity, -Infinity];
  let found = false;
  const visiting = new Set<number>();

  const visit = (index: number, parent: Mat4) => {
    const node = nodes[index];
    if (!node || visiting.has(index)) return; // malformed cycle guard
    visiting.add(index);
    const world = multiply(parent, localMatrix(node));
    const mesh = typeof node.mesh === "number" ? meshes[node.mesh] : undefined;
    for (const primitive of mesh?.primitives ?? []) {
      const accessor = accessors[primitive.attributes?.POSITION];
      const lo = accessor?.min;
      const hi = accessor?.max;
      if (!Array.isArray(lo) || !Array.isArray(hi) || lo.length < 3 || hi.length < 3) continue;
      for (let corner = 0; corner < 8; corner++) {
        const p = transformPoint(world, [
          corner & 1 ? hi[0] : lo[0],
          corner & 2 ? hi[1] : lo[1],
          corner & 4 ? hi[2] : lo[2],
        ]);
        for (let axis = 0; axis < 3; axis++) {
          if (p[axis] < min[axis]) min[axis] = p[axis];
          if (p[axis] > max[axis]) max[axis] = p[axis];
        }
        found = true;
      }
    }
    for (const child of node.children ?? []) visit(child, world);
    visiting.delete(index);
  };

  for (const root of sceneRoots(json)) visit(root, IDENTITY);
  return found ? { min, max } : null;
}

export function dimensionsOf(bounds: Bounds): Dimensions {
  return {
    width: bounds.max[0] - bounds.min[0],
    height: bounds.max[1] - bounds.min[1],
    depth: bounds.max[2] - bounds.min[2],
  };
}

/**
 * Uniformly rescale the default scene by `factor`, by parenting its root
 * nodes under one new node carrying `scale: [f, f, f]`. Vertex data is left
 * untouched, so this is safe for compressed or quantized meshes.
 * Returns a new document; the input is not mutated.
 */
export function scaleGlbDocument(json: GltfDocument, factor: number): GltfDocument {
  const copy = structuredClone(json);
  const nodes = copy.nodes ?? [];
  const roots = sceneRoots(copy);
  const wrapperIndex = nodes.length;
  nodes.push({ name: "sceneview_scale_root", scale: [factor, factor, factor], children: roots });
  copy.nodes = nodes;
  const scenes = copy.scenes && copy.scenes.length > 0 ? copy.scenes : [{}];
  const sceneIndex = typeof copy.scene === "number" ? copy.scene : 0;
  scenes[sceneIndex] = { ...scenes[sceneIndex], nodes: [wrapperIndex] };
  copy.scenes = scenes;
  copy.scene = sceneIndex;
  return copy;
}

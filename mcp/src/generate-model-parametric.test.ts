import { describe, expect, it } from "vitest";
import { buildParametricGlb } from "./generate-model-parametric.js";
import { dimensionsOf, measureGlb, parseGlb } from "./glb.js";

/** Bounding-box size of a GLB, in metres. */
function sizeOf(glb: Uint8Array) {
  const bounds = measureGlb(parseGlb(glb).json);
  if (!bounds) throw new Error("GLB has no measurable geometry");
  return dimensionsOf(bounds);
}

const DESK = {
  name: "desk",
  parts: [
    { shape: "box" as const, size: [1.2, 0.04, 0.6], position: [0, 0.73, 0], color: "#8b5a2b" },
    { shape: "cylinder" as const, radius: 0.02, height: 0.71, position: [-0.55, 0.355, -0.25] },
    { shape: "cylinder" as const, radius: 0.02, height: 0.71, position: [0.55, 0.355, -0.25] },
    { shape: "cylinder" as const, radius: 0.02, height: 0.71, position: [-0.55, 0.355, 0.25] },
    { shape: "cylinder" as const, radius: 0.02, height: 0.71, position: [0.55, 0.355, 0.25] },
  ],
};

function build(description: Parameters<typeof buildParametricGlb>[0]) {
  const result = buildParametricGlb(description);
  if (!result.ok) throw new Error(result.message);
  return result;
}

describe("buildParametricGlb — output is a valid GLB", () => {
  it("writes a GLB 2.0 container whose header length matches the bytes", () => {
    const { glb } = build(DESK);
    const view = new DataView(glb.buffer, glb.byteOffset, glb.byteLength);
    expect(view.getUint32(0, true)).toBe(0x46546c67); // "glTF"
    expect(view.getUint32(4, true)).toBe(2);
    expect(view.getUint32(8, true)).toBe(glb.length);
    expect(glb.length % 4).toBe(0);
  });

  it("has a consistent glTF document: every accessor fits its buffer view, every view fits the buffer", () => {
    const { glb } = build(DESK);
    const { json, bin } = parseGlb(glb);
    expect(json.asset.version).toBe("2.0");
    expect(bin).not.toBeNull();
    const buffers = json.buffers as { byteLength: number }[];
    const views = json.bufferViews as { byteOffset: number; byteLength: number }[];
    const accessors = json.accessors as {
      bufferView: number;
      componentType: number;
      count: number;
      type: string;
    }[];
    expect(buffers[0].byteLength).toBeLessThanOrEqual(bin?.length ?? 0);
    for (const v of views) {
      expect(v.byteOffset % 4).toBe(0);
      expect(v.byteOffset + v.byteLength).toBeLessThanOrEqual(buffers[0].byteLength);
    }
    const width = { SCALAR: 1, VEC3: 3 } as Record<string, number>;
    const bytesPer = { 5123: 2, 5126: 4 } as Record<number, number>;
    for (const acc of accessors) {
      const needed = acc.count * width[acc.type] * bytesPer[acc.componentType];
      expect(needed).toBeLessThanOrEqual(views[acc.bufferView].byteLength);
    }
    // Every index references an existing vertex.
    const meshes = json.meshes ?? [];
    expect(meshes).toHaveLength(5);
    for (const mesh of meshes) {
      const prim = mesh.primitives[0] as unknown as {
        attributes: { POSITION: number };
        indices: number;
      };
      const vertexCount = accessors[prim.attributes.POSITION].count;
      const idxAcc = accessors[prim.indices];
      const view = views[idxAcc.bufferView];
      const indices = new Uint16Array(
        (bin as Uint8Array).slice(view.byteOffset, view.byteOffset + view.byteLength).buffer
      );
      expect(Math.max(...indices)).toBeLessThan(vertexCount);
    }
  });

  it("is deterministic: the same description gives the same bytes", () => {
    expect(build(DESK).glb).toEqual(build(DESK).glb);
  });

  it("bakes real-world metres: the desk measures 1.2 × 0.75 × 0.6 m", () => {
    const d = sizeOf(build(DESK).glb);
    expect(d.width).toBeCloseTo(1.2, 5);
    expect(d.height).toBeCloseTo(0.75, 5);
    expect(d.depth).toBeCloseTo(0.6, 5);
  });

  it("converts `units` to metres", () => {
    const cm = build({ units: "cm", parts: [{ shape: "box", size: [50, 20, 10] }] });
    const d = sizeOf(cm.glb);
    expect(d.width).toBeCloseTo(0.5, 6);
    expect(d.height).toBeCloseTo(0.2, 6);
  });

  it("applies rotation: a box rotated 90° about z swaps width and height", () => {
    const r = build({ parts: [{ shape: "box", size: [2, 1, 1], rotation: [0, 0, 90] }] });
    const d = sizeOf(r.glb);
    expect(d.width).toBeCloseTo(1, 5);
    expect(d.height).toBeCloseTo(2, 5);
  });

  it("builds every shape", () => {
    const r = build({
      parts: [
        { shape: "box", size: [1, 1, 1] },
        { shape: "cylinder", radius: 0.5, radiusTop: 0.25, height: 1 },
        { shape: "cone", radius: 0.5, height: 1 },
        { shape: "sphere", radius: 0.5 },
        { shape: "torus", radius: 0.5, tube: 0.1 },
      ],
    });
    expect(r.partCount).toBe(5);
    expect(r.triangleCount).toBeGreaterThan(0);
  });
});

describe("buildParametricGlb — input validation", () => {
  it.each([
    [{ parts: [] }, /non-empty/],
    [{ parts: [{ shape: "pyramid" }] }, /shape must be one of/],
    [{ parts: [{ shape: "box", size: [1, 1] }] }, /size must be/],
    [{ parts: [{ shape: "box", size: [1, -1, 1] }] }, /positive/],
    [{ parts: [{ shape: "sphere", radius: 5000 }] }, /exceeds 1000 m/],
    [{ parts: [{ shape: "box", size: [1, 1, 1], color: "red" }] }, /#rrggbb/],
    [{ parts: [{ shape: "box", size: [1, 1, 1], position: [0, 0] }] }, /three finite numbers/],
    [{ units: "furlong", parts: [{ shape: "sphere", radius: 1 }] }, /Unknown `units`/],
    [{ parts: Array.from({ length: 65 }, () => ({ shape: "sphere", radius: 1 })) }, /limit is 64/],
  ])("refuses %j", (description, message) => {
    const r = buildParametricGlb(description as never);
    expect(r.ok).toBe(false);
    if (!r.ok) expect(r.message).toMatch(message);
  });
});

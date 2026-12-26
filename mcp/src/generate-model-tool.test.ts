import { existsSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import * as path from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { normalizeGlbScale, parseTargetSize } from "./generate-model-output.js";
import { buildParametricGlb } from "./generate-model-parametric.js";
import { runGenerate3dModel } from "./generate-model-tool.js";
import { dimensionsOf, measureGlb, parseGlb } from "./glb.js";
import { dispatchTool } from "./tools/handler.js";

/** Bounding-box size of a GLB, in metres. */
function sizeOf(glb: Uint8Array) {
  const bounds = measureGlb(parseGlb(glb).json);
  if (!bounds) throw new Error("GLB has no measurable geometry");
  return dimensionsOf(bounds);
}

const CUBE = { parts: [{ shape: "box", size: [1, 2, 0.5] }] };

function cubeGlb(): Uint8Array {
  const r = buildParametricGlb(CUBE as never);
  if (!r.ok) throw new Error(r.message);
  return r.glb;
}

let dir: string;
let savedTripo: string | undefined;
let savedRunware: string | undefined;
let savedMeshy: string | undefined;

beforeEach(() => {
  dir = mkdtempSync(path.join(tmpdir(), "sv-gen-"));
  savedTripo = process.env.TRIPO_API_KEY;
  savedRunware = process.env.RUNWARE_API_KEY;
  savedMeshy = process.env.MESHY_API_KEY;
  delete process.env.TRIPO_API_KEY;
  delete process.env.RUNWARE_API_KEY;
  delete process.env.MESHY_API_KEY;
});

afterEach(() => {
  rmSync(dir, { recursive: true, force: true });
  if (savedTripo !== undefined) process.env.TRIPO_API_KEY = savedTripo;
  if (savedRunware !== undefined) process.env.RUNWARE_API_KEY = savedRunware;
  if (savedMeshy !== undefined) process.env.MESHY_API_KEY = savedMeshy;
  vi.unstubAllGlobals();
});

describe("scale normalisation", () => {
  it("reports metres and leaves the bytes untouched without a target", () => {
    const glb = cubeGlb();
    const r = normalizeGlbScale(glb, null);
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(r.glb).toBe(glb);
    expect(r.scale.units).toBe("meters");
    expect(r.scale.scaleFactor).toBe(1);
    expect(r.scale.dimensions).toEqual({ width: 1, height: 2, depth: 0.5 });
  });

  it("scales uniformly so heightMeters matches, and the result re-measures to it", () => {
    const r = normalizeGlbScale(cubeGlb(), { key: "heightMeters", meters: 0.5 });
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(r.scale.scaleFactor).toBeCloseTo(0.25, 6);
    expect(r.scale.dimensions.height).toBeCloseTo(0.5, 6);
    expect(r.scale.dimensions.width).toBeCloseTo(0.25, 6);
    // The written GLB itself carries the new scale.
    const d = sizeOf(r.glb);
    expect(d.height).toBeCloseTo(0.5, 6);
    expect(d.depth).toBeCloseTo(0.125, 6);
  });

  it("maxDimensionMeters targets the largest side", () => {
    const r = normalizeGlbScale(cubeGlb(), { key: "maxDimensionMeters", meters: 4 });
    expect(r.ok && r.scale.dimensions.height).toBeCloseTo(4, 6);
  });

  it("refuses a file that is not a GLB", () => {
    const r = normalizeGlbScale(new TextEncoder().encode("not a model at all"), null);
    expect(r.ok).toBe(false);
  });

  it("validates targetSize", () => {
    expect(parseTargetSize(undefined)).toBeNull();
    expect(parseTargetSize({ heightMeters: 1 })).toEqual({ key: "heightMeters", meters: 1 });
    expect(parseTargetSize({ heightMeters: 1, widthMeters: 2 })).toHaveProperty("error");
    expect(parseTargetSize({ heightMeters: -1 })).toHaveProperty("error");
    expect(parseTargetSize({ lengthFeet: 3 })).toHaveProperty("error");
  });
});

describe("generate_3d_model — parametric mode through the tool", () => {
  it("needs no API key and returns the GLB inline with its size in metres", async () => {
    const r = await runGenerate3dModel({ ...CUBE, targetSize: { heightMeters: 1 } });
    expect(r.isError).toBeUndefined();
    expect(r.content[0].text).toContain("parametric");
    expect(r.content[0].text).toContain("metres");
    const sc = r.structuredContent as Record<string, unknown>;
    expect(sc.units).toBe("meters");
    const glb = new Uint8Array(Buffer.from(sc.glbBase64 as string, "base64"));
    const d = sizeOf(glb);
    expect(d.height).toBeCloseTo(1, 6);
  });

  it("is selected by `parts` alone and refuses a prompt alongside it", async () => {
    const r = await runGenerate3dModel({ ...CUBE, prompt: "a cube" });
    expect(r.isError).toBe(true);
    expect(r.content[0].text).toMatch(/Parametric mode builds from `parts` only/);
  });

  it("writes to save_to_path, then refuses to overwrite unless asked", async () => {
    const target = path.join(dir, "cube.glb");
    const first = await runGenerate3dModel({ ...CUBE, save_to_path: target });
    expect(first.isError).toBeUndefined();
    expect(readFileSync(target).subarray(0, 4).toString("latin1")).toBe("glTF");
    expect((first.structuredContent as Record<string, unknown>).glbBase64).toBeUndefined();

    const again = await runGenerate3dModel({ ...CUBE, save_to_path: target });
    expect(again.isError).toBe(true);
    expect(again.content[0].text).toMatch(/already exists/);

    const forced = await runGenerate3dModel({ ...CUBE, save_to_path: target, overwrite: true });
    expect(forced.isError).toBeUndefined();
  });
});

describe("generate_3d_model — save_to_path refusals", () => {
  it.each([
    ["a relative path", () => "models/out.glb", /absolute path/],
    ["a non-.glb extension", () => path.join(dir, "out.obj"), /must end in `.glb`/],
    ["a `..` segment", () => `${dir}/../out.glb`, /`\.\.` segments/],
    ["a missing directory", () => path.join(dir, "nope", "out.glb"), /does not exist/],
    ["an empty string", () => "   ", /non-empty string/],
  ])("refuses %s", async (_label, makePath, message) => {
    const r = await runGenerate3dModel({ ...CUBE, save_to_path: makePath() });
    expect(r.isError).toBe(true);
    expect(r.content[0].text).toMatch(message);
  });

  it("refuses an existing directory and a symlink", async () => {
    const asDir = path.join(dir, "folder.glb");
    const { mkdirSync } = await import("node:fs");
    mkdirSync(asDir);
    const r1 = await runGenerate3dModel({ ...CUBE, save_to_path: asDir, overwrite: true });
    expect(r1.content[0].text).toMatch(/not a regular file/);

    const real = path.join(dir, "real.glb");
    writeFileSync(real, "x");
    const link = path.join(dir, "link.glb");
    symlinkSync(real, link);
    const r2 = await runGenerate3dModel({ ...CUBE, save_to_path: link, overwrite: true });
    expect(r2.content[0].text).toMatch(/symbolic link/);
    expect(readFileSync(real, "utf8")).toBe("x");
  });

  it.each([
    ["the remote surface", { extras: { surface: "remote" } }],
    ["an authenticated user", { userId: "user_1" }],
    ["an API key", { apiKeyId: "key_1" }],
  ])("is refused for %s, before anything is generated", async (_, ctx) => {
    const r = await runGenerate3dModel({ ...CUBE, save_to_path: path.join(dir, "out.glb") }, ctx);
    expect(r.isError).toBe(true);
    expect(r.content[0].text).toMatch(/only available in the local package/);
  });

  it("validates the path before calling a provider (no credits spent on a bad path)", async () => {
    process.env.TRIPO_API_KEY = "tsk_test";
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const r = await runGenerate3dModel({ prompt: "a chair", save_to_path: "relative.glb" });
    expect(r.isError).toBe(true);
    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe("generate_3d_model — provider output is downloaded, scaled and saved", () => {
  it("rescales a Tripo GLB to targetSize and saves it", async () => {
    process.env.TRIPO_API_KEY = "tsk_test";
    const providerGlb = cubeGlb(); // 1 × 2 × 0.5 "units", like an unscaled provider mesh
    const json = (body: unknown) =>
      ({ ok: true, status: 200, statusText: "OK", json: async () => body }) as Response;
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json({ code: 0, data: { task_id: "t1" } }))
      .mockResolvedValueOnce(
        json({
          code: 0,
          data: {
            task_id: "t1",
            status: "success",
            output: { pbr_model: "https://cdn.example/t1.glb" },
          },
        })
      )
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        headers: new Headers({ "content-length": String(providerGlb.length) }),
        arrayBuffer: async () => providerGlb.slice().buffer,
      } as unknown as Response);
    vi.stubGlobal("fetch", fetchMock);

    const target = path.join(dir, "chair.glb");
    const r = await runGenerate3dModel({
      prompt: "a chair",
      targetSize: { heightMeters: 0.9 },
      save_to_path: target,
    });
    expect(r.isError).toBeUndefined();
    expect(fetchMock).toHaveBeenCalledTimes(3);
    const saved = new Uint8Array(readFileSync(target));
    const d = sizeOf(saved);
    expect(d.height).toBeCloseTo(0.9, 6);
    const sc = r.structuredContent as Record<string, unknown>;
    expect(sc.savedPath).toBe(target);
    expect(sc.scaleFactor).toBeCloseTo(0.45, 6);
    expect(r.content[0].text).toContain("Scale factor applied");
  });

  it("still hands out the model URL when the download is cut halfway", async () => {
    process.env.TRIPO_API_KEY = "tsk_test";
    const json = (body: unknown) =>
      ({ ok: true, status: 200, statusText: "OK", json: async () => body }) as Response;
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(json({ code: 0, data: { task_id: "t1" } }))
        .mockResolvedValueOnce(
          json({
            code: 0,
            data: {
              task_id: "t1",
              status: "success",
              output: { pbr_model: "https://cdn.example/t1.glb" },
            },
          })
        )
        // Headers arrive, then the connection drops: what a timeout during the body looks like.
        .mockResolvedValueOnce({
          ok: true,
          status: 200,
          headers: new Headers(),
          arrayBuffer: async () => {
            throw new TypeError("terminated");
          },
        } as unknown as Response)
    );

    const target = path.join(dir, "chair.glb");
    const r = await runGenerate3dModel({ prompt: "a chair", save_to_path: target });
    expect(r.isError).toBe(true);
    expect(r.content[0].text).toContain("https://cdn.example/t1.glb");
    expect(r.content[0].text).toContain("interrupted (terminated)");
    expect(existsSync(target)).toBe(false);
  });
});

describe("dispatch wiring", () => {
  it("routes parametric calls through dispatchTool with the disclaimer", async () => {
    const r = await dispatchTool("generate_3d_model", CUBE);
    expect(r.isError).toBeUndefined();
    expect(r.content[0].text).toContain("Generated code suggestion");
    expect(r.structuredContent).toHaveProperty("glbBase64");
  });
});

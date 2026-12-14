import { mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import * as path from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { normalizeGlbScale, parseTargetSize } from "./generate-model-output.js";
import { buildParametricGlb } from "./generate-model-parametric.js";
import { runGenerate3dModel } from "./generate-model-tool.js";
import { dimensionsOf, measureGlb, parseGlb } from "./glb.js";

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
beforeEach(() => {
  dir = mkdtempSync(path.join(tmpdir(), "sv-gen-"));
  vi.stubEnv("XDG_CONFIG_HOME", dir);
  vi.stubEnv("TRIPO_API_KEY", "");
  vi.stubEnv("RUNWARE_API_KEY", "");
  vi.stubEnv("SCENEVIEW_FREE_GENERATION", "1");
  vi.stubEnv("MESHY_API_KEY", "");
  vi.stubEnv("SCENEVIEW_FREE_GENERATION_ENDPOINT", "");
});

afterEach(() => {
  rmSync(dir, { recursive: true, force: true });
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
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

  it("is refused on the remote surface, before anything is generated", async () => {
    const r = await runGenerate3dModel(
      { ...CUBE, save_to_path: path.join(dir, "out.glb") },
      { extras: { surface: "remote" } }
    );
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
      .mockResolvedValueOnce(new Response(providerGlb.slice().buffer));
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
});

describe("recovering AI requests through the MCP tool", () => {
  it.each([
    {},
    { provider: "tripo" },
    { provider: "trellis" },
    { provider: "free" },
    { jobId: "mf-0000000000000-00000000-0000-4000-8000-000000000000" },
  ])("rejects hosted AI calls with both host keys configured (%j)", async (args) => {
    vi.stubEnv("TRIPO_API_KEY", "test-tripo");
    vi.stubEnv("RUNWARE_API_KEY", "test-runware");
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    for (const ctx of [
      { extras: { surface: "remote" } },
      { extras: { surface: "remote-stdio" } },
      { userId: "user" },
      { apiKeyId: "id" },
    ]) {
      const r = await runGenerate3dModel({ prompt: "a chair", ...args }, ctx);
      expect(r.isError).toBe(true);
      expect(r.content[0].text).toContain("only available in the local package");
    }
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("returns the paid model URL and jobId on a body failure, and saves on retry without another POST", async () => {
    vi.stubEnv("TRIPO_API_KEY", "test-tripo");
    const modelUrl = "https://files.example/chair.glb";
    const ready = () =>
      Response.json({ code: 0, data: { status: "success", output: { model: modelUrl } } });
    const http = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ code: 0, data: { task_id: "paid-chair" } }))
      .mockResolvedValueOnce(ready())
      .mockResolvedValueOnce(
        new Response(
          new ReadableStream({
            pull(controller) {
              controller.error(new Error("interrupted body"));
            },
          })
        )
      )
      .mockResolvedValueOnce(ready())
      .mockResolvedValueOnce(new Response(cubeGlb().slice().buffer));
    vi.stubGlobal("fetch", http);
    const save_to_path = path.join(dir, "model.glb");
    const first = await runGenerate3dModel({ prompt: "a chair", save_to_path });
    expect(first.isError).toBe(true);
    expect(first.structuredContent).toMatchObject({
      modelUrl,
      taskId: "paid-chair",
      jobId: expect.any(String),
    });
    expect(first.content[0].text).toContain(modelUrl);
    const recovered = await runGenerate3dModel({
      jobId: first.structuredContent?.jobId,
      save_to_path,
    });
    expect(recovered.isError).toBeUndefined();
    expect(readFileSync(save_to_path)).toEqual(Buffer.from(cubeGlb()));
    expect(http.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
  });

  it("recovers the same free job from the original input even after keys or output options change", async () => {
    const http = vi.fn<typeof fetch>(async (_url, init) =>
      Response.json(
        {
          ok: true,
          jobId: new Headers(init?.headers).get("Idempotency-Key"),
          expiresAt: new Date(Date.now() + 7 * 86400_000).toISOString(),
          pollAfterMs: 60_000,
        },
        { status: 202 }
      )
    );
    vi.stubGlobal("fetch", http);
    const first = await runGenerate3dModel({ prompt: "a chair" });
    expect(first.structuredContent).toMatchObject({
      status: "pending",
      mode: "free",
      jobId: expect.any(String),
    });
    expect(first.content[0].text).toContain("60 seconds");
    vi.stubEnv("TRIPO_API_KEY", "test-tripo");
    const retry = await runGenerate3dModel({ prompt: "a chair", targetSize: { heightMeters: 1 } });
    const explicit = await runGenerate3dModel({
      provider: "free",
      prompt: "  a chair ",
      quality: "hd",
    });
    for (const result of [retry, explicit]) {
      expect(result.structuredContent?.jobId).toBe(first.structuredContent?.jobId);
    }
    expect(http).toHaveBeenCalledTimes(1);
  });

  it.each(["lost submission", "terminal failure", "delivered", "unrecoverable pending"])(
    "explains how to order another model after %s",
    async (scenario) => {
      vi.stubEnv("TRIPO_API_KEY", "test-tripo");
      vi.stubEnv("RUNWARE_API_KEY", "test-runware");
      const provider = scenario === "unrecoverable pending" ? "trellis" : "tripo";
      const http = vi.fn<typeof fetch>();
      if (scenario === "lost submission") http.mockRejectedValue(new Error("lost"));
      else if (provider === "trellis")
        http.mockResolvedValue(Response.json({ errors: [{ code: "taskNotFound" }] }));
      else {
        http
          .mockResolvedValueOnce(Response.json({ code: 0, data: { task_id: "task" } }))
          .mockImplementation(async () =>
            Response.json({
              code: 0,
              data:
                scenario === "delivered"
                  ? { status: "success", output: { model: "https://cdn.example/model.glb" } }
                  : { status: "failed" },
            })
          );
      }
      vi.stubGlobal("fetch", http);
      const args = { provider, prompt: "a chair" };
      await runGenerate3dModel(args);
      const again = await runGenerate3dModel(args);
      expect(again.content[0].text).toContain("original input");
      expect(again.content[0].text).toContain("new requestId");
      expect(again.content[0].text).toContain("another charge on your provider account");
    }
  );

  it("explains free result expiry without spending another allowance", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    try {
      const now = Date.now();
      const expiresAt = new Date(now + 7 * 86_400_000).toISOString();
      const modelUrl =
        "https://ar.sceneview.dev/v4/mcp/generate/d80fd952-4618-4d7d-98ca-8fd7f568b91b.glb";
      const http = vi
        .fn<typeof fetch>()
        .mockImplementationOnce(async (_, init) =>
          Response.json(
            {
              ok: true,
              jobId: new Headers(init?.headers).get("Idempotency-Key"),
              expiresAt,
              pollAfterMs: 1,
            },
            { status: 202 }
          )
        )
        .mockResolvedValueOnce(
          Response.json({
            ok: true,
            status: "succeeded",
            expiresAt,
            modelUrl,
            viewInArUrl: `https://ar.sceneview.dev/open?url=${encodeURIComponent(modelUrl)}&utm_source=sceneview_mcp`,
          })
        );
      vi.stubGlobal("fetch", http);
      const input = { provider: "free", prompt: "a chair" };
      await runGenerate3dModel(input);
      vi.setSystemTime(now + 10);
      expect((await runGenerate3dModel(input)).structuredContent?.status).toBe("succeeded");
      vi.setSystemTime(Date.parse(expiresAt));
      const result = await runGenerate3dModel(input);
      expect(result.content[0].text).toMatch(/expired.*new requestId.*free allowance.*maintainer/s);
      expect(http).toHaveBeenCalledTimes(2);
    } finally {
      vi.useRealTimers();
    }
  });

  it("keeps explicit orders idempotent and refuses changed input for an existing requestId", async () => {
    vi.stubEnv("TRIPO_API_KEY", "test-tripo");
    const http = vi.fn<typeof fetch>(async (_url, init) =>
      Response.json(
        init?.method === "POST"
          ? { code: 0, data: { task_id: "paid" } }
          : { code: 0, data: { status: "running" } }
      )
    );
    vi.stubGlobal("fetch", http);
    const first = await runGenerate3dModel({ prompt: "a chair", requestId: "order-one" });
    const retry = await runGenerate3dModel({
      provider: "tripo",
      prompt: "a chair",
      requestId: "order-one",
    });
    expect(retry.structuredContent?.jobId).toBe(first.structuredContent?.jobId);
    const conflict = await runGenerate3dModel({ prompt: "a lamp", requestId: "order-one" });
    expect(conflict.isError).toBe(true);
    expect(conflict.content[0].text).toContain("another generation input");
    const other = await runGenerate3dModel({ prompt: "a chair", requestId: "order-two" });
    expect(other.structuredContent?.jobId).not.toBe(first.structuredContent?.jobId);
    expect(http.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(2);
  });

  it("refuses a legacy endpoint override before sending input or an existing job credential", async () => {
    const http = vi.fn<typeof fetch>().mockRejectedValue(new Error("Lost admission response"));
    vi.stubGlobal("fetch", http);
    const first = await runGenerate3dModel({ provider: "free", prompt: "a chair" });
    expect(first.structuredContent?.jobId).toBeDefined();
    vi.stubEnv("SCENEVIEW_FREE_GENERATION_ENDPOINT", "https://custom.example/generate");
    for (const args of [
      { provider: "free", prompt: "a lamp" },
      { jobId: first.structuredContent?.jobId },
    ]) {
      const result = await runGenerate3dModel(args);
      expect(result.isError).toBe(true);
      expect(result.content[0].text).toContain("SCENEVIEW_FREE_GENERATION_ENDPOINT");
    }
    expect(http).toHaveBeenCalledTimes(1);
  });

  it("fails before any request if local recovery storage is unavailable", async () => {
    const file = path.join(dir, "config-file");
    writeFileSync(file, "");
    vi.stubEnv("XDG_CONFIG_HOME", file);
    const http = vi.fn();
    vi.stubGlobal("fetch", http);
    expect((await runGenerate3dModel({ prompt: "a chair", provider: "free" })).isError).toBe(true);
    expect(http).not.toHaveBeenCalled();
  });
});

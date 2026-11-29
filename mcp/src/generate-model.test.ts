import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { buildTaskBody, formatGenerateResult, resumePaidJob } from "./generate-model.js";
import { loadGenerationJob, openGenerationJob } from "./generation-jobs.js";

const TASKS = "https://api.tripo3d.ai/v2/openapi/task";
const id = "task-123";
const url = "https://cdn.example/model.glb";
const submit = () => Response.json({ code: 0, data: { task_id: id } });
const status = (data: object) => Response.json({ code: 0, data: { task_id: id, ...data } });
const success = (model = url) =>
  status({
    status: "success",
    consumed_credit: 40,
    output: {
      pbr_model: model,
      model: "https://cdn.example/low.glb",
      rendered_image: "https://cdn.example/render.jpg",
    },
  });
let dir: string;
beforeEach(() => {
  dir = mkdtempSync(join(tmpdir(), "tripo-job-"));
  vi.stubEnv("XDG_CONFIG_HOME", dir);
  vi.stubEnv("TRIPO_API_KEY", "example-key");
  vi.stubEnv("MESHY_API_KEY", "");
  vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("Unexpected network request")));
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  rmSync(dir, { recursive: true, force: true });
});
function job() {
  return openGenerationJob(
    { provider: "tripo", prompt: "a chair", quality: "fast" },
    () => "tripo",
    "1"
  );
}

describe("Tripo generation", () => {
  it("saves the task ID after the POST and reads the original task after restart", async () => {
    const calls = vi
      .mocked(fetch)
      .mockResolvedValueOnce(submit())
      .mockResolvedValueOnce(status({ status: "running", progress: 42 }))
      .mockResolvedValueOnce(success());
    const first = job();
    expect(await resumePaidJob(first)).toMatchObject({
      code: "pending",
      message: expect.stringContaining("42%"),
    });
    const result = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(result).toMatchObject({
      ok: true,
      model: {
        taskId: id,
        modelUrl: url,
        quality: "fast",
        modelVersion: "P1-20260311",
        creditsConsumed: 40,
        provider: "tripo",
      },
    });
    expect(calls.mock.calls.map(([u]) => u)).toEqual([TASKS, `${TASKS}/${id}`, `${TASKS}/${id}`]);
    const init = calls.mock.calls[0][1];
    expect(init).toMatchObject({
      method: "POST",
      headers: { Authorization: "Bearer example-key" },
      redirect: "error",
      signal: expect.any(AbortSignal),
    });
    expect(JSON.parse(String(init?.body))).toEqual({
      model_version: "P1-20260311",
      texture: true,
      pbr: true,
      type: "text_to_model",
      prompt: "a chair",
    });
    expect(formatGenerateResult(result)).toContain("expires ~5 minutes");
  });

  it("submits one request when another MCP process resumes before the POST returns", async () => {
    let accept!: (res: Response) => void;
    const calls = vi
      .mocked(fetch)
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            accept = resolve;
          })
      )
      .mockResolvedValueOnce(success());
    const first = job();
    const inFlight = resumePaidJob(first);
    const other = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(other).toMatchObject({ ok: false, message: expect.stringContaining("credit history") });
    expect(calls).toHaveBeenCalledTimes(1);
    accept(submit());
    expect(await inFlight).toMatchObject({ ok: true });
    expect(calls).toHaveBeenCalledTimes(2);
  });

  it.each([
    ["network loss", () => Promise.reject(new Error("connection closed")), "network"],
    ["interrupted JSON", () => Promise.resolve(new Response("{")), "bad_response"],
    ["missing ID", () => Promise.resolve(Response.json({ code: 0, data: {} })), "bad_response"],
    ["declined envelope", () => Promise.resolve(Response.json({ code: 2999 })), "bad_response"],
    ["unauthorized", () => Promise.resolve(new Response(null, { status: 401 })), "unauthorized"],
    ["forbidden", () => Promise.resolve(new Response(null, { status: 403 })), "unauthorized"],
    ["rate limit", () => Promise.resolve(new Response(null, { status: 429 })), "rate_limited"],
    [
      "server interruption",
      () => Promise.resolve(new Response(null, { status: 502 })),
      "bad_response",
    ],
  ] as const)("explains recovery after %s and never resubmits", async (_name, reply, code) => {
    const calls = vi.mocked(fetch).mockImplementationOnce(reply);
    const first = job();
    expect(await resumePaidJob(first)).toMatchObject({
      ok: false,
      code,
      message: expect.stringContaining("credit history"),
    });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      ok: false,
      message: expect.stringContaining("/<task_id>"),
    });
    expect(calls).toHaveBeenCalledTimes(1);
  });

  it.each([
    [401, { code: 1001, message: "Unauthorized" }],
    [403, { message: "Forbidden" }],
    [200, { code: 2010 }],
    [402, { code: 2010, message: "insufficient credits" }],
    [429, { message: "Too many requests" }],
    [422, { code: 1003, message: "Invalid input" }],
  ])("releases a readable refusal at HTTP %s and elects one retry", async (http, body) => {
    const first = job();
    const calls = vi
      .mocked(fetch)
      .mockResolvedValueOnce(Response.json(body, { status: http as number }))
      .mockResolvedValueOnce(submit())
      .mockResolvedValueOnce(success());
    expect(formatGenerateResult(await resumePaidJob(first))).toContain("Nothing was charged");
    vi.stubEnv("TRIPO_API_KEY", "corrected");
    const results = await Promise.all([
      resumePaidJob(job()),
      resumePaidJob(loadGenerationJob(first.jobId)),
    ]);
    expect(results.some((r) => r.ok)).toBe(true);
    expect(calls.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(2);
  });

  it.each([
    [401, { code: 0, message: "Unauthorized" }],
    [400, { code: 1003, message: "Invalid input", data: { consumed_credit: 3 } }],
    [429, []],
    [503, { code: 2010 }],
    [200, { code: 2010, message: "Task accepted" }],
  ])("retains an ambiguous HTTP %s response", async (http, body) => {
    vi.mocked(fetch).mockResolvedValueOnce(Response.json(body, { status: http as number }));
    const first = job();
    for (let n = 0; n < 2; n++)
      expect(formatGenerateResult(await resumePaidJob(first))).toMatch(/may already have consumed/);
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it.each(["failed", "banned", "expired", "cancelled", "unknown"])(
    "reports terminal status %s with actual consumed credits",
    async (name) => {
      vi.mocked(fetch)
        .mockResolvedValueOnce(submit())
        .mockResolvedValueOnce(status({ status: name, consumed_credit: 3 }));
      const r = await resumePaidJob(job());
      expect(r).toMatchObject({
        code: "task_failed",
        message: expect.stringContaining("3 credits"),
      });
      expect(formatGenerateResult(r)).toContain(id);
      expect(formatGenerateResult(r)).toContain(name);
    }
  );

  it.each([
    ["unreadable body", () => new Response("{"), "pending"],
    ["temporary outage", () => new Response(null, { status: 503 }), "pending"],
    ["authorization failure", () => new Response(null, { status: 403 }), "unauthorized"],
    ["absent GLB", () => status({ status: "success" }), "bad_response"],
    [
      "foreign task",
      () => status({ task_id: "different", status: "success", output: { model: url } }),
      "bad_response",
    ],
  ])("recovers by GET after %s at status read", async (_name, reply, code) => {
    const first = job();
    const calls = vi
      .mocked(fetch)
      .mockResolvedValueOnce(submit())
      .mockResolvedValueOnce((reply as () => Response)())
      .mockResolvedValueOnce(status({ status: "success", output: { model: url } }));
    expect(await resumePaidJob(first)).toMatchObject({
      code,
      message: expect.stringContaining(id),
    });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      model: { modelUrl: url, creditsConsumed: null },
    });
    expect(calls.mock.calls.filter(([, o]) => o?.method === "POST")).toHaveLength(1);
  });

  it("refreshes a signed GLB and returns its saved link if a later read fails", async () => {
    const first = job();
    vi.mocked(fetch)
      .mockResolvedValueOnce(submit())
      .mockResolvedValueOnce(success())
      .mockResolvedValueOnce(success(`${url}?renewed`))
      .mockRejectedValueOnce(new Error("offline"));
    await resumePaidJob(first);
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      model: { modelUrl: `${url}?renewed` },
    });
    const result = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(result).toMatchObject({
      model: { modelUrl: `${url}?renewed`, retrievalNote: expect.stringContaining("Last saved") },
    });
  });

  it("recovers a task ID that came back alongside an HTTP error", async () => {
    const calls = vi
      .mocked(fetch)
      .mockResolvedValueOnce(Response.json({ data: { task_id: id } }, { status: 500 }))
      .mockResolvedValueOnce(success());
    expect(await resumePaidJob(job())).toMatchObject({
      ok: true,
      model: { taskId: id, modelUrl: url },
    });
    expect(calls.mock.calls[1][0]).toBe(`${TASKS}/${id}`);
  });

  it("returns setup instructions for the pinned provider if its key is missing", async () => {
    vi.stubEnv("TRIPO_API_KEY", " ");
    vi.stubEnv("RUNWARE_API_KEY", "different-provider");
    const result = await resumePaidJob(job());
    expect(result).toMatchObject({
      code: "missing_key",
      message: expect.stringContaining("TRIPO_API_KEY"),
    });
    expect(formatGenerateResult(result)).toContain("platform.tripo3d.ai/api-keys");
    expect(fetch).not.toHaveBeenCalled();
  });
});

describe("Tripo request body", () => {
  it.each([
    ["png", "png"],
    ["webp", "webp"],
    ["jpeg", "jpeg"],
    ["jpg", "jpg"],
    ["bin", "jpg"],
  ])("sets the source-image type hint for %s", (suffix, type) => {
    const imageUrl = `https://example.com/image.${suffix}?size=full`;
    expect(buildTaskBody({ imageUrl, quality: "hd" })).toEqual({
      type: "image_to_model",
      file: { type, url: imageUrl },
      texture: true,
      pbr: true,
      model_version: "v3.1-20260211",
      quad: true,
      geometry_quality: "detailed",
      texture_quality: "detailed",
    });
  });
});

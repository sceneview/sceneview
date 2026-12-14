import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import * as path from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  formatGenerateResult,
  type GenerateModelError,
  type GenerateModelSuccess,
  generateModel,
} from "./generate-model.js";
import {
  buildMeshyImageBody,
  buildMeshyTextBody,
  generateWithMeshy,
  MESHY_API_BASE,
  MESHY_IMAGE_TO_3D_PATH,
  MESHY_TASKS_PATH,
  MESHY_TEXT_TO_3D_PATH,
  meshyHttpError,
} from "./generate-model-meshy.js";
import { buildParametricGlb } from "./generate-model-parametric.js";
import { runGenerate3dModel } from "./generate-model-tool.js";

function res(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return {
    ok: status >= 200 && status < 300,
    status,
    statusText: "",
    headers: new Headers(headers),
    json: async () => body,
  } as unknown as Response;
}

const TEXT_URL = `${MESHY_API_BASE}${MESHY_TEXT_TO_3D_PATH}`;
const IMAGE_URL = `${MESHY_API_BASE}${MESHY_IMAGE_TO_3D_PATH}`;
const TASKS_URL = `${MESHY_API_BASE}${MESHY_TASKS_PATH}`;
const GLB_URL = "https://assets.meshy.ai/tasks/task-1/output/model.glb?Expires=1";
const THUMB_URL = "https://assets.meshy.ai/tasks/task-1/output/preview.png?Expires=1";

/** A v2 create response: the task object, still PENDING. */
function created(id: string, extra: Record<string, unknown> = {}) {
  return { id, type: "image-to-3d", status: "PENDING", progress: 0, output: null, ...extra };
}

/** A v2 task that finished with a GLB. */
function succeeded(id: string, credits = 15) {
  return {
    id,
    status: "SUCCEEDED",
    progress: 100,
    consumed_credits: credits,
    task_error: null,
    output: { model_urls: { glb: GLB_URL }, thumbnail_url: THUMB_URL },
  };
}

/** A v2 request error body. */
function apiError(code: string, message: string, type = "invalid_input") {
  return { type, code, message, doc_url: null };
}

function init(call: unknown[]): RequestInit {
  return (call[1] ?? {}) as RequestInit;
}

function bodyOf(call: unknown[]): Record<string, unknown> {
  return JSON.parse(init(call).body as string);
}

const KEYS = ["TRIPO_API_KEY", "RUNWARE_API_KEY", "MESHY_API_KEY"] as const;
let saved: Record<string, string | undefined> = {};
beforeEach(() => {
  saved = {};
  for (const k of KEYS) {
    saved[k] = process.env[k];
    delete process.env[k];
  }
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  vi.useRealTimers();
  for (const k of KEYS) {
    if (saved[k] === undefined) delete process.env[k];
    else process.env[k] = saved[k];
  }
});

describe("Meshy task bodies", () => {
  it("text→3D is one textured call, without the retired preview/refine mode", () => {
    expect(buildMeshyTextBody("a chair", "fast")).toEqual({
      prompt: "a chair",
      ai_model: "meshy-6-lite",
      should_texture: true,
      texture_model: "meshy-6-lite",
      enable_pbr: true,
      target_formats: ["glb"],
    });
    expect(buildMeshyTextBody("a chair", "fast")).not.toHaveProperty("mode");
    expect(buildMeshyTextBody("a chair", "hd")).toMatchObject({
      ai_model: "meshy-7.1",
      texture_model: "meshy-7",
    });
  });

  it("image→3D sends the texture model Meshy now requires", () => {
    expect(buildMeshyImageBody("https://x/c.png", "hd")).toEqual({
      image_url: "https://x/c.png",
      ai_model: "meshy-7.1",
      should_texture: true,
      texture_model: "meshy-7",
      enable_pbr: true,
      target_formats: ["glb"],
    });
    expect(buildMeshyImageBody("https://x/c.png", "fast").texture_model).toBe("meshy-6-lite");
  });
});

describe("generateWithMeshy", () => {
  it("text→3D: one create, then reads the task on the Tasks route", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("task-1", { type: "text-to-3d", result: "task-1" }), 202))
      .mockResolvedValueOnce(res({ id: "task-1", status: "IN_PROGRESS", progress: 40 }))
      .mockResolvedValueOnce(res(succeeded("task-1")));
    vi.stubGlobal("fetch", fetchMock);

    const result = await generateWithMeshy({
      apiKey: "msy_k",
      prompt: "a red vintage armchair",
      quality: "fast",
      pollIntervalMs: 0,
    });

    expect(result.ok).toBe(true);
    const m = (result as GenerateModelSuccess).model;
    expect(m).toMatchObject({
      taskId: "task-1",
      modelUrl: GLB_URL,
      previewImageUrl: THUMB_URL,
      provider: "meshy",
      mode: "text",
      modelVersion: "meshy-6-lite",
      creditsConsumed: 15,
      costUsd: null,
    });
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(fetchMock.mock.calls[0][0]).toBe(TEXT_URL);
    expect(init(fetchMock.mock.calls[0]).method).toBe("POST");
    expect((init(fetchMock.mock.calls[0]).headers as Record<string, string>).Authorization).toBe(
      "Bearer msy_k"
    );
    expect(bodyOf(fetchMock.mock.calls[0])).toMatchObject({
      prompt: "a red vintage armchair",
      should_texture: true,
      texture_model: "meshy-6-lite",
    });
    expect(fetchMock.mock.calls[1][0]).toBe(`${TASKS_URL}/task-1`);
    expect(init(fetchMock.mock.calls[1]).method).toBe("GET");
    expect(fetchMock.mock.calls[2][0]).toBe(`${TASKS_URL}/task-1`);
  });

  it("image→3D: one task on the v2 image endpoint, read on the Tasks route", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202))
      .mockResolvedValueOnce(res(succeeded("img-1", 30)));
    vi.stubGlobal("fetch", fetchMock);

    const result = await generateWithMeshy({
      apiKey: "k",
      imageUrl: "https://example.com/chair.png",
      quality: "hd",
      pollIntervalMs: 0,
    });

    const m = (result as GenerateModelSuccess).model;
    expect(m.mode).toBe("image");
    expect(m.taskId).toBe("img-1");
    expect(m.modelVersion).toBe("meshy-7.1");
    expect(m.creditsConsumed).toBe(30);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls[0][0]).toBe(IMAGE_URL);
    expect(bodyOf(fetchMock.mock.calls[0])).toMatchObject({
      image_url: "https://example.com/chair.png",
      texture_model: "meshy-7",
    });
    expect(fetchMock.mock.calls[1][0]).toBe(`${TASKS_URL}/img-1`);
  });

  it("waits the Retry-After seconds Meshy sends before polling", async () => {
    vi.useFakeTimers();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202, { "Retry-After": "7" }))
      .mockResolvedValueOnce(res(succeeded("img-1")));
    vi.stubGlobal("fetch", fetchMock);

    const pending = generateWithMeshy({
      apiKey: "k",
      imageUrl: "https://example.com/c.jpg",
      quality: "fast",
      pollIntervalMs: 0,
    });
    await vi.advanceTimersByTimeAsync(6_900);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(200);
    const result = await pending;
    expect(result.ok).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("waits at least one second after Retry-After: 0 on create and subsequent polls", async () => {
    vi.useFakeTimers();
    const headers = { "Retry-After": "0" };
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202, headers))
      .mockResolvedValueOnce(res({ status: "IN_PROGRESS" }, 200, headers))
      .mockResolvedValueOnce(res({ code: "rate_limit_exceeded" }, 429, headers))
      .mockResolvedValueOnce(res(succeeded("img-1")));
    vi.stubGlobal("fetch", fetchMock);

    const pending = generateWithMeshy({
      apiKey: "k",
      prompt: "a chair",
      quality: "fast",
      pollIntervalMs: 0,
    });
    for (let calls = 1; calls <= 3; calls++) {
      await vi.advanceTimersByTimeAsync(999);
      expect(fetchMock).toHaveBeenCalledTimes(calls);
      await vi.advanceTimersByTimeAsync(1);
      expect(fetchMock).toHaveBeenCalledTimes(calls + 1);
    }
    expect((await pending).ok).toBe(true);
  });

  it("surfaces task_error on a FAILED task and says when a retry can help", async () => {
    const run = async (taskError: Record<string, unknown>) => {
      vi.stubGlobal(
        "fetch",
        vi
          .fn()
          .mockResolvedValueOnce(res(created("img-1"), 202))
          .mockResolvedValueOnce(res({ id: "img-1", status: "FAILED", task_error: taskError }))
      );
      return (await generateWithMeshy({
        apiKey: "k",
        imageUrl: "https://example.com/c.jpg",
        quality: "fast",
        pollIntervalMs: 0,
      })) as GenerateModelError;
    };

    const bad = await run({ type: "invalid_input", code: null, message: "image has no object" });
    expect(bad.code).toBe("task_failed");
    expect(bad.message).toContain("FAILED");
    expect(bad.message).toContain("image has no object");
    expect(bad.message).toContain("clearer source image");

    const busy = await run({ type: "service_unavailable", code: null, message: "try later" });
    expect(busy.message).toContain("temporary failure on Meshy's side");
  });

  it("maps request errors by their v2 code and relays Meshy's message", () => {
    const e401 = meshyHttpError(401, "api_key_invalid", "Invalid API key");
    expect(e401.code).toBe("unauthorized");
    expect(e401.message).toContain("Invalid API key");

    expect(meshyHttpError(402, "insufficient_credits", "x").message).toContain(
      "does not have enough credits"
    );
    expect(meshyHttpError(402, "credit_limit_reached", "x").message).toContain("credit limit");

    // 403 is moderation only when the code says so.
    const moderated = meshyHttpError(403, "moderation_blocked_nsfw", "blocked");
    expect(moderated.code).toBe("invalid_input");
    expect(moderated.message).toContain("content moderation");
    const ip = meshyHttpError(403, "ip_not_authorized", "1.2.3.4 is not allowed");
    expect(ip.code).toBe("unauthorized");
    expect(ip.message).toContain("IP allowlist");
    expect(ip.message).toContain("1.2.3.4 is not allowed");
    expect(ip.message).not.toContain("moderation");
    expect(meshyHttpError(403, "plan_upgrade_required", "x").message).toContain("plan");
    expect(meshyHttpError(403, "access_denied", "x").message).not.toContain("moderation");

    // 429: a full task queue is not a "retry in a minute" case.
    const queued = meshyHttpError(429, "pending_task_limit_reached", "Too many pending tasks");
    expect(queued.code).toBe("rate_limited");
    expect(queued.message).toContain("Wait for one to finish");
    expect(queued.message).not.toMatch(/retry in|Wait \d+s/);
    const fast = meshyHttpError(429, "rate_limit_exceeded", "slow down", 3_000);
    expect(fast.message).toContain("Wait 3s and retry");
  });

  it("treats a 404 api_key_invalid at creation as unauthorized", async () => {
    const fetchMock = vi.fn().mockResolvedValue(res(apiError("api_key_invalid", "Bad key"), 404));
    vi.stubGlobal("fetch", fetchMock);
    const result = await generateWithMeshy({ apiKey: "k", prompt: "a cup", quality: "fast" });
    expect(result).toMatchObject({
      ok: false,
      code: "unauthorized",
      message: expect.stringContaining("HTTP 404 api_key_invalid: Bad key"),
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("returns a refused create at once, with the code and message", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(
        res(apiError("insufficient_credits", "Not enough credits", "insufficient_credits"), 402)
      );
    vi.stubGlobal("fetch", fetchMock);
    const result = (await generateWithMeshy({
      apiKey: "k",
      prompt: "a cup",
      quality: "fast",
    })) as GenerateModelError;
    expect(result.code).toBe("unauthorized");
    expect(result.message).toContain("insufficient_credits");
    expect(result.message).toContain("Not enough credits");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("stops polling at once on a 400 or 404, and names the task", async () => {
    for (const [status, code] of [
      [404, "task_not_found"],
      [400, "request_invalid"],
    ] as const) {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(res(created("img-1"), 202))
        .mockResolvedValue(res(apiError(code, "nope", "not_found"), status));
      vi.stubGlobal("fetch", fetchMock);
      const result = (await generateWithMeshy({
        apiKey: "k",
        imageUrl: "https://example.com/c.jpg",
        quality: "fast",
        pollIntervalMs: 0,
        timeoutMs: 60_000,
      })) as GenerateModelError;
      expect(result.code).not.toBe("timeout");
      expect(result.message).toContain(code);
      expect(result.message).toContain("Meshy task img-1");
      expect(fetchMock).toHaveBeenCalledTimes(2);
    }
  });

  it("retries 429, 5xx and network errors while polling, then times out with the last progress", async () => {
    vi.useFakeTimers();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202))
      .mockResolvedValueOnce(res({ message: "upstream" }, 502))
      .mockResolvedValueOnce(res(apiError("rate_limit_exceeded", "slow", "rate_limited"), 429))
      .mockRejectedValueOnce(new Error("socket hang up"))
      .mockResolvedValue(res({ id: "img-1", status: "IN_PROGRESS", progress: 70 }));
    vi.stubGlobal("fetch", fetchMock);
    const pending = generateWithMeshy({
      apiKey: "k",
      imageUrl: "https://example.com/c.jpg",
      quality: "fast",
      pollIntervalMs: 1_000,
      timeoutMs: 5_000,
    });
    await vi.advanceTimersByTimeAsync(5_000);
    const result = (await pending) as GenerateModelError;
    expect(result.code).toBe("timeout");
    expect(result.message).toContain("70%");
    expect(result.message).toContain(`${TASKS_URL}/img-1`);
    expect(fetchMock).toHaveBeenCalledTimes(5);
  });

  it("refuses a prompt over Meshy's 800-character limit before any request", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const result = await generateWithMeshy({
      apiKey: "k",
      prompt: "x".repeat(801),
      quality: "fast",
    });
    expect((result as GenerateModelError).code).toBe("invalid_input");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("reports a success without a GLB URL as bad_response", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(res(created("img-1"), 202))
        .mockResolvedValueOnce(
          res({ id: "img-1", status: "SUCCEEDED", output: { model_urls: {} } })
        )
    );
    const result = await generateWithMeshy({
      apiKey: "k",
      imageUrl: "https://example.com/c.jpg",
      quality: "fast",
      pollIntervalMs: 0,
    });
    expect((result as GenerateModelError).code).toBe("bad_response");
  });
});

describe("generateModel — Meshy routing", () => {
  it("picks Meshy when only MESHY_API_KEY is set", async () => {
    process.env.MESHY_API_KEY = "msy_k";
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202))
      .mockResolvedValueOnce(res(succeeded("img-1")));
    vi.stubGlobal("fetch", fetchMock);
    const result = await generateModel({
      imageUrl: "https://example.com/c.jpg",
      pollIntervalMs: 0,
    });
    expect((result as GenerateModelSuccess).model.provider).toBe("meshy");
    expect(fetchMock.mock.calls[0][0]).toBe(IMAGE_URL);
  });

  it("keeps Tripo, then TRELLIS.2, ahead of Meshy when no provider is given", async () => {
    process.env.MESHY_API_KEY = "msy_k";
    process.env.RUNWARE_API_KEY = "rk";
    process.env.TRIPO_API_KEY = "tk";
    const fetchMock = vi.fn().mockResolvedValue(res({ message: "stop" }, 500));
    vi.stubGlobal("fetch", fetchMock);
    await generateModel({ prompt: "a robot", pollIntervalMs: 0 });
    expect(String(fetchMock.mock.calls[0][0])).toContain("tripo3d.ai");

    delete process.env.TRIPO_API_KEY;
    fetchMock.mockClear();
    await generateModel({ prompt: "a robot", pollIntervalMs: 0 });
    expect(String(fetchMock.mock.calls[0][0])).toContain("runware.ai");
  });

  it('provider "meshy" overrides the other keys', async () => {
    process.env.TRIPO_API_KEY = "tk";
    process.env.MESHY_API_KEY = "msy_k";
    const fetchMock = vi.fn().mockResolvedValue(res({}, 429));
    vi.stubGlobal("fetch", fetchMock);
    await generateModel({ prompt: "a robot", provider: "meshy" });
    expect(fetchMock.mock.calls[0][0]).toBe(TEXT_URL);
  });

  it("gives Meshy's own prompt limit, not Tripo's, for a long Meshy prompt", async () => {
    process.env.MESHY_API_KEY = "msy_k";
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    for (const length of [900, 1100]) {
      const result = (await generateModel({
        prompt: "x".repeat(length),
        provider: "meshy",
      })) as GenerateModelError;
      expect(result.code).toBe("invalid_input");
      expect(result.message).toContain("Meshy accepts at most 800");
      expect(result.message).not.toContain("Tripo");
    }
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('returns Meshy BYOK instructions for provider "meshy" without a key', async () => {
    process.env.TRIPO_API_KEY = "tk";
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const result = await generateModel({ prompt: "a robot", provider: "meshy" });
    const error = result as GenerateModelError;
    expect(error.code).toBe("missing_key");
    expect(error.message).toContain("MESHY_API_KEY");
    expect(error.message).toContain("meshy.ai/developers/keys");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("lists Meshy in the no-key guidance", async () => {
    const result = await generateModel({ prompt: "a robot" });
    expect((result as GenerateModelError).message).toContain("MESHY_API_KEY");
  });

  it("names each provider's own variable when no provider is chosen", async () => {
    const result = await generateModel({ prompt: "a robot" });
    const message = (result as GenerateModelError).message;
    expect(message).toContain("RUNWARE_API_KEY for a Runware key");
    expect(message).toContain("TRIPO_API_KEY for a Tripo key");
    expect(message).toContain("MESHY_API_KEY for a Meshy key");
    // No single provider's variable is singled out as the one to set.
    expect(message).not.toMatch(/Set the \w+_API_KEY environment variable/);
    expect(message).not.toMatch(/"env": \{ "(RUNWARE|TRIPO|MESHY)_API_KEY": /);
  });

  it("names only the requested provider's variable", async () => {
    for (const [provider, env, others] of [
      ["tripo", "TRIPO_API_KEY", ["RUNWARE_API_KEY", "MESHY_API_KEY"]],
      ["trellis", "RUNWARE_API_KEY", ["TRIPO_API_KEY", "MESHY_API_KEY"]],
      ["meshy", "MESHY_API_KEY", ["TRIPO_API_KEY", "RUNWARE_API_KEY"]],
    ] as const) {
      const result = await generateModel({ prompt: "a robot", provider });
      const message = (result as GenerateModelError).message;
      expect(message).toContain(`Set the ${env} environment variable`);
      expect(message).toContain(`"env": { "${env}": "YOUR_KEY_HERE" }`);
      for (const other of others) expect(message).not.toContain(other);
    }
  });
});

describe("generate_3d_model — Meshy output through the tool", () => {
  let dir: string;
  beforeEach(() => {
    dir = mkdtempSync(path.join(tmpdir(), "sv-meshy-"));
  });
  afterEach(() => rmSync(dir, { recursive: true, force: true }));

  it("uses the remaining deadline for GLB downloads and handles a body read timeout", async () => {
    process.env.MESHY_API_KEY = "msy_k";
    vi.useFakeTimers();
    const timeout = vi.spyOn(AbortSignal, "timeout");
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202, { "Retry-After": "299" }))
      .mockResolvedValueOnce(res(succeeded("img-1")))
      .mockResolvedValueOnce({
        ok: true,
        arrayBuffer: async () => {
          throw new DOMException("Aborted", "AbortError");
        },
      });
    vi.stubGlobal("fetch", fetchMock);
    const pending = runGenerate3dModel({ prompt: "a chair", targetSize: { heightMeters: 1 } });
    await vi.advanceTimersByTimeAsync(299_000);
    const result = await pending;
    expect(timeout).toHaveBeenLastCalledWith(1_000);
    expect(init(fetchMock.mock.calls[2]).signal).toBe(timeout.mock.results.at(-1)?.value);
    expect(result.isError).toBe(true);
    expect(result.content[0].text).toMatch(/timed out/i);
    expect(result.content[0].text).toContain(GLB_URL);
  });

  it("downloads the GLB without forwarding the Meshy key, then saves it", async () => {
    process.env.MESHY_API_KEY = "msy_secret";
    const built = buildParametricGlb({ parts: [{ shape: "box", size: [1, 1, 1] }] } as never);
    if (!built.ok) throw new Error(built.message);
    const glb = built.glb;
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(res(created("img-1"), 202, { "Retry-After": "0" }))
      .mockResolvedValueOnce(res(succeeded("img-1")))
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        headers: new Headers({ "content-length": String(glb.length) }),
        arrayBuffer: async () => glb.slice().buffer,
      } as unknown as Response);
    vi.stubGlobal("fetch", fetchMock);

    const target = path.join(dir, "chair.glb");
    const r = await runGenerate3dModel({
      imageUrl: "https://example.com/chair.png",
      provider: "meshy",
      save_to_path: target,
    });

    expect(r.isError).toBeUndefined();
    expect(fetchMock).toHaveBeenCalledTimes(3);
    const download = fetchMock.mock.calls[2];
    expect(download[0]).toBe(GLB_URL);
    expect(JSON.stringify(download[1] ?? {})).not.toContain("msy_secret");
    expect(readFileSync(target).subarray(0, 4).toString("latin1")).toBe("glTF");
    expect((r.structuredContent as Record<string, unknown>).mode).toBe("meshy");
    expect(r.content[0].text).toContain("Meshy credits consumed");
    expect(r.content[0].text).not.toContain("msy_secret");
  });
});

describe("formatGenerateResult — Meshy", () => {
  it("shows the Meshy tier, credits and Meshy's 3-day file retention", () => {
    const text = formatGenerateResult({
      ok: true,
      model: {
        taskId: "task-1",
        modelUrl: GLB_URL,
        previewImageUrl: THUMB_URL,
        quality: "hd",
        modelVersion: "meshy-7.1",
        mode: "text",
        input: "a robot",
        creditsConsumed: 30,
        costUsd: null,
        provider: "meshy",
        license: "l",
        attribution: "a",
      },
    });
    expect(text).toContain("Meshy 7.1");
    expect(text).toContain("**Meshy credits consumed:** 30");
    expect(text).toContain("3 days");
    expect(text).not.toContain("5 minutes");
    expect(text).not.toContain("Tripo credits");
  });
});

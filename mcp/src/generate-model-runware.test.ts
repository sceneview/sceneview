import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { formatGenerateResult, resumePaidJob } from "./generate-model.js";
import {
  buildConceptTask,
  buildTrellisTask,
  RUNWARE_ENDPOINT,
  TRELLIS_MODEL,
} from "./generate-model-runware.js";
import { loadGenerationJob, openGenerationJob } from "./generation-jobs.js";

let dir: string;
beforeEach(() => {
  dir = mkdtempSync(join(tmpdir(), "runware-job-"));
  vi.stubEnv("XDG_CONFIG_HOME", dir);
  vi.stubEnv("RUNWARE_API_KEY", "example-key");
  vi.stubEnv("MESHY_API_KEY", "");
  vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("Unexpected network request")));
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  rmSync(dir, { recursive: true, force: true });
});

const image = "https://example.com/chair.jpg";
const concept = "https://cdn.example/concept.jpg";
const model = "https://cdn.example/chair.glb";
function job(withPrompt = false) {
  return openGenerationJob(
    {
      provider: "trellis",
      quality: "fast",
      ...(withPrompt ? { prompt: "a red chair" } : { imageUrl: image }),
    },
    () => "trellis",
    "1"
  );
}
interface WireTask {
  taskType: string;
  taskUUID: string;
  inputs?: { image: string };
}
function taskOf(init?: RequestInit): WireTask {
  return JSON.parse(String(init?.body))[0];
}
function respond(makeRow: (task: WireTask) => object, bearer = "example-key") {
  return async (url: URL | RequestInfo, init?: RequestInit) => {
    expect(url).toBe(RUNWARE_ENDPOINT);
    expect(init).toMatchObject({
      method: "POST",
      headers: { Authorization: `Bearer ${bearer}` },
      signal: expect.any(AbortSignal),
      redirect: "error",
    });
    const task = taskOf(init);
    return Response.json({ data: [{ taskUUID: task.taskUUID, ...makeRow(task) }] });
  };
}
const accepted = respond(() => ({ status: "processing", progress: 40 }));
const conceptReady = respond(() => ({ imageURL: concept, cost: 0.0013 }));
const finished = respond(() => ({ outputs: { files: [{ url: model }] }, cost: 0.0187 }));
function tasks() {
  return vi.mocked(fetch).mock.calls.map(([, init]) => taskOf(init));
}

describe("Runware generation", () => {
  it("saves the concept before issuing the second paid step and reads the original model UUID after restart", async () => {
    const first = job(true);
    vi.mocked(fetch)
      .mockImplementationOnce(conceptReady)
      .mockImplementationOnce(accepted)
      .mockImplementationOnce(finished);
    expect(await resumePaidJob(first)).toMatchObject({
      code: "pending",
      message: expect.stringContaining("US$0.0013"),
    });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      code: "pending",
      message: expect.stringContaining("40%"),
    });
    const result = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(result).toMatchObject({
      model: {
        modelUrl: model,
        previewImageUrl: concept,
        costUsd: 0.02,
        input: "a red chair",
        modelVersion: TRELLIS_MODEL,
        provider: "trellis",
      },
    });
    const sent = tasks();
    expect(sent.map((t) => t.taskType)).toEqual(["imageInference", "3dInference", "getResponse"]);
    expect(sent[1].inputs).toEqual({ image: concept });
    expect(sent[2].taskUUID).toBe(sent[1].taskUUID);
    expect(sent[0].taskUUID).not.toBe(sent[1].taskUUID);
    expect(formatGenerateResult(result)).toContain("US$0.02");
  });

  it("recovers an interrupted concept response by UUID; the saved model needs no second charge", async () => {
    vi.mocked(fetch)
      .mockResolvedValueOnce(new Response("{"))
      .mockImplementationOnce(conceptReady)
      .mockRejectedValueOnce(new Error("response lost"))
      .mockImplementationOnce(finished);
    const first = job(true);
    const call = () => resumePaidJob(loadGenerationJob(first.jobId));
    expect(await call()).toMatchObject({
      code: "pending",
      message: expect.stringContaining("may have been billed"),
    });
    expect(await call()).toMatchObject({ code: "pending" });
    const pending = await call();
    expect(pending).toMatchObject({
      code: "pending",
      message: expect.stringContaining("US$0.0013"),
    });
    expect(formatGenerateResult(pending)).toContain(tasks()[2].taskUUID);
    expect(await call()).toMatchObject({ ok: true, model: { modelUrl: model } });
    const sent = tasks();
    expect(sent.map((t) => t.taskType)).toEqual([
      "imageInference",
      "getResponse",
      "3dInference",
      "getResponse",
    ]);
    expect(sent[0].taskUUID).toBe(sent[1].taskUUID);
    expect(sent[2].taskUUID).toBe(sent[3].taskUUID);
  });

  it("handles an immediately completed image-to-3D submission, and retains its URL across a failed refresh", async () => {
    const first = job();
    vi.mocked(fetch).mockImplementationOnce(finished).mockRejectedValueOnce(new Error("offline"));
    expect(await resumePaidJob(first)).toMatchObject({
      model: { modelUrl: model, previewImageUrl: "", costUsd: 0.0187 },
    });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      model: { modelUrl: model, retrievalNote: expect.stringContaining("Last saved") },
    });
    const sent = tasks();
    expect(sent[0]).toMatchObject({ taskType: "3dInference", inputs: { image } });
    expect(sent[1]).toEqual({ taskType: "getResponse", taskUUID: sent[0].taskUUID });
  });

  it("can read a UUID concurrently with its submission but never dispatch the paid request twice", async () => {
    const first = job();
    let complete!: (res: Response) => void;
    vi.mocked(fetch)
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            complete = resolve;
          })
      )
      .mockResolvedValueOnce(Response.json({ errors: [{ code: "notFound" }] }));
    const submit = resumePaidJob(first);
    const second = await resumePaidJob(loadGenerationJob(first.jobId));
    const sent = tasks();
    expect(second).toMatchObject({ code: "pending" });
    expect(sent.map((t) => t.taskType)).toEqual(["3dInference", "getResponse"]);
    expect(sent[0].taskUUID).toBe(sent[1].taskUUID);
    complete(
      Response.json({
        data: [{ taskUUID: sent[0].taskUUID, outputs: { files: [{ url: model }] }, cost: 0.03 }],
      })
    );
    expect(await submit).toMatchObject({ model: { modelUrl: model } });
  });

  it("reports known charges from the concept even when the model fails", async () => {
    const first = job(true);
    vi.mocked(fetch)
      .mockImplementationOnce(conceptReady)
      .mockImplementationOnce(respond(() => ({ status: "failed", cost: 0.005 })));
    await resumePaidJob(first);
    const failure = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(failure).toMatchObject({
      code: "task_failed",
      message: expect.stringContaining("US$0.005"),
    });
    expect(formatGenerateResult(failure)).toContain("US$0.0013");
    expect(formatGenerateResult(failure)).toContain(concept);
  });

  it.each([401, 403, 429, 503])(
    "uses getResponse after HTTP %s, including an uncertain submit",
    async (http) => {
      const first = job();
      vi.mocked(fetch)
        .mockResolvedValueOnce(new Response(null, { status: http }))
        .mockImplementationOnce(finished);
      const error = await resumePaidJob(first);
      expect(error).toMatchObject({ ok: false, message: expect.stringContaining(`HTTP ${http}`) });
      expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({ ok: true });
      expect(tasks().map((r) => r.taskType)).toEqual(["3dInference", "getResponse"]);
    }
  );

  it("confirms a GLB received alongside an HTTP error with the same UUID", async () => {
    vi.mocked(fetch).mockImplementationOnce(async (_url, init) => {
      const { taskUUID } = taskOf(init);
      return Response.json(
        { data: [{ taskUUID, outputs: { files: [{ url: model }] } }] },
        { status: 500 }
      );
    });
    vi.mocked(fetch).mockImplementationOnce(finished);
    expect(await resumePaidJob(job())).toMatchObject({
      code: "pending",
      message: expect.stringContaining("may have been billed"),
    });
    expect(await resumePaidJob(job())).toMatchObject({ ok: true, model: { modelUrl: model } });
    expect(tasks().map((t) => t.taskType)).toEqual(["3dInference", "getResponse"]);
  });

  it.each([
    [401, "invalidApiKey"],
    [403, "unauthorized"],
    [200, "insufficientCredits"],
    [402, "insufficientBalance"],
    [429, "rateLimit"],
    [400, "invalidImage"],
  ] as const)(
    "releases a refused concept at %s/%s and binds the accepted concept to the corrected key",
    async (http, code) => {
      const first = job(true);
      vi.mocked(fetch)
        .mockResolvedValueOnce(Response.json({ errors: [{ code }] }, { status: http }))
        .mockImplementationOnce(respond(() => ({ imageURL: concept, cost: 0.0013 }), "corrected"))
        .mockImplementationOnce(
          respond(() => ({ outputs: { files: [{ url: model }] } }), "corrected")
        );
      expect(formatGenerateResult(await resumePaidJob(first))).toMatch(
        /Nothing was charged for this step/
      );
      vi.stubEnv("RUNWARE_API_KEY", "corrected");
      await resumePaidJob(job(true));
      expect(await resumePaidJob(first)).toMatchObject({ model: { modelUrl: model } });
      expect(tasks().map((t) => t.taskType)).toEqual([
        "imageInference",
        "imageInference",
        "3dInference",
      ]);
      expect(tasks()[0].taskUUID).not.toBe(tasks()[1].taskUUID);
    }
  );

  it("retries only a refused mesh and retains its already purchased concept", async () => {
    vi.mocked(fetch)
      .mockImplementationOnce(conceptReady)
      .mockResolvedValueOnce(
        Response.json({ error: { code: "insufficientCredits" } }, { status: 400 })
      )
      .mockImplementationOnce(finished);
    const first = job(true);
    await resumePaidJob(first);
    const result = formatGenerateResult(await resumePaidJob(first));
    expect(result).toContain("Nothing was charged for this step");
    expect(result).toContain("US$0.0013");
    expect(await resumePaidJob(first)).toMatchObject({ ok: true });
    expect(tasks().map((t) => t.taskType)).toEqual([
      "imageInference",
      "3dInference",
      "3dInference",
    ]);
  });

  it.each([
    [401, { errors: [{ code: "invalidApiKey", taskUUID: "someone-else" }] }],
    [400, { errors: [{ code: "invalidImage" }], data: [{ status: "processing" }] }],
    [429, { errors: [{ code: "rateLimit" }, { code: "inferenceFailed" }] }],
    [200, { errors: [{ code: "credit_check_unavailable" }] }],
    [401, { errors: [{ code: "invalidApiKey", message: "Task already accepted" }] }],
    [503, { error: { code: "insufficientCredits" } }],
  ])("keeps a contradictory or unrecognized HTTP %s submission latched", async (http, body) => {
    vi.mocked(fetch)
      .mockResolvedValueOnce(Response.json(body, { status: http as number }))
      .mockResolvedValueOnce(
        Response.json({ errors: [{ code: "invalidApiKey" }] }, { status: 401 })
      )
      .mockImplementationOnce(finished);
    const first = job();
    for (let n = 0; n < 2; n++)
      expect(formatGenerateResult(await resumePaidJob(first))).toMatch(/may have been billed/);
    expect(await resumePaidJob(first)).toMatchObject({ ok: true });
    expect(tasks().map((t) => t.taskType)).toEqual(["3dInference", "getResponse", "getResponse"]);
  });

  it("rejects GLBs from foreign or uncorrelated rows", async () => {
    const first = job();
    vi.mocked(fetch)
      .mockResolvedValueOnce(
        Response.json({
          data: [
            { taskUUID: "wrong", outputs: { files: [{ url: model }] } },
            { outputs: { files: [{ url: model }] } },
          ],
        })
      )
      .mockImplementationOnce(finished);
    expect(await resumePaidJob(first)).toMatchObject({ ok: false, code: "pending" });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toMatchObject({
      model: { modelUrl: model },
    });
  });

  it("allows a rotated key to read existing Runware tasks and requires the original key for a new charge after the concept", async () => {
    const first = job(true);
    const resume = () => resumePaidJob(loadGenerationJob(first.jobId));
    vi.mocked(fetch)
      .mockImplementationOnce(accepted)
      .mockImplementationOnce(respond(() => ({ imageURL: concept, cost: 0.0013 }), "rotated"))
      .mockImplementationOnce(accepted)
      .mockImplementationOnce(respond(() => ({ outputs: { files: [{ url: model }] } }), "rotated"));
    await resume();
    vi.stubEnv("RUNWARE_API_KEY", "rotated");
    expect(await resume()).toMatchObject({
      code: "pending",
      message: expect.stringContaining(concept),
    });
    expect(await resume()).toMatchObject({
      code: "unauthorized",
      message: expect.stringContaining("US$0.0013"),
    });
    expect(tasks().map((r) => r.taskType)).toEqual(["imageInference", "getResponse"]);
    vi.stubEnv("RUNWARE_API_KEY", "example-key");
    await resume();
    vi.stubEnv("RUNWARE_API_KEY", "rotated");
    expect(await resume()).toMatchObject({ model: { modelUrl: model } });
    expect(tasks().map((r) => r.taskType)).toEqual([
      "imageInference",
      "getResponse",
      "3dInference",
      "getResponse",
    ]);
  });

  it("still reports the last confirmed amount and UUID when the key has been removed", async () => {
    const first = job();
    vi.mocked(fetch).mockImplementationOnce(respond(() => ({ status: "processing", cost: 0.011 })));
    await resumePaidJob(first);
    vi.stubEnv("RUNWARE_API_KEY", "");
    const r = await resumePaidJob(loadGenerationJob(first.jobId));
    expect(r).toMatchObject({ code: "missing_key", message: expect.stringContaining("US$0.011") });
    expect(formatGenerateResult(r)).toContain(tasks()[0].taskUUID);
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it("retains a reported task failure for a later retry", async () => {
    const first = job();
    vi.mocked(fetch).mockImplementationOnce(respond(() => ({ status: "failed", cost: 0.015 })));
    const r = await resumePaidJob(first);
    expect(r).toMatchObject({ code: "task_failed", message: expect.stringContaining("US$0.015") });
    expect(await resumePaidJob(loadGenerationJob(first.jobId))).toEqual(r);
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it("reports partial pricing when Runware supplied only the concept cost", async () => {
    const first = job(true);
    vi.mocked(fetch)
      .mockImplementationOnce(conceptReady)
      .mockImplementationOnce(respond(() => ({ outputs: { files: [{ url: model }] } })));
    await resumePaidJob(first);
    expect(await resumePaidJob(first)).toMatchObject({
      model: {
        costUsd: 0.0013,
        retrievalNote: expect.stringContaining("did not report every charge"),
      },
    });
  });

  it("keeps a missing Runware key on the original job", async () => {
    vi.stubEnv("RUNWARE_API_KEY", "");
    vi.stubEnv("TRIPO_API_KEY", "different-provider");
    const result = await resumePaidJob(job());
    expect(result).toMatchObject({
      code: "missing_key",
      message: expect.stringContaining("RUNWARE_API_KEY"),
    });
    expect(formatGenerateResult(result)).toContain("my.runware.ai/keys");
    expect(fetch).not.toHaveBeenCalled();
  });
});

describe("Runware task builders", () => {
  it.each([
    ["fast", 1024],
    ["hd", 1536],
  ] as const)(
    "uses the BYOK %s resolution and the provider texture default",
    (quality, resolution) => {
      const task = buildTrellisTask("u", image, quality);
      expect(task).toMatchObject({
        taskType: "3dInference",
        taskUUID: "u",
        model: TRELLIS_MODEL,
        deliveryMethod: "async",
        includeCost: true,
        outputFormat: "GLB",
        settings: { resolution },
      });
      expect(task.settings).not.toHaveProperty("textureSize");
    }
  );
  it("requests an asynchronous concept with the subject framing prompt", () => {
    expect(buildConceptTask("u", "a chair")).toMatchObject({
      taskType: "imageInference",
      taskUUID: "u",
      deliveryMethod: "async",
      positivePrompt: expect.stringMatching(/^a chair, single object, centered/),
      numberResults: 1,
    });
  });
});

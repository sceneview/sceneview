import { mkdirSync, mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { FREE_TIER_ENDPOINT, resumeFreeJob, validateFreeInput } from "./generate-model-hosted.js";
import { currentFreeJob, openGenerationJob } from "./generation-jobs.js";

const start = Date.parse("2026-11-29T12:00:00Z");
const expiresAt = "2026-12-06T12:00:00Z";
const modelUrl = `${FREE_TIER_ENDPOINT}/d80fd952-4618-4d7d-98ca-8fd7f568b91b.glb`;
const viewInArUrl = `https://ar.sceneview.dev/open?url=${encodeURIComponent(modelUrl)}&utm_source=sceneview_mcp`;
const ready = { ok: true, status: "succeeded", expiresAt, modelUrl, viewInArUrl };
const imageUrl = "https://photos.example/chair?signed=%2b7";
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });
const missing = () => json(404, { ok: false, error: "not_found", message: "Unknown job." });
const accepted = (jobId: string) => json(202, { ok: true, jobId, expiresAt, pollAfterMs: 60_000 });
const openJob = () =>
  openGenerationJob({ imageUrl, quality: "fast", provider: "free" }, () => "free", "1.2.3");

let directory: string;
const http = vi.fn<typeof fetch>();

beforeEach(() => {
  directory = mkdtempSync(join(tmpdir(), "sceneview-free-"));
  vi.stubEnv("XDG_CONFIG_HOME", directory);
  vi.stubEnv("SCENEVIEW_FREE_GENERATION_ENDPOINT", "");
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(start);
  http.mockReset().mockRejectedValue(new Error("Unexpected HTTP call"));
  vi.stubGlobal("fetch", http);
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  rmSync(directory, { recursive: true, force: true });
});

describe("free admission and recovery", () => {
  it("returns immediately, honors pollAfterMs across restarts and retains both links until expiry", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(accepted(job.jobId));
    expect(await resumeFreeJob(job)).toMatchObject({
      ok: false,
      code: "pending",
      pollAfterMs: 60_000,
    });
    expect(job.jobId).toMatch(/^mf-\d{13}-[a-f0-9-]{36}$/);
    expect(http.mock.calls[0][0]).toBe(FREE_TIER_ENDPOINT);
    const post = http.mock.calls[0][1];
    expect(post).toMatchObject({
      method: "POST",
      redirect: "error",
      headers: {
        "Idempotency-Key": job.jobId,
        "X-SceneView-MCP-Install": job.installId,
        "Content-Type": "application/json",
      },
    });
    expect(JSON.parse(post?.body as string)).toEqual({
      client: "sceneview-mcp",
      version: "1.2.3",
      imageUrl,
    });

    vi.setSystemTime(start + 59_500);
    expect(await resumeFreeJob(openJob())).toMatchObject({ pollAfterMs: 500 });
    expect(http).toHaveBeenCalledTimes(1);
    http.mockResolvedValueOnce(
      json(200, { ok: true, status: "running", expiresAt, pollAfterMs: 61_000 })
    );
    vi.setSystemTime(start + 60_000);
    expect(await resumeFreeJob(openJob())).toMatchObject({ pollAfterMs: 61_000 });
    expect(http.mock.calls[1]).toMatchObject([
      `${FREE_TIER_ENDPOINT}/${job.jobId}`,
      { method: "GET", headers: { "X-SceneView-MCP-Install": job.installId } },
    ]);
    expect(http.mock.calls[1][1]?.headers).not.toHaveProperty("Idempotency-Key");

    vi.setSystemTime(start + 24 * 60 * 60_000);
    http.mockResolvedValueOnce(json(200, ready));
    const recovered = await resumeFreeJob(openJob());
    expect(recovered).toMatchObject({
      ok: true,
      model: { taskId: job.jobId, modelUrl, viewInArUrl, expiresAt },
    });
    expect(await resumeFreeJob(openJob())).toEqual(recovered);
    expect(http).toHaveBeenCalledTimes(3);
    vi.setSystemTime(Date.parse(expiresAt));
    expect(await resumeFreeJob(currentFreeJob(openJob()))).toMatchObject({
      ok: false,
      message: expect.stringContaining("expired"),
    });
    expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "GET", "GET"]);
  });

  it.each(["not_found", "awaiting_input"])(
    "replays the exact persisted request after a lost response and %s",
    async (status) => {
      const job = openJob();
      // Simulate a broken response body after the Worker received the POST.
      http.mockResolvedValueOnce(new Response("{", { status: 202 }));
      expect(await resumeFreeJob(job)).toMatchObject({ code: "pending", pollAfterMs: 2000 });
      vi.setSystemTime(start + (status === "not_found" ? 600_000 : 12 * 60_000));
      http.mockResolvedValueOnce(
        status === "not_found"
          ? missing()
          : json(200, { ok: true, status, expiresAt, pollAfterMs: 60_000 })
      );
      http.mockResolvedValueOnce(accepted(job.jobId));
      expect(await resumeFreeJob(openJob())).toMatchObject({
        code: "pending",
        pollAfterMs: 60_000,
      });
      expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "GET", "POST"]);
      expect(http.mock.calls[2][1]?.headers).toEqual(http.mock.calls[0][1]?.headers);
      expect(http.mock.calls[2][1]?.body).toBe(http.mock.calls[0][1]?.body);
    }
  );

  it("keeps the same identity when calls overlap before either POST is acknowledged", async () => {
    const job = openJob();
    let releaseFirst!: (response: Response) => void;
    http.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          releaseFirst = resolve;
        })
    );
    const first = resumeFreeJob(job);
    http.mockResolvedValueOnce(missing()).mockResolvedValueOnce(accepted(job.jobId));
    expect(await resumeFreeJob(openJob())).toMatchObject({ code: "pending" });
    releaseFirst(accepted(job.jobId));
    expect(await first).toMatchObject({ code: "pending" });
    const posts = http.mock.calls.filter(([, init]) => init?.method === "POST");
    expect(posts).toHaveLength(2);
    expect(posts[1][1]?.headers).toEqual(posts[0][1]?.headers);
    expect(posts[1][1]?.body).toBe(posts[0][1]?.body);
  });

  it("only reads after the admission window following an ambiguous POST", async () => {
    const job = openJob();
    http.mockRejectedValueOnce(new Error("socket closed"));
    expect(await resumeFreeJob(job)).toMatchObject({ code: "pending" });
    vi.setSystemTime(start + 600_001);
    http.mockResolvedValueOnce(missing());
    expect(await resumeFreeJob(openJob())).toMatchObject({
      ok: false,
      message: expect.stringContaining("window is closed"),
    });
    expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "GET"]);
  });

  it("backs off across lost POST, unavailable status and truncated status body without another admission", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(
      json(503, { ok: false, error: "unavailable", message: "Storage busy." })
    );
    expect(await resumeFreeJob(job)).toMatchObject({ code: "pending", pollAfterMs: 2000 });
    vi.setSystemTime(start + 2000);
    http.mockRejectedValueOnce(new Error("timeout"));
    expect(await resumeFreeJob(openJob())).toMatchObject({ code: "pending", pollAfterMs: 4000 });
    vi.setSystemTime(start + 6000);
    http.mockResolvedValueOnce(new Response("{", { status: 200 }));
    expect(await resumeFreeJob(openJob())).toMatchObject({ code: "pending", pollAfterMs: 8000 });
    vi.setSystemTime(start + 14000);
    http.mockResolvedValueOnce(json(200, ready));
    expect(await resumeFreeJob(openJob())).toMatchObject({
      ok: true,
      model: { modelUrl, viewInArUrl },
    });
    expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "GET", "GET", "GET"]);
  });

  it("only accepts the echoed job ID and service-hosted delivery URLs", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(accepted("someone-elses-job"));
    expect(await resumeFreeJob(job)).toMatchObject({ code: "pending", pollAfterMs: 2000 });
    vi.setSystemTime(start + 2000);
    http.mockResolvedValueOnce(json(200, { ...ready, modelUrl: "https://cdn.example/wrong.glb" }));
    expect(await resumeFreeJob(job)).toMatchObject({ code: "pending" });
    expect(http.mock.calls[1][0]).toBe(`${FREE_TIER_ENDPOINT}/${job.jobId}`);
  });

  it("returns both delivery links even when the filesystem refuses to save the receipt", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(accepted(job.jobId));
    await resumeFreeJob(job);
    vi.setSystemTime(start + 60_000);
    const destination = join(directory, "sceneview-mcp", "jobs", job.jobId, "free-terminal.json");
    // After the status read, force the atomic rename to fail without depending on user permissions.
    http.mockImplementationOnce(async () => {
      mkdirSync(destination);
      return json(200, ready);
    });
    const result = await resumeFreeJob(openJob());
    expect(result).toMatchObject({
      ok: true,
      model: {
        taskId: job.jobId,
        modelUrl,
        viewInArUrl,
        expiresAt,
        retrievalNote: expect.stringContaining("Download the GLB now"),
      },
    });
    rmSync(destination, { recursive: true });
    http.mockResolvedValueOnce(json(200, ready));
    expect(await resumeFreeJob(openJob())).toMatchObject({
      ok: true,
      model: { modelUrl, viewInArUrl },
    });
    expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "GET", "GET"]);
  });

  it("retains terminal failure on retry instead of requesting another model", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(accepted(job.jobId));
    await resumeFreeJob(job);
    vi.setSystemTime(start + 60_000);
    http.mockResolvedValueOnce(
      json(200, { ok: true, status: "failed", expiresAt, error: "model_unconfirmed" })
    );
    const result = await resumeFreeJob(openJob());
    expect(result).toMatchObject({
      ok: false,
      code: "task_failed",
      message: expect.stringContaining("model_unconfirmed"),
    });
    expect(result).toMatchObject({ message: expect.stringContaining("may already have billed") });
    expect(await resumeFreeJob(openJob())).toEqual(result);
    expect(http).toHaveBeenCalledTimes(2);
  });

  it.each([
    [503, "disabled"],
    [503, "budget_exhausted"],

    [429, "daily_limit"],
    [400, "invalid_request"],
  ] as const)("retries after %s %s with the same key inside its window", async (status, error) => {
    const job = openJob();
    http.mockResolvedValueOnce(json(status, { ok: false, error, message: "Worker explanation." }));
    const result = await resumeFreeJob(job);
    expect(result).toMatchObject({
      ok: false,
      message: expect.stringContaining("Worker explanation."),
    });
    http.mockResolvedValueOnce(accepted(job.jobId));
    expect(await resumeFreeJob(currentFreeJob(openJob()))).toMatchObject({ code: "pending" });
    expect(http.mock.calls.map(([, r]) => r?.method)).toEqual(["POST", "POST"]);
    expect(http.mock.calls[1][1]?.headers).toEqual(http.mock.calls[0][1]?.headers);
    vi.setSystemTime(start + 8 * 86400_000);
    expect(currentFreeJob(openJob()).jobId).toBe(job.jobId);
  });

  it("honors server-reported key expiry ahead of the local clock", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(json(410, { ok: false, error: "expired_key" }));
    await resumeFreeJob(job);
    const next = currentFreeJob(openJob());
    expect(next.jobId).not.toBe(job.jobId);
    http.mockResolvedValueOnce(accepted(next.jobId));
    expect(await resumeFreeJob(next)).toMatchObject({ code: "pending" });
    expect(
      http.mock.calls.map(([, init]) => new Headers(init?.headers).get("Idempotency-Key"))
    ).toEqual([job.jobId, next.jobId]);
  });

  it("keeps a live, unanswered POST when a concurrent replay was refused", async () => {
    const job = openJob();
    let release!: (reply: Response) => void;
    http.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          release = resolve;
        })
    );
    const first = resumeFreeJob(job);
    http
      .mockResolvedValueOnce(missing())
      .mockResolvedValueOnce(json(503, { ok: false, error: "disabled" }));
    await resumeFreeJob(job);
    vi.setSystemTime(start + 602_000);
    http.mockResolvedValueOnce(
      new Response(JSON.stringify({ ok: false, error: "not_found" }), {
        status: 404,
        headers: { Date: new Date().toUTCString() },
      })
    );
    const recovering = await resumeFreeJob(currentFreeJob(job));
    expect(recovering).not.toHaveProperty("successor");
    release(accepted(job.jobId));
    expect(await first).toMatchObject({ code: "pending" });
    expect(currentFreeJob(job).jobId).toBe(job.jobId);
  });

  it("does not associate the other input's model with a conflicted job ID", async () => {
    const job = openJob();
    http.mockResolvedValueOnce(
      json(409, {
        ok: false,
        error: "idempotency_conflict",
        message: "This ID belongs to another input.",
      })
    );
    const refused = await resumeFreeJob(job);
    expect(refused).toMatchObject({
      ok: false,
      message: expect.stringContaining("idempotency_conflict"),
    });
    http.mockResolvedValueOnce(json(200, ready));
    expect(await resumeFreeJob(openJob())).toEqual(refused);
    expect(http).toHaveBeenCalledTimes(1);
  });

  it.each(["install", "network"])(
    "reports the server's %s allowance and UTC reset",
    async (scope) => {
      http.mockResolvedValueOnce(
        json(429, {
          ok: false,
          error: "daily_limit",
          message: "Daily allowance reached.",
          scope,
          limit: 17,
          resetAt: "2026-11-30T00:00:00Z",
        })
      );
      const result = await resumeFreeJob(openJob());
      expect(result).toMatchObject({
        code: "rate_limited",
        message: expect.stringMatching(
          scope === "network" ? /network limit: 17/ : /installation limit: 17/
        ),
      });
      expect(result).toMatchObject({ message: expect.stringContaining("2026-11-30T00:00:00Z") });
    }
  );
});

describe("free input limits", () => {
  it("counts trimmed UTF-16 units, preserves the URL and checks serialized bytes", () => {
    expect(validateFreeInput({ prompt: `  ${"🪑".repeat(500)}  ` }, "1.0+rc")).toBeUndefined();
    expect(validateFreeInput({ prompt: "🪑".repeat(501) }, "1.0")).toMatch(/1,000 UTF-16/);
    expect(validateFreeInput({ prompt: ` ${" ".repeat(8200)}x` }, "1")).toMatch(/8,192/);
    const exact = "https://photos.example/".padEnd(2048, "a");
    expect(validateFreeInput({ imageUrl: exact }, "1")).toBeUndefined();
    expect(validateFreeInput({ imageUrl: `${exact}a` }, "1")).toMatch(/2,048/);
    expect(validateFreeInput({ prompt: "x", imageUrl }, "1")).toMatch(/one/);
    expect(validateFreeInput({ imageUrl }, "1/2")).toMatch(/version/);
    expect(validateFreeInput({ imageUrl }, "1".repeat(41))).toMatch(/version/);
  });

  it.each([
    "http://photos.example/a.png",
    "https://u:p@photos.example/a.png",
    "https://photos.example:444/a.png",
    "/photo.jpg",
  ])("checks HTTPS URL form for %s", (url) => {
    expect(validateFreeInput({ imageUrl: url }, "1.0")).toMatch(/10 MiB/);
  });
});

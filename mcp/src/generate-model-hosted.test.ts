import { mkdtemp, readFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { formatGenerateResult, generateModel } from "./generate-model.js";
import { FREE_TIER_ENDPOINT, getInstallId } from "./generate-model-hosted.js";
import { runGenerate3dModel } from "./generate-model-tool.js";

const saved: Record<string, string | undefined> = {};
const KEYS = ["TRIPO_API_KEY", "RUNWARE_API_KEY", "SCENEVIEW_FREE_GENERATION", "XDG_CONFIG_HOME"];
let configDir = "";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

beforeEach(async () => {
  for (const k of KEYS) {
    saved[k] = process.env[k];
    delete process.env[k];
  }
  configDir = await mkdtemp(join(tmpdir(), "svmcp-"));
  process.env.XDG_CONFIG_HOME = configDir;
});

afterEach(async () => {
  vi.unstubAllGlobals();
  for (const k of KEYS) {
    if (saved[k] === undefined) delete process.env[k];
    else process.env[k] = saved[k];
  }
  await rm(configDir, { recursive: true, force: true });
});

describe("free tier", () => {
  it("keeps one random v4 installation id on disk", async () => {
    const a = await getInstallId();
    const b = await getInstallId();
    expect(a).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(b).toBe(a);
    expect((await readFile(join(configDir, "sceneview-mcp", "install-id"), "utf8")).trim()).toBe(a);
  });

  it("is used with no key, starts a job, polls and returns the GLB", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        json(202, { ok: true, jobId: "job-1", pollAfterMs: 1000, remainingToday: 4 })
      )
      .mockResolvedValueOnce(json(200, { ok: true, status: "running" }))
      .mockResolvedValueOnce(
        json(200, {
          ok: true,
          status: "succeeded",
          modelUrl: "https://ar.sceneview.dev/m/job-1.glb",
        })
      );
    vi.stubGlobal("fetch", fetchMock);

    const result = await generateModel({
      prompt: "a wooden chair",
      allowFreeTier: true,
      pollIntervalMs: 1,
    });
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    expect(result.model.provider).toBe("free");
    expect(result.model.modelUrl).toBe("https://ar.sceneview.dev/m/job-1.glb");
    expect(formatGenerateResult(result)).toContain("Free generations left today:** 4");

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe(FREE_TIER_ENDPOINT);
    const body = JSON.parse(init.body);
    expect(body).toMatchObject({ prompt: "a wooden chair", client: "sceneview-mcp" });
    expect(Object.keys(body).sort()).toEqual(["client", "prompt", "version"]);
    expect(init.headers["X-SceneView-MCP-Install"]).toBe(await getInstallId());
    expect(fetchMock.mock.calls[1][0]).toBe(`${FREE_TIER_ENDPOINT}/job-1`);
  });

  it("never sends anything when a key is configured", async () => {
    process.env.RUNWARE_API_KEY = "rw_test";
    const fetchMock = vi.fn().mockResolvedValue(json(500, {}));
    vi.stubGlobal("fetch", fetchMock);
    await generateModel({
      prompt: "a chair",
      allowFreeTier: true,
      pollIntervalMs: 1,
      timeoutMs: 1,
    });
    for (const call of fetchMock.mock.calls)
      expect(String(call[0])).not.toContain("ar.sceneview.dev");
  });

  it("is off when SCENEVIEW_FREE_GENERATION=0 or on the shared hosted surface", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    process.env.SCENEVIEW_FREE_GENERATION = "0";
    const off = await generateModel({ prompt: "a chair", allowFreeTier: true });
    expect(off.ok).toBe(false);
    if (!off.ok) expect(off.code).toBe("missing_key");
    delete process.env.SCENEVIEW_FREE_GENERATION;

    const remote = await runGenerate3dModel(
      { prompt: "a chair" },
      { extras: { surface: "remote" } }
    );
    expect(remote.isError).toBe(true);
    const explicit = await runGenerate3dModel(
      { prompt: "a chair", provider: "free" },
      { extras: { surface: "remote" } }
    );
    expect(explicit.isError).toBe(true);
    expect(explicit.content[0].text).toContain("only available in the local package");
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("explains a daily limit with the waitlist and the key setup", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        json(429, {
          ok: false,
          error: "daily_limit",
          limit: 5,
          resetAt: "2026-11-30T00:00:00Z",
          waitlistUrl: "https://sceneview.github.io/teams.html#contact",
        })
      )
    );
    const result = await generateModel({ prompt: "a chair", allowFreeTier: true });
    expect(result.ok).toBe(false);
    if (result.ok) return;
    expect(result.code).toBe("rate_limited");
    expect(result.message).toContain("5 generations per installation per day");
    expect(result.message).toContain("teams.html#contact");
    expect(result.message).toContain("RUNWARE_API_KEY");
  });

  it("reports an exhausted budget or a disabled tier as unavailable", async () => {
    for (const error of ["budget_exhausted", "disabled"]) {
      vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(503, { ok: false, error })));
      const result = await generateModel({ prompt: "a chair", allowFreeTier: true });
      expect(result.ok).toBe(false);
      if (!result.ok) expect(result.code).toBe("unavailable");
    }
  });

  it("returns a failed job as task_failed", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(
          json(202, { ok: true, jobId: "j", pollAfterMs: 1000, remainingToday: 3 })
        )
        .mockResolvedValueOnce(json(200, { ok: true, status: "failed", error: "unsafe prompt" }))
    );
    const result = await generateModel({
      imageUrl: "https://example.com/a.png",
      allowFreeTier: true,
      pollIntervalMs: 1,
    });
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.code).toBe("task_failed");
      expect(result.message).toContain("unsafe prompt");
    }
  });
});

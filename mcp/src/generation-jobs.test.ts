import { execFileSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { runGenerate3dModel } from "./generate-model-tool.js";
import { getInstallId, loadGenerationJob } from "./generation-jobs.js";
import { __getInstallIdForTest, __resetClientContext } from "./telemetry.js";

let configDir: string;
beforeEach(() => {
  configDir = mkdtempSync(join(tmpdir(), "sv-job-test-"));
  vi.stubEnv("XDG_CONFIG_HOME", configDir);
  vi.stubEnv("SCENEVIEW_FREE_GENERATION", "1");
  vi.stubEnv("SCENEVIEW_FREE_GENERATION_ENDPOINT", "");
  __resetClientContext();
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  __resetClientContext();
  rmSync(configDir, { recursive: true, force: true });
});

describe("durable generation identity", () => {
  it("migrates the old free identity when starting from telemetry, then reuses it for generation", () => {
    const dir = join(configDir, "sceneview-mcp");
    mkdirSync(dir);
    const legacy = "e3ec07ba-e1e0-4ae1-8dd6-aa79d529328a";
    writeFileSync(join(dir, "install-id"), `${legacy}\n`);
    expect(__getInstallIdForTest()).toBe(legacy);
    expect(getInstallId()).toBe(legacy);
    expect(JSON.parse(readFileSync(join(dir, "install.json"), "utf8")).installId).toBe(legacy);
    if (process.platform !== "win32")
      expect(statSync(join(dir, "install.json")).mode & 0o777).toBe(0o600);
  });

  it("fails closed on an unreadable install record before admission", async () => {
    const dir = join(configDir, "sceneview-mcp");
    mkdirSync(dir);
    writeFileSync(join(dir, "install.json"), "{");
    expect(__getInstallIdForTest()).toBeUndefined();
    const network = vi.fn();
    vi.stubGlobal("fetch", network);
    expect((await runGenerate3dModel({ provider: "free", prompt: "a chair" })).isError).toBe(true);
    expect(network).not.toHaveBeenCalled();
    expect(readFileSync(join(dir, "install.json"), "utf8")).toBe("{");
  });

  it("recovers from another process exiting inside the first POST, before the MCP caller gets a jobId", async () => {
    const first = `
      import { runGenerate3dModel } from "./src/generate-model-tool.ts";
      import { writeFileSync } from "node:fs";
      import { join } from "node:path";
      globalThis.fetch = async (_, init) => {
        writeFileSync(join(process.env.XDG_CONFIG_HOME, "simulated-worker"), JSON.stringify(init.headers));
        process.exit(0);
      };
      await runGenerate3dModel({provider:"free",prompt:"a chair"});
      throw new Error("Expected simulated dispatch");
    `;
    execFileSync(process.execPath, ["--import", "tsx", "--input-type=module", "-e", first], {
      cwd: fileURLToPath(new URL("../", import.meta.url)),
      env: { ...process.env, SCENEVIEW_FREE_GENERATION: "1" },
    });
    const firstHeaders = JSON.parse(readFileSync(join(configDir, "simulated-worker"), "utf8"));
    const jobId = firstHeaders["Idempotency-Key"];
    const installId = firstHeaders["X-SceneView-MCP-Install"];
    expect(loadGenerationJob(jobId)).toMatchObject({ jobId, installId, prompt: "a chair" });
    const http = vi.fn<typeof fetch>().mockResolvedValueOnce(
      Response.json({
        ok: true,
        status: "running",
        expiresAt: new Date(Date.now() + 7 * 86400_000).toISOString(),
        pollAfterMs: 60_000,
      })
    );
    vi.stubGlobal("fetch", http);
    const result = await runGenerate3dModel({ provider: "free", prompt: "a chair" });
    expect(result.structuredContent).toMatchObject({
      jobId,
      status: "pending",
      pollAfterMs: 60_000,
    });
    expect(http).toHaveBeenCalledExactlyOnceWith(
      `https://ar.sceneview.dev/v4/mcp/generate/${jobId}`,
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({ "X-SceneView-MCP-Install": installId }),
      })
    );
    expect(__getInstallIdForTest()).toBe(installId);
  });
});

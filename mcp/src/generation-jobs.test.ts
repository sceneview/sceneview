import { execFile, execFileSync } from "node:child_process";
import {
  mkdirSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  rmSync,
  statSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { runGenerate3dModel } from "./generate-model-tool.js";
import {
  claimStep,
  getInstallId,
  loadGenerationJob,
  openGenerationJob,
} from "./generation-jobs.js";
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

  it.each(["disabled", "never dispatched", "daily_limit"])(
    "elects one successor across two processes after %s",
    async (reason) => {
      const args = { provider: "free", prompt: "a chair" } as const;
      vi.useFakeTimers({ toFake: ["Date"] });
      let oldId: string;
      try {
        vi.setSystemTime(Date.now() - 8 * 86_400_000);
        const old = openGenerationJob({ ...args, quality: "fast" }, () => "free", "1");
        oldId = old.jobId;
        if (reason !== "never dispatched") {
          vi.stubGlobal(
            "fetch",
            vi
              .fn()
              .mockResolvedValue(
                Response.json(
                  { ok: false, error: reason },
                  { status: reason === "disabled" ? 503 : 429 }
                )
              )
          );
          await runGenerate3dModel(args);
        }
      } finally {
        vi.useRealTimers();
      }
      const child = `
      import {runGenerate3dModel} from "./src/generate-model-tool.ts";
      import {writeFileSync, existsSync} from "node:fs";
      import {join} from "node:path";
      import {setTimeout} from "node:timers/promises";
      const file = name => join(process.env.XDG_CONFIG_HOME, name);
      const [me, peer] = process.argv.slice(1);
      writeFileSync(file(me), "");
      while (!existsSync(file(peer))) await setTimeout(5);
      globalThis.fetch = async (url, init) => {
        if (init.method === "GET") {
          return Response.json({ok:false, error:"not_found"}, {status:404});
        }
        const jobId = init.headers["Idempotency-Key"];
        writeFileSync(file("admitted-" + jobId), "");
        return Response.json({ok:true, jobId, expiresAt:new Date(Date.now()+604800000).toISOString()}, {status:202});
      };
      const r = await runGenerate3dModel({provider:"free", prompt:"a chair"});
      process.stdout.write(JSON.stringify(r.structuredContent));
    `;
      const run = (me: string, peer: string) =>
        promisify(execFile)(
          process.execPath,
          ["--import", "tsx", "--input-type=module", "-e", child, me, peer],
          { cwd: fileURLToPath(new URL("../", import.meta.url)), timeout: 25_000 }
        );
      const results = await Promise.all([run("first", "second"), run("second", "first")]);
      const [a, b] = results.map((r) => JSON.parse(r.stdout));
      expect(a.status).toBe("pending");
      expect(b.jobId).toBe(a.jobId);
      expect(a.jobId).not.toBe(oldId);
      expect(readdirSync(configDir).filter((name) => name.startsWith("admitted-"))).toEqual([
        `admitted-${a.jobId}`,
      ]);
      expect((await runGenerate3dModel({ jobId: oldId })).structuredContent?.jobId).toBe(a.jobId);
    },
    30_000
  );

  it.each(["old refusal", "interrupted before POST"])(
    "recovers %s from a dated 404 during server retention",
    async (why) => {
      const now = Date.now();
      vi.useFakeTimers({ toFake: ["Date"] });
      try {
        vi.setSystemTime(now - 86_400_000);
        const args = { provider: "free", prompt: "a chair" } as const;
        const old = openGenerationJob({ ...args, quality: "fast" }, () => "free", "1");
        if (why === "old refusal") {
          claimStep(old, "free-attempt", {});
          claimStep(old, "free-refusal", { ok: false, code: "unavailable", message: "disabled" });
        } else {
          // The child dies after taking the wire claim and before calling fetch.
          const stop = `
            import {claimFreePost, loadGenerationJob} from "./src/generation-jobs.ts";
            const id = process.argv[1];
            Date.now = () => Number(id.split("-")[1]);
            process.exit(claimFreePost(loadGenerationJob(id)) ? 0 : 1);
          `;
          execFileSync(
            process.execPath,
            ["--import", "tsx", "--input-type=module", "-e", stop, old.jobId],
            {
              cwd: fileURLToPath(new URL("../", import.meta.url)),
            }
          );
        }
        vi.setSystemTime(now);
        const http = vi
          .fn<typeof fetch>()
          .mockResolvedValueOnce(
            Response.json(
              { ok: false, error: "not_found" },
              { status: 404, headers: { Date: new Date(now).toUTCString() } }
            )
          )
          .mockImplementationOnce(async (_, init) =>
            Response.json(
              {
                ok: true,
                jobId: new Headers(init?.headers).get("Idempotency-Key"),
                expiresAt: new Date(now + 604800000).toISOString(),
              },
              { status: 202 }
            )
          );
        vi.stubGlobal("fetch", http);
        const result = await runGenerate3dModel(args);
        expect(result.structuredContent?.jobId).not.toBe(old.jobId);
        expect(result.structuredContent?.status).toBe("pending");
        expect(http.mock.calls.map(([, init]) => init?.method)).toEqual(["GET", "POST"]);
      } finally {
        vi.useRealTimers();
      }
    }
  );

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

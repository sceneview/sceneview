import { promises as fs } from "node:fs";
import type { Server as NodeHttpServer } from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { InMemoryTransport } from "@modelcontextprotocol/sdk/inMemory.js";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import {
  analyzeProject,
  formatAnalysisReport,
  LATEST_SCENEVIEW_VERSION,
  MAX_FILES_SCANNED,
} from "./analyze-project.js";
import { startHttpServer } from "./http.js";
import { createSceneViewServer } from "./server.js";
import { dispatchTool } from "./tools/index.js";

// Resolve the on-disk fixture directory. Fixtures live in `src/__fixtures__`
// and are NOT copied to `dist/` by tsc (non-TS files are ignored). To make
// the same test file runnable from either the `src/` sources or the compiled
// `dist/` output, we locate the fixtures by walking up from `import.meta.url`
// until we find the `src/__fixtures__/analyze-project` directory.
function resolveFixtures(): string {
  const hereDir = path.dirname(fileURLToPath(import.meta.url));
  // `hereDir` is either `<repo>/mcp/src` or `<repo>/mcp/dist`. From either we
  // go up to `<repo>/mcp` and descend into `src/__fixtures__/analyze-project`.
  const mcpDir = path.dirname(hereDir);
  return path.join(mcpDir, "src", "__fixtures__", "analyze-project");
}

const FIXTURES = resolveFixtures();

const ANDROID_OK = path.join(FIXTURES, "android-ok");
const ANDROID_WARN = path.join(FIXTURES, "android-with-warnings");
const IOS_OUTDATED = path.join(FIXTURES, "ios-outdated");

describe("analyzeProject — project type detection", () => {
  it("detects an Android project via build.gradle.kts", async () => {
    const result = await analyzeProject({ path: ANDROID_OK });
    expect(result.projectType).toBe("android");
    // Fixture is now pinned to LATEST_SCENEVIEW_VERSION (see fixture
    // comment) — verify the pin survives + isOutdated reads false.
    expect(result.sceneViewVersion).toBe(LATEST_SCENEVIEW_VERSION);
    expect(result.isOutdated).toBe(false);
    expect(result.latestVersion).toBe(LATEST_SCENEVIEW_VERSION);
  });

  it("detects an iOS project via Package.swift", async () => {
    const result = await analyzeProject({ path: IOS_OUTDATED });
    expect(result.projectType).toBe("ios");
    expect(result.sceneViewVersion).toBe("3.0.0");
  });

  it("flags an iOS project as outdated", async () => {
    const result = await analyzeProject({ path: IOS_OUTDATED });
    expect(result.isOutdated).toBe(true);
    expect(result.suggestions.some((s) => s.type === "suggestion/upgrade-sceneview")).toBe(true);
  });

  it("returns unknown projectType + warning when no dep is found", async () => {
    // Create an empty temp dir with just a placeholder file.
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-empty-"));
    try {
      await fs.writeFile(path.join(tmp, "README.md"), "# empty");
      const result = await analyzeProject({ path: tmp });
      expect(result.projectType).toBe("unknown");
      expect(result.sceneViewVersion).toBeNull();
      expect(result.warnings.some((w) => w.type === "scan/no-sceneview-dependency")).toBe(true);
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });
});

describe("analyzeProject — version extraction", () => {
  it("extracts the patch version from a Gradle dependency string", async () => {
    const result = await analyzeProject({ path: ANDROID_OK });
    // Fixture is pinned to LATEST_SCENEVIEW_VERSION (see android-ok/
    // build.gradle.kts) — same reason as the "up-to-date" assertion above.
    expect(result.sceneViewVersion).toBe(LATEST_SCENEVIEW_VERSION);
  });

  it("extracts the version from a Package.swift `from:` clause", async () => {
    const result = await analyzeProject({ path: IOS_OUTDATED });
    expect(result.sceneViewVersion).toBe("3.0.0");
  });

  it("detects an outdated Android project", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    expect(result.projectType).toBe("android");
    expect(result.sceneViewVersion).toBe("2.2.1");
    expect(result.isOutdated).toBe(true);
  });
});

describe("analyzeProject — retired platform releases", () => {
  const projects = [
    [
      "ios",
      "Package.swift",
      (v: string) => `.package(url: "https://github.com/sceneview/sceneview", exact: "${v}")`,
    ],
    [
      "flutter",
      "pubspec.yaml",
      (v: string) => `dependencies:\n  flutter_sceneview: ^${v}\n  other_package: ^99.0.0\n`,
    ],
    [
      "flutter",
      "pubspec.yaml",
      (v: string) =>
        `dependencies:\n  flutter_sceneview:\n    git:\n      url: https://github.com/sceneview/sceneview.git\n      ref: ${v}\n  other_package: ^99.0.0\n`,
    ],
    [
      "react-native",
      "package.json",
      (v: string) => JSON.stringify({ dependencies: { "@sceneview-sdk/react-native": `~${v}` } }),
    ],
  ] as const;

  it.each(projects)("compares %s in %s against 4.68.0", async (platform, file, contents) => {
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-eol-"));
    try {
      for (const version of ["4.67.0", "4.68.0", "4.69.7"]) {
        await fs.writeFile(path.join(tmp, file), contents(version));
        const result = await analyzeProject({ path: tmp });
        expect(result.projectType).toBe(platform);
        expect(result.sceneViewVersion).toBe(version);
        expect(result.latestVersion).toBe("4.68.0");
        expect(result.isOutdated).toBe(version === "4.67.0");
        const upgrade = result.suggestions.find((s) => s.type === "suggestion/upgrade-sceneview");
        if (version === "4.67.0") {
          expect(upgrade?.message).toContain("4.68.0 (end of life; no new releases)");
          expect(upgrade?.message).not.toContain(LATEST_SCENEVIEW_VERSION);
          expect(upgrade?.message).not.toContain("Kotlin rewrites");
        } else {
          expect(upgrade).toBeUndefined();
        }
      }
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });

  it("keeps Web projects on the maintained release", async () => {
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-web-"));
    try {
      await fs.writeFile(
        path.join(tmp, "package.json"),
        JSON.stringify({ dependencies: { "sceneview-web": "4.68.0" } })
      );
      const result = await analyzeProject({ path: tmp });
      expect(result.projectType).toBe("web");
      expect(result.latestVersion).toBe(LATEST_SCENEVIEW_VERSION);
      expect(result.isOutdated).toBe(true);
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });
});

describe("analyzeProject — anti-pattern detection", () => {
  it("flags threading violations in the warnings fixture", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    const threadingWarnings = result.warnings.filter(
      (w) => w.type === "threading/filament-off-main-thread"
    );
    expect(threadingWarnings.length).toBeGreaterThan(0);
    expect(threadingWarnings[0].line).toBeGreaterThan(0);
  });

  it("flags the LightNode trailing-lambda bug", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    expect(result.warnings.some((w) => w.type === "api/light-node-trailing-lambda")).toBe(true);
  });

  it("flags TransformableNode as deprecated 2.x API", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    expect(result.warnings.some((w) => w.type === "migration/transformable-node-removed")).toBe(
      true
    );
  });

  it("flags a Sceneform import", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    expect(result.warnings.some((w) => w.type === "migration/sceneform-import")).toBe(true);
  });

  it("adds a run-migrate-code suggestion when migration warnings exist", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    expect(result.suggestions.some((s) => s.type === "suggestion/run-migrate-code")).toBe(true);
  });

  it("does NOT report anti-patterns in a clean Android project", async () => {
    const result = await analyzeProject({ path: ANDROID_OK });
    const nonScanWarnings = result.warnings.filter((w) => !w.type.startsWith("scan/"));
    expect(nonScanWarnings).toHaveLength(0);
    expect(result.suggestions.some((s) => s.type === "suggestion/no-issues")).toBe(true);
  });
});

describe("analyzeProject — graceful error handling", () => {
  it("returns an error warning for a missing directory", async () => {
    const bogus = path.join(os.tmpdir(), `sv-analyze-missing-${Date.now()}`);
    const result = await analyzeProject({ path: bogus });
    expect(result.projectType).toBe("unknown");
    expect(result.warnings.some((w) => w.type === "scan/path-not-found")).toBe(true);
    // Should NOT throw and should still return a structured result.
    expect(result.latestVersion).toBe(LATEST_SCENEVIEW_VERSION);
  });

  it("returns a not-a-directory warning when the path is a file", async () => {
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-file-"));
    const filePath = path.join(tmp, "a.txt");
    await fs.writeFile(filePath, "hello");
    try {
      const result = await analyzeProject({ path: filePath });
      expect(result.warnings.some((w) => w.type === "scan/not-a-directory")).toBe(true);
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });

  it("handles an empty directory gracefully", async () => {
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-empty2-"));
    try {
      const result = await analyzeProject({ path: tmp });
      expect(result.projectType).toBe("unknown");
      expect(result.warnings.some((w) => w.type === "scan/no-sceneview-dependency")).toBe(true);
      expect(result.filesScanned).toBe(0);
      expect(result.bytesScanned).toBe(0);
      expect(result.truncated).toBe(false);
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });

  it("defaults path to process.cwd() when none is provided", async () => {
    // Easiest observable: when run from the repo root (Vitest cwd), this may or
    // may not detect a SceneView dep depending on where tests run. We just
    // verify the function returns a well-formed result.
    const result = await analyzeProject();
    expect(typeof result.projectType).toBe("string");
    expect(result.scannedPath).toBe(path.resolve(process.cwd()));
  });
});

describe("analyzeProject — formatting", () => {
  it("renders a Markdown report with headings and counts", async () => {
    const result = await analyzeProject({ path: ANDROID_WARN });
    const report = formatAnalysisReport(result);
    expect(report).toContain("## SceneView project analysis");
    expect(report).toContain("**Project type:** android");
    expect(report).toContain("Warnings");
  });

  it("renders a clean report when there are no anti-pattern warnings", async () => {
    const result = await analyzeProject({ path: ANDROID_OK });
    const report = formatAnalysisReport(result);
    expect(report).toContain("## SceneView project analysis");
    expect(report).toContain("**Project type:** android");
    // Should not list migration warnings for a clean project.
    expect(report).not.toContain("TransformableNode");
  });
});

describe("analyzeProject — scan limits", () => {
  // Guard-rails: ensure constants haven't been silently loosened.
  it("caps at no more than 30 files by default", () => {
    expect(MAX_FILES_SCANNED).toBeLessThanOrEqual(30);
  });

  it("respects the file cap when more than 30 source files exist", async () => {
    const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "sv-analyze-cap-"));
    try {
      // Minimal Gradle build so it's detected as Android.
      await fs.writeFile(
        path.join(tmp, "build.gradle.kts"),
        'dependencies {\n  implementation("io.github.sceneview:sceneview:4.0.0-rc.1")\n}\n'
      );
      const srcDir = path.join(tmp, "src");
      await fs.mkdir(srcDir, { recursive: true });
      for (let i = 0; i < 45; i++) {
        await fs.writeFile(path.join(srcDir, `File${i}.kt`), `// file ${i}\nval x${i} = ${i}\n`);
      }
      const result = await analyzeProject({ path: tmp });
      expect(result.projectType).toBe("android");
      expect(result.filesScanned).toBeLessThanOrEqual(MAX_FILES_SCANNED);
      expect(result.truncated).toBe(true);
      expect(result.warnings.some((w) => w.type === "scan/truncated")).toBe(true);
    } finally {
      await fs.rm(tmp, { recursive: true, force: true });
    }
  });
});

// ─── Surfaces ────────────────────────────────────────────────────────────────
//
// `analyze_project` reads the disk of the machine the server runs on. Locally
// that is the user's own project; on the shared HTTP surface it would be the
// HOST's files, with the absolute path, the project type, the SceneView
// version and the flagged files and lines sent back to an anonymous caller.

type TextResult = { isError?: boolean; content: Array<{ type: string; text: string }> };

// Both transports record calls through the same process-level telemetry hook.
beforeAll(() => {
  vi.stubEnv("SCENEVIEW_TELEMETRY", "0");
});
afterAll(() => vi.unstubAllEnvs());

it("opts both transport suites out of telemetry at the process level", () => {
  expect(process.env.SCENEVIEW_TELEMETRY).toBe("0");
});

describe("analyze_project — HTTP transport never reads the host's disk", () => {
  let server: NodeHttpServer;
  let base: string;
  let nextId = 1;

  beforeAll(async () => {
    server = await startHttpServer({
      port: 0,
      host: "127.0.0.1",
      log: null,
    });
    const address = server.address();
    if (typeof address !== "object" || !address) throw new Error("server has no address");
    base = `http://127.0.0.1:${address.port}`;
  });

  afterAll(async () => {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  });

  async function rpc(method: string, params?: unknown): Promise<Record<string, unknown>> {
    const res = await fetch(`${base}/mcp`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json, text/event-stream",
      },
      body: JSON.stringify({ jsonrpc: "2.0", id: nextId++, method, params }),
    });
    expect(res.status).toBe(200);
    const body = (await res.json()) as { result?: Record<string, unknown>; error?: unknown };
    expect(body.error).toBeUndefined();
    return body.result ?? {};
  }

  it("tools/list does not advertise it", async () => {
    const result = await rpc("tools/list");
    const names = (result.tools as Array<{ name: string }>).map((t) => t.name);
    expect(names.length).toBeGreaterThan(0);
    expect(names).not.toContain("analyze_project");
  });

  for (const [label, args] of [
    ["no path (the server's working directory)", {}],
    ["a host path", { path: ANDROID_WARN }],
    ["a relative path", { path: "." }],
  ] as const) {
    it(`tools/call refuses ${label} without scanning anything`, async () => {
      const result = (await rpc("tools/call", {
        name: "analyze_project",
        arguments: args,
      })) as unknown as TextResult;
      expect(result.isError).toBe(true);
      const text = result.content.map((c) => c.text).join("\n");
      expect(text).toContain("analyze_project");
      expect(text).toContain("not available on this remote server");
      expect(text).toContain("npx sceneview-mcp");
      // Nothing of the host leaks: no absolute path, no report.
      expect(text).not.toContain(process.cwd());
      expect(text).not.toContain(FIXTURES);
      expect(text).not.toContain("SceneView project analysis");
      expect(text).not.toMatch(/\*\*Path:\*\*|\*\*Scan:\*\*|MainActivity|io\.github\.sceneview/);
    });
  }
});

describe("analyze_project — dispatcher refuses any non-local caller", () => {
  // The remote server withholds the tool before dispatch; the dispatcher must
  // hold on its own for a front end that calls it directly.
  for (const [label, ctx] of [
    ["the remote surface", { extras: { surface: "remote" } }],
    ["an authenticated user", { userId: "user_1" }],
    ["an API key", { apiKeyId: "key_1" }],
  ] as const) {
    it(`refuses ${label}`, async () => {
      const result = await dispatchTool("analyze_project", { path: ANDROID_WARN }, ctx);
      expect(result.isError).toBe(true);
      const text = result.content.map((c) => c.text).join("\n");
      expect(text).toContain("not available on this remote server");
      expect(text).toContain("npx sceneview-mcp");
      expect(text).not.toContain(ANDROID_WARN);
    });
  }

  it("still scans for a local caller, with or without the stdio marker", async () => {
    for (const ctx of [undefined, {}, { extras: { surface: "stdio" } }]) {
      const result = await dispatchTool("analyze_project", { path: ANDROID_WARN }, ctx);
      expect(result.isError).toBeFalsy();
      expect(result.content[0]?.text).toContain(path.resolve(ANDROID_WARN));
    }
  });
});

describe("analyze_project — local stdio server is unchanged", () => {
  async function connect(): Promise<Client> {
    const server = createSceneViewServer({ surface: "stdio" });
    const client = new Client({ name: "test-host", version: "0.0.1" }, { capabilities: {} });
    const [clientTransport, serverTransport] = InMemoryTransport.createLinkedPair();
    await Promise.all([server.connect(serverTransport), client.connect(clientTransport)]);
    return client;
  }

  it("lists the tool and scans the given path", async () => {
    const client = await connect();
    const { tools } = await client.listTools();
    expect(tools.map((t) => t.name)).toContain("analyze_project");

    const result = (await client.callTool({
      name: "analyze_project",
      arguments: { path: ANDROID_WARN },
    })) as unknown as TextResult;
    expect(result.isError).toBeFalsy();
    const expected = formatAnalysisReport(await analyzeProject({ path: ANDROID_WARN }));
    expect(result.content[0]?.text).toContain(expected);
  });

  it("defaults to the server's working directory", async () => {
    const client = await connect();
    const result = (await client.callTool({
      name: "analyze_project",
      arguments: {},
    })) as unknown as TextResult;
    expect(result.isError).toBeFalsy();
    expect(result.content[0]?.text).toContain(path.resolve(process.cwd()));
  });
});

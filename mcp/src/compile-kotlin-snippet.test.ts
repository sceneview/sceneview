import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { parseDiagnostics } from "./compile-kotlin-snippet.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { remoteToolDefinitions } from "./server.js";
import { dispatchTool, getToolDefinition } from "./tools/index.js";
import { sceneViewSymbols, validateCode } from "./validator.js";

// Neither the JDK probe nor Gradle can spawn, even on Android CI hosts.
const exec = vi.hoisted(() => vi.fn());
vi.mock("node:child_process", () => ({ execFile: exec }));

const name = "compile_kotlin_snippet";
const sdk = mkdtempSync(join(tmpdir(), "mock-android-"));
const properties = readFileSync(
  new URL("../dist/witness/gradle.properties", import.meta.url),
  "utf8"
);
const platformName = `android-${/^sdk=(\d+)/m.exec(properties)?.[1]}`;
const platform = join(sdk, "platforms", platformName);
mkdirSync(platform, { recursive: true });
writeFileSync(join(platform, "android.jar"), "");
const code = `import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable fun Viewer() {
  SceneView {
    rememberModelInstance(modelLoader, "chair.glb")?.let {
      ModelNode(modelInstance = it, scaleToUnit = 1f)
    }
  }
}`;
const errorLine =
  "e: file:///tmp/a%20b/app/src/main/java/Snippet.kt:8:37 No parameter with name 'scaleToUnit' found.";
const source = (dir: string) => join(dir, "app/src/main/java/Snippet.kt");

beforeEach(() => {
  vi.stubEnv("ANDROID_HOME", sdk);
  vi.stubEnv("ANDROID_SDK_ROOT", undefined);
  vi.stubEnv("JAVA_HOME", undefined);
  exec.mockReset().mockImplementation((_file, args, _opts, done) => {
    done(null, args.includes("--list-modules") ? "jdk.compiler@21.0.2" : "BUILD SUCCESSFUL", "");
  });
});

afterEach(() => vi.unstubAllEnvs());
afterAll(() => rmSync(sdk, { recursive: true, force: true }));

describe("Kotlin diagnostics", () => {
  it("keeps the severity and wording of SceneView Gradle diagnostics", () => {
    // Captured Android demo diagnostics with the source paths anonymized.
    const output = `e: file:///tmp/app/Snippet.kt:391:16 @Composable invocations can only happen from the context of a @Composable function
w: file:///tmp/app/Snippet.kt:811:88 Unnecessary safe call on a non-null receiver of type 'StreamedModel'.`;
    expect(parseDiagnostics(output)).toMatchObject([
      {
        severity: "error",
        line: 391,
        column: 16,
        message: expect.stringMatching(/^@Composable invocations/),
      },
      {
        severity: "warning",
        line: 811,
        column: 88,
        message: expect.stringContaining("'StreamedModel'."),
      },
    ]);
  });

  it("maps K2 Gradle, older Gradle and kotlinc locations to the submitted file", () => {
    expect(
      parseDiagnostics(
        [
          "> Task :app:compileDebugKotlin FAILED",
          errorLine,
          "w: /tmp/Snippet.kt: (7, 5): Variable 'model' is never used",
          "C:\\src\\Snippet.kt:2:9: error: unresolved reference: Foo",
          "Snippet.kt:4:2: warning: unreachable code",
          "e: file:///tmp/Other.kt:3:4 Other project error",
          "FAILURE: Build failed with an exception.",
        ].join("\r\n")
      )
    ).toEqual([
      {
        file: "Snippet.kt",
        line: 8,
        column: 37,
        severity: "error",
        message: "No parameter with name 'scaleToUnit' found.",
      },
      {
        file: "Snippet.kt",
        line: 7,
        column: 5,
        severity: "warning",
        message: "Variable 'model' is never used",
      },
      {
        file: "Snippet.kt",
        line: 2,
        column: 9,
        severity: "error",
        message: "unresolved reference: Foo",
      },
      { file: "Snippet.kt", line: 4, column: 2, severity: "warning", message: "unreachable code" },
    ]);
  });

  it("exposes a feature dropped by a rewrite despite aliases, unused imports, literals and comments", () => {
    const ar = `import io.github.sceneview.ar.ARSceneView as ViewAR
import io.github.sceneview.ar.node.AnchorNode
fun Example() { ViewAR { AnchorNode(anchor = anchor) {} } }`;
    expect(sceneViewSymbols(ar)).toEqual(["ARSceneView", "AnchorNode"]);
    expect(
      sceneViewSymbols(
        ar.replace("AnchorNode(anchor = anchor) {}", '/* AnchorNode() */ "AnchorNode" // ModelNode')
      )
    ).toEqual(["ARSceneView"]);
    expect(sceneViewSymbols('fun SceneView() {}\nval text = """ModelNode()"""')).toEqual([]);
  });

  it("drops a ModelNode commented out after a nested Kotlin block comment", () => {
    const before = "SceneView { ModelNode(modelInstance = it) }";
    const after = `val marker = "/*"
      SceneView {
        /* // disabled
           /* pending fix */ ModelNode(modelInstance = it)
        */
        CubeNode()
      }`;
    expect(sceneViewSymbols(before)).toEqual(["ModelNode", "SceneView"]);
    expect(sceneViewSymbols(after)).toEqual(["CubeNode", "SceneView"]);
  });
});

describe(name, () => {
  it("is discoverable only locally and refuses remote and authenticated callers before probing", async () => {
    expect(getToolDefinition(name)?.annotations).toMatchObject({
      readOnlyHint: false,
      openWorldHint: true,
    });
    expect(remoteToolDefinitions().map((t) => t.name)).not.toContain(name);
    for (const ctx of [
      { extras: { surface: "remote" } },
      { userId: "user" },
      { apiKeyId: "key" },
    ]) {
      const result = await dispatchTool(name, { code }, ctx);
      expect(result.isError).toBe(true);
      expect(result.content[0].text).toContain("npx sceneview-mcp");
    }
    await dispatchTool("validate_code", { code });
    expect(exec).not.toHaveBeenCalled();
  });

  it.each([
    { code: "" },
    { version: "3.2.0" },
    { version: "4.1.0 -Ievil" },
    { artifact: ":app:assemble" },
    { timeoutMs: 0 },
    { timeoutMs: 1.1 },
  ])("rejects invalid input %j", async (args) => {
    expect((await dispatchTool(name, { code, ...args })).isError).toBe(true);
    expect(exec).not.toHaveBeenCalled();
  });

  it("reports static findings without an SDK or the required platform", async () => {
    const bad = "import io.github.sceneview.NoSuchNode";
    for (const home of [undefined, platform]) {
      vi.stubEnv("ANDROID_HOME", home);
      const result = await dispatchTool(name, { code: bad });
      expect(result.content[0].text).toContain("not available here");
      expect(result.structuredContent).toMatchObject({
        status: "unavailable",
        reason: expect.stringContaining("ANDROID_HOME"),
        durationMs: expect.any(Number),
        staticFindings: validateCode(bad),
      });
      expect(validateCode(bad).length).toBeGreaterThan(0);
    }
    expect(exec).not.toHaveBeenCalled();
  });

  it("accepts an SDK with only the dotted base platform (e.g. android-37.0)", async () => {
    const home = join(sdk, "dotted");
    const base = join(home, "platforms", `${platformName}.0`);
    mkdirSync(base, { recursive: true });
    writeFileSync(join(base, "android.jar"), "");
    vi.stubEnv("ANDROID_HOME", home);
    expect((await dispatchTool(name, { code })).structuredContent?.status).toBe("pass");
  });

  it.each([
    [{ code: "ENOENT" }, ""],
    [null, "java.base@21"],
    [null, "jdk.compiler@17"],
  ])("requires a working JDK (%j, %s)", async (err, modules) => {
    exec.mockImplementationOnce((_file, _args, _options, done) => done(err, modules, ""));
    const result = await dispatchTool(name, { code });
    expect(result.structuredContent).toMatchObject({
      status: "unavailable",
      reason: expect.stringContaining("JAVA_HOME"),
    });
    expect(exec).toHaveBeenCalledTimes(1);
  });

  it("compiles verbatim, warms the same project and preserves symbols across one fix", async () => {
    vi.stubEnv("ANDROID_HOME", undefined);
    vi.stubEnv("ANDROID_SDK_ROOT", sdk);
    const attempts: string[] = [];
    exec.mockImplementation((_file, args, opts, done) => {
      if (args[0] === "--list-modules") return done(null, "jdk.compiler@21", "");
      attempts.push(readFileSync(source(opts.cwd), "utf8"));
      if (attempts.length === 1) return done({ code: 1 }, "", errorLine);
      done(null, "w: file:///tmp/Snippet.kt:5:17 Unused parameter", "");
    });
    const first = await dispatchTool(name, { code });
    expect(first.structuredContent).toMatchObject({
      status: "fail",
      symbols: ["ModelNode", "SceneView", "rememberModelInstance"],
      diagnostics: [{ line: 8, column: 37 }],
      version: LATEST_SCENEVIEW_RELEASE,
    });
    expect(first.content[0].text).toContain("Snippet.kt:8:37");
    const [, args, opts] = exec.mock.calls[1];
    expect(args).toEqual([
      "-jar",
      "gradle/wrapper/gradle-wrapper.jar",
      "--daemon",
      "--console=plain",
      "-Pandroid.builtInKotlin=false",
      "-Pandroid.newDsl=false",
      `-Psv=${LATEST_SCENEVIEW_RELEASE}`,
      "-Partifact=sceneview",
      ":app:compileDebugKotlin",
    ]);
    expect(opts.env.ANDROID_HOME).toBe(sdk);
    expect(opts.timeout).toBeLessThanOrEqual(90000);
    expect(existsSync(source(opts.cwd))).toBe(false);
    const fixed = code.replace("scaleToUnit", "scaleToUnits");
    const second = await dispatchTool(name, { code: fixed });
    expect(exec.mock.calls[3][2].cwd).toBe(opts.cwd);
    expect(attempts).toEqual([code, fixed]);
    expect(second.structuredContent).toMatchObject({
      status: "pass",
      symbols: first.structuredContent?.symbols,
      diagnostics: [{ severity: "warning" }],
    });
  });

  it("passes explicit AR and version options, sharing one deadline across the probe and build", async () => {
    exec.mockImplementation((_file, args, _opts, done) => {
      if (args.includes("--list-modules")) return done(null, "jdk.compiler@21", "");
      done({ killed: true }, "", "");
    });
    const result = await dispatchTool(name, {
      code,
      artifact: "arsceneview",
      version: "4.79.0",
      timeoutMs: 5000,
    });
    const [, args, opts] = exec.mock.calls[1];
    expect(args).toEqual(expect.arrayContaining(["-Psv=4.79.0", "-Partifact=arsceneview"]));
    expect(opts.timeout).toBeLessThanOrEqual(exec.mock.calls[0][2].timeout);
    expect(opts.timeout).toBeLessThanOrEqual(5000);
    expect(opts.killSignal).toBe("SIGKILL");
    expect(result.structuredContent).toMatchObject({
      status: "timeout",
      staticFindings: validateCode(code),
    });
    expect(existsSync(source(opts.cwd))).toBe(false);
    await dispatchTool(name, { code });
    expect(exec.mock.calls[3][2].cwd).not.toBe(opts.cwd);
  });

  it("reclaims timed-out build outputs without deleting the retry's project", async () => {
    vi.useFakeTimers();
    try {
      exec.mockImplementationOnce((_file, _args, _opts, done) => done(null, "jdk.compiler@21", ""));
      exec.mockImplementationOnce((_file, _args, _opts, done) => done({ killed: true }, "", ""));
      expect((await dispatchTool(name, { code })).structuredContent?.status).toBe("timeout");
      const abandoned = exec.mock.calls[1][2].cwd;
      expect(existsSync(source(abandoned))).toBe(false);
      // The daemon can still flush outputs after the wrapper exits.
      mkdirSync(join(abandoned, "app/build"), { recursive: true });
      writeFileSync(join(abandoned, "app/build/output"), "late output");
      expect((await dispatchTool(name, { code })).structuredContent?.status).toBe("pass");
      const retry = exec.mock.calls[3][2].cwd;
      expect(retry).not.toBe(abandoned);
      await vi.advanceTimersByTimeAsync(60_000);
      await vi.waitFor(() => expect(existsSync(abandoned)).toBe(false));
      expect(existsSync(retry)).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it("isolates overlapping calls and deletes both sources", async () => {
    const projects: string[] = [];
    const snapshots: string[] = [];
    exec.mockImplementation((_file, args, opts, done) => {
      if (args.includes("--list-modules")) return done(null, "jdk.compiler@21", "");
      projects.push(opts.cwd);
      queueMicrotask(() => {
        snapshots.push(readFileSync(source(opts.cwd), "utf8"));
        done(null, "BUILD SUCCESSFUL", "");
      });
    });
    const files = ["fun first() {}", "fun second() {}"];
    await Promise.all(files.map((code) => dispatchTool(name, { code })));
    expect(new Set(projects).size).toBe(2);
    expect(snapshots).toEqual(files);
    expect(projects.some((dir) => existsSync(source(dir)))).toBe(false);
  });

  it.each(["NO-SOURCE", "SKIPPED"])(
    "never reports a pass when compileDebugKotlin is %s",
    async (state) => {
      exec.mockImplementation((_file, args, _opts, done) => {
        if (args.includes("--list-modules")) return done(null, "jdk.compiler@21", "");
        done(null, `> Task :app:compileDebugKotlin ${state}\nBUILD SUCCESSFUL`, "");
      });
      expect((await dispatchTool(name, { code })).structuredContent?.status).toBe("unavailable");
    }
  );

  it("distinguishes dependency failures from compiler rejection without exposing build logs", async () => {
    exec.mockImplementation((_file, args, _opts, done) => {
      if (args.includes("--list-modules")) return done(null, "jdk.compiler@21", "");
      done({ code: 1 }, "", "Could not resolve internal.maven.example");
    });
    const result = await dispatchTool(name, { code });
    expect(result.structuredContent).toMatchObject({ status: "unavailable", diagnostics: [] });
    expect(result.content[0].text).not.toContain("internal.maven.example");
  });
});

import { execFile } from "node:child_process";
import {
  cpSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rm,
  rmSync,
  writeFileSync,
} from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { performance } from "node:perf_hooks";
import { fileURLToPath } from "node:url";

const template = fileURLToPath(new URL("../dist/witness/", import.meta.url));
const idle: string[] = [];
let cacheRoot: string | undefined;

// Private to this server process. Overlapping calls never share a source file,
// and a cancelled daemon build cannot see a subsequent caller's snippet.
function acquireProject(): string {
  const cached = idle.pop();
  if (cached) return cached;
  if (!cacheRoot) {
    const root = mkdtempSync(join(tmpdir(), "sceneview-mcp-"));
    cacheRoot = root;
    process.once("exit", () => {
      try {
        rmSync(root, { recursive: true, force: true });
      } catch {
        // A cancelled Gradle build can still hold a file lock at shutdown.
      }
    });
  }
  const dir = mkdtempSync(join(cacheRoot, "witness-"));
  cpSync(template, dir, { recursive: true });
  mkdirSync(join(dir, "app/src/main/java"), { recursive: true });
  return dir;
}

function retireProject(project: string): void {
  // The wrapper has exited, but the daemon may still be cancelling the build.
  // Give it time to release files and retry transient locks off the request path.
  setTimeout(() => {
    rm(project, { recursive: true, force: true, maxRetries: 5, retryDelay: 1000 }, () => {
      // The cache root cleanup at exit covers any remaining locked files.
    });
  }, 30_000).unref();
}

export type WitnessResult =
  | { status: "completed"; success: boolean; output: string }
  | { status: "unavailable" | "timeout"; reason: string };

export async function runWitness(
  code: string,
  artifact: string,
  version: string,
  deadline: number
): Promise<WitnessResult> {
  const timeout = {
    status: "timeout",
    reason: "Local Kotlin check exceeded its time limit.",
  } as const;
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (!sdk) {
    return {
      status: "unavailable",
      reason: "Set ANDROID_HOME or ANDROID_SDK_ROOT to the Android SDK.",
    };
  }

  const java = process.env.JAVA_HOME
    ? join(process.env.JAVA_HOME, "bin", process.platform === "win32" ? "java.exe" : "java")
    : "java";
  function run(args: string[], cwd?: string): Promise<WitnessResult> {
    const remaining = Math.floor(deadline - performance.now());
    if (remaining <= 0) return Promise.resolve(timeout);
    return new Promise((resolve) => {
      execFile(
        java,
        args,
        {
          cwd,
          env: { ...process.env, ANDROID_HOME: sdk, ANDROID_SDK_ROOT: sdk },
          timeout: remaining,
          killSignal: "SIGKILL",
          maxBuffer: 1024 * 1024,
          windowsHide: true,
        },
        (error, stdout, stderr) => {
          if (error?.killed || performance.now() >= deadline) return resolve(timeout);
          if (error && typeof error.code !== "number") {
            return resolve({
              status: "unavailable",
              reason: "Could not run Java. Check JAVA_HOME and PATH.",
            });
          }
          resolve({ status: "completed", success: !error, output: `${stdout}\n${stderr}` });
        }
      );
    });
  }

  try {
    const properties = readFileSync(join(template, "gradle.properties"), "utf8");
    const platform = /^sdk=(\d+)/m.exec(properties)?.[1];
    const jvm = /^jvm=(\d+)/m.exec(properties)?.[1];
    if (!platform || !jvm) throw new Error("Missing witness toolchain");
    const hasPlatform = [platform, `${platform}.0`].some((id) =>
      existsSync(join(sdk, "platforms", `android-${id}`, "android.jar"))
    );
    if (!hasPlatform) {
      return {
        status: "unavailable",
        reason: `Install Android SDK Platform ${platform} and check ANDROID_HOME or ANDROID_SDK_ROOT.`,
      };
    }
    const probe = await run(["--list-modules"]);
    if (probe.status !== "completed") return probe;
    const compiler = /^jdk\.compiler@(\d+)/m.exec(probe.output);
    if (!probe.success || !compiler || Number(compiler[1]) < Number(jvm)) {
      return {
        status: "unavailable",
        reason: `Use a full JDK ${jvm} or newer via JAVA_HOME or PATH.`,
      };
    }

    const project = acquireProject();
    const source = join(project, "app/src/main/java/Snippet.kt");
    try {
      writeFileSync(source, code, "utf8");
      const result = await run(
        [
          "-jar",
          "gradle/wrapper/gradle-wrapper.jar",
          "--daemon",
          "--console=plain",
          "-Pandroid.builtInKotlin=false",
          "-Pandroid.newDsl=false",
          `-Psv=${version}`,
          `-Partifact=${artifact}`,
          ":app:compileDebugKotlin",
        ],
        project
      );
      if (result.status === "completed") {
        idle.push(project);
        if (/:app:compileDebugKotlin (?:NO-SOURCE|SKIPPED)/.test(result.output)) {
          return { status: "unavailable", reason: "Gradle skipped Kotlin compilation." };
        }
      } else {
        retireProject(project);
      }
      return result;
    } finally {
      rmSync(source, { force: true });
    }
  } catch {
    return {
      status: "unavailable",
      reason:
        "Could not prepare or run the bundled project. Check the MCP installation and temporary directory.",
    };
  }
}

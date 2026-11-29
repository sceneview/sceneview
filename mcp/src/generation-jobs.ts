import { createHash, randomUUID } from "node:crypto";
import {
  chmodSync,
  linkSync,
  mkdirSync,
  readFileSync,
  renameSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import type { GenerateProvider, GenerateQuality } from "./generate-model.js";

const UUID = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
const installationId = new RegExp(`^${UUID}$`, "i");
const jobIdPattern = new RegExp(`^mf-[0-9]{13}-${UUID}$`);

function configDir(): string {
  return join(process.env.XDG_CONFIG_HOME || join(homedir(), ".config"), "sceneview-mcp");
}

function readText(path: string): string | undefined {
  try {
    return readFileSync(path, "utf8");
  } catch (err) {
    if ((err as NodeJS.ErrnoException).code === "ENOENT") return undefined;
    throw err;
  }
}

// A link publishes a complete file exactly once, including across processes.
// A crash before publication can leave a private temp file, never a partial record.
function writeRecord(path: string, data: object, replace = false): boolean {
  mkdirSync(dirname(path), { recursive: true, mode: 0o700 });
  const temp = join(dirname(path), `.pending-${randomUUID()}`);
  writeFileSync(temp, JSON.stringify(data), { flag: "wx", mode: 0o600 });
  try {
    if (replace) {
      renameSync(temp, path);
      return true;
    }
    try {
      linkSync(temp, path);
      return true;
    } catch (err) {
      if ((err as NodeJS.ErrnoException).code === "EEXIST") return false;
      throw err;
    }
  } finally {
    rmSync(temp, { force: true });
  }
}

/** Shared by opt-out telemetry and free generation. Never substitute a process-only ID. */
export function getInstallId(): string {
  const dir = configDir();
  const path = join(dir, "install.json");
  let record = readText(path);
  if (record === undefined) {
    const legacy = readText(join(dir, "install-id"))?.trim();
    if (legacy !== undefined && !installationId.test(legacy))
      throw new Error("Invalid legacy installation ID.");
    writeRecord(path, { installId: legacy ?? randomUUID(), createdAt: new Date().toISOString() });
    record = readFileSync(path, "utf8");
  }
  const id = JSON.parse(record)?.installId;
  if (typeof id !== "string" || !installationId.test(id))
    throw new Error("Invalid installation ID in install.json.");
  // Previous telemetry versions created this file using the process umask.
  chmodSync(path, 0o600);
  return id;
}

export interface GenerationInput {
  prompt?: string;
  imageUrl?: string;
  quality: GenerateQuality;
  provider?: GenerateProvider;
  requestId?: string;
}

export interface GenerationJob extends GenerationInput {
  jobId: string;
  provider: GenerateProvider;
  version: string;
  installId?: string;
}

function jobDir(jobId: string): string {
  if (!jobIdPattern.test(jobId)) throw new Error("Invalid generation jobId.");
  return join(configDir(), "jobs", jobId);
}

function indexPath(kind: string, fields: unknown[]): string {
  const hash = createHash("sha256").update(JSON.stringify(fields)).digest("hex");
  return join(configDir(), "jobs", kind, hash);
}

function signature(input: GenerationInput, provider: GenerateProvider) {
  return [
    provider,
    provider === "free" ? null : input.quality,
    input.prompt?.trim() ?? null,
    input.imageUrl ?? null,
  ];
}

/** Pin the automatic provider across changes to the local configuration.
 * The operation itself has one index whether that provider was implicit or explicit.
 */
function automaticProvider(
  input: GenerationInput,
  select: () => GenerateProvider
): GenerateProvider {
  const path = indexPath("defaults", [
    input.quality,
    input.prompt?.trim() ?? null,
    input.imageUrl ?? null,
  ]);
  let raw = readText(path);
  if (raw === undefined) {
    writeRecord(path, { provider: select() });
    raw = readFileSync(path, "utf8");
  }
  return JSON.parse(raw).provider;
}

/** Both the request index and the jobId resolve to the same immutable record. */
export function openGenerationJob(
  input: GenerationInput,
  select: (pinned?: GenerateProvider) => GenerateProvider,
  version: string
): GenerationJob {
  let provider = input.provider;
  let path: string;
  if (input.requestId !== undefined) {
    path = indexPath("requests", ["requestId", input.requestId]);
  } else {
    provider ??= automaticProvider(input, select);
    path = indexPath("requests", ["input", ...signature(input, provider)]);
  }
  let raw = readText(path);
  if (raw === undefined) {
    // select validates a new request. With an automatic provider a prior invocation
    // may have stopped after pinning it, before the immutable request was published.
    const chosen = select(provider);
    writeRecord(path, {
      ...input,
      provider: chosen,
      quality: chosen === "free" ? "fast" : input.quality,
      jobId: `mf-${Date.now()}-${randomUUID()}`,
      version,
      installId: chosen === "free" ? getInstallId() : undefined,
    } satisfies GenerationJob);
    raw = readFileSync(path, "utf8");
  }
  const job: GenerationJob = JSON.parse(raw);
  if (
    JSON.stringify(signature(input, provider ?? job.provider)) !==
    JSON.stringify(signature(job, job.provider))
  ) {
    throw new Error("This requestId already belongs to another generation input.");
  }
  const dir = jobDir(job.jobId);
  mkdirSync(dir, { recursive: true, mode: 0o700 });
  try {
    linkSync(path, join(dir, "request.json"));
  } catch (err) {
    if ((err as NodeJS.ErrnoException).code !== "EEXIST") throw err;
  }
  return job;
}

export function loadGenerationJob(jobId: string): GenerationJob {
  const raw = readText(join(jobDir(jobId), "request.json"));
  if (raw === undefined)
    throw new Error("Unknown local jobId. Resume on the installation that created it.");
  const job = JSON.parse(raw) as GenerationJob;
  if (job.jobId !== jobId) throw new Error("The local generation record does not match the jobId.");
  return job;
}

function stepPath(job: GenerationJob, step: string): string {
  return join(jobDir(job.jobId), `${step}.json`);
}

export function readStep<T>(job: GenerationJob, step: string): T | undefined {
  const raw = readText(stepPath(job, step));
  return raw === undefined ? undefined : JSON.parse(raw);
}

/** Before a non-idempotent call, only the process that acquired the claim may send it. */
export function claimStep(job: GenerationJob, step: string, data: object): boolean {
  return writeRecord(stepPath(job, step), data);
}

export function saveStep(job: GenerationJob, step: string, data: object): void {
  writeRecord(stepPath(job, step), data, true);
}

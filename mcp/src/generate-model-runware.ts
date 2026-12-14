import { createHash, randomUUID } from "node:crypto";
import type { GenerateModelError, GenerateModelResult, GenerateQuality } from "./generate-model.js";
import {
  claimStep,
  type GenerationJob,
  readStep,
  releaseRefusedStep,
  saveStep,
} from "./generation-jobs.js";

export const RUNWARE_ENDPOINT = "https://api.runware.ai/v1";
export const RUNWARE_KEYS_URL = "https://my.runware.ai/keys";
export const TRELLIS_MODEL = "microsoft:trellis-2@4b";
export const CONCEPT_IMAGE_MODEL = "runware:100@1"; // FLUX.1 [schnell]

/** Prompt suffix that gives TRELLIS.2 a clean, single-object input image. */
const CONCEPT_SUFFIX =
  "single object, centered, full view, plain white background, soft studio lighting, no text";

export const TRELLIS_TIERS = {
  fast: { resolution: 1024, label: "fast (TRELLIS.2 1024³ on Runware)" },
  hd: { resolution: 1536, label: "hd (TRELLIS.2 1536³ on Runware)" },
} as const;

export const TRELLIS_LICENSE =
  "Generated with your own Runware API key — TRELLIS.2 weights are MIT-licensed (Microsoft) and usage follows Runware's terms (https://runware.ai/terms).";

export const TRELLIS_ATTRIBUTION = "TRELLIS.2 (Microsoft) via Runware (https://runware.ai)";

const POLL_AFTER_MS = 5000;

interface RunwareRow {
  taskType?: string;
  taskUUID?: string;
  status?: string;
  progress?: number;
  imageURL?: string;
  outputs?: { files?: Array<{ uuid?: string; url?: string }> };
  cost?: number;
}

interface RunwareError {
  taskType?: string;
  code?: string;
  message?: string;
  taskUUID?: string;
}

interface RunwareEnvelope {
  data?: RunwareRow[];
  errors?: RunwareError[];
  error?: RunwareError | string;
}

/** Build the TRELLIS.2 `3dInference` task. Exported for tests. */
export function buildTrellisTask(
  taskUUID: string,
  imageUrl: string,
  quality: GenerateQuality
): Record<string, unknown> {
  return {
    taskType: "3dInference",
    taskUUID,
    model: TRELLIS_MODEL,
    deliveryMethod: "async",
    includeCost: true,
    outputFormat: "GLB",
    settings: { resolution: TRELLIS_TIERS[quality].resolution, remesh: true },
    inputs: { image: imageUrl },
  };
}

/** Build the FLUX.1 [schnell] concept-image task for text→3D. Exported for tests. */
export function buildConceptTask(taskUUID: string, prompt: string): Record<string, unknown> {
  return {
    taskType: "imageInference",
    deliveryMethod: "async",
    taskUUID,
    model: CONCEPT_IMAGE_MODEL,
    positivePrompt: `${prompt.trim()}, ${CONCEPT_SUFFIX}`,
    width: 1024,
    height: 1024,
    numberResults: 1,
    includeCost: true,
  };
}

type Phase = "concept" | "model";
interface Intent {
  taskUUID: string;
  // Only the concept claim has a fingerprint. Status reads accept any key.
  keyFingerprint?: string;
}
interface Asset extends Intent {
  url: string;
  cost?: number;
}
type StepResult = { ok: true; asset: Asset } | GenerateModelError;

function costOf(row?: RunwareRow): number | undefined {
  return typeof row?.cost === "number" && Number.isFinite(row.cost) && row.cost >= 0
    ? row.cost
    : undefined;
}

// Only classify a refusal from the submission itself. A getResponse error
// describes the lookup, even if the HTTP status and provider code match.
const refusalReasons: Record<string, GenerateModelError["code"]> = {
  invalidapikey: "unauthorized",
  unauthorized: "unauthorized",
  insufficientcredits: "unavailable",
  insufficientbalance: "unavailable",
  paymentrequired: "unavailable",
  ratelimit: "rate_limited",
  ratelimitexceeded: "rate_limited",
  toomanyrequests: "rate_limited",
  quotaexceeded: "rate_limited",
  invalidimage: "invalid_input",
  invalidinput: "invalid_input",
  invalidparameter: "invalid_input",
};
function runwareRefusal(
  status: number,
  body: RunwareEnvelope | null,
  taskUUID: string,
  taskType: unknown
): string | undefined {
  if (
    !body ||
    typeof body !== "object" ||
    Array.isArray(body) ||
    Object.keys(body).some((k) => !["data", "error", "errors"].includes(k)) ||
    (body.data !== undefined && (!Array.isArray(body.data) || body.data.length)) ||
    (body.errors !== undefined && !Array.isArray(body.errors))
  )
    return;
  const errors: (RunwareError | string)[] = [...(body.errors ?? [])];
  if (body.error !== undefined) errors.push(body.error);
  let firstReason: string | undefined;
  for (const diagnostic of errors) {
    const error = typeof diagnostic === "string" ? { code: diagnostic } : diagnostic;
    if (
      !error ||
      typeof error !== "object" ||
      typeof error.code !== "string" ||
      (error.message !== undefined &&
        (typeof error.message !== "string" ||
          /\b(?:accepted|charged|billed|processing|completed|succeeded)\b/i.test(error.message))) ||
      Object.keys(error).some(
        (k) =>
          !["code", "message", "taskUUID", "taskType", "parameter", "documentation"].includes(k)
      ) ||
      (error.taskUUID !== undefined && error.taskUUID !== taskUUID) ||
      (error.taskType !== undefined && error.taskType !== taskType)
    )
      return;
    const reason = error.code.toLowerCase().replace(/[ _-]/g, "");
    if (!Object.hasOwn(refusalReasons, reason)) return;
    const code = refusalReasons[reason];
    if (
      !(
        status === 200 ||
        status === 400 ||
        (code === "invalid_input" && status === 422) ||
        (code === "unauthorized" && [401, 403].includes(status)) ||
        (code === "unavailable" && [402, 403].includes(status)) ||
        (code === "rate_limited" && status === 429)
      )
    )
      return;
    firstReason ??= reason;
  }
  return firstReason;
}

async function advanceStep(
  job: GenerationJob,
  apiKey: string,
  phase: Phase,
  source: string
): Promise<StepResult> {
  const marker = `runware-${phase}-dispatch`;
  let intent = readStep<Intent>(job, marker);
  let submit = false;
  if (!intent) {
    let keyFingerprint: string | undefined;
    if (job.prompt !== undefined) {
      keyFingerprint = createHash("sha256")
        .update(job.jobId)
        .update("\0")
        .update(apiKey)
        .digest("hex");
      if (
        phase === "model" &&
        readStep<Intent>(job, "runware-concept-dispatch")?.keyFingerprint !== keyFingerprint
      ) {
        return {
          ok: false,
          code: "unauthorized",
          message:
            "The Runware key changed after the concept was requested. Restore the original key to authorize the model step. This call did not submit a model.",
        };
      }
    }
    intent = { taskUUID: randomUUID(), ...(phase === "concept" && { keyFingerprint }) };
    submit = claimStep(job, marker, intent);
    if (!submit) intent = readStep<Intent>(job, marker);
    if (!intent)
      return {
        ok: false,
        code: "pending",
        message: "A concurrent submission was refused. Resume this job to retry the step.",
      };
  }
  const { taskUUID } = intent;
  // A second caller can race the submission. A missing UUID at Runware is
  // ambiguous until the first caller's request has actually arrived.
  const task = !submit
    ? { taskType: "getResponse", taskUUID }
    : phase === "concept"
      ? buildConceptTask(taskUUID, source)
      : buildTrellisTask(taskUUID, source, job.quality);
  let response: Response;
  let body: RunwareEnvelope | null;
  let observedCost = readStep<{ cost: number }>(job, `runware-${phase}-cost`)?.cost;
  const problem = (
    message: string,
    code: GenerateModelError["code"] = "pending"
  ): GenerateModelError => ({
    ok: false,
    code,
    pollAfterMs: POLL_AFTER_MS,
    message: `Runware ${phase} task ${taskUUID}. ${message} ${observedCost === undefined ? "This step may have been billed." : `Last reported charge for this step: US$${observedCost}.`} Resume to request getResponse for this UUID with the same account. Check task and billing history at https://my.runware.ai.`,
  });
  try {
    response = await fetch(RUNWARE_ENDPOINT, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${apiKey}`,
        "Content-Type": "application/json",
        Accept: "application/json",
      },
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
      body: JSON.stringify([task]),
    });
    body = await response.json().catch(() => null);
  } catch {
    return problem("The response was lost or unreadable.");
  }

  const refused =
    submit &&
    observedCost === undefined &&
    runwareRefusal(response.status, body, taskUUID, task.taskType);
  if (refused) {
    releaseRefusedStep(job, marker);
    return {
      ok: false,
      code: refusalReasons[refused],
      message: `Runware refused the ${phase} submission (${refused}, HTTP ${response.status}). Nothing was charged for this step. Correct the cause and retry.`,
    };
  }
  const row =
    Array.isArray(body?.data) && body.data.find((candidate) => candidate?.taskUUID === taskUUID);
  if (!response.ok) {
    return problem(
      `HTTP ${response.status}.`,
      response.status === 401 || response.status === 403 ? "unauthorized" : "pending"
    );
  }
  if (!row) {
    const error =
      Array.isArray(body?.errors) &&
      body.errors.find((candidate) => candidate?.taskUUID === taskUUID);
    if (error && error.code === "inferenceFailed") {
      const charge =
        observedCost === undefined
          ? "Check the charge in your account."
          : `Last reported charge: US$${observedCost}.`;
      return {
        ok: false,
        code: "task_failed",
        message: `Runware ${phase} task ${taskUUID} failed with inferenceFailed. ${charge} Check https://my.runware.ai for details.`,
      };
    }
    // A lookup can report "not found" or an account error. Neither proves a
    // definitive generation failure or makes another submission safe.
    return problem(
      error
        ? `Runware reported ${error.code ?? "a task error"}.`
        : "No matching result is available yet."
    );
  }
  if (
    body?.error ||
    body?.errors?.length ||
    (row.taskType &&
      row.taskType !== task.taskType &&
      row.taskType !== (phase === "concept" ? "imageInference" : "3dInference"))
  )
    return problem("The provider returned contradictory task information.");
  const cost = costOf(row);
  if (cost !== undefined && observedCost !== cost) {
    observedCost = cost;
    // Keep the latest reported charge even if a later status read is lost.
    // A storage error must not hide an otherwise available asset URL.
    try {
      saveStep(job, `runware-${phase}-cost`, { cost });
    } catch {
      /* report the amount from this response */
    }
  }
  if (["error", "failed", "cancelled"].includes(row.status ?? "")) {
    const charge =
      observedCost === undefined
        ? "Runware may have charged this step. Check the charge in your account."
        : `The provider reported US$${observedCost} for this step.`;
    return {
      ok: false,
      code: "task_failed",
      message: `Runware ${phase} task ${taskUUID} ended with status "${row.status}". ${charge} Check https://my.runware.ai for details.`,
    };
  }
  const url =
    phase === "concept"
      ? row.imageURL
      : Array.isArray(row.outputs?.files) &&
        row.outputs.files.find((file) => typeof file?.url === "string")?.url;
  if (typeof url === "string" && url)
    return { ok: true, asset: { taskUUID, url, cost: observedCost } };
  const progress = typeof row.progress === "number" ? ` (${row.progress}%)` : "";
  return problem(`Status ${row.status ?? "submitted"}${progress}.`);
}

/** One bounded request per invocation, with a separate recorded UUID for each billable phase. */
export async function resumeRunwareJob(
  job: GenerationJob,
  apiKey: string
): Promise<GenerateModelResult> {
  let concept: Asset | undefined;
  if (job.prompt !== undefined) {
    concept = readStep<Asset>(job, "runware-concept");
    if (!concept) {
      const result = await advanceStep(job, apiKey, "concept", job.prompt);
      if (!result.ok) return result;
      concept = result.asset;
      const message = `Runware produced concept ${concept.taskUUID}: ${concept.url}. ${concept.cost === undefined ? "The provider did not report the concept charge." : `Reported concept charge: US$${concept.cost}.`}`;
      try {
        saveStep(job, "runware-concept", concept);
      } catch {
        return {
          ok: false,
          code: "unavailable",
          message: `${message} The concept receipt could not be saved. Resume to retrieve the same UUID. The model has not been submitted by this call.`,
        };
      }
      return {
        ok: false,
        code: "pending",
        pollAfterMs: 0,
        message: `${message} Resume this job to continue the model step.`,
      };
    }
  }

  const source = concept?.url ?? job.imageUrl;
  if (!source)
    return {
      ok: false,
      code: "invalid_input",
      message: "The local Runware job has no source image.",
    };
  const result = await advanceStep(job, apiKey, "model", source);
  if (!result.ok) {
    if (concept)
      result.message += ` Concept ${concept.taskUUID}: ${concept.url}. ${concept.cost === undefined ? "Concept charge unreported." : `Reported concept charge: US$${concept.cost}.`}`;
    return result;
  }

  const { asset } = result;
  const knownCosts = [concept?.cost, asset.cost].filter((n): n is number => n !== undefined);
  return {
    ok: true,
    model: {
      taskId: asset.taskUUID,
      modelUrl: asset.url,
      previewImageUrl: concept?.url ?? "",
      quality: job.quality,
      modelVersion: TRELLIS_MODEL,
      mode: job.prompt !== undefined ? "text" : "image",
      input: job.prompt ?? source,
      creditsConsumed: null,
      costUsd: knownCosts.length ? Number(knownCosts.reduce((a, b) => a + b, 0).toFixed(10)) : null,
      retrievalNote:
        knownCosts.length < (concept ? 2 : 1)
          ? "Runware did not report every charge. Check the original account's billing history."
          : undefined,
      provider: "trellis",
      license: TRELLIS_LICENSE,
      attribution: TRELLIS_ATTRIBUTION,
    },
  };
}

/** Provider requests are made only after the local generation journal has claimed the paid step. */

import { FREE_TIER_LABEL } from "./generate-model-hosted.js";
import {
  MESHY_API_BASE,
  MESHY_KEYS_URL,
  MESHY_TASKS_PATH,
  MESHY_TIERS,
  resumeMeshyJob,
} from "./generate-model-meshy.js";
import { RUNWARE_KEYS_URL, resumeRunwareJob, TRELLIS_TIERS } from "./generate-model-runware.js";
import {
  claimStep,
  type GenerationJob,
  readStep,
  releaseRefusedStep,
  saveStep,
} from "./generation-jobs.js";

const TRIPO_TASK_ENDPOINT = "https://api.tripo3d.ai/v2/openapi/task";
const API_KEYS_URL = "https://platform.tripo3d.ai/api-keys";

const QUALITY_TIERS = {
  fast: {
    modelVersion: "P1-20260311",
    label: "fast (Tripo P1 — low-poly, AR-ready)",
  },
  hd: {
    modelVersion: "v3.1-20260211",
    label: "hd (Tripo H3.1 — quad topology, detailed geometry & textures)",
  },
} as const;

const LICENSE_NOTE =
  "Generated with your own Tripo API key. Usage and attribution follow your Tripo plan (https://www.tripo3d.ai/api).";

const ATTRIBUTION = "Tripo AI (https://www.tripo3d.ai)";

// ─── Public types ───────────────────────────────────────────────────────────

export type GenerateQuality = keyof typeof QUALITY_TIERS;

/**
 * `"tripo"` = Tripo AI; `"trellis"` = TRELLIS.2 on Runware; `"meshy"` = Meshy;
 * `"free"` = SceneView's key-free tier.
 */
export type GenerateProvider = "tripo" | "trellis" | "meshy" | "free";

export interface GeneratedModel {
  taskId: string;
  /** Direct, temporary GLB download URL. */
  modelUrl: string;
  /** Tripo preview or Runware concept URL, if available. */
  previewImageUrl: string;
  quality: GenerateQuality;
  modelVersion: string;
  mode: "text" | "image";
  /** Echo of the prompt or image URL that produced the model. */
  input: string;
  /** Provider credits consumed (Tripo or Meshy), when reported by the API. */
  creditsConsumed: number | null;
  /** Cost in USD, when the provider reports it (Runware does). */
  costUsd: number | null;
  provider: GenerateProvider;
  license: string;
  attribution: string;
  viewInArUrl?: string;
  expiresAt?: string;
  retrievalNote?: string;
}

export interface GenerateModelSuccess {
  ok: true;
  model: GeneratedModel;
}

export type GenerateErrorCode =
  | "pending"
  | "missing_key"
  | "unauthorized"
  | "rate_limited"
  | "network"
  | "bad_response"
  | "invalid_input"
  | "task_failed"
  | "timeout"
  | "unavailable";

export interface GenerateModelError {
  ok: false;
  code: GenerateErrorCode;
  pollAfterMs?: number;
  message: string;
}

export type GenerateModelResult = GenerateModelSuccess | GenerateModelError;

// ─── Tripo API response shapes (only the fields we actually read) ───────────

interface TripoEnvelope<T> {
  code?: number;
  message?: string;
  data?: T;
}

interface TripoSubmitData {
  task_id?: string;
}

interface TripoTaskOutput {
  model?: string;
  base_model?: string;
  pbr_model?: string;
  rendered_image?: string;
}

interface TripoTaskData {
  task_id?: string;
  status?: string;
  progress?: number;
  output?: TripoTaskOutput;
  consumed_credit?: number;
}

/** Finalized-but-not-successful Tripo task statuses. */
const FAILED_STATUSES = new Set(["failed", "banned", "expired", "cancelled", "unknown"]);

// ─── Helpers ────────────────────────────────────────────────────────────────

export function missingKeyError(provider?: GenerateProvider): GenerateModelError {
  const envName =
    provider === "tripo"
      ? "TRIPO_API_KEY"
      : provider === "meshy"
        ? "MESHY_API_KEY"
        : provider === "trellis"
          ? "RUNWARE_API_KEY"
          : undefined;
  const intro =
    provider === "tripo"
      ? [
          "generate_3d_model needs a Tripo API key (BYOK — generations are billed to YOUR Tripo account, nothing is charged by SceneView).",
          "",
          `1. Create an API key at ${API_KEYS_URL}`,
        ]
      : provider === "trellis"
        ? [
            'generate_3d_model with provider "trellis" needs a Runware API key (BYOK — generations are billed to YOUR Runware account, a few US cents per model; nothing is charged by SceneView).',
            "",
            `1. Create an API key at ${RUNWARE_KEYS_URL}`,
          ]
        : provider === "meshy"
          ? [
              'generate_3d_model with provider "meshy" needs a Meshy API key (BYOK — generations are billed to YOUR Meshy account, nothing is charged by SceneView).',
              "",
              `1. Create an API key at ${MESHY_KEYS_URL} (API task creation needs a paid Meshy plan)`,
            ]
          : [
              "generate_3d_model needs an API key from one of three providers (BYOK — generations are billed to YOUR account, nothing is charged by SceneView):",
              "",
              `- TRELLIS.2 on Runware (RUNWARE_API_KEY, ${RUNWARE_KEYS_URL}) — a few US cents per model, image-faithful.`,
              `- Tripo AI (TRIPO_API_KEY, ${API_KEYS_URL}) — $0.10-0.41 per model, low-poly or quad topology.`,
              `- Meshy (MESHY_API_KEY, ${MESHY_KEYS_URL}) — 15-30 Meshy credits per model, PBR textures.`,
              "",
              "1. Create a key with any of these providers",
            ];
  // With no provider chosen yet, name each provider's own variable: a key only
  // works in the variable of the provider that issued it.
  const setStep = envName
    ? `2. Set the ${envName} environment variable in your MCP client config:`
    : "2. Set that provider's own environment variable in your MCP client config — RUNWARE_API_KEY for a Runware key, TRIPO_API_KEY for a Tripo key, MESHY_API_KEY for a Meshy key (a key only works in its own provider's variable):";
  const envLine = envName
    ? `         "env": { "${envName}": "YOUR_KEY_HERE" }`
    : '         "env": { "<RUNWARE_API_KEY | TRIPO_API_KEY | MESHY_API_KEY>": "YOUR_KEY_HERE" }';
  return {
    ok: false,
    code: "missing_key",
    message: [
      ...intro,
      setStep,
      "",
      "   Claude Desktop / Cursor / Windsurf:",
      "   {",
      '     "mcpServers": {',
      '       "sceneview": {',
      '         "command": "npx",',
      '         "args": ["-y", "sceneview-mcp"],',
      envLine,
      "       }",
      "     }",
      "   }",
    ].join("\n"),
  };
}

/**
 * Derive the Tripo `file.type` hint from the image URL extension. Tripo
 * documents the field as advisory ("currently not validated") — JPEG and PNG
 * are the officially supported input formats.
 */
function imageTypeFromUrl(url: string): string {
  const path = url.split(/[?#]/)[0]?.toLowerCase() ?? "";
  if (path.endsWith(".png")) return "png";
  if (path.endsWith(".webp")) return "webp";
  if (path.endsWith(".jpeg")) return "jpeg";
  return "jpg";
}

/**
 * Build the task-submission body for the requested mode + quality tier.
 * Exported for tests only.
 */
export function buildTaskBody(options: {
  prompt?: string;
  imageUrl?: string;
  quality: GenerateQuality;
}): Record<string, unknown> {
  const tier = QUALITY_TIERS[options.quality];
  const body: Record<string, unknown> = {
    model_version: tier.modelVersion,
    texture: true,
    pbr: true,
  };
  if (options.quality === "hd") {
    // H3.1 add-ons: quad-mesh topology + detailed geometry & textures.
    body.quad = true;
    body.geometry_quality = "detailed";
    body.texture_quality = "detailed";
  }
  if (options.prompt !== undefined) {
    body.type = "text_to_model";
    body.prompt = options.prompt.trim();
  } else {
    body.type = "image_to_model";
    body.file = {
      type: imageTypeFromUrl(options.imageUrl ?? ""),
      url: options.imageUrl,
    };
  }
  return body;
}

const TRIPO_RECOVERY =
  "Check the task and credit history in your Tripo account at https://platform.tripo3d.ai.";

function tripoUnconfirmed(detail: string, code: GenerateErrorCode): GenerateModelError {
  return {
    ok: false,
    code,
    message: `${detail} A model request may already have consumed credits. ${TRIPO_RECOVERY} If you find its task ID, read GET ${TRIPO_TASK_ENDPOINT}/<task_id> with the original account key to recover its output. Repeating this operation will not submit another request.`,
  };
}

// 2010 is Tripo's insufficient-credit response. For other codes require
// an explicit client-side refusal. An unknown 2xx code could be a task error.
function tripoRefusal(
  status: number,
  body: TripoEnvelope<TripoSubmitData> | null
): GenerateModelError | undefined {
  if (
    !body ||
    typeof body !== "object" ||
    Array.isArray(body) ||
    Object.keys(body).some(
      (k) => !["code", "message", "suggestion", "data", "request_id"].includes(k)
    ) ||
    (body.data != null &&
      (typeof body.data !== "object" ||
        Array.isArray(body.data) ||
        Object.keys(body.data).length)) ||
    (body.code !== undefined && (!Number.isSafeInteger(body.code) || body.code <= 0)) ||
    (body.message !== undefined && typeof body.message !== "string")
  )
    return;
  const explicitError = body.code !== undefined;
  const message = body.message?.trim() ?? "";
  let code: GenerateErrorCode;
  let reason: string;
  if (
    body.code === 2010 &&
    [200, 400, 402, 403].includes(status) &&
    (!message ||
      /^(?:insufficient (?:credit|balance)|not enough (?:credit|balance)|payment required)/i.test(
        message
      ))
  ) {
    code = "unavailable";
    reason = "insufficient credits";
  } else if (
    [401, 403].includes(status) &&
    ((explicitError && !message) ||
      /^(unauthorized|forbidden|(?:bad|revoked|invalid|expired) (?:api )?key|authentication failed)(?:$|[.:])/i.test(
        message
      ))
  ) {
    code = "unauthorized";
    reason = "key rejected";
  } else if (
    status === 429 &&
    ((explicitError && !message) ||
      /^(rate limit(?: exceeded)?|too many requests)(?:$|[.:])/i.test(message))
  ) {
    code = "rate_limited";
    reason = "rate limit reached";
  } else if (
    [200, 400, 422].includes(status) &&
    explicitError &&
    /^(?:invalid (?:input|request|parameter|prompt|image)|validation (?:error|failed))(?:$|[.: ])/i.test(
      message
    )
  ) {
    code = "invalid_input";
    reason = "input rejected";
  } else return;
  return {
    ok: false,
    code,
    message: `Tripo refused the submission (${reason}, HTTP ${status}). Nothing was charged for this submission. Correct the cause and retry.`,
  };
}

async function submitTripo(
  job: GenerationJob,
  headers: Record<string, string>
): Promise<string | GenerateModelError> {
  // Tripo assigns the ID. Without a definitive refusal there is no safe second POST,
  // even after a crash between recording the marker and sending the request.
  if (!claimStep(job, "tripo-dispatch", {})) {
    return (
      readStep<GenerateModelError>(job, "tripo-refusal") ??
      tripoUnconfirmed(
        "The submission is in flight or its task ID was never received.",
        "unavailable"
      )
    );
  }
  let response: Response;
  try {
    response = await fetch(TRIPO_TASK_ENDPOINT, {
      method: "POST",
      headers,
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
      body: JSON.stringify(buildTaskBody(job)),
    });
  } catch {
    return tripoUnconfirmed("The submission response was lost.", "network");
  }

  // A provider can return a receipt alongside an error. Keep any assigned
  // task ID before classifying the HTTP status so recovery remains possible.
  const payload: TripoEnvelope<TripoSubmitData> | null = await response.json().catch(() => null);
  const refused = tripoRefusal(response.status, payload);
  if (refused) {
    releaseRefusedStep(job, "tripo-dispatch");
    return refused;
  }
  const taskId = payload?.data?.task_id;
  if (!response.ok && !(typeof taskId === "string" && taskId)) {
    const code =
      response.status === 401 || response.status === 403
        ? "unauthorized"
        : response.status === 429
          ? "rate_limited"
          : "bad_response";
    const result = tripoUnconfirmed(`Tripo answered HTTP ${response.status}.`, code);
    saveStep(job, "tripo-refusal", result);
    return result;
  }

  if (typeof taskId !== "string" || !taskId) {
    const detail = payload?.code
      ? `Tripo returned code ${payload.code}.`
      : "Tripo returned no readable task_id.";
    const result = tripoUnconfirmed(detail, "bad_response");
    saveStep(job, "tripo-refusal", result);
    return result;
  }
  try {
    saveStep(job, "tripo-task", { taskId });
  } catch {
    return {
      ok: false,
      code: "unavailable",
      message: `Tripo accepted task ${taskId}, but its ID could not be saved locally. A model charge is possible. Keep this ID and read GET ${TRIPO_TASK_ENDPOINT}/${encodeURIComponent(taskId)} with your original account key. ${TRIPO_RECOVERY}`,
    };
  }
  return taskId;
}

async function resumeTripoJob(job: GenerationJob, apiKey: string): Promise<GenerateModelResult> {
  const headers = {
    Authorization: `Bearer ${apiKey}`,
    "Content-Type": "application/json",
    Accept: "application/json",
  };
  const existing = readStep<{ taskId: string }>(job, "tripo-task");
  const taskId = existing?.taskId ?? (await submitTripo(job, headers));
  if (typeof taskId !== "string") return taskId;

  const url = `${TRIPO_TASK_ENDPOINT}/${encodeURIComponent(taskId)}`;
  const recovery = `Resume this job to read GET ${url} with the original account key. Tripo may charge this task. ${TRIPO_RECOVERY}`;
  let task: TripoTaskData | undefined;
  try {
    const response = await fetch(url, {
      headers,
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    if (!response.ok) {
      return {
        ok: false,
        code: response.status === 401 || response.status === 403 ? "unauthorized" : "pending",
        pollAfterMs: 5000,
        message: `Tripo task ${taskId} status read returned HTTP ${response.status}. ${recovery}`,
      };
    }
    const poll: TripoEnvelope<TripoTaskData> = await response.json();
    task = poll?.data;
  } catch {
    return {
      ok: false,
      code: "pending",
      pollAfterMs: 5000,
      message: `Tripo task ${taskId} status could not be read. ${recovery}`,
    };
  }

  if (task?.task_id && task.task_id !== taskId) {
    return {
      ok: false,
      code: "bad_response",
      message: `Tripo returned a different task. ${recovery}`,
    };
  }
  const creditsConsumed = typeof task?.consumed_credit === "number" ? task.consumed_credit : null;
  const charge =
    creditsConsumed === null ? "" : ` Tripo reported ${creditsConsumed} credits consumed.`;
  const status = task?.status;
  if (status && FAILED_STATUSES.has(status)) {
    return {
      ok: false,
      code: "task_failed",
      message: `Tripo task ${taskId} ended with status "${status}".${charge} ${TRIPO_RECOVERY}`,
    };
  }
  if (status !== "success") {
    const progress = typeof task?.progress === "number" ? ` (${task.progress}%)` : "";
    return {
      ok: false,
      code: "pending",
      pollAfterMs: 5000,
      message: `Tripo task ${taskId}: ${status ?? "status unavailable"}${progress}.${charge} ${recovery}`,
    };
  }
  const output = task?.output;
  const modelUrl = [output?.pbr_model, output?.model, output?.base_model].find(
    (candidate): candidate is string =>
      typeof candidate === "string" && /^https?:\/\//i.test(candidate)
  );
  if (!modelUrl) {
    return {
      ok: false,
      code: "bad_response",
      message: `Tripo task ${taskId} succeeded but returned no model URL.${charge} ${recovery}`,
    };
  }
  return {
    ok: true,
    model: {
      taskId,
      modelUrl,
      previewImageUrl: output?.rendered_image ?? "",
      quality: job.quality,
      modelVersion: QUALITY_TIERS[job.quality].modelVersion,
      mode: job.prompt !== undefined ? "text" : "image",
      input: job.prompt ?? job.imageUrl ?? "",
      creditsConsumed,
      costUsd: null,
      provider: "tripo",
      license: LICENSE_NOTE,
      attribution: ATTRIBUTION,
    },
  };
}

/** Advance a journaled job. Re-read a finished task to refresh its temporary GLB URL. */
export async function resumePaidJob(job: GenerationJob): Promise<GenerateModelResult> {
  if (job.provider === "free") throw new Error("Expected a bring-your-own-key job.");
  const previous = readStep<GeneratedModel>(job, "delivered");
  const failure = readStep<GenerateModelError>(job, "terminal");
  if (failure && !previous) return failure;
  const key = (
    job.provider === "tripo"
      ? process.env.TRIPO_API_KEY
      : job.provider === "meshy"
        ? process.env.MESHY_API_KEY
        : process.env.RUNWARE_API_KEY
  )?.trim();
  const result = !key
    ? missingKeyError(job.provider)
    : job.provider === "tripo"
      ? await resumeTripoJob(job, key)
      : job.provider === "meshy"
        ? await resumeMeshyJob(job, key)
        : await resumeRunwareJob(job, key);
  if (!result.ok) {
    if (previous)
      return {
        ok: true,
        model: {
          ...previous,
          retrievalNote: `Last saved download link. Its current availability could not be confirmed. ${result.message}`,
        },
      };
    if (result.code === "task_failed") {
      try {
        saveStep(job, "terminal", result);
      } catch {
        /* the provider ID still allows a status read */
      }
    }
    if (result.code === "missing_key") {
      if (job.provider === "tripo" && readStep(job, "tripo-dispatch")) {
        const id = readStep<{ taskId: string }>(job, "tripo-task")?.taskId;
        result.message += `\nA model request may already have consumed credits. ${id ? `Tripo task ${id}. Read GET ${TRIPO_TASK_ENDPOINT}/${encodeURIComponent(id)} with a key for the same account.` : "The task ID was never received."} ${TRIPO_RECOVERY}`;
      } else if (job.provider === "meshy" && readStep(job, "meshy-dispatch")) {
        const id = readStep<{ taskId: string }>(job, "meshy-task")?.taskId;
        result.message += `\nA model request may already have consumed Meshy credits. ${id ? `Meshy task ${id}. Read GET ${MESHY_API_BASE}${MESHY_TASKS_PATH}/${encodeURIComponent(id)} with a key for the same account.` : "The task ID was never received."} Check the task and credit history in your Meshy account at https://www.meshy.ai.`;
      } else if (job.provider === "trellis") {
        for (const phase of ["concept", "model"]) {
          const task = readStep<{ taskUUID: string }>(job, `runware-${phase}-dispatch`);
          if (!task) continue;
          const cost = readStep<{ cost: number }>(job, `runware-${phase}-cost`)?.cost;
          result.message += `\nRunware ${phase} UUID ${task.taskUUID}. ${cost === undefined ? "A charge is possible." : `Last reported charge: US$${cost}.`} Recover with getResponse from the original account.`;
        }
      }
    }
    return result;
  }
  try {
    saveStep(job, "delivered", result.model);
  } catch {
    result.model.retrievalNote =
      "The model is ready, but the download link could not be saved locally. Keep the task ID and download the GLB now.";
  }
  return result;
}

/**
 * Render a `GenerateModelResult` as the markdown text block the MCP
 * dispatcher returns to the client. Kept here (not in handler.ts) so unit
 * tests can verify formatting without touching the dispatch layer.
 */
export function formatGenerateResult(result: GenerateModelResult): string {
  if (!result.ok) {
    return result.message;
  }

  const m = result.model;
  const free = m.provider === "free";
  const trellis = m.provider === "trellis" || free;
  const meshy = m.provider === "meshy";
  const sourceLabel = m.mode === "text" ? "Prompt" : "Source image";
  const tierLabel = free
    ? FREE_TIER_LABEL
    : trellis
      ? TRELLIS_TIERS[m.quality].label
      : meshy
        ? MESHY_TIERS[m.quality].label
        : QUALITY_TIERS[m.quality].label;
  const expiry = free
    ? `accessible until ${m.expiresAt} (seven days from admission)`
    : meshy
      ? "Meshy keeps the files for 3 days after generation — download the file and self-host it"
      : trellis
        ? "the download link is temporary — download the file NOW and self-host it"
        : "the download link expires ~5 minutes after generation — download the file NOW and self-host it";
  const lines: string[] = [
    `## Generated 3D model (${tierLabel})`,
    "",
    `- **GLB download:** ${m.modelUrl}`,
    ...(m.viewInArUrl ? [`- **Open the model:** ${m.viewInArUrl}`] : []),
    ...(m.retrievalNote ? [m.retrievalNote] : []),
    `- **⚠️ URL expiry:** ${expiry} (e.g. copy it into your app's \`assets/models/\`).`,
    ...(m.previewImageUrl
      ? [`- **${trellis ? "Concept image" : "Preview"}:** ${m.previewImageUrl}`]
      : []),
    `- **${sourceLabel}:** ${m.input}`,
    `- **Model version:** ${m.modelVersion}`,
    `- **Task ID:** \`${m.taskId}\``,
    ...(m.creditsConsumed !== null
      ? [`- **${meshy ? "Meshy" : "Tripo"} credits consumed:** ${m.creditsConsumed}`]
      : []),
    ...(m.costUsd !== null ? [`- **Reported Runware cost:** US$${m.costUsd}`] : []),
    `- **License:** ${m.license}`,
    `- **Generator:** ${m.attribution}`,
    "",
    "### Load it in SceneView",
    "",
    "```kotlin",
    "// After downloading the GLB into your app's assets:",
    'val model = rememberModelInstance(modelLoader, "models/generated.glb")',
    "```",
    "",
    'Place it in AR with `AnchorNode` + `ModelNode` — see the llms.txt recipe "Generate a 3D model with AI (TRELLIS.2 or Tripo) and place it in AR".',
  ];
  return lines.join("\n");
}

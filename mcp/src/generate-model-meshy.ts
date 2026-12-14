/**
 * Meshy — a BYOK provider behind `generate_3d_model`.
 *
 * Both modes are one textured Meshy task on API v2:
 *   - text→3D: `POST /openapi/v2/text-to-3d` with `should_texture: true`
 *     (no `mode`: Meshy retires preview / refine on March 15, 2027);
 *   - image→3D: `POST /openapi/v2/image-to-3d`.
 *
 * Quality tiers (Meshy model catalog and pricing, December 2026):
 *   - "fast" (default) → Meshy 6 Lite geometry (`meshy-6-lite`, remeshed to
 *     ~30k triangles by default) + Meshy 6 Lite texture — 15 Meshy credits
 *     per model (5 mesh + 10 texture).
 *   - "hd" → Meshy 7.1 geometry (`meshy-7.1`) + Meshy 7 texture — 30 credits
 *     per model (20 mesh + 10 texture).
 * Both texture models make PBR maps.
 *
 * API contract (docs.meshy.ai/api/v2, December 2026):
 *   A create returns `202` with the task object (`id`, `status`, …). Every
 *   task is read on `GET /openapi/v2/tasks/{id}`; `status` is PENDING |
 *   IN_PROGRESS | SUCCEEDED | FAILED | CANCELED. On success the GLB is in
 *   `output.model_urls.glb` and the preview in `output.thumbnail_url`; a
 *   failed task carries `task_error` `{ type, code, message }`. A rejected
 *   request returns `{ type, code, message, doc_url }`. `Retry-After` (seconds)
 *   says when to poll next. Meshy keeps the files for 3 days.
 *
 * BYOK like the Tripo path: users bring their own `MESHY_API_KEY`
 * (meshy.ai/developers/keys). SceneView never ships, proxies or pays for a key.
 *
 * `generate_3d_model` runs Meshy through `resumeMeshyJob`: the request is
 * journaled before it is submitted (`generation-jobs.ts`) and each call reads
 * the task once, so an interrupted call resumes the same task instead of
 * paying twice. `generateWithMeshy` polls in a single call until the tier's
 * deadline.
 */

import type { GenerateModelError, GenerateModelResult, GenerateQuality } from "./generate-model.js";
import {
  claimStep,
  type GenerationJob,
  readStep,
  releaseRefusedStep,
  saveStep,
} from "./generation-jobs.js";

export const MESHY_API_BASE = "https://api.meshy.ai";
export const MESHY_KEYS_URL = "https://www.meshy.ai/developers/keys";
export const MESHY_TEXT_TO_3D_PATH = "/openapi/v2/text-to-3d";
export const MESHY_IMAGE_TO_3D_PATH = "/openapi/v2/image-to-3d";
export const MESHY_TASKS_PATH = "/openapi/v2/tasks";
/** Meshy's documented prompt limit (shorter than Tripo's 1024). */
export const MESHY_MAX_PROMPT_LENGTH = 800;

/**
 * Per-tier models and polling caps. The task has one deadline; beyond it the
 * tool returns a `timeout` error.
 */
export const MESHY_TIERS = {
  fast: {
    aiModel: "meshy-6-lite",
    textureModel: "meshy-6-lite",
    label: "fast (Meshy 6 Lite — remeshed, AR-ready)",
    timeoutMs: 300_000,
  },
  hd: {
    aiModel: "meshy-7.1",
    textureModel: "meshy-7",
    label: "hd (Meshy 7.1 geometry, Meshy 7 PBR textures)",
    timeoutMs: 480_000,
  },
} as const;

export const MESHY_LICENSE =
  "Generated with your own Meshy API key — usage rights follow your Meshy plan's terms (https://www.meshy.ai/terms-of-use).";

export const MESHY_ATTRIBUTION = "Meshy (https://www.meshy.ai)";

/** Meshy's default wait between polls when `Retry-After` is missing. */
const DEFAULT_POLL_INTERVAL_MS = 5_000;

/** `task_error.type` values that a new attempt can fix without changing the input. */
const TRANSIENT_TASK_ERRORS = new Set(["timeout", "service_unavailable", "server_error"]);

interface MeshyTask {
  id?: string;
  /** Text to 3D repeats `id` here for pre-v2 clients. */
  result?: string;
  status?: string;
  progress?: number;
  consumed_credits?: number;
  output?: { model_urls?: { glb?: string }; thumbnail_url?: string } | null;
  task_error?: { type?: string; code?: string | null; message?: string } | null;
}

interface MeshyErrorBody {
  type?: unknown;
  code?: unknown;
  message?: unknown;
}

type Call<T> =
  | { ok: true; body: T; retryAfterMs?: number }
  | { ok: false; error: GenerateModelError; retryable: boolean; retryAfterMs?: number };

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function fail(code: GenerateModelError["code"], message: string): GenerateModelError {
  return { ok: false, code, message };
}

/** Build the one-call text→3D task. Exported for tests. */
export function buildMeshyTextBody(prompt: string, quality: GenerateQuality) {
  return {
    prompt,
    ai_model: MESHY_TIERS[quality].aiModel,
    should_texture: true,
    texture_model: MESHY_TIERS[quality].textureModel,
    enable_pbr: true,
    target_formats: ["glb"],
  };
}

/** Build the image→3D task. Exported for tests. */
export function buildMeshyImageBody(imageUrl: string, quality: GenerateQuality) {
  return {
    image_url: imageUrl,
    ai_model: MESHY_TIERS[quality].aiModel,
    should_texture: true,
    texture_model: MESHY_TIERS[quality].textureModel,
    enable_pbr: true,
    target_formats: ["glb"],
  };
}

/** `Retry-After` in milliseconds, when Meshy sent a usable value. */
function retryAfterMs(response: Response): number | undefined {
  const raw = response.headers?.get?.("retry-after");
  if (!raw) return undefined;
  const seconds = Number(raw);
  return Number.isFinite(seconds) && seconds >= 0 ? seconds * 1000 : undefined;
}

/**
 * Map a non-OK Meshy HTTP response to a structured error. Branches on the
 * error `code` (v2), and always relays Meshy's own `message`.
 */
export function meshyHttpError(
  status: number,
  code: string,
  message: string,
  retryAfter?: number
): GenerateModelError {
  const detail = message ? `: ${message}` : "";
  const what = `HTTP ${status}${code ? ` ${code}` : ""}${detail}`;
  if (status === 401) {
    return fail(
      "unauthorized",
      `Meshy rejected the API key (${what}). Double-check it at ${MESHY_KEYS_URL}, or create a new one — keys look like "msy_...".`
    );
  }
  if (status === 402) {
    const why =
      code === "insufficient_credits"
        ? "the account does not have enough credits"
        : code === "credit_limit_reached"
          ? "a member, workspace or API key credit limit was reached"
          : code === "plan_upgrade_required"
            ? "the account's plan does not allow this request"
            : "the account is out of credits, reached a credit limit, or its plan does not allow API tasks";
    return fail("unauthorized", `Meshy refused the task (${what}): ${why}. See ${MESHY_KEYS_URL}.`);
  }
  if (code.startsWith("moderation_blocked") && code !== "moderation_blocked_ip_filtering") {
    return fail(
      "invalid_input",
      `Meshy's content moderation blocked the prompt or image (${what}). Change the input and try again.`
    );
  }
  if (status === 403) {
    const why =
      code === "ip_not_authorized"
        ? "the request came from an address outside the API key's IP allowlist"
        : code === "moderation_blocked_ip_filtering"
          ? "your organization's IP filtering blocked the input"
          : code === "plan_upgrade_required"
            ? "the account's plan does not allow this request"
            : "the account is not allowed to make this request";
    return fail("unauthorized", `Meshy refused the request (${what}): ${why}.`);
  }
  if (status === 400 || status === 422) {
    return fail("invalid_input", `Meshy rejected the request (${what}).`);
  }
  if (status === 429) {
    if (code === "pending_task_limit_reached") {
      return fail(
        "rate_limited",
        `Too many of your Meshy tasks are queued or running (${what}). Wait for one to finish, then retry.`
      );
    }
    if (code === "concurrent_task_limit_reached") {
      return fail(
        "rate_limited",
        `Meshy's limit for tasks running without credits was reached (${what}). Wait for a task to finish, or add credits.`
      );
    }
    const wait =
      retryAfter !== undefined
        ? `Wait ${Math.ceil(retryAfter / 1000)}s and retry.`
        : "Wait a moment and retry.";
    return fail("rate_limited", `Meshy rate limit reached (${what}). ${wait}`);
  }
  return fail("bad_response", `Meshy returned ${what}`);
}

async function call<T>(
  apiKey: string,
  path: string,
  body?: unknown,
  extra: RequestInit = {}
): Promise<Call<T>> {
  let response: Response;
  try {
    response = await fetch(`${MESHY_API_BASE}${path}`, {
      ...extra,
      method: body === undefined ? "GET" : "POST",
      headers: {
        Authorization: `Bearer ${apiKey}`,
        Accept: "application/json",
        ...(body === undefined ? {} : { "Content-Type": "application/json" }),
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
  } catch (err) {
    const cause = err instanceof Error ? err.message : String(err);
    return {
      ok: false,
      retryable: true,
      error: fail(
        "network",
        `Could not reach Meshy (${cause}). Check your internet connection and try again.`
      ),
    };
  }
  const wait = retryAfterMs(response);
  // 429 and 5xx are worth another poll; any other refusal is final.
  const retryable = response.status === 429 || response.status >= 500;
  let parsed: unknown;
  try {
    parsed = await response.json();
  } catch (err) {
    if (!response.ok) {
      return {
        ok: false,
        retryable,
        retryAfterMs: wait,
        error: meshyHttpError(response.status, "", "", wait),
      };
    }
    const cause = err instanceof Error ? err.message : String(err);
    return {
      ok: false,
      retryable: false,
      error: fail("bad_response", `Meshy returned invalid JSON: ${cause}`),
    };
  }
  if (!response.ok) {
    const error = (parsed ?? {}) as MeshyErrorBody;
    const code = typeof error.code === "string" ? error.code : "";
    const message = typeof error.message === "string" ? error.message.slice(0, 300) : "";
    return {
      ok: false,
      retryable,
      retryAfterMs: wait,
      error: meshyHttpError(response.status, code, message, wait),
    };
  }
  return { ok: true, body: parsed as T, retryAfterMs: wait };
}

/** Create a task and return its id with Meshy's suggested first wait. */
async function submit(
  apiKey: string,
  path: string,
  body: unknown
): Promise<{ ok: true; taskId: string; retryAfterMs?: number } | GenerateModelError> {
  const created = await call<MeshyTask>(apiKey, path, body);
  if (!created.ok) return created.error;
  const taskId = created.body?.id ?? created.body?.result;
  if (typeof taskId !== "string" || !taskId) {
    return fail("bad_response", "Meshy accepted the request but returned no task id.");
  }
  return { ok: true, taskId, retryAfterMs: created.retryAfterMs };
}

/** Read the task on the Tasks route until it succeeds, fails, or the deadline passes. */
async function waitFor(
  apiKey: string,
  taskId: string,
  firstWaitMs: number | undefined,
  deadline: number,
  timeoutMs: number,
  pollIntervalMs: number
): Promise<{ ok: true; task: MeshyTask } | GenerateModelError> {
  const taskUrl = `${MESHY_API_BASE}${MESHY_TASKS_PATH}/${taskId}`;
  let lastStatus = "PENDING";
  let lastProgress = 0;
  let waitMs = firstWaitMs ?? pollIntervalMs;
  for (;;) {
    await sleep(Math.max(0, Math.min(waitMs, deadline - Date.now())));
    const poll = await call<MeshyTask>(apiKey, `${MESHY_TASKS_PATH}/${encodeURIComponent(taskId)}`);
    if (!poll.ok) {
      // Only rate limits, server errors and network failures are retried.
      if (!poll.retryable) {
        return {
          ...poll.error,
          message: `${poll.error.message}\n\nThis happened while checking Meshy task ${taskId}; the task may still finish and consume credits. Check it at GET ${taskUrl} with your key.`,
        };
      }
    } else {
      const task = poll.body ?? {};
      if (typeof task.progress === "number") lastProgress = task.progress;
      if (typeof task.status === "string") {
        lastStatus = task.status;
        if (task.status === "SUCCEEDED") return { ok: true, task };
        if (task.status === "FAILED" || task.status === "CANCELED") {
          const taskError = task.task_error ?? {};
          const reason = taskError.message;
          const kind = taskError.type ? ` (${taskError.type})` : "";
          const next =
            taskError.type && TRANSIENT_TASK_ERRORS.has(taskError.type)
              ? "This is a temporary failure on Meshy's side: generate again."
              : "Try rephrasing the prompt (or a clearer source image) and generate again.";
          return fail(
            "task_failed",
            `Meshy task ${taskId} finalized with status "${task.status}"${kind}${reason ? `: ${reason}` : "."} ${next}`
          );
        }
      }
    }
    if (Date.now() >= deadline) {
      return fail(
        "timeout",
        `Meshy task ${taskId} did not finish within ${Math.round(timeoutMs / 1000)}s (last status: "${lastStatus}", progress ${lastProgress}%). It may still complete and consume credits — check it at GET ${taskUrl} with your key, or at https://www.meshy.ai, before generating again (a new request is a new paid task).`
      );
    }
    waitMs = poll.retryAfterMs ?? pollIntervalMs;
  }
}

/**
 * Generate a GLB with Meshy. Inputs are already validated by
 * `generateModel`; exactly one of `prompt` / `imageUrl` is set.
 */
export async function generateWithMeshy(options: {
  apiKey: string;
  prompt?: string;
  imageUrl?: string;
  quality: GenerateQuality;
  pollIntervalMs?: number;
  timeoutMs?: number;
}): Promise<GenerateModelResult> {
  const tier = MESHY_TIERS[options.quality];
  const text = options.prompt !== undefined;
  if (text && (options.prompt as string).length > MESHY_MAX_PROMPT_LENGTH) {
    return fail(
      "invalid_input",
      `\`prompt\` is too long (${(options.prompt as string).length} chars). Meshy accepts at most ${MESHY_MAX_PROMPT_LENGTH} characters.`
    );
  }
  const pollIntervalMs = options.pollIntervalMs ?? DEFAULT_POLL_INTERVAL_MS;
  const timeoutMs = options.timeoutMs ?? tier.timeoutMs;
  const deadline = Date.now() + timeoutMs;

  const created = text
    ? await submit(
        options.apiKey,
        MESHY_TEXT_TO_3D_PATH,
        buildMeshyTextBody(options.prompt as string, options.quality)
      )
    : await submit(
        options.apiKey,
        MESHY_IMAGE_TO_3D_PATH,
        buildMeshyImageBody(options.imageUrl as string, options.quality)
      );
  if (!created.ok) return created;

  const done = await waitFor(
    options.apiKey,
    created.taskId,
    created.retryAfterMs,
    deadline,
    timeoutMs,
    pollIntervalMs
  );
  if (!done.ok) return done;

  const task = done.task;
  const modelUrl = task.output?.model_urls?.glb;
  if (typeof modelUrl !== "string" || !modelUrl) {
    return fail("bad_response", `Meshy task ${created.taskId} succeeded but returned no GLB URL.`);
  }
  const thumbnail = task.output?.thumbnail_url;
  return {
    ok: true,
    model: {
      taskId: created.taskId,
      modelUrl,
      previewImageUrl: typeof thumbnail === "string" ? thumbnail : "",
      quality: options.quality,
      modelVersion: tier.aiModel,
      mode: text ? "text" : "image",
      input: text ? (options.prompt as string) : (options.imageUrl as string),
      creditsConsumed: typeof task.consumed_credits === "number" ? task.consumed_credits : null,
      costUsd: null,
      provider: "meshy",
      license: MESHY_LICENSE,
      attribution: MESHY_ATTRIBUTION,
    },
  };
}

// ─── Journaled generation (generate_3d_model) ───────────────────────────────

const MESHY_RECOVERY =
  "Check the task and credit history in your Meshy account at https://www.meshy.ai.";

/** Each Meshy request made by a resumable job: bounded, never redirected. */
function journaledInit(): RequestInit {
  return { redirect: "error", signal: AbortSignal.timeout(8_000) };
}

function meshyUnconfirmed(detail: string, code: GenerateModelError["code"]): GenerateModelError {
  return fail(
    code,
    `${detail} A model request may already have consumed Meshy credits. ${MESHY_RECOVERY} If you find its task ID, read GET ${MESHY_API_BASE}${MESHY_TASKS_PATH}/<task_id> with the original account key to recover its output. Repeating this operation will not submit another request.`
  );
}

/**
 * A refusal Meshy states explicitly (a 4xx with a v2 error `code`) created no
 * task and charged nothing. Anything else — a 5xx, an unreadable body, a lost
 * reply — may hide an accepted task, so the submission stays claimed.
 */
function meshyRefusal(response: Response, body: unknown): GenerateModelError | undefined {
  if (![400, 401, 402, 403, 422, 429].includes(response.status)) return;
  if (!body || typeof body !== "object" || Array.isArray(body)) return;
  const error = body as MeshyErrorBody & { id?: unknown; result?: unknown };
  if (error.id !== undefined || error.result !== undefined) return;
  if (typeof error.code !== "string" || !error.code) return;
  const message = typeof error.message === "string" ? error.message.slice(0, 300) : "";
  const refused = meshyHttpError(response.status, error.code, message, retryAfterMs(response));
  return {
    ...refused,
    message: `${refused.message} Nothing was charged for this submission. Correct the cause and retry.`,
  };
}

async function submitMeshy(
  job: GenerationJob,
  apiKey: string
): Promise<string | GenerateModelError> {
  // Meshy assigns the ID. Without a definitive refusal there is no safe second POST,
  // even after a crash between recording the marker and sending the request.
  if (!claimStep(job, "meshy-dispatch", {})) {
    return (
      readStep<GenerateModelError>(job, "meshy-refusal") ??
      meshyUnconfirmed(
        "The submission is in flight or its task ID was never received.",
        "unavailable"
      )
    );
  }
  const text = job.prompt !== undefined;
  let response: Response;
  try {
    response = await fetch(
      `${MESHY_API_BASE}${text ? MESHY_TEXT_TO_3D_PATH : MESHY_IMAGE_TO_3D_PATH}`,
      {
        ...journaledInit(),
        method: "POST",
        headers: {
          Authorization: `Bearer ${apiKey}`,
          Accept: "application/json",
          "Content-Type": "application/json",
        },
        body: JSON.stringify(
          text
            ? buildMeshyTextBody(job.prompt as string, job.quality)
            : buildMeshyImageBody(job.imageUrl as string, job.quality)
        ),
      }
    );
  } catch {
    return meshyUnconfirmed("The submission response was lost.", "network");
  }

  // Keep any assigned task ID before classifying the HTTP status so recovery remains possible.
  const payload: unknown = await response.json().catch(() => null);
  const task = (payload && typeof payload === "object" ? payload : {}) as MeshyTask;
  const taskId = typeof task.id === "string" && task.id ? task.id : task.result;
  if (!response.ok && !(typeof taskId === "string" && taskId)) {
    const refused = meshyRefusal(response, payload);
    if (refused) {
      releaseRefusedStep(job, "meshy-dispatch");
      return refused;
    }
    const code =
      response.status === 401 || response.status === 402 || response.status === 403
        ? "unauthorized"
        : response.status === 429
          ? "rate_limited"
          : "bad_response";
    const result = meshyUnconfirmed(`Meshy answered HTTP ${response.status}.`, code);
    saveStep(job, "meshy-refusal", result);
    return result;
  }
  if (typeof taskId !== "string" || !taskId) {
    const result = meshyUnconfirmed("Meshy returned no readable task id.", "bad_response");
    saveStep(job, "meshy-refusal", result);
    return result;
  }
  try {
    saveStep(job, "meshy-task", { taskId });
  } catch {
    return fail(
      "unavailable",
      `Meshy accepted task ${taskId}, but its ID could not be saved locally. A model charge is possible. Keep this ID and read GET ${MESHY_API_BASE}${MESHY_TASKS_PATH}/${encodeURIComponent(taskId)} with your original account key. ${MESHY_RECOVERY}`
    );
  }
  return taskId;
}

/**
 * Advance a journaled Meshy job by one step: submit it once, then read its
 * task once per call. A task still running returns `pending` with Meshy's
 * `Retry-After` (or 5 s) as `pollAfterMs`.
 */
export async function resumeMeshyJob(
  job: GenerationJob,
  apiKey: string
): Promise<GenerateModelResult> {
  const existing = readStep<{ taskId: string }>(job, "meshy-task");
  const taskId = existing?.taskId ?? (await submitMeshy(job, apiKey));
  if (typeof taskId !== "string") return taskId;

  const url = `${MESHY_API_BASE}${MESHY_TASKS_PATH}/${encodeURIComponent(taskId)}`;
  const recovery = `Resume this job to read GET ${url} with the original account key. Meshy may charge this task. ${MESHY_RECOVERY}`;
  const poll = await call<MeshyTask>(
    apiKey,
    `${MESHY_TASKS_PATH}/${encodeURIComponent(taskId)}`,
    undefined,
    journaledInit()
  );
  if (!poll.ok) {
    if (poll.retryable) {
      return {
        ok: false,
        code: "pending",
        pollAfterMs: poll.retryAfterMs ?? DEFAULT_POLL_INTERVAL_MS,
        message: `Meshy task ${taskId} status could not be read (${poll.error.message}). ${recovery}`,
      };
    }
    return fail(poll.error.code, `${poll.error.message} ${recovery}`);
  }
  const task = poll.body ?? {};
  if (task.id && task.id !== taskId) {
    return fail("bad_response", `Meshy returned a different task. ${recovery}`);
  }
  const creditsConsumed = typeof task.consumed_credits === "number" ? task.consumed_credits : null;
  const charge =
    creditsConsumed === null ? "" : ` Meshy reported ${creditsConsumed} credits consumed.`;
  if (task.status === "FAILED" || task.status === "CANCELED") {
    const taskError = task.task_error ?? {};
    const reason = taskError.message;
    const kind = taskError.type ? ` (${taskError.type})` : "";
    const next =
      taskError.type && TRANSIENT_TASK_ERRORS.has(taskError.type)
        ? "This is a temporary failure on Meshy's side."
        : "Try rephrasing the prompt (or a clearer source image).";
    return fail(
      "task_failed",
      `Meshy task ${taskId} finalized with status "${task.status}"${kind}${reason ? `: ${reason}` : "."}${charge} ${next} ${MESHY_RECOVERY}`
    );
  }
  if (task.status !== "SUCCEEDED") {
    const progress = typeof task.progress === "number" ? ` (${task.progress}%)` : "";
    return {
      ok: false,
      code: "pending",
      pollAfterMs: poll.retryAfterMs ?? DEFAULT_POLL_INTERVAL_MS,
      message: `Meshy task ${taskId}: ${task.status ?? "status unavailable"}${progress}.${charge} ${recovery}`,
    };
  }
  const modelUrl = task.output?.model_urls?.glb;
  if (typeof modelUrl !== "string" || !/^https?:\/\//i.test(modelUrl)) {
    return fail(
      "bad_response",
      `Meshy task ${taskId} succeeded but returned no GLB URL.${charge} ${recovery}`
    );
  }
  const thumbnail = task.output?.thumbnail_url;
  return {
    ok: true,
    model: {
      taskId,
      modelUrl,
      previewImageUrl: typeof thumbnail === "string" ? thumbnail : "",
      quality: job.quality,
      modelVersion: MESHY_TIERS[job.quality].aiModel,
      mode: job.prompt !== undefined ? "text" : "image",
      input: job.prompt ?? job.imageUrl ?? "",
      creditsConsumed,
      costUsd: null,
      provider: "meshy",
      license: MESHY_LICENSE,
      attribution: MESHY_ATTRIBUTION,
    },
  };
}

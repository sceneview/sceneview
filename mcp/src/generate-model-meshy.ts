/**
 * Meshy — a BYOK provider behind `generate_3d_model`.
 *
 * Text→3D runs in two Meshy tasks on the same key:
 *   1. `preview` builds the untextured mesh from the prompt;
 *   2. `refine` textures that mesh (PBR maps), keyed by `preview_task_id`.
 * Image→3D is a single textured task.
 *
 * Quality tiers (Meshy model catalog and pricing, November 2026):
 *   - "fast" (default) → Meshy 6 Lite (`meshy-6-lite`), remeshed to ~30k
 *     triangles by default — 15 Meshy credits per model (text: 5 preview +
 *     10 refine; image: 15).
 *   - "hd" → Meshy 7.1 (`meshy-7.1`) — 30 credits per model (text: 20 + 10;
 *     image: 30).
 *
 * API contract (docs.meshy.ai/en/api, November 2026):
 *   POST https://api.meshy.ai/openapi/v2/text-to-3d   (mode preview | refine)
 *   POST https://api.meshy.ai/openapi/v1/image-to-3d
 *   `Authorization: Bearer <key>`; a create returns `{ "result": "<task id>" }`.
 *   GET <same path>/<task id> polls the task: `status` is PENDING |
 *   IN_PROGRESS | SUCCEEDED | FAILED | CANCELED, the GLB is in
 *   `model_urls.glb`, a failure reason in `task_error.message`, and
 *   `consumed_credits` is 0 for a failed (refunded) task.
 *
 * BYOK like the Tripo path: users bring their own `MESHY_API_KEY`
 * (meshy.ai/developers/keys). SceneView never ships, proxies or pays for a key.
 */

import type { GenerateModelError, GenerateModelResult, GenerateQuality } from "./generate-model.js";

export const MESHY_API_BASE = "https://api.meshy.ai";
export const MESHY_KEYS_URL = "https://www.meshy.ai/developers/keys";
export const MESHY_TEXT_TO_3D_PATH = "/openapi/v2/text-to-3d";
export const MESHY_IMAGE_TO_3D_PATH = "/openapi/v1/image-to-3d";
/** Meshy's documented prompt limit (shorter than Tripo's 1024). */
export const MESHY_MAX_PROMPT_LENGTH = 800;

/**
 * Bounded polling caps. The whole generation (text→3D: preview + refine)
 * shares one deadline; beyond it the tool returns a `timeout` error.
 */
export const MESHY_TIERS = {
  fast: {
    aiModel: "meshy-6-lite",
    label: "fast (Meshy 6 Lite — remeshed, AR-ready)",
    timeoutMs: 300_000,
  },
  hd: {
    aiModel: "meshy-7.1",
    label: "hd (Meshy 7.1 — detailed geometry, PBR textures)",
    timeoutMs: 480_000,
  },
} as const;

export const MESHY_LICENSE =
  "Generated with your own Meshy API key — usage rights follow your Meshy plan's terms (https://www.meshy.ai/terms-of-use).";

export const MESHY_ATTRIBUTION = "Meshy (https://www.meshy.ai)";

const DEFAULT_POLL_INTERVAL_MS = 3_000;

interface MeshyTask {
  id?: string;
  status?: string;
  progress?: number;
  model_urls?: { glb?: string };
  thumbnail_url?: string;
  consumed_credits?: number;
  task_error?: { message?: string } | null;
}

type Call<T> = { ok: true; body: T } | { ok: false; error: GenerateModelError };

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function fail(code: GenerateModelError["code"], message: string): GenerateModelError {
  return { ok: false, code, message };
}

/** Build the text→3D `preview` task. Exported for tests. */
export function buildMeshyPreviewBody(prompt: string, quality: GenerateQuality) {
  return {
    mode: "preview",
    prompt,
    ai_model: MESHY_TIERS[quality].aiModel,
    target_formats: ["glb"],
  };
}

/** Build the text→3D `refine` (texturing) task. Exported for tests. */
export function buildMeshyRefineBody(previewTaskId: string) {
  return {
    mode: "refine",
    preview_task_id: previewTaskId,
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
    enable_pbr: true,
    target_formats: ["glb"],
  };
}

/** Map a non-OK Meshy HTTP response to a structured error. */
function httpError(status: number, detail: string): GenerateModelError {
  const suffix = detail ? `: ${detail}` : "";
  if (status === 401) {
    return fail(
      "unauthorized",
      `Meshy rejected the API key (HTTP 401${suffix}). Double-check it at ${MESHY_KEYS_URL}, or create a new one — keys look like "msy_...".`
    );
  }
  if (status === 402) {
    return fail(
      "unauthorized",
      `Meshy refused the task (HTTP 402${suffix}): the account is out of credits, or its plan does not include API access. See ${MESHY_KEYS_URL}.`
    );
  }
  if (status === 400 || status === 403) {
    return fail(
      "invalid_input",
      `Meshy rejected the request (HTTP ${status}${suffix}).${status === 403 ? " The prompt or image was blocked by content moderation." : ""}`
    );
  }
  if (status === 429) {
    return fail("rate_limited", "Meshy rate limit reached (HTTP 429). Wait a minute and retry.");
  }
  return fail("bad_response", `Meshy returned HTTP ${status}${suffix}`);
}

async function call<T>(apiKey: string, path: string, body?: unknown): Promise<Call<T>> {
  let response: Response;
  try {
    response = await fetch(`${MESHY_API_BASE}${path}`, {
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
      error: fail(
        "network",
        `Could not reach Meshy (${cause}). Check your internet connection and try again.`
      ),
    };
  }
  let parsed: unknown;
  try {
    parsed = await response.json();
  } catch (err) {
    if (!response.ok) return { ok: false, error: httpError(response.status, "") };
    const cause = err instanceof Error ? err.message : String(err);
    return { ok: false, error: fail("bad_response", `Meshy returned invalid JSON: ${cause}`) };
  }
  if (!response.ok) {
    const message = (parsed as { message?: unknown } | null)?.message;
    const detail = typeof message === "string" ? message.slice(0, 300) : "";
    return { ok: false, error: httpError(response.status, detail) };
  }
  return { ok: true, body: parsed as T };
}

/** Create a task and return its id. */
async function submit(
  apiKey: string,
  path: string,
  body: unknown
): Promise<{ ok: true; taskId: string } | GenerateModelError> {
  const created = await call<{ result?: unknown }>(apiKey, path, body);
  if (!created.ok) return created.error;
  const taskId = created.body?.result;
  if (typeof taskId !== "string" || !taskId) {
    return fail("bad_response", "Meshy accepted the request but returned no task id.");
  }
  return { ok: true, taskId };
}

/** Poll one task until it succeeds, fails, or the shared deadline passes. */
async function waitFor(
  apiKey: string,
  path: string,
  taskId: string,
  deadline: number,
  timeoutMs: number,
  pollIntervalMs: number
): Promise<{ ok: true; task: MeshyTask } | GenerateModelError> {
  let lastStatus = "PENDING";
  let lastProgress = 0;
  for (;;) {
    const poll = await call<MeshyTask>(apiKey, `${path}/${encodeURIComponent(taskId)}`);
    if (!poll.ok) {
      // A key that stops working is final; other hiccups are retried until the deadline.
      if (poll.error.code === "unauthorized") return poll.error;
    } else {
      const task = poll.body ?? {};
      if (typeof task.progress === "number") lastProgress = task.progress;
      if (typeof task.status === "string") {
        lastStatus = task.status;
        if (task.status === "SUCCEEDED") return { ok: true, task };
        if (task.status === "FAILED" || task.status === "CANCELED") {
          const reason = task.task_error?.message;
          return fail(
            "task_failed",
            `Meshy task ${taskId} finalized with status "${task.status}"${reason ? `: ${reason}` : "."} Try rephrasing the prompt (or a clearer source image) and generate again.`
          );
        }
      }
    }
    if (Date.now() >= deadline) {
      return fail(
        "timeout",
        `Meshy task ${taskId} did not finish within ${Math.round(timeoutMs / 1000)}s (last status: "${lastStatus}", progress ${lastProgress}%). The generation may still complete and consume credits — retry later, or check it at https://www.meshy.ai.`
      );
    }
    await sleep(pollIntervalMs);
  }
}

/**
 * Appended to every error raised after a text→3D preview succeeded: the
 * preview task is already paid for, and its untextured mesh stays retrievable.
 */
function previewNotice(previewTaskId: string, credits: number | undefined): string {
  const paid =
    typeof credits === "number"
      ? `${credits} Meshy credit${credits === 1 ? "" : "s"} consumed`
      : "credits already consumed";
  return `The preview mesh was generated before this error — Meshy preview task ${previewTaskId} (${paid}). Its untextured GLB is still available: GET ${MESHY_API_BASE}${MESHY_TEXT_TO_3D_PATH}/${previewTaskId} with your key, or open the task at https://www.meshy.ai.`;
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
  let credits = 0;
  let sawCredits = false;
  const addCredits = (task: MeshyTask) => {
    if (typeof task.consumed_credits === "number") {
      credits += task.consumed_credits;
      sawCredits = true;
    }
  };

  let path: string;
  let firstBody: unknown;
  if (text) {
    path = MESHY_TEXT_TO_3D_PATH;
    firstBody = buildMeshyPreviewBody(options.prompt as string, options.quality);
  } else {
    path = MESHY_IMAGE_TO_3D_PATH;
    firstBody = buildMeshyImageBody(options.imageUrl as string, options.quality);
  }

  // ── 1. Text: preview mesh / image: the whole textured task ────────────────
  const first = await submit(options.apiKey, path, firstBody);
  if (!first.ok) return first;
  const firstDone = await waitFor(
    options.apiKey,
    path,
    first.taskId,
    deadline,
    timeoutMs,
    pollIntervalMs
  );
  if (!firstDone.ok) return firstDone;
  addCredits(firstDone.task);

  // ── 2. Text only: texture the preview mesh ────────────────────────────────
  let taskId = first.taskId;
  let finalTask = firstDone.task;
  if (text) {
    // The preview is finished and paid for from here on: every later error
    // names it, so the mesh can still be retrieved from Meshy.
    const previewCredits = firstDone.task.consumed_credits;
    const afterPreview = (error: GenerateModelError): GenerateModelError => ({
      ...error,
      message: `${error.message}\n\n${previewNotice(first.taskId, previewCredits)}`,
    });
    const refine = await submit(options.apiKey, path, buildMeshyRefineBody(first.taskId));
    if (!refine.ok) return afterPreview(refine);
    const refineDone = await waitFor(
      options.apiKey,
      path,
      refine.taskId,
      deadline,
      timeoutMs,
      pollIntervalMs
    );
    if (!refineDone.ok) return afterPreview(refineDone);
    addCredits(refineDone.task);
    taskId = refine.taskId;
    finalTask = refineDone.task;
    if (typeof finalTask.model_urls?.glb !== "string" || !finalTask.model_urls.glb) {
      return afterPreview(
        fail("bad_response", `Meshy task ${taskId} succeeded but returned no GLB URL.`)
      );
    }
  }

  const modelUrl = finalTask.model_urls?.glb;
  if (typeof modelUrl !== "string" || !modelUrl) {
    return fail("bad_response", `Meshy task ${taskId} succeeded but returned no GLB URL.`);
  }
  return {
    ok: true,
    model: {
      taskId,
      modelUrl,
      previewImageUrl: typeof finalTask.thumbnail_url === "string" ? finalTask.thumbnail_url : "",
      quality: options.quality,
      modelVersion: tier.aiModel,
      mode: text ? "text" : "image",
      input: text ? (options.prompt as string) : (options.imageUrl as string),
      creditsConsumed: sawCredits ? credits : null,
      costUsd: null,
      provider: "meshy",
      license: MESHY_LICENSE,
      attribution: MESHY_ATTRIBUTION,
    },
  };
}

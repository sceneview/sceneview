/** One short, resumable interaction with the SceneView key-free generation service. */
import { Buffer } from "node:buffer";
import type { GenerateModelError, GenerateModelResult } from "./generate-model.js";
import {
  claimFreePost,
  claimStep,
  freeStatusSlot,
  freeWindowOpen,
  type GenerationJob,
  readStep,
  replaceMissingFreeJob,
  saveStep,
} from "./generation-jobs.js";

const ORIGIN = "https://ar.sceneview.dev";
export const FREE_TIER_ENDPOINT = `${ORIGIN}/v4/mcp/generate`;
export const FREE_TIER_WAITLIST_URL = "https://sceneview.github.io/teams.html#contact";
export const FREE_TIER_LABEL = "free (TRELLIS.2 512, SceneView free tier)";
const DEFAULT_POLL_MS = 60_000;
const HTTP_TIMEOUT_MS = 8_000;
const DELIVERY_PATH =
  /^\/v4\/mcp\/generate\/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\.glb$/i;

export function freeTierDisabledLocally(): boolean {
  const value = process.env.SCENEVIEW_FREE_GENERATION?.trim().toLowerCase();
  return value === "0" || value === "false" || value === "off";
}

/** Old installations could name a different recipient. Require an explicit switch
 * before sending any of their input or recovery credentials to the canonical service.
 */
export function freeEndpointError(): string | undefined {
  const configured = process.env.SCENEVIEW_FREE_GENERATION_ENDPOINT?.trim();
  if (configured && configured !== FREE_TIER_ENDPOINT) {
    return "A different SCENEVIEW_FREE_GENERATION_ENDPOINT is configured. Clear it to use the SceneView service at https://ar.sceneview.dev, or select a BYOK provider.";
  }
}

type Input = { prompt?: string; imageUrl?: string };

function admissionBody(input: Input, version: string): string {
  return JSON.stringify({
    client: "sceneview-mcp",
    version,
    ...(input.prompt != null ? { prompt: input.prompt } : { imageUrl: input.imageUrl }),
  });
}

export function validateFreeInput(input: Input, version: string): string | undefined {
  if (!/^[0-9A-Za-z._+-]{1,40}$/.test(version)) return "Invalid SceneView MCP package version.";
  if ((input.prompt != null) === (input.imageUrl != null))
    return "Provide exactly one prompt or imageUrl for free generation.";
  if (input.prompt != null) {
    if (
      typeof input.prompt !== "string" ||
      !input.prompt.trim() ||
      input.prompt.trim().length > 1000
    )
      return "The free tier accepts 1 to 1,000 UTF-16 units after trimming the prompt.";
  } else {
    // The Worker checks public addresses, redirects, media type and bytes at fetch time.
    // Resolving or fetching here would disclose the photo host to an additional client.
    let url: URL | undefined;
    if (typeof input.imageUrl === "string" && input.imageUrl.length <= 2048) {
      try {
        url = new URL(input.imageUrl);
      } catch {
        // Report the same actionable requirements for malformed URLs.
      }
    }
    if (url?.protocol !== "https:" || url.port || url.username || url.password)
      return "Use a public HTTPS image URL on port 443 without credentials, at most 2,048 UTF-16 units. The Worker accepts JPEG or PNG up to 10 MiB.";
  }
  if (Buffer.byteLength(admissionBody(input, version), "utf8") > 8192)
    return "The free-tier request exceeds 8,192 UTF-8 bytes.";
}

interface FreeResponse {
  ok?: boolean;
  jobId?: string;
  status?: string;
  expiresAt?: string;
  pollAfterMs?: number;
  modelUrl?: string;
  viewInArUrl?: string;
  error?: string;
  message?: string;
  scope?: string;
  resetAt?: string;
  limit?: number;
}

interface Schedule {
  nextAt: number;
  failures: number;
  message: string;
}

function pending(message: string, pollAfterMs: number): GenerateModelError {
  return { ok: false, code: "pending", message, pollAfterMs };
}

function waitFor(job: GenerationJob, message: string, delay: number, failures = 0) {
  saveStep(job, "free-poll", { nextAt: Date.now() + delay, failures, message });
  return pending(message, delay);
}

function retry(job: GenerationJob, message: string, previous?: Schedule) {
  const failures = Math.min(6, (previous?.failures ?? 0) + 1);
  const delay = Math.min(60_000, 2_000 * 2 ** (failures - 1));
  return waitFor(job, message, delay, failures);
}

const terminalReasons: Readonly<Record<string, string>> = {
  invalid_image:
    "The service could not use the photo. Check that its public link serves a JPEG or PNG of at most 10 MiB.",
  concept_refused: "The concept image was refused by the image provider's safety checks.",
  concept_unavailable:
    "The concept image could not be recovered. The image provider may already have billed this step.",
  dispatch_expired:
    "The service could not hand off a generation step before its preparation window closed.",
  model_refused: "The model provider refused the service's account at submission.",
  model_failed: "The model provider could not deliver a usable mesh.",
  model_unconfirmed:
    "The service could not confirm the provider's result at its final check. The provider may already have billed the computation.",
  archive_expired:
    "The service could not archive the provider's GLB before its recovery window closed.",
};

const refusalStatus: Readonly<Record<string, number>> = {
  invalid_request: 400,
  idempotency_conflict: 409,
  expired_key: 410,
  disabled: 503,
  budget_exhausted: 503,
  daily_limit: 429,
};

function refusal(body: FreeResponse, status: number): GenerateModelError {
  const detail = [body.message || `The free service returned HTTP ${status}.`, body.error];
  if (body.error === "daily_limit") {
    detail.push(
      `Daily ${body.scope === "network" ? "network" : "installation"} limit: ${body.limit}. Resets at ${body.resetAt}.`
    );
  }
  detail.push(
    `Waitlist: ${FREE_TIER_WAITLIST_URL}. For a separate generation on your account, configure TRIPO_API_KEY, RUNWARE_API_KEY or MESHY_API_KEY locally.`
  );
  return {
    ok: false,
    code:
      body.error === "daily_limit"
        ? "rate_limited"
        : body.error === "invalid_request"
          ? "invalid_input"
          : "unavailable",
    message: detail.join(" "),
  };
}

/** Both links are bearer capabilities. Accept only the service's own model and viewer. */
function delivery(body: FreeResponse): { modelUrl: string; viewInArUrl: string } | undefined {
  if (typeof body.modelUrl !== "string" || typeof body.viewInArUrl !== "string") return;
  try {
    const model = new URL(body.modelUrl, ORIGIN);
    const viewer = new URL(body.viewInArUrl, ORIGIN);
    if (model.href !== ORIGIN + model.pathname || !DELIVERY_PATH.test(model.pathname)) return;
    if (
      viewer.origin !== ORIGIN ||
      viewer.username ||
      viewer.password ||
      viewer.pathname !== "/open" ||
      viewer.searchParams.get("url") !== model.href ||
      viewer.searchParams.get("utm_source") !== "sceneview_mcp"
    )
      return;
    return { modelUrl: model.href, viewInArUrl: viewer.href };
  } catch {
    return;
  }
}

async function request(job: GenerationJob, installId: string, method: "GET" | "POST") {
  const headers: Record<string, string> = {
    Accept: "application/json",
    "X-SceneView-MCP-Install": installId,
  };
  const options: RequestInit = {
    method,
    headers,
    redirect: "error",
    signal: AbortSignal.timeout(HTTP_TIMEOUT_MS),
  };
  let url = FREE_TIER_ENDPOINT;
  if (method === "POST") {
    headers["Content-Type"] = "application/json";
    headers["Idempotency-Key"] = job.jobId;
    options.body = admissionBody(job, job.version);
  } else {
    url += `/${encodeURIComponent(job.jobId)}`;
  }
  const response = await fetch(url, options);
  const body = (await response.json()) as FreeResponse;
  return { status: response.status, body, date: response.headers.get("date") };
}

/** New calls attempt admission once. Every recovery begins by reading the same job. */
export async function resumeFreeJob(
  job: GenerationJob
): Promise<GenerateModelResult | (GenerateModelError & { successor: GenerationJob })> {
  const configurationError = freeEndpointError();
  if (configurationError) return { ok: false, code: "unavailable", message: configurationError };
  if (!job.installId)
    return {
      ok: false,
      code: "invalid_input",
      message: "The saved job is missing its installation ID.",
    };
  const terminal = readStep<GenerateModelResult>(job, "free-terminal");
  if (terminal) {
    if (!terminal.ok || Date.parse(terminal.model.expiresAt ?? "") > Date.now()) return terminal;
    return {
      ok: false,
      code: "unavailable",
      message: `This free result expired at ${terminal.model.expiresAt}. Check your downloaded copy.`,
    };
  }
  const schedule = readStep<Schedule>(job, "free-poll");
  if (schedule && schedule.nextAt > Date.now())
    return pending(schedule.message, schedule.nextAt - Date.now());

  // A process can stop between this marker and fetch. GET + 404 inside the window
  // repairs that interruption. Even overlapping processes POST the same body and key.
  let post = claimFreePost(job);
  let method: "POST" | "GET" = post ? "POST" : "GET";
  for (;;) {
    const statusSlot = method === "GET" && !freeWindowOpen(job) ? freeStatusSlot(job) : undefined;
    let reply: Awaited<ReturnType<typeof request>>;
    try {
      reply = await request(job, job.installId, method);
    } catch {
      return retry(
        job,
        "The free service response was interrupted. Resume this job to check its status.",
        schedule
      );
    }

    // A dated status read may reconcile this POST once the Worker has replied.
    // A live process still inside fetch cannot be superseded by another caller.
    if (post) claimStep(job, `${post}-answered`, {});
    const { body, status } = reply;
    if (!body || typeof body !== "object")
      return retry(job, "Unreadable free service response. Resume this job.", schedule);
    if (status === 503 && body.error === "unavailable")
      return retry(job, body.message || "The free service is temporarily unavailable.", schedule);

    if (
      method === "GET" &&
      status === 404 &&
      body.ok === false &&
      body.error === "not_found" &&
      body.jobId === undefined &&
      body.status === undefined &&
      body.expiresAt === undefined &&
      body.modelUrl === undefined &&
      body.viewInArUrl === undefined
    ) {
      if (!freeWindowOpen(job)) {
        const successor = statusSlot && replaceMissingFreeJob(job, statusSlot, reply.date);
        if (successor)
          return {
            ok: false,
            code: "unavailable",
            message: "The service confirmed that the old job was never admitted.",
            successor,
          };
        return {
          ok: false,
          code: "unavailable",
          message: `${body.message || "The service could not find this job."} Its admission window is closed. Check the saved installation and any downloaded copy.`,
        };
      }
      post = claimFreePost(job, true);
      if (!post) return pending("Another caller is recovering this job.", 1000);
      method = "POST";
      continue;
    }

    if (
      body.ok === false &&
      body.jobId === undefined &&
      body.status === undefined &&
      body.expiresAt === undefined &&
      body.modelUrl === undefined &&
      body.viewInArUrl === undefined &&
      typeof body.error === "string" &&
      refusalStatus[body.error] === status
    ) {
      const result = refusal(body, status);
      if (body.error === "idempotency_conflict") {
        // GET could return a real model for the other input. Never present it as this job's output.
        saveStep(job, "free-terminal", result);
      } else if (post) {
        saveStep(job, `${post}-refused`, { expired: body.error === "expired_key" });
        result.message +=
          " This admission was refused. Repeat the original input when ready to retry.";
      }
      return result;
    }

    if (body.ok !== true || !body.expiresAt || !Number.isFinite(Date.parse(body.expiresAt)))
      return retry(
        job,
        "The free service returned an unconfirmed status. Resume this job.",
        schedule
      );
    if (method === "GET" && status === 200 && body.status === "awaiting_input") {
      claimStep(job, "free-admitted", {});
      post = claimFreePost(job, true);
      if (!post) return pending("Another caller is recovering this job.", 1000);
      method = "POST";
      continue;
    }
    if (
      (method === "POST" && status === 202 && body.jobId === job.jobId) ||
      (method === "GET" && status === 200 && body.status === "running")
    ) {
      claimStep(job, "free-admitted", {});
      const poll = body.pollAfterMs;
      return waitFor(
        job,
        `The free-tier job is running. Status and model expire at ${body.expiresAt}.`,
        typeof poll === "number" && Number.isSafeInteger(poll) && poll > 0 ? poll : DEFAULT_POLL_MS
      );
    }
    if (
      method === "GET" &&
      status === 200 &&
      body.status === "failed" &&
      typeof body.error === "string"
    ) {
      const failed: GenerateModelError = {
        ok: false,
        code: "task_failed",
        message: [
          `Free-tier job failed (${body.error}).`,
          terminalReasons[body.error] || "The service ended the job.",
          "Keep this job ID for support. A separate generation can incur another charge for the service owner.",
        ].join(" "),
      };
      try {
        saveStep(job, "free-terminal", failed);
      } catch {
        // A full disk must not hide the server's terminal diagnosis.
      }
      return failed;
    }
    if (method === "GET" && status === 200 && body.status === "succeeded") {
      const files = delivery(body);
      if (files) {
        const result: GenerateModelResult = {
          ok: true,
          model: {
            taskId: job.jobId,
            ...files,
            expiresAt: body.expiresAt,
            previewImageUrl: "",
            quality: "fast",
            modelVersion: "TRELLIS.2 (512)",
            mode: job.prompt !== undefined ? "text" : "image",
            input: job.prompt ?? job.imageUrl ?? "",
            creditsConsumed: null,
            costUsd: null,
            provider: "free",
            license: "TRELLIS.2 model weights are MIT-licensed (Microsoft).",
            attribution: "TRELLIS.2 (Microsoft) via the SceneView free tier",
          },
        };
        try {
          saveStep(job, "free-terminal", result);
        } catch {
          result.model.retrievalNote =
            "Could not save the delivery links locally. Download the GLB now or resume this job before the stated expiry.";
        }
        return result;
      }
    }
    return retry(
      job,
      "The free service returned an unconfirmed result. Resume this job.",
      schedule
    );
  }
}

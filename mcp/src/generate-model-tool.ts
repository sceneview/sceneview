/**
 * `generate_3d_model` orchestration: picks the mode, runs it, then applies
 * the shared output stage (real-world scale, `save_to_path`).
 *
 * Modes:
 *   - "parametric": deterministic primitives from a structured description,
 *     built locally — no key, no network (`generate-model-parametric.ts`).
 *   - "trellis" / "tripo" / "meshy": BYOK providers, billed to the user's own
 *     account (`generate-model.ts`, `generate-model-runware.ts`,
 *     `generate-model-meshy.ts`).
 *   - "free": SceneView's key-free service (`generate-model-hosted.ts`).
 *
 * Network-backed modes keep a local receipt so a repeated tool call can resume.
 */

import { Buffer } from "node:buffer";
import {
  formatGenerateResult,
  type GenerateModelResult,
  type GenerateProvider,
  missingKeyError,
  resumePaidJob,
} from "./generate-model.js";
import {
  freeEndpointError,
  freeTierDisabledLocally,
  resumeFreeJob,
  validateFreeInput,
} from "./generate-model-hosted.js";
import {
  checkSavePath,
  downloadGlb,
  type NormalizeResult,
  normalizeGlbScale,
  parseTargetSize,
  type ScaleReport,
  writeGlbFile,
} from "./generate-model-output.js";
import {
  buildParametricGlb,
  type LengthUnit,
  type ParametricPart,
} from "./generate-model-parametric.js";
import { MESHY_MAX_PROMPT_LENGTH } from "./generate-model-meshy.js";
import { PACKAGE_VERSION } from "./generated/version.js";
import {
  currentFreeJob,
  type GenerationInput,
  type GenerationJob,
  loadGenerationJob,
  openGenerationJob,
} from "./generation-jobs.js";
import type { DispatchContext, ToolResult } from "./tools/types.js";

/** Largest parametric GLB returned inline (base64) when no `save_to_path` is given. */
export const MAX_INLINE_GLB_BYTES = 512 * 1024;

function errorResult(text: string): ToolResult {
  return { content: [{ type: "text", text }], isError: true };
}

/** A shared, multi-user surface must never write to its own disk on a caller's behalf. */
function isLocal(ctx: DispatchContext): boolean {
  return (
    (ctx.extras?.surface === undefined || ctx.extras.surface === "stdio") &&
    ctx.userId === undefined &&
    ctx.apiKeyId === undefined
  );
}

function fmt(v: number): string {
  return `${Math.round(v * 1000) / 1000}`;
}

function scaleLines(scale: ScaleReport, savedToFile: boolean): string[] {
  const d = scale.dimensions;
  const o = scale.originalDimensions;
  const lines = [
    "### Real-world scale",
    "",
    `- **Units:** metres (glTF's unit; 1 unit = 1 m in SceneView)`,
    `- **Size (W × H × D):** ${fmt(d.width)} × ${fmt(d.height)} × ${fmt(d.depth)} m`,
  ];
  if (scale.target) {
    lines.push(
      `- **Target:** \`${scale.target.key}\` = ${fmt(scale.target.meters)} m`,
      `- **Scale factor applied:** ${scale.scaleFactor} (from ${fmt(o.width)} × ${fmt(o.height)} × ${fmt(o.depth)} m)`
    );
    if (!savedToFile) {
      lines.push(
        `- The provider's file itself is unscaled: pass \`save_to_path\` to get a rescaled GLB, or scale the \`ModelNode\` by ${scale.scaleFactor}.`
      );
    }
  }
  return lines;
}

/** Recover an existing operation before consulting the current default provider or keys. */
function resolveJob(a: Record<string, unknown>): GenerationJob {
  if (a.jobId !== undefined) {
    if (
      typeof a.jobId !== "string" ||
      [a.prompt, a.imageUrl, a.provider, a.quality, a.requestId, a.parts].some(
        (value) => value !== undefined
      )
    ) {
      throw new Error("Resume with jobId and any output options only.");
    }
    return loadGenerationJob(a.jobId);
  }
  const { provider, requestId, prompt, imageUrl } = a;
  if (
    provider !== undefined &&
    provider !== "free" &&
    provider !== "tripo" &&
    provider !== "trellis" &&
    provider !== "meshy"
  ) {
    throw new Error("Choose provider free, tripo, trellis, meshy or parametric.");
  }
  if (
    requestId !== undefined &&
    (typeof requestId !== "string" || !/^[A-Za-z0-9._-]{1,128}$/.test(requestId))
  ) {
    throw new Error(
      "requestId must be 1 to 128 ASCII letters, digits, dots, underscores or hyphens."
    );
  }
  if (
    (prompt != null) === (imageUrl != null) ||
    (prompt != null && (typeof prompt !== "string" || !prompt.trim())) ||
    (imageUrl != null && (typeof imageUrl !== "string" || !imageUrl.trim()))
  ) {
    throw new Error("Provide exactly one non-empty prompt or imageUrl, or resume with jobId.");
  }
  const input: GenerationInput = {
    provider,
    prompt: typeof prompt === "string" ? prompt : undefined,
    imageUrl: typeof imageUrl === "string" ? imageUrl : undefined,
    quality: a.quality === "hd" ? "hd" : "fast",
    requestId,
  };
  if (a.quality !== undefined && a.quality !== "hd" && a.quality !== "fast") {
    throw new Error("Choose quality fast or hd.");
  }
  const select = (pinned?: GenerateProvider): GenerateProvider => {
    const chosen =
      pinned ??
      provider ??
      (process.env.TRIPO_API_KEY?.trim()
        ? "tripo"
        : process.env.RUNWARE_API_KEY?.trim()
          ? "trellis"
          : process.env.MESHY_API_KEY?.trim()
            ? "meshy"
            : "free");
    if (chosen === "free") {
      if (freeTierDisabledLocally())
        throw new Error(`Free generation is disabled locally. ${missingKeyError().message}`);
      const error = freeEndpointError() ?? validateFreeInput(input, PACKAGE_VERSION);
      if (error) throw new Error(error);
    } else {
      const key =
        chosen === "tripo"
          ? process.env.TRIPO_API_KEY
          : chosen === "meshy"
            ? process.env.MESHY_API_KEY
            : process.env.RUNWARE_API_KEY;
      if (!key?.trim()) {
        throw new Error(missingKeyError(chosen).message);
      }
      // Meshy's own limit is shorter than Tripo's and Runware's.
      const maxPrompt = chosen === "meshy" ? MESHY_MAX_PROMPT_LENGTH : 1024;
      if (input.prompt && input.prompt.trim().length > maxPrompt)
        throw new Error(
          chosen === "meshy"
            ? `The prompt exceeds Meshy's ${maxPrompt}-character limit.`
            : "The prompt exceeds 1024 UTF-16 units."
        );
      if (input.imageUrl && !/^https?:\/\//i.test(input.imageUrl.trim()))
        throw new Error("Provide a public HTTP(S) image URL.");
    }
    return chosen;
  };
  return openGenerationJob(input, select, PACKAGE_VERSION);
}

/** Run `generate_3d_model` with raw MCP arguments. Never throws. */
export async function runGenerate3dModel(
  args: Record<string, unknown> | undefined,
  ctx: DispatchContext = {}
): Promise<ToolResult> {
  const a = args ?? {};

  // ── Validate the shared options first: a bad path never costs credits ────
  const target = parseTargetSize(a.targetSize);
  if (target && "error" in target) return errorResult(target.error);
  const targetSize = target && !("error" in target) ? target : null;

  const overwrite = a.overwrite === true;
  let savePath: string | null = null;
  if (a.save_to_path !== undefined && a.save_to_path !== null) {
    if (!isLocal(ctx)) {
      return errorResult(
        "`save_to_path` is only available in the local package (`npx -y sceneview-mcp`): the hosted endpoint is shared and has no access to your disk. Omit it, or run the server locally."
      );
    }
    const check = await checkSavePath(a.save_to_path, overwrite);
    if (!check.ok) return errorResult(check.message);
    savePath = check.path;
  }

  const provider = a.provider;
  const parametric = provider === "parametric" || (provider === undefined && a.parts !== undefined);

  if (parametric && (a.jobId !== undefined || a.requestId !== undefined)) {
    return errorResult("jobId and requestId apply only to AI generation.");
  }
  if (parametric) {
    if (a.prompt !== undefined || a.imageUrl !== undefined) {
      return errorResult(
        'Parametric mode builds from `parts` only. Drop `prompt` / `imageUrl`, or use provider "trellis" / "tripo" / "meshy" for AI generation.'
      );
    }
    const built = buildParametricGlb({
      parts: a.parts as ParametricPart[],
      units: a.units as LengthUnit | undefined,
      name: typeof a.name === "string" ? a.name : undefined,
    });
    if (!built.ok) return errorResult(built.message);
    const normalized = normalizeGlbScale(built.glb, targetSize);
    if (!normalized.ok) return errorResult(normalized.message);

    const lines = [
      "## Generated 3D model (parametric — deterministic primitives, no API key)",
      "",
      `- **Parts:** ${built.partCount} · **Triangles:** ${built.triangleCount} · **GLB size:** ${normalized.glb.length} bytes`,
    ];
    const structured: Record<string, unknown> = {
      mode: "parametric",
      bytes: normalized.glb.length,
      ...normalized.scale,
    };

    if (savePath) {
      const written = await writeGlbFile(savePath, normalized.glb, overwrite);
      if (!written.ok) return errorResult(written.message);
      lines.push(`- **Saved to:** \`${savePath}\``);
      structured.savedPath = savePath;
    } else if (normalized.glb.length <= MAX_INLINE_GLB_BYTES) {
      lines.push(
        "- **GLB:** returned base64-encoded in `structuredContent.glbBase64`. Pass `save_to_path` (local package) to write it straight to disk instead."
      );
      structured.glbBase64 = Buffer.from(normalized.glb).toString("base64");
    } else {
      return errorResult(
        `The parametric GLB is ${normalized.glb.length} bytes, too large to return inline (limit ${MAX_INLINE_GLB_BYTES}). Pass \`save_to_path\` to write it to disk.`
      );
    }

    lines.push(
      "",
      ...scaleLines(normalized.scale, true),
      "",
      "### Load it in SceneView",
      "",
      "```kotlin",
      'val model = rememberModelInstance(modelLoader, "models/parametric.glb")',
      "```"
    );
    return {
      content: [{ type: "text", text: lines.join("\n") }],
      structuredContent: structured,
    };
  }

  if (!isLocal(ctx)) {
    return errorResult(
      "AI generation and job recovery are only available in the local package (npx sceneview-mcp). This hosted tool builds parametric models from parts."
    );
  }
  let job: GenerationJob | undefined;
  let genResult: GenerateModelResult;
  try {
    job = resolveJob(a);
    if (job.provider === "free" && freeTierDisabledLocally()) {
      return errorResult(
        "Free generation is disabled locally by SCENEVIEW_FREE_GENERATION. The saved job can be resumed when enabled."
      );
    }
    if (job.provider === "free") {
      job = currentFreeJob(job);
      let result = await resumeFreeJob(job);
      while ("successor" in result) {
        job = result.successor;
        result = await resumeFreeJob(job);
      }
      genResult = result;
    } else {
      genResult = await resumePaidJob({
        ...job,
        prompt: job.prompt?.trim(),
        imageUrl: job.imageUrl?.trim(),
      });
    }
  } catch (err) {
    const reason = err instanceof Error ? err.message : String(err);
    return errorResult(
      job
        ? `Could not complete the operation. ${reason} Resume with jobId ${job.jobId}. A submitted stage may have been charged. To start a separate generation, pass the original input and provider with a new requestId. That can use another free allowance or incur another provider charge.`
        : reason
    );
  }
  const recovery = { jobId: job.jobId, mode: job.provider };
  const newRequest = `For a separate generation, repeat the original input with provider "${job.provider}" and a new requestId. ${job.provider === "free" ? "It can use another free allowance and incur a charge for SceneView’s maintainer." : "It can incur another charge on your provider account."}`;
  const resume = `Resume with generate_3d_model({ jobId: "${job.jobId}" }) on this installation. Repeat any desired output options. ${newRequest}`;
  if (!genResult.ok) {
    const pending = genResult.code === "pending";
    const delay = genResult.pollAfterMs
      ? ` Wait ${Math.ceil(genResult.pollAfterMs / 1000)} seconds before resuming.`
      : "";
    return {
      ...(pending ? {} : { isError: true }),
      content: [{ type: "text", text: `${genResult.message}${delay}\n\n${resume}` }],
      structuredContent: {
        ...recovery,
        status: genResult.code,
        pollAfterMs: genResult.pollAfterMs,
      },
    };
  }
  const baseText = `${formatGenerateResult(genResult)}\n\n${resume}`;
  const structured: Record<string, unknown> = {
    ...recovery,
    status: "succeeded",
    taskId: genResult.model.taskId,
    modelUrl: genResult.model.modelUrl,
    ...(genResult.model.viewInArUrl && { viewInArUrl: genResult.model.viewInArUrl }),
    ...(genResult.model.expiresAt && { expiresAt: genResult.model.expiresAt }),
  };
  if (!targetSize && !savePath) {
    return { content: [{ type: "text", text: baseText }], structuredContent: structured };
  }

  // Scale or save asked: fetch the file now, while its URL is still valid.
  const failAfterGeneration = (why: string): ToolResult => ({
    ...errorResult(
      `${baseText}\n\nPost-processing failed. ${why} Download the generated GLB from the link above or resume the same job.`
    ),
    structuredContent: structured,
  });
  const downloaded = await downloadGlb(
    genResult.model.modelUrl,
    job.provider === "free" ? 256 * 1024 * 1024 : undefined
  );
  if (!downloaded.ok) return failAfterGeneration(downloaded.message);
  let normalized: NormalizeResult;
  try {
    normalized = normalizeGlbScale(downloaded.glb, targetSize);
  } catch (err) {
    return failAfterGeneration(err instanceof Error ? err.message : String(err));
  }
  if (!normalized.ok) return failAfterGeneration(normalized.message);
  Object.assign(structured, normalized.scale, { bytes: normalized.glb.length });

  const extra: string[] = [];
  if (savePath) {
    // Without a target the provider bytes are saved untouched.
    const written = await writeGlbFile(
      savePath,
      targetSize ? normalized.glb : downloaded.glb,
      overwrite
    );
    if (!written.ok) return failAfterGeneration(written.message);
    structured.savedPath = savePath;
    extra.push(`- **Saved to:** \`${savePath}\` (${written.bytes} bytes)`);
  }
  const text = [
    baseText,
    "",
    ...scaleLines(normalized.scale, savePath !== null),
    ...(extra.length ? ["", ...extra] : []),
  ].join("\n");
  return { content: [{ type: "text", text }], structuredContent: structured };
}

/**
 * `generate_3d_model` orchestration: picks the mode, runs it, then applies
 * the shared output stage (real-world scale, `save_to_path`).
 *
 * Modes, all free on SceneView's side:
 *   - "parametric": deterministic primitives from a structured description,
 *     built locally — no key, no network (`generate-model-parametric.ts`).
 *   - "trellis" / "tripo" / "meshy": BYOK providers, billed to the user's own
 *     account (`generate-model.ts`, `generate-model-runware.ts`,
 *     `generate-model-meshy.ts`).
 *
 * There is no SceneView-hosted generation API behind any of these.
 */

import { Buffer } from "node:buffer";
import {
  formatGenerateResult,
  type GenerateProvider,
  type GenerateQuality,
  generateModel,
} from "./generate-model.js";
import {
  checkSavePath,
  downloadGlb,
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
import { remoteAllowsKeyedGeneration } from "./surfaces.js";
import type { DispatchContext, ToolResult } from "./tools/types.js";

/** Largest parametric GLB returned inline (base64) when no `save_to_path` is given. */
export const MAX_INLINE_GLB_BYTES = 512 * 1024;

function errorResult(text: string): ToolResult {
  return { content: [{ type: "text", text }], isError: true };
}

/** A shared, multi-user surface must never write to its own disk on a caller's behalf. */
function canWriteToDisk(ctx: DispatchContext): boolean {
  return ctx.extras?.surface !== "remote" && !ctx.userId && !ctx.apiKeyId;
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

/** Run `generate_3d_model` with raw MCP arguments. Never throws. */
export async function runGenerate3dModel(
  args: Record<string, unknown> | undefined,
  ctx: DispatchContext = {}
): Promise<ToolResult> {
  const a = args ?? {};
  const provider = a.provider;
  const parametric = provider === "parametric" || (provider === undefined && a.parts !== undefined);
  // A prompt without a provider would otherwise auto-select a key from the host.
  const hasPrompt = a.prompt !== undefined || a.imageUrl !== undefined;
  if (
    ctx.extras?.surface === "remote" &&
    !remoteAllowsKeyedGeneration() &&
    (!parametric || hasPrompt)
  ) {
    return errorResult(
      'Use provider "parametric" with a `parts` list and omit `prompt` and `imageUrl` on this endpoint. ' +
        'For "trellis", "tripo" or "meshy", use your own API key and run the local server with `npx -y sceneview-mcp`.'
    );
  }

  // ── Validate the shared options first: a bad path never costs credits ────
  const target = parseTargetSize(a.targetSize);
  if (target && "error" in target) return errorResult(target.error);
  const targetSize = target && !("error" in target) ? target : null;

  const overwrite = a.overwrite === true;
  let savePath: string | null = null;
  if (a.save_to_path !== undefined && a.save_to_path !== null) {
    if (!canWriteToDisk(ctx)) {
      return errorResult(
        "`save_to_path` is only available in the local package (`npx -y sceneview-mcp`): the hosted endpoint is shared and has no access to your disk. Omit it, or run the server locally."
      );
    }
    const check = await checkSavePath(a.save_to_path, overwrite);
    if (!check.ok) return errorResult(check.message);
    savePath = check.path;
  }

  if (parametric) {
    if (hasPrompt) {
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

  // ── BYOK provider modes ─────────────────────────────────────────────────
  const genResult = await generateModel({
    prompt: a.prompt as string | undefined,
    imageUrl: a.imageUrl as string | undefined,
    quality: a.quality as GenerateQuality | undefined,
    provider: provider as GenerateProvider | undefined,
  });
  const baseText = formatGenerateResult(genResult);
  if (!genResult.ok) return errorResult(baseText);

  const structured: Record<string, unknown> = {
    mode: genResult.model.provider,
    modelUrl: genResult.model.modelUrl,
  };
  if (!targetSize && !savePath) {
    return { content: [{ type: "text", text: baseText }], structuredContent: structured };
  }

  // Scale or save asked: fetch the file now, while its URL is still valid.
  const failAfterGeneration = (why: string) =>
    errorResult(
      `${baseText}\n\n### ⚠️ Post-processing failed\n\n${why}\nThe model was generated: download it from the URL above before it expires.`
    );
  const downloaded = await downloadGlb(genResult.model.modelUrl);
  if (!downloaded.ok) return failAfterGeneration(downloaded.message);
  const normalized = normalizeGlbScale(downloaded.glb, targetSize);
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

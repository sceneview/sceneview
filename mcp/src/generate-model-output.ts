/**
 * Output stage of `generate_3d_model`, shared by every mode (parametric,
 * TRELLIS.2, Tripo):
 *
 *   - real-world scale: measure the GLB (metres, glTF's unit) and, when the
 *     caller gives a target size, rescale it uniformly so that one dimension
 *     matches exactly;
 *   - `save_to_path`: write the GLB to a local file the caller names, after
 *     validating the path, never overwriting an existing file unless asked.
 *
 * The path is validated BEFORE any generation runs, so a bad path never
 * costs provider credits.
 */

import { randomUUID } from "node:crypto";
import * as path from "node:path";
import {
  type Bounds,
  type Dimensions,
  dimensionsOf,
  GlbError,
  measureGlb,
  parseGlb,
  scaleGlbDocument,
  writeGlb,
} from "./glb.js";

// ─── Target size ────────────────────────────────────────────────────────────

/** Exactly one key: the dimension the model is scaled to, in metres. */
export interface TargetSize {
  heightMeters?: number;
  widthMeters?: number;
  depthMeters?: number;
  maxDimensionMeters?: number;
}

const TARGET_KEYS = ["heightMeters", "widthMeters", "depthMeters", "maxDimensionMeters"] as const;
type TargetKey = (typeof TARGET_KEYS)[number];

/** Largest accepted target, in metres (a building, not a planet). */
const MAX_TARGET_METERS = 1000;

/** Validate `targetSize`. Returns the key + value, or an error message. */
export function parseTargetSize(
  value: unknown
): { key: TargetKey; meters: number } | { error: string } | null {
  if (value === undefined || value === null) return null;
  if (typeof value !== "object" || Array.isArray(value)) {
    return { error: "`targetSize` must be an object such as { heightMeters: 0.75 }." };
  }
  const entries = Object.entries(value as Record<string, unknown>).filter(
    ([, v]) => v !== undefined
  );
  if (entries.length !== 1 || !TARGET_KEYS.includes(entries[0][0] as TargetKey)) {
    return {
      error: `\`targetSize\` must set exactly one of: ${TARGET_KEYS.join(", ")}.`,
    };
  }
  const [key, meters] = entries[0] as [TargetKey, unknown];
  if (
    typeof meters !== "number" ||
    !Number.isFinite(meters) ||
    meters <= 0 ||
    meters > MAX_TARGET_METERS
  ) {
    return {
      error: `\`targetSize.${key}\` must be a number of metres between 0 and ${MAX_TARGET_METERS}.`,
    };
  }
  return { key, meters };
}

export interface ScaleReport {
  /** Always "meters": glTF's unit, and the unit of every number below. */
  units: "meters";
  /** Bounding box size before normalisation. */
  originalDimensions: Dimensions;
  /** Bounding box size of the GLB that is returned/saved. */
  dimensions: Dimensions;
  bounds: Bounds;
  /** Uniform scale applied (1 when no target size was asked). */
  scaleFactor: number;
  /** The requested target, when one was given. */
  target: { key: TargetKey; meters: number } | null;
}

export type NormalizeResult =
  | { ok: true; glb: Uint8Array; scale: ScaleReport }
  | { ok: false; message: string };

function round(v: number): number {
  return Math.round(v * 1e6) / 1e6;
}

function roundDims(d: Dimensions): Dimensions {
  return { width: round(d.width), height: round(d.height), depth: round(d.depth) };
}

function axisOf(key: TargetKey, dims: Dimensions): number {
  switch (key) {
    case "heightMeters":
      return dims.height;
    case "widthMeters":
      return dims.width;
    case "depthMeters":
      return dims.depth;
    default:
      return Math.max(dims.width, dims.height, dims.depth);
  }
}

/**
 * Measure a GLB and, when `target` is set, rescale it uniformly so the
 * targeted dimension equals `target.meters`. Without a target the bytes are
 * returned unchanged, with their measured size.
 */
export function normalizeGlbScale(
  glb: Uint8Array,
  target: { key: TargetKey; meters: number } | null
): NormalizeResult {
  let parsed: ReturnType<typeof parseGlb>;
  try {
    parsed = parseGlb(glb);
  } catch (err) {
    const cause = err instanceof GlbError ? err.message : String(err);
    return { ok: false, message: `The generated file is not a usable GLB: ${cause}` };
  }
  const bounds = measureGlb(parsed.json);
  if (!bounds) {
    return {
      ok: false,
      message:
        "The GLB has no measurable geometry (no POSITION min/max), so its real-world size cannot be reported.",
    };
  }
  const original = dimensionsOf(bounds);
  if (!target) {
    return {
      ok: true,
      glb,
      scale: {
        units: "meters",
        originalDimensions: roundDims(original),
        dimensions: roundDims(original),
        bounds: { min: bounds.min.map(round), max: bounds.max.map(round) } as Bounds,
        scaleFactor: 1,
        target: null,
      },
    };
  }
  const current = axisOf(target.key, original);
  if (!(current > 0)) {
    return {
      ok: false,
      message: `The model is flat along the dimension \`${target.key}\` targets, so it cannot be scaled to it.`,
    };
  }
  const factor = target.meters / current;
  const scaledJson = scaleGlbDocument(parsed.json, factor);
  const scaledBounds = measureGlb(scaledJson) ?? bounds;
  return {
    ok: true,
    glb: writeGlb(scaledJson, parsed.bin),
    scale: {
      units: "meters",
      originalDimensions: roundDims(original),
      dimensions: roundDims(dimensionsOf(scaledBounds)),
      bounds: { min: scaledBounds.min.map(round), max: scaledBounds.max.map(round) } as Bounds,
      scaleFactor: round(factor),
      target,
    },
  };
}

// ─── Provider download ──────────────────────────────────────────────────────

/** Provider GLBs are a few MB; refuse anything absurd. */
export const MAX_DOWNLOAD_BYTES = 100 * 1024 * 1024;
const DOWNLOAD_TIMEOUT_MS = 10_000;

/** Download a provider GLB (https only, bounded size and time). */
export async function downloadGlb(
  url: string,
  maxBytes = MAX_DOWNLOAD_BYTES
): Promise<{ ok: true; glb: Uint8Array } | { ok: false; message: string }> {
  if (!/^https:\/\//i.test(url)) {
    return {
      ok: false,
      message: "The provider returned a non-https model URL; not downloading it.",
    };
  }
  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(DOWNLOAD_TIMEOUT_MS) });
    if (!response.ok) {
      return {
        ok: false,
        message: `Downloading the generated GLB failed (HTTP ${response.status}).`,
      };
    }
    const declared = Number(response.headers.get("content-length") ?? 0);
    if (declared > maxBytes) {
      await response.body?.cancel();
      return { ok: false, message: `The generated GLB is larger than ${maxBytes} bytes.` };
    }
    if (!response.body) return { ok: false, message: "The GLB response has no body." };
    const reader = response.body.getReader();
    const chunks: Uint8Array[] = [];
    let length = 0;
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      length += value.length;
      if (length > maxBytes) {
        await reader.cancel();
        return { ok: false, message: `The generated GLB is larger than ${maxBytes} bytes.` };
      }
      chunks.push(value);
    }
    return { ok: true, glb: Buffer.concat(chunks, length) };
  } catch (err) {
    const cause = err instanceof Error ? err.message : String(err);
    return { ok: false, message: `Could not download the generated GLB (${cause}).` };
  }
}

// ─── save_to_path ───────────────────────────────────────────────────────────

export type SavePathCheck = { ok: true; path: string } | { ok: false; message: string };

/**
 * Validate a `save_to_path` before anything is generated:
 *   - an absolute path (the MCP server's working directory is not the
 *     user's, so a relative path would land somewhere surprising);
 *   - ending in `.glb`, with no `..` segment and no NUL byte;
 *   - whose parent directory already exists (nothing is created);
 *   - that is not an existing directory or symlink, and not an existing
 *     file unless `overwrite` is true.
 */
export async function checkSavePath(raw: unknown, overwrite: boolean): Promise<SavePathCheck> {
  if (typeof raw !== "string" || raw.trim() === "") {
    return { ok: false, message: "`save_to_path` must be a non-empty string." };
  }
  const value = raw.trim();
  if (value.includes("\0")) {
    return { ok: false, message: "`save_to_path` contains a NUL byte." };
  }
  if (!path.isAbsolute(value)) {
    return {
      ok: false,
      message: `\`save_to_path\` must be an absolute path (got "${value}"). The MCP server's working directory is not your project's, so relative paths are refused.`,
    };
  }
  if (value.split(/[\\/]/).includes("..")) {
    return { ok: false, message: "`save_to_path` must not contain `..` segments." };
  }
  if (path.extname(value).toLowerCase() !== ".glb") {
    return { ok: false, message: "`save_to_path` must end in `.glb`." };
  }
  const target = path.resolve(value);
  const fs = await import("node:fs/promises");

  try {
    const parent = await fs.stat(path.dirname(target));
    if (!parent.isDirectory()) {
      return { ok: false, message: `The parent of \`save_to_path\` is not a directory.` };
    }
  } catch {
    return {
      ok: false,
      message: `The directory ${path.dirname(target)} does not exist. Create it first; save_to_path never creates directories.`,
    };
  }

  try {
    const existing = await fs.lstat(target);
    if (existing.isSymbolicLink()) {
      return { ok: false, message: `${target} is a symbolic link; refusing to write through it.` };
    }
    if (!existing.isFile()) {
      return { ok: false, message: `${target} exists and is not a regular file.` };
    }
    if (!overwrite) {
      return {
        ok: false,
        message: `${target} already exists. If a prior save was interrupted, check the file or omit save_to_path to retrieve that job. Pass \`overwrite: true\` to replace it, or choose another path.`,
      };
    }
  } catch (err) {
    if ((err as NodeJS.ErrnoException).code !== "ENOENT") {
      return { ok: false, message: `Cannot inspect ${target}: ${(err as Error).message}` };
    }
  }
  return { ok: true, path: target };
}

/**
 * Write the GLB. Without `overwrite`, the file is opened exclusively (`wx`),
 * so a file that appeared since the check is still never clobbered.
 */
export async function writeGlbFile(
  target: string,
  glb: Uint8Array,
  overwrite: boolean
): Promise<{ ok: true; bytes: number } | { ok: false; message: string }> {
  const fs = await import("node:fs/promises");
  const temp = path.join(path.dirname(target), `.sceneview-${randomUUID()}.tmp`);
  try {
    await fs.writeFile(temp, glb, { flag: "wx", mode: 0o600 });
    if (overwrite) await fs.rename(temp, target);
    else await fs.link(temp, target);
    return { ok: true, bytes: glb.length };
  } catch (err) {
    const code = (err as NodeJS.ErrnoException).code;
    if (code === "EEXIST") {
      return {
        ok: false,
        message: `${target} already exists. If a prior save was interrupted, check the file or omit save_to_path to retrieve that job. Pass \`overwrite: true\` to replace it.`,
      };
    }
    return { ok: false, message: `Could not write ${target}: ${(err as Error).message}` };
  } finally {
    await fs.rm(temp, { force: true }).catch(() => {});
  }
}

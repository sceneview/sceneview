/** Search verified public model catalogs, or Sketchfab when a key is configured. */
import { searchKeyless } from "./keyless-models.js";

// ─── Configuration ──────────────────────────────────────────────────────────

const SKETCHFAB_SEARCH_ENDPOINT = "https://api.sketchfab.com/v3/search";
const DEFAULT_MAX_RESULTS = 6;
const MIN_MAX_RESULTS = 1;
const MAX_MAX_RESULTS = 10;
const SIGNUP_URL = "https://sketchfab.com/register";

// ─── Public types ───────────────────────────────────────────────────────────

export interface SearchModelsOptions {
  /** Free-text search query. Required. */
  query: string;
  /** Optional Sketchfab category slug (e.g. `"cars-vehicles"`, `"animals-pets"`). */
  category?: string;
  /**
   * Restrict results to downloadable models. Defaults to `true` so generated
   * code can actually load the asset; set to `false` to widen the search.
   */
  downloadable?: boolean;
  /** Cap the number of returned results. Clamped to [1, 10]. Default: 6. */
  maxResults?: number;
}

export interface ModelResult {
  uid: string;
  name: string;
  author: string;
  viewerUrl: string;
  thumbnailUrl: string;
  license: string;
  downloadable: boolean;
  triangleCount: number;
  embedUrl: string;
  source?: string;
  fileUrl?: string;
  sizeBytes?: number;
  loader?: string;
}

export interface SearchModelsSuccess {
  ok: true;
  results: ModelResult[];
  query: string;
  totalReturned: number;
  keyless?: boolean;
  /** A catalog did not answer: an empty list does not mean that there is no such model. */
  partial?: boolean;
}

export type SearchErrorCode =
  | "unauthorized"
  | "rate_limited"
  | "network"
  | "bad_response"
  | "invalid_input";

export interface SearchModelsError {
  ok: false;
  code: SearchErrorCode;
  message: string;
}

export type SearchModelsResult = SearchModelsSuccess | SearchModelsError;

// ─── Sketchfab API response shapes (only the fields we actually read) ──────

interface SketchfabUser {
  username?: string;
  displayName?: string;
}

interface SketchfabThumbnailImage {
  url?: string;
  width?: number;
  height?: number;
}

interface SketchfabThumbnails {
  images?: SketchfabThumbnailImage[];
}

interface SketchfabLicense {
  label?: string;
  slug?: string;
}

interface SketchfabModel {
  uid?: string;
  name?: string;
  viewerUrl?: string;
  embedUrl?: string;
  isDownloadable?: boolean;
  faceCount?: number;
  vertexCount?: number;
  user?: SketchfabUser;
  thumbnails?: SketchfabThumbnails;
  license?: SketchfabLicense;
}

interface SketchfabSearchResponse {
  results?: SketchfabModel[];
}

// ─── Helpers ────────────────────────────────────────────────────────────────

function clampMaxResults(value: number | undefined): number {
  if (typeof value !== "number" || Number.isNaN(value)) return DEFAULT_MAX_RESULTS;
  const floored = Math.floor(value);
  if (floored < MIN_MAX_RESULTS) return MIN_MAX_RESULTS;
  if (floored > MAX_MAX_RESULTS) return MAX_MAX_RESULTS;
  return floored;
}

/** Pick the largest available thumbnail so Claude-rendered cards look crisp. */
function pickThumbnail(model: SketchfabModel): string {
  const images = model.thumbnails?.images ?? [];
  if (images.length === 0) return "";
  const sorted = [...images].sort(
    (a, b) => (b.width ?? 0) * (b.height ?? 0) - (a.width ?? 0) * (a.height ?? 0)
  );
  return sorted[0]?.url ?? "";
}

function normalizeModel(model: SketchfabModel): ModelResult {
  return {
    uid: model.uid ?? "",
    name: model.name ?? "Untitled",
    author: model.user?.displayName ?? model.user?.username ?? "Unknown",
    viewerUrl: model.viewerUrl ?? "",
    thumbnailUrl: pickThumbnail(model),
    license: model.license?.label ?? model.license?.slug ?? "Unknown",
    downloadable: Boolean(model.isDownloadable),
    triangleCount: typeof model.faceCount === "number" ? model.faceCount : 0,
    embedUrl: model.embedUrl ?? "",
  };
}

function buildSearchUrl(options: {
  query: string;
  category?: string;
  downloadable: boolean;
  count: number;
}): string {
  const params = new URLSearchParams();
  params.set("type", "models");
  params.set("q", options.query);
  params.set("count", String(options.count));
  params.set("sort_by", "-likeCount");
  if (options.downloadable) {
    params.set("downloadable", "true");
  }
  if (options.category && options.category.trim().length > 0) {
    params.set("categories", options.category.trim());
  }
  return `${SKETCHFAB_SEARCH_ENDPOINT}?${params.toString()}`;
}

// ─── Public API ─────────────────────────────────────────────────────────────

/**
 * Search for 3D models matching `query`.
 *
 * Reads `SKETCHFAB_API_KEY` from the environment. All error paths return a
 * `SearchModelsError` rather than throwing, so the MCP dispatcher can render
 * a friendly message without wrapping the call in a try/catch.
 */
export async function searchModels(options: SearchModelsOptions): Promise<SearchModelsResult> {
  if (!options || typeof options.query !== "string" || options.query.trim().length === 0) {
    return {
      ok: false,
      code: "invalid_input",
      message: "Missing required parameter: `query` must be a non-empty string.",
    };
  }

  const count = clampMaxResults(options.maxResults);
  const apiKey = process.env.SKETCHFAB_API_KEY?.trim();
  if (!apiKey) {
    const query = options.query.trim();
    let results: ModelResult[];
    let partial: boolean;
    try {
      ({ results, partial } = await searchKeyless(query, count));
    } catch {
      return {
        ok: false,
        code: "network",
        message:
          "The model catalogs (sceneview.dev, Icosa Gallery, Poly Haven) did not answer. Check the network connection and try again.",
      };
    }
    return {
      ok: true,
      query,
      results,
      totalReturned: results.length,
      keyless: true,
      ...(partial ? { partial } : {}),
    };
  }
  const downloadable = options.downloadable !== false; // default: true
  const url = buildSearchUrl({
    query: options.query.trim(),
    category: options.category,
    downloadable,
    count,
  });

  let response: Response;
  try {
    response = await fetch(url, {
      headers: {
        Authorization: `Token ${apiKey}`,
        Accept: "application/json",
      },
    });
  } catch (err) {
    const cause = err instanceof Error ? err.message : String(err);
    return {
      ok: false,
      code: "network",
      message: `Could not reach Sketchfab (${cause}). Check your internet connection and try again.`,
    };
  }

  if (response.status === 401 || response.status === 403) {
    return {
      ok: false,
      code: "unauthorized",
      message: [
        "Sketchfab rejected the API key (HTTP " + response.status + ").",
        `Double-check the token at https://sketchfab.com/settings/password, or create a free account at ${SIGNUP_URL}.`,
      ].join(" "),
    };
  }

  if (response.status === 429) {
    return {
      ok: false,
      code: "rate_limited",
      message:
        "Sketchfab rate limit reached (HTTP 429). The free tier allows a few hundred requests per hour — wait a minute and retry, or upgrade your Sketchfab plan.",
    };
  }

  if (!response.ok) {
    return {
      ok: false,
      code: "bad_response",
      message: `Sketchfab returned HTTP ${response.status} ${response.statusText || ""}`.trim(),
    };
  }

  let payload: SketchfabSearchResponse;
  try {
    payload = (await response.json()) as SketchfabSearchResponse;
  } catch (err) {
    const cause = err instanceof Error ? err.message : String(err);
    return {
      ok: false,
      code: "bad_response",
      message: `Sketchfab returned invalid JSON: ${cause}`,
    };
  }

  const rawResults = Array.isArray(payload.results) ? payload.results : [];
  const results = rawResults.slice(0, count).map(normalizeModel);

  return {
    ok: true,
    results,
    query: options.query.trim(),
    totalReturned: results.length,
  };
}

function licenseText(license: string): string {
  if (/noncommercial|non-commercial|\bNC\b/i.test(license)) {
    return `${license} (commercial use prohibited)`;
  }
  if (/unknown|reserved|editorial/i.test(license)) {
    return `${license} (verify usage rights before use)`;
  }
  return license;
}

/**
 * Render a `SearchModelsResult` as the markdown text block the MCP dispatcher
 * returns to the client. Kept here (not in handler.ts) so unit tests can
 * verify formatting without touching the dispatch layer.
 */
export function formatSearchResults(result: SearchModelsResult): string {
  if (!result.ok) {
    return result.message;
  }

  if (result.keyless) {
    if (!result.results.length && result.partial) {
      return `## No reachable public models found for "${result.query}" yet

A model catalog or a file host did not answer, so this list may be incomplete. Try the same query again in a minute before you change it.`;
    }
    if (!result.results.length) {
      return `## No reachable public models found for "${result.query}"

Try a broader query. Only reachable glTF/GLB files with known authors and licenses are listed. SKETCHFAB_API_KEY optionally enables Sketchfab search.`;
    }
    const lines = [`## Public model results for "${result.query}" (${result.totalReturned})`];
    for (const model of result.results) {
      lines.push(
        "",
        `### ${model.name}`,
        `- **Source:** ${model.source} (${model.viewerUrl})`,
        `- **Author:** ${model.author}`,
        `- **License:** ${licenseText(model.license)}`,
        `- **Size:** ${model.sizeBytes === undefined ? "Unknown" : `${model.sizeBytes.toLocaleString("en-US")} bytes`}`,
        `- **Direct model URL:** ${model.fileUrl}`,
        "```kotlin",
        model.loader ?? "",
        "```"
      );
    }
    lines.push(
      "",
      "Preserve author and license attribution. For an offline app, download the model and any listed dependencies into src/main/assets/."
    );
    return lines.join("\n");
  }

  if (result.results.length === 0) {
    return [
      `## No Sketchfab models found for "${result.query}"`,
      "",
      "Try a broader query, drop the `category` filter, or set `downloadable: false` to include view-only models.",
    ].join("\n");
  }

  const lines: string[] = [
    `## Sketchfab results for "${result.query}" (${result.totalReturned})`,
    "",
  ];

  for (const model of result.results) {
    const triangles =
      model.triangleCount > 0
        ? `${model.triangleCount.toLocaleString()} triangles`
        : "triangle count unknown";
    const downloadable = model.downloadable ? "downloadable" : "view-only";

    lines.push(
      `### ${model.name}`,
      `- **Author:** ${model.author}`,
      `- **License:** ${licenseText(model.license)}`,
      `- **Geometry:** ${triangles} (${downloadable})`,
      `- **Viewer:** ${model.viewerUrl}`,
      `- **Embed URL:** ${model.embedUrl}`,
      `- **Thumbnail:** ${model.thumbnailUrl}`,
      `- **UID:** \`${model.uid}\``,
      ""
    );
  }

  lines.push(
    "---",
    'Tip: use the viewer URL to verify the model, then download a GLB from Sketchfab and load it with `rememberModelInstance(modelLoader, "models/your-file.glb")`.'
  );
  return lines.join("\n");
}

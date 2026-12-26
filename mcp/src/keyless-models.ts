import { MODEL_CATALOG } from "./generated/model-catalog.js";
import type { ModelResult } from "./search-models.js";

interface Candidate {
  id: string;
  name: string;
  author: string;
  license: string;
  sourceUrl: string;
  url: string;
  sizeBytes?: number;
  resources?: Record<string, string>;
  source: string;
}

const TIMEOUT_MS = 5000;
const MAX_JSON = 8 * 1024 * 1024;
const MAX_RESOURCES = 24;
// A single search is bounded across catalogs, including failed probes.
const SEARCH_TIMEOUT_MS = 15_000;
const MAX_REQUESTS = 45;
// The hosted server is anonymous: a repeated search must not reach the catalogs again.
const CACHE_MS = 10 * 60 * 1000;
const MAX_CACHED = 200;
const cache = new Map<string, { until: number; value: unknown }>();

function cached<T>(key: string): T | undefined {
  const hit = cache.get(key);
  if (hit && hit.until > Date.now()) return hit.value as T;
  cache.delete(key);
}

function remember<T>(key: string, value: T): T {
  if (cache.size >= MAX_CACHED) cache.delete(cache.keys().next().value ?? "");
  cache.set(key, { until: Date.now() + CACHE_MS, value });
  return value;
}

export function clearModelSearchCache(): void {
  cache.clear();
}

interface SearchBudget {
  /** Whether any catalog sent a list we could read: without one, "no result" would be a lie. */
  reached: boolean;
  /** A catalog or a file host that is down: the result is partial, so it is not kept. */
  partial: boolean;
  deadline: number;
  remaining: number;
}
const ALLOWED_FILE_HOSTS = new Set([
  "sceneview.dev",
  "s3.us-east-005.backblazeb2.com",
  "dl.polyhaven.org",
  "cdn.polyhaven.com",
  "storage.googleapis.com",
  "assets.icosa.gallery",
]);

function fileUrl(value: string): string | undefined {
  try {
    const url = new URL(value);
    if (
      url.protocol === "https:" &&
      !url.username &&
      !url.password &&
      !url.port &&
      ALLOWED_FILE_HOSTS.has(url.hostname)
    )
      return url.href;
  } catch {
    // Invalid catalog URL.
  }
}

async function request(budget: SearchBudget, url: string, range?: string): Promise<Response> {
  const timeLeft = budget.deadline - Date.now();
  if (budget.remaining <= 0 || timeLeft <= 0) throw new Error("Search budget exhausted");
  budget.remaining -= 1;
  const response = await fetch(url, {
    headers: range ? { Range: range } : { Accept: "application/json" },
    // A redirect is a refusal, not a page to follow. workerd rejects `redirect: "error"`.
    redirect: "manual",
    signal: AbortSignal.timeout(Math.min(TIMEOUT_MS, timeLeft)),
  }).catch((error) => {
    budget.partial = true;
    throw error;
  });
  if (!response.ok) {
    // A 404 is an answer. A busy or broken server is not: the file may be there in a minute.
    if (response.status === 429 || response.status >= 500) budget.partial = true;
    await response.body?.cancel();
    throw new Error(`HTTP ${response.status}`);
  }
  return response;
}

/** Read the header or a bounded JSON body, including servers that ignore Range. */
async function bytes(response: Response, cap: number, headerOnly = false): Promise<Uint8Array> {
  const reader = response.body?.getReader();
  if (!reader) throw new Error("Missing body");
  const chunks: Uint8Array[] = [];
  let length = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      const chunk = headerOnly ? value.subarray(0, cap - length) : value;
      length += chunk.length;
      if (length > cap) throw new Error("Response too large");
      chunks.push(chunk);
      if (headerOnly && length === cap) break;
    }
  } finally {
    await reader.cancel();
  }
  const output = new Uint8Array(length);
  let offset = 0;
  for (const chunk of chunks) {
    output.set(chunk, offset);
    offset += chunk.length;
  }
  return output;
}

async function json<T>(budget: SearchBudget, url: string): Promise<T> {
  const value = JSON.parse(
    new TextDecoder().decode(await bytes(await request(budget, url), MAX_JSON))
  ) as T;
  budget.reached = true;
  return value;
}

/** An armchair is a chair, but a chair is not hair, and "portable" is not a table. */
const COMPOUNDS = new Map(
  "arm+chair wheel+chair deck+chair space+ship star+ship air+ship air+plane sea+plane motor+bike mini+bus book+shelf night+stand"
    .split(" ")
    .map((word) => [word.replace("+", ""), word.split("+")[1]])
);
/** Words that describe a thing without naming it, whatever their place in the query. */
const DESCRIPTIONS =
  /^(?:.|\d+|an|the|some|3d|models?|low|high|poly|lowpoly|small|big|large|old|new|modern|vintage|simple|realistic|stylized|animated|free|red|green|blue|black|white|yellow|orange|pink|purple|brown|gr[ae]y|gold|silver)$/i;

function score(query: string, text: string): number {
  const tokens = (value: string) =>
    value
      .replace(/([a-z])([A-Z])/g, "$1 $2")
      .toLowerCase()
      .match(/[a-z0-9]+/g) ?? [];
  const singular = (word: string) =>
    word.length > 3 && /[^us]s$/.test(word) ? word.slice(0, -1) : word;
  const words = tokens(query)
    .filter(
      (word) => word.length > 1 && !["the", "and", "model", "of", "an", "in", "3d"].includes(word)
    )
    .map(singular);
  const haystack = tokens(text).map(singular);
  return words.filter((word) =>
    haystack.some((term) => term === word || COMPOUNDS.get(term) === word)
  ).length;
}

/**
 * What the query is about: "car" in "red sports car" and in "3d model of a car", "chair" in
 * "chair with wheels". The whole query when no word names a thing.
 */
function subject(query: string): string {
  for (const part of query.split(/\s+(?:with|in|on|for|of|from|and)\s+/i)) {
    const names = part.match(/[a-z0-9]+/gi)?.filter((word) => !DESCRIPTIONS.test(word));
    if (names?.length) return names[names.length - 1];
  }
  return query;
}

interface GltfDocument {
  asset?: { version?: string };
  buffers?: { uri?: string; byteLength?: number }[];
  images?: { uri?: string }[];
  meshes?: unknown[];
}

function responseSize(response: Response): number | undefined {
  const total =
    response.headers.get("content-range")?.split("/")[1] ??
    (response.status === 200 ? response.headers.get("content-length") : null);
  const size = total ? Number(total) : NaN;
  return Number.isSafeInteger(size) && size > 0 ? size : undefined;
}

async function checkResource(
  budget: SearchBudget,
  url: string
): Promise<{ size?: number } | undefined> {
  try {
    const response = await request(budget, url, "bytes=0-15");
    const header = await bytes(response, 16, true);
    if (
      !header.length ||
      /text\/html/i.test(response.headers.get("content-type") ?? "") ||
      /^\s*<(?:!doctype|html)/i.test(new TextDecoder().decode(header))
    )
      return;
    return { size: responseSize(response) };
  } catch {
    return;
  }
}

/** Verify that a catalog result is a GLB 2.0 or a glTF 2.0 with reachable dependencies. */
async function verify(
  budget: SearchBudget,
  candidate: Candidate
): Promise<ModelResult | undefined> {
  try {
    const url = fileUrl(candidate.url);
    if (!url) return;
    let sizeBytes = candidate.sizeBytes;
    const resources: Record<string, string> = Object.create(null);
    if (/\.glb$/i.test(new URL(url).pathname)) {
      const response = await request(budget, url, "bytes=0-19");
      const header = await bytes(response, 20, true);
      if (header.length !== 20 || new TextDecoder().decode(header.subarray(0, 4)) !== "glTF")
        return;
      const view = new DataView(header.buffer);
      if (
        view.getUint32(4, true) !== 2 ||
        view.getUint32(8, true) < 20 + view.getUint32(12, true) ||
        view.getUint32(16, true) !== 0x4e4f534a
      )
        return;
      sizeBytes = view.getUint32(8, true);
      const total = responseSize(response);
      if (total !== undefined && total !== sizeBytes) return;
    } else if (/\.gltf$/i.test(new URL(url).pathname)) {
      const root = await bytes(await request(budget, url), MAX_JSON);
      const document = JSON.parse(new TextDecoder().decode(root)) as GltfDocument;
      if (document.asset?.version !== "2.0" || !document.meshes?.length) return;
      const uris = [
        ...new Set(
          [...(document.buffers ?? []), ...(document.images ?? [])]
            .map((resource) => resource.uri)
            .filter((uri): uri is string => !!uri && !uri.startsWith("data:"))
        ),
      ];
      if (uris.length > MAX_RESOURCES) return;
      for (const uri of uris) {
        const mapped = candidate.resources?.[uri] ?? candidate.resources?.[decodeURIComponent(uri)];
        const target = fileUrl(mapped ?? "") ?? fileUrl(new URL(uri, url).href);
        if (!target) return;
        resources[uri] = target;
      }
      const checked = await Promise.all(uris.map((uri) => checkResource(budget, resources[uri])));
      if (checked.some((resource) => !resource)) return;
      for (const buffer of document.buffers ?? []) {
        const size = buffer.uri ? checked[uris.indexOf(buffer.uri)]?.size : undefined;
        if (size !== undefined && buffer.byteLength !== undefined && size < buffer.byteLength)
          return;
      }
      if (checked.every((resource) => resource?.size !== undefined)) {
        sizeBytes = root.length + checked.reduce((sum, resource) => sum + (resource?.size ?? 0), 0);
      }
    } else {
      return;
    }
    const kotlinString = (value: string) => JSON.stringify(value).replaceAll("$", "\\$");
    const loader = Object.keys(resources).length
      ? `rememberModelInstance(modelLoader, fileLocation = ${kotlinString(url)}, resourceResolver = { path -> mapOf(\n${Object.entries(
          resources
        )
          .map(([path, target]) => `    ${kotlinString(path)} to ${kotlinString(target)}`)
          .join(",\n")}\n)[path] ?: path })`
      : `rememberModelInstance(modelLoader, ${kotlinString(url)})`;
    return {
      uid: candidate.id,
      name: candidate.name,
      author: candidate.author,
      license: candidate.license,
      viewerUrl: candidate.sourceUrl,
      thumbnailUrl: "",
      downloadable: true,
      triangleCount: 0,
      embedUrl: "",
      source: candidate.source,
      fileUrl: url,
      sizeBytes,
      loader,
    };
  } catch {
    return;
  }
}

interface IcosaFormat {
  formatType?: string;
  root?: { url?: string };
  resources?: { relativePath: string; url: string }[];
}
interface IcosaAsset {
  assetId?: string;
  displayName?: string;
  authorName?: string;
  license?: string;
  licenseVersion?: string;
  formats?: IcosaFormat[];
}

/** "CC BY 3.0" from Icosa's license and version, or nothing when either is unknown. */
function icosaLicense(asset: IcosaAsset): string | undefined {
  if (asset.license === "CREATIVE_COMMONS_0") return "CC0";
  const terms = /^CREATIVE_COMMONS_(BY(?:_NC)?(?:_SA|_ND)?)$/.exec(asset.license ?? "")?.[1];
  const version = /^\d\.\d$/.exec(asset.licenseVersion ?? "")?.[0];
  return terms && version ? `CC ${terms.replaceAll("_", "-")} ${version}` : undefined;
}

/** A name typed by a stranger, on one line and short: it ends up in an assistant's context. */
function plain(text: string): string {
  return text
    .replace(/[\p{Cc}\p{Cf}`[\]<>]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 100);
}

async function icosa(budget: SearchBudget, query: string, count: number): Promise<Candidate[][]> {
  const params = new URLSearchParams({
    format: "GLTF2",
    keywords: query,
    pageSize: String(Math.min(24, count * 3)),
  });
  const result = await json<{ assets?: IcosaAsset[] }>(
    budget,
    `https://api.icosa.gallery/v1/assets?${params}`
  );
  // Icosa also matches inside words: "Dog" goes before "X-wing dogfight".
  const named = (asset: IcosaAsset) => score(query, asset.displayName ?? "");
  const assets = [...(result.assets ?? [])].sort((a, b) => named(b) - named(a));
  return assets.slice(0, count * 2).flatMap((asset) => {
    const { assetId, formats } = asset;
    const displayName = plain(asset.displayName ?? "");
    const authorName = plain(asset.authorName ?? "");
    const label = icosaLicense(asset);
    if (!assetId || !displayName || !authorName || !label) return [];
    const candidates = (formats ?? [])
      .filter(
        (format) =>
          format.root?.url &&
          fileUrl(format.root.url) &&
          ["GLTF2", "GLB"].includes(format.formatType ?? "")
      )
      .sort((a, b) => Number(b.formatType === "GLB") - Number(a.formatType === "GLB"))
      .slice(0, 3)
      .map((format) => ({
        id: assetId,
        name: displayName,
        author: authorName,
        license: label,
        sourceUrl: `https://icosa.gallery/view/${encodeURIComponent(assetId)}`,
        source: "Icosa Gallery",
        url: format.root?.url ?? "",
        resources: Object.fromEntries((format.resources ?? []).map((r) => [r.relativePath, r.url])),
      }));
    return candidates.length ? [candidates] : [];
  });
}

interface PolyAsset {
  name?: string;
  tags?: string[];
  categories?: string[];
  authors?: Record<string, string>;
}
interface PolyFile {
  url: string;
  size?: number;
  include?: Record<string, { url: string; size?: number }>;
}

async function polyHaven(
  budget: SearchBudget,
  query: string,
  count: number
): Promise<Candidate[][]> {
  const url = "https://api.polyhaven.com/assets?t=models";
  const index =
    cached<Record<string, PolyAsset>>(url) ??
    remember(url, await json<Record<string, PolyAsset>>(budget, url));
  const ranked = Object.entries(index)
    .map(([id, asset]) => ({
      id,
      asset,
      rank: score(
        query,
        [id, asset.name, ...(asset.tags ?? []), ...(asset.categories ?? [])].join(" ")
      ),
      about: score(
        subject(query),
        [id, asset.name, ...(asset.tags ?? []), ...(asset.categories ?? [])].join(" ")
      ),
    }))
    .filter((item) => item.about > 0 && Object.keys(item.asset.authors ?? {}).length)
    .sort((a, b) => b.rank - a.rank)
    .slice(0, Math.min(count * 2, 8));
  const candidates = await Promise.all(
    ranked.map(async ({ id, asset }) => {
      try {
        const files = await json<{ gltf?: Record<string, { gltf?: PolyFile }> }>(
          budget,
          `https://api.polyhaven.com/files/${encodeURIComponent(id)}`
        );
        const file = files.gltf?.["1k"]?.gltf;
        if (!file?.url) return [];
        return [
          {
            id,
            name: asset.name ?? id,
            author: Object.keys(asset.authors ?? {}).join(", "),
            license: "CC0",
            sourceUrl: `https://polyhaven.com/a/${encodeURIComponent(id)}`,
            source: "Poly Haven",
            url: file.url,
            sizeBytes:
              typeof file.size === "number"
                ? file.size +
                  Object.values(file.include ?? {}).reduce((sum, item) => sum + (item.size ?? 0), 0)
                : undefined,
            resources: Object.fromEntries(
              Object.entries(file.include ?? {}).map(([path, item]) => [path, item.url])
            ),
          },
        ];
      } catch {
        return [];
      }
    })
  );
  return candidates.filter((group) => group.length > 0);
}

/** Check a few candidates concurrently, and try alternate formats for each asset. */
async function collect(
  budget: SearchBudget,
  groups: Candidate[][],
  count: number
): Promise<ModelResult[]> {
  const results: ModelResult[] = [];
  for (
    let offset = 0;
    offset < groups.length &&
    results.length < count &&
    budget.remaining > 0 &&
    Date.now() < budget.deadline;
    offset += 4
  ) {
    const found = await Promise.all(
      groups.slice(offset, offset + 4).map(async (group) => {
        for (const candidate of group.slice(0, 3)) {
          const result = await verify(budget, candidate);
          if (result) return result;
        }
      })
    );
    results.push(...found.filter((result): result is ModelResult => result !== undefined));
  }
  return results.slice(0, count);
}

/**
 * The verified models for a query. `partial` when a catalog or a file host did not answer, so an
 * empty list proves nothing. Throws when no catalog answers at all.
 */
export async function searchKeyless(
  query: string,
  count: number
): Promise<{ results: ModelResult[]; partial: boolean }> {
  const key = `${count} ${query.toLowerCase()}`;
  const hit = cached<ModelResult[]>(key);
  if (hit) return { results: hit, partial: false };
  const budget: SearchBudget = {
    deadline: Date.now() + SEARCH_TIMEOUT_MS,
    remaining: MAX_REQUESTS,
    reached: false,
    partial: false,
  };
  const results = await searchCatalogs(budget, query, count);
  if (!results.length && !budget.reached) throw new Error("No model catalog answered");
  if (!budget.partial) remember(key, results);
  return { results, partial: budget.partial };
}

async function searchCatalogs(
  budget: SearchBudget,
  query: string,
  count: number
): Promise<ModelResult[]> {
  // Without its adjectives: a skyline shares only "low poly" with a "low-poly pine tree".
  const things =
    (query.match(/[a-z0-9]+/gi) ?? []).filter((word) => !DESCRIPTIONS.test(word)).join(" ") ||
    query;
  const ranked = MODEL_CATALOG.map((entry) => {
    const text = [entry.name, entry.id, ...entry.tags].join(" ");
    return {
      ...entry,
      rank: score(query, text),
      about: score(subject(query), text),
      named: score(things, text),
      source: "SceneView",
    };
  })
    .filter((entry) => entry.named > 0)
    .sort((a, b) => b.rank - a.rank);
  const library = (entries: Candidate[]) => {
    // Group alternate served filenames for the same catalog model.
    const groups = new Map<string, Candidate[]>();
    for (const item of entries) {
      const group = groups.get(item.sourceUrl) ?? [];
      group.push(item);
      groups.set(item.sourceUrl, group);
    }
    return collect(budget, [...groups.values()].slice(0, count * 2), count);
  };
  // A model that shares another word of the query, a toy car for "toy car racing", waits for the end.
  const own = await library(ranked.filter((entry) => entry.about > 0));
  if (own.length >= count) return own;
  const unavailable = () => {
    budget.partial = true;
    return [];
  };

  // If a remote source is unavailable, the other sources still contribute.
  const remaining = count - own.length;
  // Icosa matches every word: "sci-fi spaceship" finds nothing, "spaceship" does.
  const words =
    query
      .replace(/\b(?:an?|the|of|3d|models?)\b/gi, " ")
      .replace(/\s+/g, " ")
      .trim() || query;
  let ico = await icosa(budget, words, remaining).catch(unavailable);
  if (!ico.length && !own.length && ![query, words].includes(subject(query))) {
    ico = await icosa(budget, subject(query), remaining).catch(unavailable);
  }
  const fromIcosa = await collect(budget, ico, remaining);
  const polyCount = remaining - fromIcosa.length;
  if (polyCount === 0) return [...own, ...fromIcosa];
  const poly = await polyHaven(budget, query, polyCount).catch(unavailable);
  const found = [...own, ...fromIcosa, ...(await collect(budget, poly, polyCount))];
  return found.length ? found : library(ranked);
}

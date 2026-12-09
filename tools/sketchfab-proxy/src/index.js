const UPSTREAM = "https://api.sketchfab.com";
const USER_AGENT = "SceneViewDemo/1.0 (SketchfabProxy; +https://sceneview.dev)";
const TTL_SECONDS = 60;
const MAX_JSON_BYTES = 2 * 1024 * 1024;
const SORTS = new Set(["-likeCount", "-staffPickedAt", "-viewCount", "-publishedAt"]);

/** Only the four GET routes and parameters used by the Android/iOS demos. */
export function allowedURL(request) {
  if (request.method !== "GET") return null;
  const url = new URL(request.url);
  const search = url.pathname === "/v3/search";
  const feed = url.pathname === "/v3/models";
  const model = /^\/v3\/models\/[a-f0-9]{32}(?:\/download)?$/.test(url.pathname);
  if (!search && !feed && !model) return null;

  const allowed = search
    ? new Set(["type", "q", "downloadable", "count", "categories"])
    : feed
      ? new Set(["type", "sort_by", "downloadable", "count", "staffpicked", "animated", "categories"])
      : new Set();
  const seen = new Set();
  for (const [key, value] of url.searchParams) {
    if (!allowed.has(key) || seen.has(key)) return null;
    seen.add(key);
    if (key === "type" && value !== "models") return null;
    if (key === "q" && (value.length > 200 || /[\x00-\x1f\x7f]/.test(value))) return null;
    if (key === "count" && !/^(?:[1-9]|1[0-9]|2[0-4])$/.test(value)) return null;
    if ((key === "downloadable" || key === "animated") && !["true", "false"].includes(value)) return null;
    if (key === "staffpicked" && value !== "true") return null;
    if (key === "sort_by" && !SORTS.has(value)) return null;
    if (key === "categories" && (value.length > 256 || !/^[a-z0-9-]+(?:,[a-z0-9-]+){0,9}$/.test(value))) return null;
  }
  if (search || feed) {
    if (url.searchParams.get("type") !== "models" || !seen.has("count") || !seen.has("downloadable")) return null;
    if (search && !seen.has("q")) return null;
    if (feed && (!seen.has("sort_by") || url.searchParams.get("downloadable") !== "true")) return null;
  }
  const upstream = new URL(url.pathname, UPSTREAM);
  url.searchParams.sort();
  upstream.search = url.searchParams.toString();
  return upstream;
}

function failure(status, error, headers = {}) {
  return Response.json({ error }, { status, headers: { "Cache-Control": "no-store", ...headers } });
}

async function readJSON(response) {
  if (!response.headers.get("Content-Type")?.toLowerCase().startsWith("application/json")) throw new Error();
  const reader = response.body?.getReader();
  if (!reader) throw new Error();
  const chunks = [];
  let bytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      bytes += value.byteLength;
      if (bytes > MAX_JSON_BYTES) throw new Error();
      chunks.push(value);
    }
  } finally {
    await reader.cancel();
  }
  const body = new Uint8Array(bytes);
  let offset = 0;
  for (const chunk of chunks) {
    body.set(chunk, offset);
    offset += chunk.byteLength;
  }
  const json = JSON.parse(new TextDecoder().decode(body));
  if (!json || typeof json !== "object" || Array.isArray(json)) throw new Error();
  return JSON.stringify(json);
}

/** Dependencies are injectable so node --test never touches the real network. */
export function createWorker({ fetchUpstream = fetch, getCache = () => caches.default } = {}) {
  return {
    async fetch(request, env, ctx) {
      const upstream = allowedURL(request);
      if (!upstream || request.headers.has("Origin")) return failure(404, "Not found");
      const ip = request.headers.get("CF-Connecting-IP");
      if (!ip) return failure(403, "Client address unavailable");
      try {
        if (!(await env.SKETCHFAB_RATE_LIMITER.limit({ key: ip })).success) {
          return failure(429, "Too many requests", { "Retry-After": "60" });
        }
      } catch {
        return failure(503, "Rate limiter unavailable");
      }
      let key = env.SKETCHFAB_API_KEY;
      try {
        // Secrets Store binding (production) or plain Worker secret (tests, fallback).
        if (typeof key?.get === "function") key = await key.get();
      } catch {
        key = undefined;
      }
      if (typeof key !== "string" || !key.trim()) return failure(503, "Service unavailable");

      const download = upstream.pathname.endsWith("/download");
      const cacheURL = new URL(request.url);
      cacheURL.search = upstream.search;
      const cacheKey = new Request(cacheURL, { method: "GET" });
      let cache;
      if (!download) {
        try {
          cache = getCache();
          const cached = await cache.match(cacheKey);
          if (cached) return cached;
        } catch { /* Cache outages must not prevent metadata requests. */ }
      }
      try {
        // Never forward client headers, credentials, cookies or arbitrary URLs.
        // The identifying UA and JSON Accept avoid Sketchfab's empty WAF challenge.
        const response = await fetchUpstream(upstream.toString(), {
          method: "GET",
          redirect: "manual",
          signal: AbortSignal.timeout(15_000),
          headers: {
            Authorization: `Token ${key}`,
            "User-Agent": USER_AGENT,
            Accept: "application/json",
            "Accept-Charset": "utf-8",
          },
        });
        if (response.status !== 200) {
          await response.body?.cancel();
          if (response.status === 202 || response.headers.has("x-amzn-waf-action")) {
            return failure(503, "Sketchfab unavailable", { "x-amzn-waf-action": "challenge" });
          }
          const status = response.status >= 400 && response.status <= 599 ? response.status : 502;
          return failure(status, "Sketchfab request failed");
        }
        const body = await readJSON(response);
        // Fail closed even if an upstream unexpectedly echoes the token in JSON.
        // Parsing first also detects JSON unicode-escaped copies of the secret.
        const escapedKey = JSON.stringify(key).slice(1, -1);
        if (body.includes(escapedKey) || body.includes(encodeURIComponent(key))) return failure(502, "Invalid upstream response");
        const result = new Response(body, {
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": download ? "no-store" : `public, max-age=${TTL_SECONDS}`,
          },
        });
        if (cache && !download) {
          ctx.waitUntil(cache.put(cacheKey, result.clone()).catch(() => {}));
        }
        return result;
      } catch {
        // Do not log exceptions: upstream errors can contain credentials or URLs.
        return failure(502, "Sketchfab unavailable");
      }
    },
  };
}

export default createWorker();

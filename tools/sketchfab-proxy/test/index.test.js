import assert from "node:assert/strict";
import { test } from "node:test";
import { createWorker } from "../src/index.js";

const UID = "a".repeat(32);
const SECRET = "fixture-worker-token-never-live";
const SEARCH = "/v3/search?type=models&q=chair&downloadable=true&count=24";
const FEED = "/v3/models?type=models&sort_by=-likeCount&downloadable=true&count=10";

function harness({ reply = () => Response.json({ results: [] }), limited = false, limiterError = false, cacheError = false } = {}) {
  const calls = [];
  const ips = [];
  const stored = new Map();
  const writes = [];
  const pending = [];
  const cache = {
    async match(request) {
      if (cacheError) throw new Error("cache unavailable");
      return stored.get(request.url)?.clone();
    },
    async put(request, response) {
      writes.push(request.url);
      stored.set(request.url, response.clone());
    },
  };
  const worker = createWorker({
    fetchUpstream: async (url, options) => {
      calls.push({ url, options });
      return reply();
    },
    getCache: () => cache,
  });
  const env = {
    SKETCHFAB_API_KEY: SECRET,
    SKETCHFAB_RATE_LIMITER: {
      async limit({ key }) {
        ips.push(key);
        if (limiterError) throw new Error(SECRET);
        return { success: !limited };
      },
    },
  };
  return {
    calls, ips, writes, stored, env,
    async request(path = SEARCH, options = {}) {
      const request = new Request(`https://proxy.invalid${path}`, {
        ...options,
        headers: { "CF-Connecting-IP": "192.0.2.1", ...options.headers },
      });
      const response = await worker.fetch(request, env, { waitUntil: (promise) => pending.push(promise) });
      await Promise.all(pending);
      return response;
    },
  };
}

test("relays exactly the app routes and all four curated feed sorts", async () => {
  const h = harness();
  const paths = [
    SEARCH,
    `${SEARCH}&categories=art-abstract,cars-vehicles`,
    SEARCH.replace("downloadable=true", "downloadable=false").replace("q=chair", "q=caf%C3%A9%20%E6%9D%B1%E4%BA%AC"),
    ...["-likeCount", "-staffPickedAt", "-viewCount", "-publishedAt"].map(
      (sort) => `${FEED.replace("-likeCount", sort)}&staffpicked=true&animated=false&categories=animals-pets`,
    ),
    `/v3/models/${UID}`,
    `/v3/models/${UID}/download`,
  ];
  for (const path of paths) assert.equal((await h.request(path)).status, 200, path);
  assert.equal(h.calls.length, paths.length);
  for (const { url } of h.calls) assert.equal(new URL(url).origin, "https://api.sketchfab.com");
});

test("rejects every unsupported path, method, parameter and invalid value before fetching", async () => {
  const h = harness();
  const paths = [
    "/", "/v3/me", "/v3/users", "/v3/collections", "/v3/search/", "/v3/models/",
    `/v3/models/${UID}/likes`, `/v3/models/${UID}/download/file.glb`,
    "/v3/models/not-a-uid", `/v3/models/${UID}?q=chair`, `/v3/models/${UID}/download?count=1`,
    `${SEARCH}&token=anything`, `${SEARCH}&url=https://evil.invalid`, `${SEARCH}&cursor=123`,
    `${SEARCH}&q=duplicate`, `${SEARCH}&user=someone`, `${SEARCH}&archives_flavours=true`,
    SEARCH.replace("type=models", "type=users"), SEARCH.replace("count=24", "count=25"),
    SEARCH.replace("count=24", "count=0"), SEARCH.replace("count=24", "count=1.5"),
    SEARCH.replace("downloadable=true", "downloadable=1"), SEARCH.replace("q=chair", `q=${"a".repeat(201)}`),
    SEARCH.replace("q=chair", "q=%00"), `${SEARCH}&categories=../private`,
    FEED.replace("sort_by=-likeCount", "sort_by=private"), `${FEED}&staffpicked=false`,
    `${FEED}&animated=maybe`, FEED.replace("downloadable=true", "downloadable=false"),
    "/v3/search?q=chair", "/v3/models?type=models", "/v3/models/%2f..%2fme",
  ];
  for (const path of paths) assert.equal((await h.request(path)).status, 404, path);
  for (const method of ["POST", "PUT", "DELETE", "HEAD", "OPTIONS", "PATCH"]) {
    assert.equal((await h.request(SEARCH, { method })).status, 404, method);
  }
  assert.equal((await h.request(SEARCH, { headers: { Origin: "https://evil.invalid" } })).status, 404);
  assert.equal(h.calls.length, 0);
});

test("sends only server-owned auth, identifying User-Agent and JSON Accept upstream", async () => {
  const h = harness();
  const response = await h.request(SEARCH, { headers: {
    Authorization: "Bearer attacker", Cookie: "session=attacker", "User-Agent": "okhttp/5", Accept: "text/html",
  } });
  assert.equal(response.status, 200);
  const { options } = h.calls[0];
  assert.equal(options.headers.Authorization, `Token ${SECRET}`);
  assert.match(options.headers["User-Agent"], /^SceneViewDemo\/.+https:\/\/sceneview.dev/);
  assert.equal(options.headers.Accept, "application/json");
  assert.equal(options.headers.Cookie, undefined);
  assert.equal(options.redirect, "manual");
  assert.equal(response.headers.get("Authorization"), null);
  assert.ok(!(await response.text()).includes(SECRET));
});

test("applies the per-IP limiter even on cache hits and fails closed", async () => {
  const h = harness();
  await h.request();
  await h.request();
  assert.deepEqual(h.ips, ["192.0.2.1", "192.0.2.1"]);
  assert.equal(h.calls.length, 1);
  const limited = harness({ limited: true });
  const response = await limited.request();
  assert.equal(response.status, 429);
  assert.equal(response.headers.get("Retry-After"), "60");
  assert.equal(limited.calls.length, 0);
  const broken = harness({ limiterError: true });
  const unavailable = await broken.request();
  assert.equal(unavailable.status, 503);
  assert.ok(!(await unavailable.text()).includes(SECRET));
  assert.equal(broken.calls.length, 0);
});

test("missing IP and missing Worker secret fail without an upstream request", async () => {
  const h = harness();
  assert.equal((await h.request(SEARCH, { headers: { "CF-Connecting-IP": "" } })).status, 403);
  delete h.env.SKETCHFAB_API_KEY;
  assert.equal((await h.request()).status, 503);
  assert.equal(h.calls.length, 0);
});

test("reads the token from a Secrets Store binding and fails closed when it is missing", async () => {
  const h = harness();
  h.env.SKETCHFAB_API_KEY = { async get() { return SECRET; } };
  const ok = await h.request();
  assert.equal(ok.status, 200);
  assert.equal(h.calls[0].options.headers.Authorization, `Token ${SECRET}`);
  assert.ok(!(await ok.text()).includes(SECRET));
  const missing = harness();
  missing.env.SKETCHFAB_API_KEY = { async get() { throw new Error(SECRET); } };
  const unavailable = await missing.request();
  assert.equal(unavailable.status, 503);
  assert.ok(!(await unavailable.text()).includes(SECRET));
  assert.equal(missing.calls.length, 0);
});

test("caches metadata for 60 seconds under a canonical, credential-free cache key", async () => {
  const h = harness();
  for (const path of [SEARCH, FEED, `/v3/models/${UID}`]) {
    const response = await h.request(path);
    assert.equal(response.headers.get("Cache-Control"), "public, max-age=60");
    await h.request(path);
  }
  await h.request("/v3/search?count=24&downloadable=true&q=chair&type=models");
  assert.equal(h.calls.length, 3);
  assert.equal(h.writes.length, 3);
  assert.ok(h.writes.every((key) => !key.includes(SECRET)));
  assert.equal((await harness({ cacheError: true }).request()).status, 200);
});

test("returns signed URLs as JSON without caching them or fetching the binary", async () => {
  const payload = { glb: { url: "https://cdn.invalid/file.glb?signature=fixture", size: 100, expires: 60 } };
  const h = harness({ reply: () => Response.json(payload, { headers: { "Set-Cookie": "private" } }) });
  for (let i = 0; i < 2; i++) {
    const response = await h.request(`/v3/models/${UID}/download`);
    assert.equal(response.headers.get("Cache-Control"), "no-store");
    assert.equal(response.headers.get("Set-Cookie"), null);
    assert.deepEqual(await response.json(), payload);
  }
  assert.equal(h.calls.length, 2);
  assert.equal(h.writes.length, 0);
  assert.ok(h.calls.every(({ url }) => url.endsWith(`/${UID}/download`)));
});

test("sanitizes errors, challenges and redirects without forwarding bodies or headers", async () => {
  for (const status of [202, 301, 302, 400, 401, 403, 404, 408, 429, 500, 503]) {
    const h = harness({ reply: () => new Response(SECRET, { status, headers: {
      Location: `https://evil.invalid/${SECRET}`, Authorization: SECRET, "Set-Cookie": SECRET,
    } }) });
    const response = await h.request();
    assert.equal(response.status, status === 202 ? 503 : status < 400 ? 502 : status);
    assert.equal(response.headers.get("Cache-Control"), "no-store");
    assert.ok(!JSON.stringify([...response.headers]).includes(SECRET));
    assert.ok(!(await response.text()).includes(SECRET));
    assert.equal(h.writes.length, 0);
  }
});

test("refuses raw and unicode-escaped token echoes, malformed JSON and binary responses", async () => {
  for (const reply of [
    () => Response.json({ token: SECRET }),
    () => new Response(`{"token":"${SECRET.replace("f", "\\u0066")}"}`, { headers: { "Content-Type": "application/json" } }),
    () => new Response("broken JSON", { headers: { "Content-Type": "application/json" } }),
    () => new Response("glTF", { headers: { "Content-Type": "model/gltf-binary" } }),
    () => new Response(`{"text":"${"x".repeat(2 * 1024 * 1024)}"}`, { headers: { "Content-Type": "application/json" } }),
    () => { throw new Error(SECRET); },
  ]) {
    const h = harness({ reply });
    const response = await h.request();
    assert.equal(response.status, 502);
    assert.ok(!(await response.text()).includes(SECRET));
    assert.equal(h.writes.length, 0);
  }
});

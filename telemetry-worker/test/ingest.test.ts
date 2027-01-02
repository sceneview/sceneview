import type { MockInstance } from "vitest";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { app } from "../src/index.js";
import { brokenD1, makeEnv, startD1, TOKEN } from "./helpers/env.js";

let db: D1Database;
let stop: () => Promise<void>;
let env: ReturnType<typeof makeEnv>;

beforeAll(async () => {
  ({ db, stop } = await startD1());
}, 60_000);
afterAll(() => stop());
beforeEach(async () => {
  await db.prepare("DELETE FROM events").run();
  env = makeEnv(db);
});

const event = (fields: object = {}) => ({
  timestamp: "2026-04-12T10:00:00.000Z",
  event: "tool",
  client: "claude-code",
  clientVersion: "1.2.3",
  mcpVersion: "4.13.0",
  tier: "free",
  tool: "get_sample",
  ...fields,
});

const post = (path: string, body: unknown, headers: Record<string, string> = {}) =>
  app.request(path, { method: "POST", headers, body: JSON.stringify(body) }, env);

const stored = async () => (await db.prepare("SELECT * FROM events ORDER BY id").all()).results;

describe("POST /v1/events", () => {
  it("stores every field of a tool event", async () => {
    const longest = "x".repeat(128);
    const answer = { clientVersion: longest, installId: "install-1", botLikelihood: 0.2, outcome: "found", answerSize: 8_000 };
    const res = await post("/v1/events", event(answer));
    expect(res.status).toBe(202);
    expect(await res.json()).toEqual({ ok: true });
    expect(await stored()).toEqual([
      {
        id: expect.any(Number),
        ingested: expect.stringMatching(/^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d$/),
        timestamp: "2026-04-12T10:00:00.000Z",
        event: "tool",
        client: "claude-code",
        client_ver: longest,
        mcp_ver: "4.13.0",
        tier: "free",
        tool: "get_sample",
        install_id: "install-1",
        bot_likelihood: 0.2,
        outcome: "found",
        answer_size: 8_000,
      },
    ]);
  });

  it("stores the fields an init event leaves out as null", async () => {
    expect((await post("/v1/events", event({ event: "init", tool: undefined }))).status).toBe(202);
    const nothing = { tool: null, install_id: null, bot_likelihood: null, outcome: null, answer_size: null };
    expect(await stored()).toMatchObject([{ event: "init", ...nothing }]);
  });

  it.each([
    ["an unknown event type", { event: "crash" }],
    ["an unknown tier", { tier: "enterprise" }],
    ["a string of 129 characters", { client: "x".repeat(129) }],
    ...["timestamp", "event", "client", "clientVersion", "mcpVersion", "tier"].map(
      (field) => [`an event without ${field}`, { [field]: undefined }] as [string, object],
    ),
    ["a tool that is not text", { tool: 1 }],
    ["an empty install ID", { installId: "" }],
    ["a bot score above 1", { botLikelihood: 1.1 }],
    ["a bot score below 0", { botLikelihood: -0.1 }],
    ["an exact size, which would tell the page", { answerSize: 17_948 }],
    ["an unknown outcome", { outcome: "ModelNode" }],
    ["an outcome that is not text", { outcome: ["found"] }],
  ] as [string, object][])("refuses %s", async (_what, fields) => {
    const res = await post("/v1/events", event(fields));
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual({ error: "invalid_payload" });
    expect(await stored()).toEqual([]);
  });
});

describe("POST /v1/batch", () => {
  it("stores the valid events and drops the others", async () => {
    const batch = [event({ tool: "first" }), { garbage: true }, event({ event: "init", tool: undefined })];
    const res = await post("/v1/batch", batch);
    expect(res.status).toBe(202);
    expect(await res.json()).toEqual({ ok: true, accepted: 2 });
    expect(await stored()).toMatchObject([{ tool: "first" }, { event: "init" }]);
  });

  it.each([
    ["an empty batch", [], { error: "invalid_batch", max: 50 }],
    ["more than 50 events", Array(51).fill(event()), { error: "invalid_batch", max: 50 }],
    ["an event out of a list", event(), { error: "invalid_batch", max: 50 }],
    ["a batch without a valid event", [{ garbage: true }], { error: "no_valid_events" }],
  ])("refuses %s", async (_what, batch, answer) => {
    const res = await post("/v1/batch", batch);
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual(answer);
  });
});

/** A body sent in chunks, whose size is not announced. */
function chunked(path: string, body: ReadableStream<Uint8Array>) {
  const request = new Request(`http://localhost${path}`, {
    method: "POST",
    body,
    duplex: "half",
  } as RequestInit);
  expect(request.headers.get("content-length")).toBeNull();
  return app.request(request, undefined, env);
}

describe.each([
  ["/v1/events", 65_536, event(), { ok: true, stored: false }],
  ["/v1/batch", 1_048_576, [event()], { ok: true, accepted: 1, stored: false }],
])("POST %s", (path, maxBytes, body, notStored) => {
  it("refuses a body that is not JSON", async () => {
    const res = await app.request(path, { method: "POST", body: "not json" }, env);
    expect(res.status).toBe(400);
    expect(res.headers.get("x-ratelimit-limit")).toBe("30");
    expect(await res.json()).toEqual({ error: "invalid_json" });
  });

  it("answers 202 with stored:false when D1 fails", async () => {
    const errors = vi.spyOn(console, "error").mockImplementation(() => {});
    env = makeEnv(brokenD1);
    const res = await post(path, body);
    expect(res.status).toBe(202);
    expect(await res.json()).toEqual(notStored);
    expect(errors).toHaveBeenCalledOnce();
    errors.mockRestore();
  });

  it("refuses an announced size above the limit", async () => {
    expect((await post(path, body, { "content-length": String(maxBytes) })).status).toBe(202);
    const res = await post(path, body, { "content-length": String(maxBytes + 1) });
    expect(res.status).toBe(413);
    expect(await res.json()).toEqual({ error: "payload_too_large" });
  });

  it("stops reading above the limit when no size is announced", async () => {
    const chunk = new Uint8Array(16_384).fill(32);
    let sent = 0;
    // An endless body, as a chunked request can be.
    const endless = new ReadableStream<Uint8Array>({
      pull(controller) {
        sent += chunk.byteLength;
        if (sent > maxBytes * 4) throw new Error("the worker did not stop reading");
        controller.enqueue(chunk);
      },
    });
    const res = await chunked(path, endless);
    expect(res.status).toBe(413);
    expect(await res.json()).toEqual({ error: "payload_too_large" });
    expect(sent).toBeLessThanOrEqual(maxBytes + 3 * chunk.byteLength);
  });

  it("counts the bytes and not the announced size", async () => {
    const note = "é".repeat(maxBytes / 2);
    const res = await post(path, { ...event(), note }, { "content-length": "10" });
    expect(res.status).toBe(413);
  });

  it("answers any origin, and its preflight", async () => {
    const Origin = "https://example.com";
    const headers = { Origin, "Access-Control-Request-Method": "POST" };
    const preflight = await app.request(path, { method: "OPTIONS", headers }, env);
    expect(preflight.status).toBe(204);
    expect(preflight.headers.get("access-control-allow-origin")).toBe("*");
    expect(preflight.headers.get("access-control-allow-methods")).toContain("POST");
    expect(preflight.headers.get("access-control-max-age")).toBe("86400");
    const res = await post(path, body, { Origin });
    expect(res.headers.get("access-control-allow-origin")).toBe("*");
  });

  it("needs no token, even when STATS_TOKEN is configured", async () => {
    env = makeEnv(db, { STATS_TOKEN: TOKEN });
    expect((await post(path, body)).status).toBe(202);
    expect(await stored()).toHaveLength(1);
  });
});

it("reads a character split between two chunks", async () => {
  const bytes = new TextEncoder().encode(JSON.stringify(event({ client: "clé" })));
  const middle = bytes.indexOf(0xc3) + 1;
  const split = new ReadableStream<Uint8Array>({
    start(controller) {
      controller.enqueue(bytes.slice(0, middle));
      controller.enqueue(bytes.slice(middle));
      controller.close();
    },
  });
  expect((await chunked("/v1/events", split)).status).toBe(202);
  expect(await stored()).toMatchObject([{ client: "clé" }]);
});

describe("rate limit", () => {
  let errors: MockInstance;

  beforeEach(() => {
    errors = vi.spyOn(console, "error").mockImplementation(() => {});
    // Thirty requests must fall in the same minute.
    vi.spyOn(Date, "now").mockReturnValue(Date.UTC(2026, 11, 26, 10, 0, 30));
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each([
    ["/v1/events", event()],
    ["/v1/batch", [event()]],
  ])("%s takes 30 requests a minute from one address", async (path, body) => {
    const from = (ip: string) => post(path, body, { "cf-connecting-ip": ip });
    for (let remaining = 29; remaining >= 0; remaining--) {
      const res = await from("192.0.2.10");
      expect(res.status).toBe(202);
      expect(res.headers.get("x-ratelimit-limit")).toBe("30");
      expect(res.headers.get("x-ratelimit-remaining")).toBe(String(remaining));
    }
    const refused = await from("192.0.2.10");
    expect(refused.status).toBe(429);
    expect(refused.headers.get("retry-after")).toBe("60");
    expect(refused.headers.get("x-ratelimit-remaining")).toBe("0");
    expect(await refused.json()).toEqual({ error: "rate_limited" });
    expect((await from("192.0.2.11")).status).toBe(202);
  });

  const refuse = async () => {
    throw new Error("KV PUT failed: 429 Too Many Requests");
  };

  it.each([
    ["/v1/events", "put", event(), "192.0.2.1"],
    ["/v1/batch", "put", [event()], "192.0.2.2"],
    ["/v1/events", "get", event(), "192.0.2.3"],
    ["/v1/batch", "get", [event()], "192.0.2.4"],
  ])("%s stores the event when a KV %s fails", async (path, operation, body, ip) => {
    Object.assign(env.RL_KV, { [operation]: refuse });
    expect((await post(path, body, { "cf-connecting-ip": ip })).status).toBe(202);
    expect(await stored()).toHaveLength(1);
    expect(errors).toHaveBeenCalledOnce();
  });

  it("still limits a burst from one address when KV refuses two writes out of three", async () => {
    const save = env.RL_KV.put as (key: string, value: string) => Promise<void>;
    let writes = 0;
    Object.assign(env.RL_KV, {
      put: (key: string, value: string) => (writes++ % 3 === 0 ? save(key, value) : refuse()),
    });
    const statuses: number[] = [];
    for (let i = 0; i < 32; i++) {
      statuses.push((await post("/v1/events", event(), { "cf-connecting-ip": "192.0.2.5" })).status);
    }
    expect(statuses).toEqual([...Array(30).fill(202), 429, 429]);
  });
});

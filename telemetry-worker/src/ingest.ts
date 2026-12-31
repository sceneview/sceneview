import type { MiddlewareHandler } from "hono";
import { Hono } from "hono";
import { cors } from "hono/cors";
import type { Env } from "./env.js";
import { isRateLimited } from "./rate-limit.js";

type IngestEnv = { Bindings: Env; Variables: { body: unknown } };

/** The public write routes: they accept events from any origin (npx, browser, etc.). */
export const ingest = new Hono<IngestEnv>();

const ingestionCors = cors({
  origin: "*",
  allowMethods: ["GET", "POST", "OPTIONS"],
  allowHeaders: ["content-type", "authorization"],
  maxAge: 86400,
});
ingest.use("/v1/events", ingestionCors);
ingest.use("/v1/batch", ingestionCors);

/**
 * The body as text, or null above `maxBytes`. It counts what arrives: a chunked
 * or HTTP/2 request can leave `Content-Length` out.
 */
async function readBody(request: Request, maxBytes: number): Promise<string | null> {
  if (!request.body) return "";
  const reader = request.body.getReader();
  const decoder = new TextDecoder();
  let size = 0;
  let text = "";
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return text + decoder.decode();
    size += value.byteLength;
    if (size > maxBytes) {
      await reader.cancel();
      return null;
    }
    text += decoder.decode(value, { stream: true });
  }
}

/** What both routes do before they look at the events: size, rate limit, JSON syntax. */
function parseBody(maxBytes: number): MiddlewareHandler<IngestEnv> {
  return async (c, next) => {
    // An announced size that is too large is refused at once; readBody checks the rest.
    const announced = parseInt(c.req.header("content-length") ?? "0", 10);
    if (announced > maxBytes) return c.json({ error: "payload_too_large" }, 413);

    const ip = c.req.header("cf-connecting-ip") ?? "unknown";
    const { limited, limit, remaining } = await isRateLimited(ip, c.env.RL_KV);
    const rate = { "X-RateLimit-Limit": String(limit), "X-RateLimit-Remaining": String(remaining) };
    if (limited) return c.json({ error: "rate_limited" }, 429, { ...rate, "Retry-After": "60" });

    // A body that breaks off is refused like any other that is not JSON.
    const text = await readBody(c.req.raw, maxBytes).catch(() => "");
    if (text === null) return c.json({ error: "payload_too_large" }, 413);

    for (const [name, value] of Object.entries(rate)) c.header(name, value);
    try {
      c.set("body", JSON.parse(text));
    } catch {
      return c.json({ error: "invalid_json" }, 400);
    }
    await next();
  };
}

const OUTCOMES = new Set<unknown>(["found", "partial", "not_found", "error"]);
// The only sizes the sender knows. An exact length is refused: each reference
// page has its own, so storing one would tell which page a developer read.
const ANSWER_SIZES = new Set<unknown>([
  0, 1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 64_000, 128_000, 256_000,
]);

const isText = (value: unknown) => typeof value === "string" && value.length <= 128;
const isShare = (value: unknown) => typeof value === "number" && value >= 0 && value <= 1;

const INSERT_EVENT = `INSERT INTO events (timestamp, event, client, client_ver, mcp_ver, tier, tool, install_id, bot_likelihood, outcome, answer_size)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`;

/** The values of INSERT_EVENT, or null when a field is missing or out of bounds. */
function eventValues(body: unknown): unknown[] | null {
  if (!body || typeof body !== "object") return null;
  const {
    timestamp, event, client, clientVersion, mcpVersion, tier,
    tool, installId, botLikelihood, outcome, answerSize,
  } = body as Record<string, unknown>;
  if (![timestamp, client, clientVersion, mcpVersion].every(isText)) return null;
  if (event !== "init" && event !== "tool") return null;
  if (tier !== "free" && tier !== "pro") return null;
  if (tool !== undefined && !isText(tool)) return null;
  if (installId !== undefined && (!isText(installId) || installId === "")) return null;
  if (botLikelihood !== undefined && !isShare(botLikelihood)) return null;
  if (outcome !== undefined && !OUTCOMES.has(outcome)) return null;
  if (answerSize !== undefined && !ANSWER_SIZES.has(answerSize)) return null;

  return [
    timestamp, event, client, clientVersion, mcpVersion, tier,
    ...[tool, installId, botLikelihood, outcome, answerSize].map((value) => value ?? null),
  ];
}

// Both routes answer 202 even when D1 fails: the event is lost, the client is not disturbed.

ingest.post("/v1/events", parseBody(64 * 1024), async (c) => {
  const values = eventValues(c.get("body"));
  if (!values) return c.json({ error: "invalid_payload" }, 400);
  try {
    await c.env.DB.prepare(INSERT_EVENT).bind(...values).run();
  } catch (e) {
    console.error("D1 insert failed", e);
    return c.json({ ok: true, stored: false }, 202);
  }
  return c.json({ ok: true }, 202);
});

const MAX_BATCH_EVENTS = 50;

ingest.post("/v1/batch", parseBody(1024 * 1024), async (c) => {
  const body = c.get("body");
  // A batch is one hit for the rate limit, so this also bounds the rows an address can write.
  if (!Array.isArray(body) || body.length === 0 || body.length > MAX_BATCH_EVENTS) {
    return c.json({ error: "invalid_batch", max: MAX_BATCH_EVENTS }, 400);
  }
  const events = body.map(eventValues).filter((values) => values !== null);
  if (events.length === 0) return c.json({ error: "no_valid_events" }, 400);
  try {
    const insert = c.env.DB.prepare(INSERT_EVENT);
    await c.env.DB.batch(events.map((values) => insert.bind(...values)));
  } catch (e) {
    console.error("D1 batch insert failed", e);
    return c.json({ ok: true, accepted: events.length, stored: false }, 202);
  }
  return c.json({ ok: true, accepted: events.length }, 202);
});

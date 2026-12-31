import { Hono } from "hono";
import { cors } from "hono/cors";
import type { Env } from "./env.js";
import { isRateLimited } from "./rate-limit.js";

export const ingest = new Hono<{ Bindings: Env }>();

// ── CORS — ingestion only ────────────────────────────────────────────────────
// The ingestion routes accept events from any origin (npx, browser, etc.).
// The read routes (stats, timeseries, top-clients, funnel, weekly, export) send no
// CORS headers at all, so a third-party web page cannot read them from a
// visitor's browser.
const ingestionCors = cors({
  origin: "*",
  allowMethods: ["GET", "POST", "OPTIONS"],
  allowHeaders: ["content-type", "authorization"],
  maxAge: 86400,
});
ingest.use("/v1/events", ingestionCors);
ingest.use("/v1/batch", ingestionCors);

// ── Payload validation ───────────────────────────────────────────────────────
const VALID_EVENTS = new Set(["init", "tool"]);
const VALID_TIERS = new Set(["free", "pro"]);
const VALID_OUTCOMES = new Set(["found", "partial", "not_found", "error"]);
// The only sizes the sender knows. An exact length is refused: each reference
// page has its own, so storing one would tell which page a developer read.
const VALID_ANSWER_SIZES = new Set([
  0, 1_000, 2_000, 4_000, 8_000, 16_000, 32_000, 64_000, 128_000, 256_000,
]);
const MAX_STRING_LEN = 128;

interface EventPayload {
  timestamp: string;
  event: "init" | "tool";
  client: string;
  clientVersion: string;
  mcpVersion: string;
  tier: "free" | "pro";
  tool?: string;
  installId?: string;
  botLikelihood?: number;
  outcome?: string;
  answerSize?: number;
}

function validatePayload(body: unknown): EventPayload | null {
  if (!body || typeof body !== "object") return null;

  const b = body as Record<string, unknown>;

  if (typeof b.timestamp !== "string" || b.timestamp.length > MAX_STRING_LEN)
    return null;
  if (typeof b.event !== "string" || !VALID_EVENTS.has(b.event)) return null;
  if (typeof b.client !== "string" || b.client.length > MAX_STRING_LEN)
    return null;
  if (
    typeof b.clientVersion !== "string" ||
    b.clientVersion.length > MAX_STRING_LEN
  )
    return null;
  if (typeof b.mcpVersion !== "string" || b.mcpVersion.length > MAX_STRING_LEN)
    return null;
  if (typeof b.tier !== "string" || !VALID_TIERS.has(b.tier)) return null;

  // tool is optional but must be a bounded string if present
  if (b.tool !== undefined) {
    if (typeof b.tool !== "string" || b.tool.length > MAX_STRING_LEN)
      return null;
  }

  // installId is optional — a bounded string. Reject if present-but-invalid.
  if (b.installId !== undefined) {
    if (typeof b.installId !== "string" || b.installId.length === 0 || b.installId.length > MAX_STRING_LEN)
      return null;
  }

  // botLikelihood is optional — must be a finite number in [0, 1] if present.
  if (b.botLikelihood !== undefined) {
    if (
      typeof b.botLikelihood !== "number" ||
      !Number.isFinite(b.botLikelihood) ||
      b.botLikelihood < 0 ||
      b.botLikelihood > 1
    )
      return null;
  }

  // outcome and answerSize are optional, and must be values the sender can produce.
  if (b.outcome !== undefined && !VALID_OUTCOMES.has(b.outcome as string)) return null;
  if (b.answerSize !== undefined && !VALID_ANSWER_SIZES.has(b.answerSize as number)) return null;

  return {
    timestamp: b.timestamp,
    event: b.event as "init" | "tool",
    client: b.client,
    clientVersion: b.clientVersion,
    mcpVersion: b.mcpVersion,
    tier: b.tier as "free" | "pro",
    tool: typeof b.tool === "string" ? b.tool : undefined,
    installId: typeof b.installId === "string" ? b.installId : undefined,
    botLikelihood:
      typeof b.botLikelihood === "number" ? b.botLikelihood : undefined,
    outcome: b.outcome as string | undefined,
    answerSize: b.answerSize as number | undefined,
  };
}

const INSERT_EVENT = `INSERT INTO events (timestamp, event, client, client_ver, mcp_ver, tier, tool, install_id, bot_likelihood, outcome, answer_size)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`;

const eventValues = (p: EventPayload) => [
  p.timestamp,
  p.event,
  p.client,
  p.clientVersion,
  p.mcpVersion,
  p.tier,
  p.tool ?? null,
  p.installId ?? null,
  p.botLikelihood ?? null,
  p.outcome ?? null,
  p.answerSize ?? null,
];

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

// ── POST /v1/events ──────────────────────────────────────────────────────────
ingest.post("/v1/events", async (c) => {
  // An announced size that is too large is refused at once; readBody checks the rest.
  const maxSize = 65536; // 64 KB
  const cl = parseInt(c.req.header("content-length") ?? "0", 10);
  if (cl > maxSize) return c.json({ error: "payload_too_large" }, 413);

  // Rate limit by IP (hashed — never stored raw)
  const ip = c.req.header("cf-connecting-ip") ?? "unknown";
  const rl = await isRateLimited(ip, c.env.RL_KV);
  if (rl.limited) {
    return c.json({ error: "rate_limited" }, 429, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
      "Retry-After": "60",
    });
  }

  // Parse & validate
  let body: unknown;
  try {
    const text = await readBody(c.req.raw, maxSize);
    if (text === null) return c.json({ error: "payload_too_large" }, 413);
    body = JSON.parse(text);
  } catch {
    return c.json({ error: "invalid_json" }, 400, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  const payload = validatePayload(body);
  if (!payload) {
    return c.json({ error: "invalid_payload" }, 400, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  // Insert into D1 — fire-and-forget style but we await for correctness
  try {
    await c.env.DB.prepare(INSERT_EVENT)
      .bind(...eventValues(payload))
      .run();
  } catch (e) {
    // D1 write failed — log but don't fail the client.
    // In production, this would go to Workers Logpush.
    console.error("D1 insert failed", e);
    return c.json({ ok: true, stored: false }, 202, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  return c.json({ ok: true }, 202, {
    "X-RateLimit-Limit": String(rl.limit),
    "X-RateLimit-Remaining": String(rl.remaining),
  });
});

// ── Batch endpoint (future-proof for client-side batching) ───────────────────
ingest.post("/v1/batch", async (c) => {
  const maxBatchSize = 1_048_576; // 1 MB
  const cl = parseInt(c.req.header("content-length") ?? "0", 10);
  if (cl > maxBatchSize) return c.json({ error: "payload_too_large" }, 413);

  const ip = c.req.header("cf-connecting-ip") ?? "unknown";
  const rl = await isRateLimited(ip, c.env.RL_KV);
  if (rl.limited) {
    return c.json({ error: "rate_limited" }, 429, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
      "Retry-After": "60",
    });
  }

  let body: unknown;
  try {
    const text = await readBody(c.req.raw, maxBatchSize);
    if (text === null) return c.json({ error: "payload_too_large" }, 413);
    body = JSON.parse(text);
  } catch {
    return c.json({ error: "invalid_json" }, 400, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  // Batch size is capped at 50 events per request (enforced below).
  // Rate limiting counts the whole batch as a single hit — acceptable because
  // the 50-event cap bounds the per-minute write amplification to 50×30 = 1500
  // rows, well within D1 limits. Tighten if abuse is observed.
  if (!Array.isArray(body) || body.length === 0 || body.length > 50) {
    return c.json({ error: "invalid_batch", max: 50 }, 400, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  const validated = body.map(validatePayload).filter(Boolean) as EventPayload[];
  if (validated.length === 0) {
    return c.json({ error: "no_valid_events" }, 400, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  // Batch insert with D1 batch API
  try {
    const stmt = c.env.DB.prepare(INSERT_EVENT);
    await c.env.DB.batch(validated.map((p) => stmt.bind(...eventValues(p))));
  } catch (e) {
    console.error("D1 batch insert failed", e);
    return c.json({ ok: true, accepted: validated.length, stored: false }, 202, {
      "X-RateLimit-Limit": String(rl.limit),
      "X-RateLimit-Remaining": String(rl.remaining),
    });
  }

  return c.json({ ok: true, accepted: validated.length }, 202, {
    "X-RateLimit-Limit": String(rl.limit),
    "X-RateLimit-Remaining": String(rl.remaining),
  });
});

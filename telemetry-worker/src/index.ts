import { Hono } from "hono";
import type { Context, MiddlewareHandler } from "hono";
import { cors } from "hono/cors";
import { audienceFilter } from "./audience.js";
import type { Env } from "./env.js";
import { isRateLimited } from "./rate-limit.js";
import { rollupYesterday } from "./rollup.js";
import { weeklyReport, weekOf } from "./weekly.js";

const app = new Hono<{ Bindings: Env }>();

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
app.use("/v1/events", ingestionCors);
app.use("/v1/batch", ingestionCors);

// ── Read-route auth — fail closed ────────────────────────────────────────────
// Every read route requires `Authorization: Bearer <STATS_TOKEN>`. When the
// STATS_TOKEN secret is not configured, every request is refused: a missing
// secret must never mean open access. The refusal is the same 401 a wrong
// token gets, so a caller cannot tell whether the secret is set; the missing
// secret is only reported in the worker's own logs.

const encoder = new TextEncoder();

/**
 * Constant-time string comparison. Both inputs are hashed to fixed-length
 * SHA-256 digests first, so neither the content nor the length of the
 * expected value leaks through response timing.
 */
async function timingSafeEqualStrings(a: string, b: string): Promise<boolean> {
  const [da, db] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(a)),
    crypto.subtle.digest("SHA-256", encoder.encode(b)),
  ]);
  const va = new Uint8Array(da);
  const vb = new Uint8Array(db);
  let diff = 0;
  for (let i = 0; i < va.length; i++) diff |= va[i] ^ vb[i];
  return diff === 0;
}

/**
 * Credentials of a `Bearer` Authorization header, or null for any other
 * header. The scheme name is case-insensitive (RFC 7235 §2.1), so `bearer`
 * and `BEARER` are accepted; it is followed by one or more spaces.
 */
function bearerCredentials(header: string | undefined): string | null {
  const match = /^bearer +(.*)$/i.exec(header ?? "");
  return match ? match[1] : null;
}

// Logged once per isolate, not per request: an unauthenticated caller must not
// be able to flood the worker's logs by hitting a read route.
let missingTokenLogged = false;

const requireStatsToken: MiddlewareHandler<{ Bindings: Env }> = async (c, next) => {
  const token = c.env.STATS_TOKEN;
  if (!token && !missingTokenLogged) {
    missingTokenLogged = true;
    console.error(
      "STATS_TOKEN is not configured: every read route answers 401 until it is set (wrangler secret put STATS_TOKEN).",
    );
  }
  const credentials = bearerCredentials(c.req.header("Authorization"));
  // The comparison always runs, so a request takes the same path whether the
  // secret is set or not; only its result is ignored when it is missing.
  const matches = await timingSafeEqualStrings(credentials ?? "", token ?? "");
  if (!token || credentials === null || !matches) {
    return c.json({ error: "unauthorized" }, 401, {
      "WWW-Authenticate": "Bearer",
    });
  }
  await next();
};

// ── Health check ─────────────────────────────────────────────────────────────
app.get("/health", (c) => {
  c.header("Access-Control-Allow-Origin", "*");
  return c.json({ ok: true, service: "sceneview-telemetry", version: "1.0.0" });
});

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

// Bot exclusion threshold — events with bot_likelihood >= this are filtered
// from /v1/stats, /v1/funnel, /v1/top-clients by default. Tunable via
// ?include_bots=1. NULL bot_likelihood (pre-2208 SDKs) is treated as non-bot.
const BOT_THRESHOLD = 0.7;

// SQL fragment shared by every analytics endpoint that supports include_bots.
// Defaults to excluding bots; pass `?include_bots=1` to keep them in.
function botFilter(includeBots: boolean): string {
  return includeBots
    ? ""
    : ` AND (bot_likelihood IS NULL OR bot_likelihood < ${BOT_THRESHOLD})`;
}

/** Leaves our own tests and machines out, unless `?include_own=1`. */
function ownFilter(c: Context<{ Bindings: Env }>): string {
  return c.req.query("include_own") === "1" ? "" : audienceFilter(c.env);
}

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
app.post("/v1/events", async (c) => {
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
app.post("/v1/batch", async (c) => {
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

// ── Stats endpoint (simple read-only dashboard data) ─────────────────────────
app.get("/v1/stats", requireStatsToken, async (c) => {
  // Period selector: ?days=1|7|30|90 (default: 1 → preserves prior 24h behavior)
  const rawDays = c.req.query("days") ?? "1";
  const days = Math.min(Math.max(parseInt(rawDays, 10) || 1, 1), 90);
  const window = `-${days} days`;
  const period = days === 1 ? "24h" : `${days}d`;
  const includeBots = c.req.query("include_bots") === "1";
  const bf = botFilter(includeBots) + ownFilter(c);

  try {
    const [totals, topTools, versions, tiers, clientVers, bots] = await Promise.all([
      c.env.DB.prepare(
        `SELECT
           COUNT(*) as total,
           COUNT(CASE WHEN event = 'init' THEN 1 END) as inits,
           COUNT(CASE WHEN event = 'tool' THEN 1 END) as tools,
           COUNT(DISTINCT client) as unique_clients,
           COUNT(DISTINCT install_id) as unique_installs
         FROM events
         WHERE ingested > datetime('now', ?)${bf}`,
      )
        .bind(window)
        .first(),
      c.env.DB.prepare(
        `SELECT tool, COUNT(*) as count
         FROM events
         WHERE event = 'tool' AND ingested > datetime('now', ?)${bf}
         GROUP BY tool
         ORDER BY count DESC
         LIMIT 20`,
      )
        .bind(window)
        .all(),
      c.env.DB.prepare(
        `SELECT mcp_ver, COUNT(*) as count
         FROM events
         WHERE ingested > datetime('now', ?)${bf}
         GROUP BY mcp_ver
         ORDER BY count DESC`,
      )
        .bind(window)
        .all(),
      // Tier breakdown — free vs pro distribution (events + unique users)
      c.env.DB.prepare(
        `SELECT tier,
                COUNT(*) as count,
                COUNT(DISTINCT client) as unique_clients,
                COUNT(DISTINCT install_id) as unique_installs
         FROM events
         WHERE ingested > datetime('now', ?)${bf}
         GROUP BY tier
         ORDER BY count DESC`,
      )
        .bind(window)
        .all(),
      // Claude Code / client version distribution (top 10)
      c.env.DB.prepare(
        `SELECT client_ver, COUNT(*) as count, COUNT(DISTINCT client) as unique_clients
         FROM events
         WHERE ingested > datetime('now', ?) AND client_ver != ''${bf}
         GROUP BY client_ver
         ORDER BY count DESC
         LIMIT 10`,
      )
        .bind(window)
        .all(),
      // Count of bot events excluded by the default filter — surface in the
      // response so dashboards can show a "Bot calls excluded" badge.
      c.env.DB.prepare(
        `SELECT
           COUNT(*) as count,
           COUNT(DISTINCT install_id) as unique_installs
         FROM events
         WHERE ingested > datetime('now', ?)
           AND bot_likelihood IS NOT NULL AND bot_likelihood >= ${BOT_THRESHOLD}${ownFilter(c)}`,
      )
        .bind(window)
        .first(),
    ]);

    return c.json({
      period,
      days,
      includeBots,
      botThreshold: BOT_THRESHOLD,
      totals,
      topTools: topTools.results,
      versions: versions.results,
      tiers: tiers.results,
      clientVersions: clientVers.results,
      botsExcluded: includeBots ? null : bots,
    });
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Timeseries endpoint (Grafana JSON datasource / charting) ─────────────────
app.get("/v1/timeseries", requireStatsToken, async (c) => {
  // Query param validation
  const rawDays = c.req.query("days") ?? "30";
  const metric = c.req.query("metric") ?? "events";
  const days = Math.min(Math.max(parseInt(rawDays, 10) || 30, 1), 90);

  const VALID_METRICS = new Set(["events", "tools", "versions", "clients"]);
  if (!VALID_METRICS.has(metric)) {
    return c.json({ error: "invalid_metric", valid: [...VALID_METRICS] }, 400);
  }

  // today's date string (UTC) — rollups exist for dates strictly before today
  const todayStr = new Date().toISOString().slice(0, 10);
  const own = ownFilter(c);

  type TimeseriesRow = { time: string; value: number; label?: string };

  try {
    let rows: TimeseriesRow[] = [];

    if (metric === "events") {
      // Daily total event counts — rollups for older days, live events for today
      const [rollupRes, liveRes] = await Promise.all([
        c.env.DB.prepare(
          `SELECT date as time, SUM(count) as value
           FROM daily_rollups
           WHERE date >= date('now', '-' || ? || ' days') AND date < ?
           GROUP BY date
           ORDER BY date ASC`,
        )
          .bind(days, todayStr)
          .all<{ time: string; value: number }>(),
        c.env.DB.prepare(
          `SELECT ? as time, COUNT(*) as value
           FROM events
           WHERE date(ingested) = ?${own}`,
        )
          .bind(todayStr, todayStr)
          .first<{ time: string; value: number }>(),
      ]);
      rows = rollupRes.results;
      if (liveRes && liveRes.value > 0) rows.push(liveRes);
    } else if (metric === "tools") {
      // Daily counts per tool
      const [rollupRes, liveRes] = await Promise.all([
        c.env.DB.prepare(
          `SELECT date as time, tool as label, SUM(count) as value
           FROM daily_rollups
           WHERE date >= date('now', '-' || ? || ' days') AND date < ?
             AND tool != ''
           GROUP BY date, tool
           ORDER BY date ASC, value DESC`,
        )
          .bind(days, todayStr)
          .all<{ time: string; label: string; value: number }>(),
        c.env.DB.prepare(
          `SELECT ? as time, tool as label, COUNT(*) as value
           FROM events
           WHERE date(ingested) = ? AND event = 'tool' AND tool IS NOT NULL${own}
           GROUP BY tool
           ORDER BY value DESC`,
        )
          .bind(todayStr, todayStr)
          .all<{ time: string; label: string; value: number }>(),
      ]);
      rows = [...rollupRes.results, ...liveRes.results];
    } else if (metric === "versions") {
      // Daily counts per mcp_ver
      const [rollupRes, liveRes] = await Promise.all([
        c.env.DB.prepare(
          `SELECT date as time, mcp_ver as label, SUM(count) as value
           FROM daily_rollups
           WHERE date >= date('now', '-' || ? || ' days') AND date < ?
           GROUP BY date, mcp_ver
           ORDER BY date ASC, value DESC`,
        )
          .bind(days, todayStr)
          .all<{ time: string; label: string; value: number }>(),
        c.env.DB.prepare(
          `SELECT ? as time, mcp_ver as label, COUNT(*) as value
           FROM events
           WHERE date(ingested) = ?${own}
           GROUP BY mcp_ver
           ORDER BY value DESC`,
        )
          .bind(todayStr, todayStr)
          .all<{ time: string; label: string; value: number }>(),
      ]);
      rows = [...rollupRes.results, ...liveRes.results];
    } else {
      // metric === "clients" — daily counts per client
      const [rollupRes, liveRes] = await Promise.all([
        c.env.DB.prepare(
          `SELECT date as time, client as label, SUM(count) as value
           FROM daily_rollups
           WHERE date >= date('now', '-' || ? || ' days') AND date < ?
           GROUP BY date, client
           ORDER BY date ASC, value DESC`,
        )
          .bind(days, todayStr)
          .all<{ time: string; label: string; value: number }>(),
        c.env.DB.prepare(
          `SELECT ? as time, client as label, COUNT(*) as value
           FROM events
           WHERE date(ingested) = ?${own}
           GROUP BY client
           ORDER BY value DESC`,
        )
          .bind(todayStr, todayStr)
          .all<{ time: string; label: string; value: number }>(),
      ]);
      rows = [...rollupRes.results, ...liveRes.results];
    }

    return c.json({ metric, days, data: rows });
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Top clients endpoint (most active users) ─────────────────────────────────
app.get("/v1/top-clients", requireStatsToken, async (c) => {
  const days = Math.min(
    Math.max(parseInt(c.req.query("days") ?? "7", 10) || 7, 1),
    90,
  );
  const limit = Math.min(
    Math.max(parseInt(c.req.query("limit") ?? "20", 10) || 20, 1),
    100,
  );
  const window = `-${days} days`;
  const includeBots = c.req.query("include_bots") === "1";
  const bf = botFilter(includeBots) + ownFilter(c);

  try {
    const result = await c.env.DB.prepare(
      `SELECT
         client,
         COUNT(*) as events,
         COUNT(CASE WHEN event = 'tool' THEN 1 END) as tool_calls,
         COUNT(DISTINCT install_id) as unique_installs,
         MAX(ingested) as last_seen,
         MIN(ingested) as first_seen,
         (SELECT tier FROM events e2 WHERE e2.client = events.client ORDER BY ingested DESC LIMIT 1) as tier,
         (SELECT mcp_ver FROM events e2 WHERE e2.client = events.client ORDER BY ingested DESC LIMIT 1) as mcp_ver,
         (SELECT client_ver FROM events e2 WHERE e2.client = events.client ORDER BY ingested DESC LIMIT 1) as client_ver
       FROM events
       WHERE ingested > datetime('now', ?)${bf}
       GROUP BY client
       ORDER BY events DESC
       LIMIT ?`,
    )
      .bind(window, limit)
      .all();

    return c.json({ days, limit, includeBots, clients: result.results });
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Funnel endpoint (conversion: install → first call → 10th call → power user) ──
app.get("/v1/funnel", requireStatsToken, async (c) => {
  const days = Math.min(
    Math.max(parseInt(c.req.query("days") ?? "30", 10) || 30, 1),
    90,
  );
  const window = `-${days} days`;
  const includeBots = c.req.query("include_bots") === "1";
  const bf = botFilter(includeBots) + ownFilter(c);

  try {
    // Group by install_id when present, fall back to client for legacy events.
    // COALESCE(install_id, 'client:' || client) keeps the two namespaces
    // disjoint so a runtime named "foo" cannot collide with an installId
    // literally equal to "foo".
    const stages = await c.env.DB.prepare(
      `WITH per_dev AS (
         SELECT
           COALESCE(install_id, 'client:' || client) as dev_key,
           COUNT(CASE WHEN event = 'init' THEN 1 END) as inits,
           COUNT(CASE WHEN event = 'tool' THEN 1 END) as tools
         FROM events
         WHERE ingested > datetime('now', ?)${bf}
         GROUP BY dev_key
       )
       SELECT
         COUNT(*) as installed,
         COUNT(CASE WHEN tools >= 1 THEN 1 END) as activated,
         COUNT(CASE WHEN tools >= 10 THEN 1 END) as engaged,
         COUNT(CASE WHEN tools >= 50 THEN 1 END) as power_users
       FROM per_dev`,
    )
      .bind(window)
      .first<{
        installed: number;
        activated: number;
        engaged: number;
        power_users: number;
      }>();

    const installed = stages?.installed ?? 0;
    const activated = stages?.activated ?? 0;
    const engaged = stages?.engaged ?? 0;
    const power = stages?.power_users ?? 0;
    const pct = (n: number) =>
      installed > 0 ? +((n / installed) * 100).toFixed(1) : 0;

    return c.json({
      days,
      includeBots,
      stages: [
        { stage: "installed", label: "Installed (any event)", count: installed, pct: 100 },
        { stage: "activated", label: "≥1 tool call", count: activated, pct: pct(activated) },
        { stage: "engaged", label: "≥10 tool calls", count: engaged, pct: pct(engaged) },
        { stage: "power_users", label: "≥50 tool calls", count: power, pct: pct(power) },
      ],
    });
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Weekly report — the one to read on Monday ────────────────────────────────
// Last complete week by default; `?week=YYYY-MM-DD` gives the week of that day.
app.get("/v1/weekly", requireStatsToken, async (c) => {
  const week = weekOf(c.req.query("week"));
  if (!week) return c.json({ error: "invalid_week", format: "YYYY-MM-DD" }, 400);
  const includeBots = c.req.query("include_bots") === "1";
  try {
    return c.json(await weeklyReport(c.env.DB, week, botFilter(includeBots) + ownFilter(c)));
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Export endpoint (CSV download for analytics) ─────────────────────────────
// The export never carries install_id, raw or hashed. Its rows are close to
// unique (millisecond timestamp, client, versions, tool), so two exports with
// overlapping windows share rows: any per-install value in them, even a hash
// salted per export, could be chained from one file to the next. Per-install
// counts are served by /v1/stats, /v1/top-clients and /v1/funnel, which
// compute them inside the worker.
app.get("/v1/export", requireStatsToken, async (c) => {
  // Query param validation
  const rawDays = c.req.query("days") ?? "7";
  const eventType = c.req.query("event_type");

  const days = Math.min(Math.max(parseInt(rawDays, 10) || 7, 1), 30);

  if (eventType !== undefined && eventType !== "init" && eventType !== "tool") {
    return c.json({ error: "invalid_event_type", valid: ["init", "tool"] }, 400);
  }

  const own = ownFilter(c);

  try {
    let query: string;
    let bindings: (string | number)[];

    if (eventType) {
      query = `SELECT timestamp, event, client, client_ver, mcp_ver, tier, tool, bot_likelihood
               FROM events
               WHERE ingested >= datetime('now', '-' || ? || ' days')
                 AND event = ?${own}
               ORDER BY ingested DESC
               LIMIT 10000`;
      bindings = [days, eventType];
    } else {
      query = `SELECT timestamp, event, client, client_ver, mcp_ver, tier, tool, bot_likelihood
               FROM events
               WHERE ingested >= datetime('now', '-' || ? || ' days')${own}
               ORDER BY ingested DESC
               LIMIT 10000`;
      bindings = [days];
    }

    type EventRow = {
      timestamp: string;
      event: string;
      client: string;
      client_ver: string;
      mcp_ver: string;
      tier: string;
      tool: string | null;
      bot_likelihood: number | null;
    };

    const result = await c.env.DB.prepare(query)
      .bind(...bindings)
      .all<EventRow>();

    // Build CSV — header + rows
    const lines: string[] = [
      "timestamp,event,client,client_ver,mcp_ver,tier,tool,bot_likelihood",
    ];

    for (const row of result.results) {
      const fields = [
        row.timestamp,
        row.event,
        row.client,
        row.client_ver,
        row.mcp_ver,
        row.tier,
        row.tool ?? "",
        row.bot_likelihood !== null && row.bot_likelihood !== undefined
          ? String(row.bot_likelihood)
          : "",
      ].map((v) => {
        // client, tool and the version strings come from public ingestion. A
        // spreadsheet runs a cell that starts with = + - @, a tab or a carriage
        // return as a formula, so such a field is prefixed with an apostrophe.
        if (/^[=+\-@\t\r]/.test(v)) v = `'${v}`;
        // Escape fields that contain commas, quotes, or line breaks
        if (v.includes(",") || v.includes('"') || v.includes("\n") || v.includes("\r")) {
          return `"${v.replace(/"/g, '""')}"`;
        }
        return v;
      });
      lines.push(fields.join(","));
    }

    const csv = lines.join("\n");

    return new Response(csv, {
      headers: {
        "content-type": "text/csv; charset=utf-8",
        "content-disposition": `attachment; filename="events-${days}d.csv"`,
      },
    });
  } catch {
    return c.json({ error: "query_failed" }, 500);
  }
});

// ── Landing page ─────────────────────────────────────────────────────────────
app.get("/", (c) => {
  const html = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>SceneView Telemetry</title>
  <style>
    *, *::before, *::after { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
      background: #0d1117;
      color: #e6edf3;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 2rem;
    }
    .card {
      max-width: 520px;
      width: 100%;
      background: #161b22;
      border: 1px solid #30363d;
      border-radius: 12px;
      padding: 2.5rem 2rem;
    }
    .logo {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      margin-bottom: 1.5rem;
    }
    .logo-icon {
      width: 40px;
      height: 40px;
      background: #4285f4;
      border-radius: 8px;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }
    .logo-icon svg { display: block; }
    h1 {
      font-size: 1.4rem;
      font-weight: 600;
      color: #e6edf3;
      line-height: 1.2;
    }
    .badge {
      display: inline-flex;
      align-items: center;
      gap: 0.4rem;
      background: #1a2f1a;
      border: 1px solid #2ea04326;
      color: #3fb950;
      font-size: 0.75rem;
      font-weight: 500;
      padding: 0.25rem 0.6rem;
      border-radius: 20px;
      margin-bottom: 1.25rem;
    }
    .badge-dot {
      width: 7px;
      height: 7px;
      background: #3fb950;
      border-radius: 50%;
    }
    p {
      color: #8b949e;
      font-size: 0.9rem;
      line-height: 1.65;
      margin-bottom: 1.75rem;
    }
    .links {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
    }
    a {
      display: inline-flex;
      align-items: center;
      gap: 0.4rem;
      text-decoration: none;
      font-size: 0.85rem;
      font-weight: 500;
      padding: 0.45rem 1rem;
      border-radius: 6px;
      transition: background 0.15s, color 0.15s;
    }
    a.primary {
      background: #4285f4;
      color: #fff;
    }
    a.primary:hover { background: #5a95f5; }
    a.secondary {
      background: #21262d;
      color: #c9d1d9;
      border: 1px solid #30363d;
    }
    a.secondary:hover { background: #30363d; color: #e6edf3; }
    .divider {
      border: none;
      border-top: 1px solid #21262d;
      margin: 1.75rem 0;
    }
    .meta {
      font-size: 0.75rem;
      color: #484f58;
    }
  </style>
</head>
<body>
  <div class="card">
    <div class="logo">
      <div class="logo-icon">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M12 2L2 7l10 5 10-5-10-5zM2 17l10 5 10-5M2 12l10 5 10-5" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
      </div>
      <h1>SceneView Telemetry</h1>
    </div>
    <div class="badge">
      <span class="badge-dot"></span>
      Operational
    </div>
    <p>
      Anonymous usage analytics for SceneView MCP tools. This service collects
      aggregate, privacy-preserving data (no IP addresses stored) to help improve
      the SceneView developer experience.
    </p>
    <div class="links">
      <a class="primary" href="https://sceneview.dev">SceneView</a>
      <a class="secondary" href="/health">Health check</a>
    </div>
    <hr class="divider" />
    <span class="meta">sceneview-telemetry v1.0.0 &mdash; Cloudflare Workers</span>
  </div>
</body>
</html>`;
  return c.html(html);
});

// ── Catch-all ────────────────────────────────────────────────────────────────
app.all("*", (c) => c.json({ error: "not_found" }, 404));

export { app };

export default {
  fetch: app.fetch,
  async scheduled(event: ScheduledEvent, env: Env, ctx: ExecutionContext) {
    ctx.waitUntil(rollupYesterday(env.DB, audienceFilter(env)));
  },
};

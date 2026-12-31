import type { Context } from "hono";
import { Hono } from "hono";
import { audienceFilter } from "./audience.js";
import { requireStatsToken } from "./auth.js";
import type { Env } from "./env.js";
import { weeklyReport, weekOf } from "./weekly.js";

export const read = new Hono<{ Bindings: Env }>();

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

// ── Stats endpoint (simple read-only dashboard data) ─────────────────────────
read.get("/v1/stats", requireStatsToken, async (c) => {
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
read.get("/v1/timeseries", requireStatsToken, async (c) => {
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
read.get("/v1/top-clients", requireStatsToken, async (c) => {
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
read.get("/v1/funnel", requireStatsToken, async (c) => {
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
read.get("/v1/weekly", requireStatsToken, async (c) => {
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
read.get("/v1/export", requireStatsToken, async (c) => {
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

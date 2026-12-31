import type { Context } from "hono";
import { Hono } from "hono";
import { audienceFilter } from "./audience.js";
import { requireStatsToken } from "./auth.js";
import type { Env } from "./env.js";
import { weeklyReport, weekOf } from "./weekly.js";

type ReadContext = Context<{ Bindings: Env }>;

/** Events that their sender scored at least this are bots. An event without a score is not one. */
const BOT_THRESHOLD = 0.7;

/**
 * The private read routes. They send no CORS headers, so a third-party web page
 * cannot read them from a visitor's browser.
 */
export const read = new Hono<{ Bindings: Env }>();
read.onError((_error, c) => c.json({ error: "query_failed" }, 500));

/** An integer parameter clamped to 1..max; `fallback` when it is missing, zero or not a number. */
function intParam(c: ReadContext, name: string, fallback: number, max: number): number {
  return Math.min(Math.max(parseInt(c.req.query(name) ?? "", 10) || fallback, 1), max);
}

const includesBots = (c: ReadContext) => c.req.query("include_bots") === "1";

/** SQL that leaves bots out, unless `?include_bots=1`. */
function botFilter(c: ReadContext): string {
  return includesBots(c)
    ? ""
    : ` AND (bot_likelihood IS NULL OR bot_likelihood < ${BOT_THRESHOLD})`;
}

/** SQL that leaves our own tests and machines out, unless `?include_own=1`. */
function ownFilter(c: ReadContext): string {
  return c.req.query("include_own") === "1" ? "" : audienceFilter(c.env);
}

/** The events a route counts: the last `days` days, less what the two filters leave out. */
function countedEvents(c: ReadContext, defaultDays: number) {
  const days = intParam(c, "days", defaultDays, 90);
  return {
    days,
    since: `-${days} days`,
    where: `ingested > datetime('now', ?)${botFilter(c)}${ownFilter(c)}`,
  };
}

read.get("/v1/stats", requireStatsToken, async (c) => {
  const { days, since, where } = countedEvents(c, 1);
  const includeBots = includesBots(c);
  const query = (sql: string) => c.env.DB.prepare(sql).bind(since);

  const [totals, topTools, versions, tiers, clientVersions, botsExcluded] = await Promise.all([
    query(
      `SELECT
         COUNT(*) as total,
         COUNT(CASE WHEN event = 'init' THEN 1 END) as inits,
         COUNT(CASE WHEN event = 'tool' THEN 1 END) as tools,
         COUNT(DISTINCT client) as unique_clients,
         COUNT(DISTINCT install_id) as unique_installs
       FROM events
       WHERE ${where}`,
    ).first(),
    query(
      `SELECT tool, COUNT(*) as count
       FROM events
       WHERE event = 'tool' AND ${where}
       GROUP BY tool
       ORDER BY count DESC
       LIMIT 20`,
    ).all(),
    query(
      `SELECT mcp_ver, COUNT(*) as count
       FROM events
       WHERE ${where}
       GROUP BY mcp_ver
       ORDER BY count DESC`,
    ).all(),
    query(
      `SELECT tier,
              COUNT(*) as count,
              COUNT(DISTINCT client) as unique_clients,
              COUNT(DISTINCT install_id) as unique_installs
       FROM events
       WHERE ${where}
       GROUP BY tier
       ORDER BY count DESC`,
    ).all(),
    query(
      `SELECT client_ver, COUNT(*) as count, COUNT(DISTINCT client) as unique_clients
       FROM events
       WHERE ${where} AND client_ver != ''
       GROUP BY client_ver
       ORDER BY count DESC
       LIMIT 10`,
    ).all(),
    // Lets a dashboard say how many events the default filter left out.
    includeBots
      ? null
      : query(
          `SELECT COUNT(*) as count, COUNT(DISTINCT install_id) as unique_installs
           FROM events
           WHERE ingested > datetime('now', ?) AND bot_likelihood >= ${BOT_THRESHOLD}${ownFilter(c)}`,
        ).first(),
  ]);

  return c.json({
    period: days === 1 ? "24h" : `${days}d`,
    days,
    includeBots,
    botThreshold: BOT_THRESHOLD,
    totals,
    topTools: topTools.results,
    versions: versions.results,
    tiers: tiers.results,
    clientVersions: clientVersions.results,
    botsExcluded,
  });
});

/** The column each /v1/timeseries metric splits the daily counts by, and the rows it leaves out. */
const SERIES = new Map<string, { label?: string; rollupFilter?: string; eventFilter?: string }>([
  ["events", {}],
  [
    "tools",
    {
      label: "tool",
      rollupFilter: " AND tool != ''",
      eventFilter: " AND event = 'tool' AND tool IS NOT NULL",
    },
  ],
  ["versions", { label: "mcp_ver" }],
  ["clients", { label: "client" }],
]);

read.get("/v1/timeseries", requireStatsToken, async (c) => {
  const days = intParam(c, "days", 30, 90);
  const metric = c.req.query("metric") ?? "events";
  const series = SERIES.get(metric);
  if (!series) return c.json({ error: "invalid_metric", valid: [...SERIES.keys()] }, 400);

  const { label, rollupFilter = "", eventFilter = "" } = series;
  const labelColumn = label ? `, ${label} as label` : "";
  // The cron job rolls a day up once it is over, so today is counted from the raw events.
  const today = new Date().toISOString().slice(0, 10);
  const [past, live] = await Promise.all([
    c.env.DB.prepare(
      `SELECT date as time${labelColumn}, SUM(count) as value
       FROM daily_rollups
       WHERE date >= date('now', '-' || ? || ' days') AND date < ?${rollupFilter}
       GROUP BY date${label ? `, ${label}` : ""}
       ORDER BY date ASC, value DESC`,
    )
      .bind(days, today)
      .all(),
    c.env.DB.prepare(
      `SELECT date(ingested) as time${labelColumn}, COUNT(*) as value
       FROM events
       WHERE ingested >= ?${eventFilter}${ownFilter(c)}
       GROUP BY ${label ?? "time"}
       ORDER BY value DESC`,
    )
      .bind(today)
      .all(),
  ]);
  return c.json({ metric, days, data: [...past.results, ...live.results] });
});

read.get("/v1/top-clients", requireStatsToken, async (c) => {
  const { days, since, where } = countedEvents(c, 7);
  const limit = intParam(c, "limit", 20, 100);
  const { results } = await c.env.DB.prepare(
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
     WHERE ${where}
     GROUP BY client
     ORDER BY events DESC
     LIMIT ?`,
  )
    .bind(since, limit)
    .all();
  return c.json({ days, limit, includeBots: includesBots(c), clients: results });
});

read.get("/v1/funnel", requireStatsToken, async (c) => {
  const { days, since, where } = countedEvents(c, 30);
  // One developer is one install_id, or one client for the events that have none. The
  // 'client:' prefix keeps a client name from matching an install_id.
  const stages = await c.env.DB.prepare(
    `WITH per_dev AS (
       SELECT
         COALESCE(install_id, 'client:' || client) as dev_key,
         COUNT(CASE WHEN event = 'tool' THEN 1 END) as tools
       FROM events
       WHERE ${where}
       GROUP BY dev_key
     )
     SELECT
       COUNT(*) as installed,
       COUNT(CASE WHEN tools >= 1 THEN 1 END) as activated,
       COUNT(CASE WHEN tools >= 10 THEN 1 END) as engaged,
       COUNT(CASE WHEN tools >= 50 THEN 1 END) as power_users
     FROM per_dev`,
  )
    .bind(since)
    .first<{ installed: number; activated: number; engaged: number; power_users: number }>();

  const { installed = 0, activated = 0, engaged = 0, power_users = 0 } = stages ?? {};
  const pct = (n: number) => (installed > 0 ? +((n / installed) * 100).toFixed(1) : 0);
  return c.json({
    days,
    includeBots: includesBots(c),
    stages: [
      { stage: "installed", label: "Installed (any event)", count: installed, pct: 100 },
      { stage: "activated", label: "≥1 tool call", count: activated, pct: pct(activated) },
      { stage: "engaged", label: "≥10 tool calls", count: engaged, pct: pct(engaged) },
      { stage: "power_users", label: "≥50 tool calls", count: power_users, pct: pct(power_users) },
    ],
  });
});

// The one to read on Monday: the last complete week, or the week of `?week=YYYY-MM-DD`.
read.get("/v1/weekly", requireStatsToken, async (c) => {
  const week = weekOf(c.req.query("week"));
  if (!week) return c.json({ error: "invalid_week", format: "YYYY-MM-DD" }, 400);
  return c.json(await weeklyReport(c.env.DB, week, botFilter(c) + ownFilter(c)));
});

// The export never carries install_id, raw or hashed. Its rows are close to
// unique (millisecond timestamp, client, versions, tool), so two exports with
// overlapping windows share rows: any per-install value in them, even a hash
// salted per export, could be chained from one file to the next.
const EXPORT_COLUMNS = [
  "timestamp",
  "event",
  "client",
  "client_ver",
  "mcp_ver",
  "tier",
  "tool",
  "bot_likelihood",
] as const;

/**
 * One CSV cell. A spreadsheet runs a cell that starts with = + - @, a tab or a
 * carriage return as a formula, and most columns come from public ingestion:
 * such a cell gets an apostrophe first.
 */
function csvCell(value: string | number | null): string {
  let cell = String(value ?? "");
  if (/^[=+\-@\t\r]/.test(cell)) cell = `'${cell}`;
  return /[",\n\r]/.test(cell) ? `"${cell.replace(/"/g, '""')}"` : cell;
}

read.get("/v1/export", requireStatsToken, async (c) => {
  const days = intParam(c, "days", 7, 30);
  const eventType = c.req.query("event_type");
  if (eventType !== undefined && eventType !== "init" && eventType !== "tool") {
    return c.json({ error: "invalid_event_type", valid: ["init", "tool"] }, 400);
  }

  const { results } = await c.env.DB.prepare(
    `SELECT ${EXPORT_COLUMNS.join(", ")}
     FROM events
     WHERE ingested >= datetime('now', '-' || ? || ' days')${eventType ? " AND event = ?" : ""}${ownFilter(c)}
     ORDER BY ingested DESC
     LIMIT 10000`,
  )
    .bind(days, ...(eventType ? [eventType] : []))
    .all<Record<(typeof EXPORT_COLUMNS)[number], string | number | null>>();

  const rows = results.map((row) => EXPORT_COLUMNS.map((column) => csvCell(row[column])).join(","));
  return new Response([EXPORT_COLUMNS.join(","), ...rows].join("\n"), {
    headers: {
      "content-type": "text/csv; charset=utf-8",
      "content-disposition": `attachment; filename="events-${days}d.csv"`,
    },
  });
});

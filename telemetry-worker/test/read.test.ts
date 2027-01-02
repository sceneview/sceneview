import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest";
import { app } from "../src/index.js";
import { brokenD1, daysAgo, insertEvent, makeEnv, OWN, SECRETS, startD1, TOKEN } from "./helpers/env.js";

let db: D1Database;
let stop: () => Promise<void>;

beforeAll(async () => {
  ({ db, stop } = await startD1());
}, 60_000);
afterAll(() => stop());

const get = (path: string, from = db) =>
  app.request(path, { headers: { Authorization: `Bearer ${TOKEN}` } }, makeEnv(from, SECRETS));

const json = async (path: string) => {
  const res = await get(path);
  expect(res.status, path).toBe(200);
  return res.json();
};

describe("counts", () => {
  const cursor = { client: "cursor", client_ver: "1.0", mcp_ver: "4.12.0", tier: "pro" };

  beforeAll(async () => {
    // One developer, today: a session and ten calls.
    await insertEvent(db, 0, { event: "init", tool: null, install_id: "alice" });
    for (let i = 0; i < 10; i++) await insertEvent(db, 0, { install_id: "alice", bot_likelihood: 0.15 });
    // Another one, three days ago: a session and one call. Its install ID is also a client name.
    await insertEvent(db, 3, { ...cursor, event: "init", tool: null, install_id: "cursor" });
    await insertEvent(db, 3, { ...cursor, tool: "validate_code", install_id: "cursor" });
    // An old server, which sent no install ID.
    await insertEvent(db, 3, { ...cursor, event: "init", tool: null, client_ver: "", mcp_ver: "4.0.0" });
    // A bot, today, and an event that is older than any window.
    await insertEvent(db, 0, { ...cursor, tool: "validate_code", install_id: "bot", bot_likelihood: 0.7 });
    await insertEvent(db, 100, { client: "old" });
    // Ours: a machine, the same one scored as a bot, and the test suite of old servers.
    await insertEvent(db, 0, { client: "ours", install_id: OWN });
    await insertEvent(db, 0, { client: "ours", install_id: OWN, bot_likelihood: 0.9 });
    await insertEvent(db, 0, { client: "claude-desktop", client_ver: "0.11.0" });

    const rollup = db.prepare("INSERT INTO daily_rollups VALUES (?, ?, ?, ?, ?, ?, ?)");
    const day = (days: number) => daysAgo(days).slice(0, 10);
    await db.batch([
      rollup.bind(day(100), "tool", "old", "3.0.0", "free", "get_sample", 9),
      rollup.bind(day(2), "tool", "cursor", "4.12.0", "pro", "validate_code", 3),
      rollup.bind(day(1), "init", "claude-code", "4.13.0", "free", "", 2),
      // Today is counted from the raw events, never twice.
      rollup.bind(day(0), "tool", "claude-code", "4.13.0", "free", "get_sample", 5),
    ]);
  });

  it("GET /v1/stats gives every section, without bots or our own events", async () => {
    expect(await json("/v1/stats?days=7")).toEqual({
      period: "7d",
      days: 7,
      includeBots: false,
      botThreshold: 0.7,
      totals: { total: 14, inits: 3, tools: 11, unique_clients: 2, unique_installs: 2 },
      topTools: [
        { tool: "get_sample", count: 10 },
        { tool: "validate_code", count: 1 },
      ],
      versions: [
        { mcp_ver: "4.13.0", count: 11 },
        { mcp_ver: "4.12.0", count: 2 },
        { mcp_ver: "4.0.0", count: 1 },
      ],
      tiers: [
        { tier: "free", count: 11, unique_clients: 1, unique_installs: 1 },
        { tier: "pro", count: 3, unique_clients: 1, unique_installs: 1 },
      ],
      clientVersions: [
        { client_ver: "2.1.0", count: 11, unique_clients: 1 },
        { client_ver: "1.0", count: 2, unique_clients: 1 },
      ],
      botsExcluded: { count: 1, unique_installs: 1 },
    });
  });

  it("GET /v1/stats covers one day by default, and counts the others on request", async () => {
    expect(await json("/v1/stats")).toMatchObject({ period: "24h", days: 1, totals: { total: 11 } });
    expect(await json("/v1/stats?include_bots=1")).toMatchObject({
      includeBots: true,
      totals: { total: 12 },
      botsExcluded: null,
    });
    expect(await json("/v1/stats?include_own=1")).toMatchObject({
      includeBots: false,
      totals: { total: 13 },
      botsExcluded: { count: 2 },
    });
  });

  it("GET /v1/funnel gives the four stages and their share of the installs", async () => {
    const report = await json("/v1/funnel");
    expect(report).toMatchObject({ days: 30, includeBots: false });
    expect(report).toMatchObject({
      stages: [
        { stage: "installed", count: 3, pct: 100 },
        { stage: "activated", count: 2, pct: 66.7 },
        { stage: "engaged", count: 1, pct: 33.3 },
        { stage: "power_users", count: 0, pct: 0 },
      ],
    });
    expect(await json("/v1/funnel?include_bots=1")).toMatchObject({ stages: [{ count: 4 }, { count: 3 }, {}, {}] });
  });

  it("GET /v1/top-clients gives the most active clients first", async () => {
    const seen = { first_seen: expect.any(String), last_seen: expect.any(String) };
    const claude = { client: "claude-code", client_ver: "2.1.0", mcp_ver: "4.13.0", tier: "free" };
    expect(await json("/v1/top-clients")).toEqual({
      days: 7,
      limit: 20,
      includeBots: false,
      clients: [
        { ...claude, ...seen, events: 11, tool_calls: 10, unique_installs: 1 },
        { ...cursor, ...seen, events: 3, tool_calls: 1, unique_installs: 1 },
      ],
    });
    expect(await json("/v1/top-clients?limit=1&include_bots=1")).toMatchObject({
      includeBots: true,
      clients: [{ client: "claude-code" }],
    });
  });

  it.each([
    ["events", [[2, 3], [1, 2], [0, 12]]],
    ["tools", [[2, 3, "validate_code"], [0, 10, "get_sample"], [0, 1, "validate_code"]]],
    ["versions", [[2, 3, "4.12.0"], [1, 2, "4.13.0"], [0, 11, "4.13.0"], [0, 1, "4.12.0"]]],
    ["clients", [[2, 3, "cursor"], [1, 2, "claude-code"], [0, 11, "claude-code"], [0, 1, "cursor"]]],
  ] as [string, [number, number, string?][]][])(
    "GET /v1/timeseries?metric=%s joins the rollups of past days and the events of today",
    async (metric, points) => {
      expect(await json(`/v1/timeseries?metric=${metric}`)).toEqual({
        metric,
        days: 30,
        data: points.map(([days, value, label]) => ({
          time: daysAgo(days).slice(0, 10),
          value,
          ...(label && { label }),
        })),
      });
    },
  );

  it("GET /v1/timeseries counts events by default, and refuses an unknown metric", async () => {
    expect(await json("/v1/timeseries?days=1")).toMatchObject({ metric: "events", data: [{ value: 2 }, { value: 12 }] });
    const res = await get("/v1/timeseries?metric=constructor");
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual({
      error: "invalid_metric",
      valid: ["events", "tools", "versions", "clients"],
    });
  });

  it.each([
    ["/v1/stats", 90],
    ["/v1/timeseries", 90],
    ["/v1/top-clients", 90],
    ["/v1/funnel", 90],
  ])("GET %s goes back 1 to %i days", async (route, days) => {
    expect(await json(`${route}?days=999`)).toMatchObject({ days });
    expect(await json(`${route}?days=-5`)).toMatchObject({ days: 1 });
    expect(await (await get(`${route}?days=999`)).text()).not.toContain('"old"');
  });

  it("GET /v1/top-clients gives 100 clients at most", async () => {
    expect(await json("/v1/top-clients?limit=999")).toMatchObject({ limit: 100 });
  });
});

describe("GET /v1/export", () => {
  const HEADER = "timestamp,event,client,client_ver,mcp_ver,tier,tool,bot_likelihood";

  beforeEach(async () => {
    await db.prepare("DELETE FROM events").run();
  });

  it("downloads one line per event, last received first, without any install ID", async () => {
    await insertEvent(db, 1, { event: "init", tool: null, bot_likelihood: 0.1, install_id: "alice" });
    await insertEvent(db, 0, { install_id: "alice" });
    await insertEvent(db, 0, { client: "ours", install_id: OWN });
    const res = await get("/v1/export");
    expect(res.headers.get("content-type")).toBe("text/csv; charset=utf-8");
    expect(res.headers.get("content-disposition")).toBe('attachment; filename="events-7d.csv"');
    expect(await res.text()).toBe(
      [
        HEADER,
        "2026-10-20T10:00:00.000Z,tool,claude-code,2.1.0,4.13.0,free,get_sample,",
        "2026-10-20T10:00:00.000Z,init,claude-code,2.1.0,4.13.0,free,,0.1",
      ].join("\n"),
    );
  });

  it("goes back 30 days at most, and keeps one type of event on request", async () => {
    await insertEvent(db, 10, { client: "ten" });
    await insertEvent(db, 10, { client: "ten-init", event: "init", tool: null });
    await insertEvent(db, 40, { client: "forty" });
    const clients = async (query: string) =>
      (await (await get(`/v1/export${query}`)).text()).split("\n").slice(1).map((line) => line.split(",")[2]);
    expect(await clients("")).toEqual([]);
    expect((await clients("?days=999")).sort()).toEqual(["ten", "ten-init"]);
    expect(await clients("?days=30&event_type=tool")).toEqual(["ten"]);
    const res = await get("/v1/export?event_type=crash");
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual({ error: "invalid_event_type", valid: ["init", "tool"] });
  });

  it.each([
    ["=1+1", "'=1+1"],
    ["+1+1", "'+1+1"],
    ["-1+1", "'-1+1"],
    ["@SUM(A1)", "'@SUM(A1)"],
    ["\t=1+1", "'\t=1+1"],
    ["\r=1+1", '"\'\r=1+1"'],
    ['=HYPERLINK("http://example.com","x")', `"'=HYPERLINK(""http://example.com"",""x"")"`],
    ["a=b+c", "a=b+c"],
    ["a\nb", '"a\nb"'],
  ])("writes %j as %j, so that a spreadsheet never runs it", async (value, cell) => {
    await insertEvent(db, 0, { client: value, client_ver: value, mcp_ver: value, tool: value });
    expect(await (await get("/v1/export")).text()).toBe(
      `${HEADER}\n2026-10-20T10:00:00.000Z,tool,${cell},${cell},${cell},free,${cell},`,
    );
  });
});

it.each(["stats", "timeseries", "top-clients", "funnel", "weekly", "export"])(
  "GET /v1/%s answers 500 when D1 fails",
  async (name) => {
    const res = await get(`/v1/${name}`, brokenD1);
    expect(res.status).toBe(500);
    expect(await res.json()).toEqual({ error: "query_failed" });
  },
);

import { readdirSync, readFileSync } from "node:fs";
import { Miniflare } from "miniflare";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { app } from "../src/index.js";
import { rollupYesterday } from "../src/rollup.js";
import { audienceFilter } from "../src/audience.js";
import { weekOf } from "../src/weekly.js";
import { createMockKV } from "./helpers/mock-kv.js";

// A real D1 with the real migrations: the mock used elsewhere never runs the SQL.

const OWN = "11111111-1111-4111-8111-111111111111";
const ALICE = "22222222-2222-4222-8222-222222222222";
const BOB = "33333333-3333-4333-8333-333333333333";
const TOKEN = "test-token";

let miniflare: Miniflare;
let db: D1Database;

const env = () => ({
  DB: db,
  RL_KV: createMockKV() as unknown as KVNamespace,
  ENVIRONMENT: "test",
  STATS_TOKEN: TOKEN,
  OWN_INSTALL_IDS: `${OWN.toUpperCase()}, not-an-id' OR 1=1 --`,
});

const send = (events: object[]) =>
  app.request("/v1/batch", { method: "POST", body: JSON.stringify(events) }, env());

const read = async (path: string) => {
  const response = await app.request(path, { headers: { Authorization: `Bearer ${TOKEN}` } }, env());
  expect(response.status, path).toBe(200);
  return response;
};

const event = (fields: object) => ({
  timestamp: "2026-12-16T10:00:00.000Z",
  event: "tool",
  client: "claude-code",
  clientVersion: "2.1.0",
  mcpVersion: "4.13.0",
  tier: "free",
  installId: ALICE,
  botLikelihood: 0.15,
  ...fields,
});

const answer = (tool: string, outcome: string, answerSize: number, fields: object = {}) =>
  event({ tool, outcome, answerSize, ...fields });

beforeAll(async () => {
  miniflare = new Miniflare({
    modules: true,
    script: "export default { fetch: () => new Response() }",
    d1Databases: ["DB"],
  });
  db = (await miniflare.getD1Database("DB")) as unknown as D1Database;
  for (const file of readdirSync("migrations").sort()) {
    const sql = readFileSync(`migrations/${file}`, "utf8").replace(/--.*$/gm, "");
    for (const statement of sql.split(";").filter((part) => part.trim())) {
      await db.prepare(statement).run();
    }
  }
  const sent = [
    event({ event: "init" }),
    answer("get_api_surface", "found", 16_000),
    answer("get_api_surface", "found", 4_000),
    answer("get_api_surface", "not_found", 1_000),
    answer("get_api_surface", "partial", 8_000),
    answer("get_sample", "found", 8_000),
    // Bob starts the server and calls nothing.
    event({ event: "init", installId: BOB, client: "codex-mcp-client" }),
    // A server released before outcomes.
    event({ tool: "get_sample", mcpVersion: "4.11.0", installId: BOB }),
    // Left out: our machine, our old tests, a robot.
    answer("get_sample", "error", 0, { installId: OWN }),
    event({ tool: "list_samples", client: "claude-desktop", clientVersion: "0.11.0" }),
    event({ tool: "list_samples", botLikelihood: 0.9 }),
  ];
  expect(await (await send(sent)).json()).toEqual({ ok: true, accepted: sent.length });
  await db.prepare("UPDATE events SET ingested = '2026-12-16 10:00:01'").run();
  await send([answer("validate_code", "found", 1_000), answer("nope", "error", 1_000, { installId: OWN })]);
  await db
    .prepare("UPDATE events SET ingested = '2026-12-21 00:00:00' WHERE tool = 'validate_code'")
    .run();
}, 60_000);

afterAll(() => miniflare.dispose());

describe("GET /v1/weekly", () => {
  it("says what was asked, what was found and how long it was", async () => {
    const report = await (await read("/v1/weekly?week=2026-12-18")).json();
    expect(report).toEqual({
      week: { from: "2026-12-14", to: "2026-12-21" },
      totals: { installs: 2, installs_that_called: 2, sessions: 2, calls: 6 },
      week_before: { installs: 0, installs_that_called: 0, sessions: 0, calls: 0 },
      answers: {
        found: 3,
        partial: 1,
        not_found: 1,
        error: 0,
        not_reported: 1,
        size: { typical: 8_000, largest: 16_000 },
      },
      tools: [
        {
          tool: "get_api_surface",
          calls: 4,
          installs: 1,
          found: 2,
          partial: 1,
          not_found: 1,
          error: 0,
          not_reported: 0,
          size: { typical: 4_000, largest: 16_000 },
        },
        {
          tool: "get_sample",
          calls: 2,
          installs: 2,
          found: 1,
          partial: 0,
          not_found: 0,
          error: 0,
          not_reported: 1,
          size: { typical: 8_000, largest: 8_000 },
        },
      ],
      clients: [
        { client: "claude-code", installs: 2, installs_that_called: 2, sessions: 1, calls: 6 },
        { client: "codex-mcp-client", installs: 1, installs_that_called: 0, sessions: 1, calls: 0 },
      ],
    });
  });

  it("starts the next week on Monday at midnight UTC, next to the one before", async () => {
    const report = (await (await read("/v1/weekly?week=2026-12-21")).json()) as {
      totals: object;
      week_before: object;
    };
    expect(report.totals).toEqual({ installs: 1, installs_that_called: 1, sessions: 0, calls: 1 });
    expect(report.week_before).toMatchObject({ calls: 6 });
  });

  it("counts our own events back in on request", async () => {
    const report = (await (await read("/v1/weekly?week=2026-12-18&include_own=1")).json()) as {
      totals: object;
    };
    expect(report.totals).toEqual({ installs: 3, installs_that_called: 3, sessions: 2, calls: 8 });
  });

  it("refuses a day that does not exist, and a request without the token", async () => {
    const headers = { Authorization: `Bearer ${TOKEN}` };
    expect((await app.request("/v1/weekly?week=2026-02-30", { headers }, env())).status).toBe(400);
    expect((await app.request("/v1/weekly", {}, env())).status).toBe(401);
  });

  it("gives the last complete week when no day is asked for", () => {
    const week = { from: "2026-12-14", to: "2026-12-21" };
    expect(weekOf(undefined, new Date("2026-12-21T06:00:00Z"))).toEqual(week);
    expect(weekOf(undefined, new Date("2026-12-27T23:00:00Z"))).toEqual(week);
    expect(weekOf("2026-12-20")).toEqual(week);
  });
});

describe("our own events", () => {
  it("are left out of every read route", async () => {
    const stats = (await (await read("/v1/stats?days=90")).json()) as {
      topTools: { tool: string }[];
    };
    expect(stats.topTools.map((row) => row.tool)).not.toContain("nope");
    for (const path of ["/v1/funnel?days=90", "/v1/top-clients?days=90"]) await read(path);
    expect(await (await read("/v1/export?days=30")).text()).not.toContain("nope");
    for (const metric of ["events", "tools", "versions", "clients"]) {
      const series = await (await read(`/v1/timeseries?metric=${metric}`)).text();
      expect(series).not.toContain("nope");
      expect(series).not.toContain("claude-desktop");
    }
  });

  it("are left out of the rollups, which hold no install ID", async () => {
    await db.prepare("UPDATE events SET ingested = datetime('now', '-1 day') WHERE tool IN ('nope', 'get_sample')").run();
    await rollupYesterday(db, audienceFilter(env()));
    const { results } = await db.prepare("SELECT tool, SUM(count) AS calls FROM daily_rollups GROUP BY tool").all();
    expect(results).toEqual([{ tool: "get_sample", calls: 2 }]);
  });
});

describe("ingestion", () => {
  it.each([
    ["an exact size, which would tell the page", { answerSize: 17_948 }],
    ["an unknown outcome", { outcome: "ModelNode" }],
    ["an outcome that is not text", { outcome: ["found"] }],
  ])("refuses %s", async (_what, fields) => {
    expect((await send([answer("get_sample", "found", 1_000, fields)])).status).toBe(400);
  });
});

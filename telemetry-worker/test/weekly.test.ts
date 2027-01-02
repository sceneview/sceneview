import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { app } from "../src/index.js";
import { weekOf } from "../src/weekly.js";
import { makeEnv, OWN, SECRETS, startD1, TOKEN } from "./helpers/env.js";

const ALICE = "22222222-2222-4222-8222-222222222222";
const BOB = "33333333-3333-4333-8333-333333333333";

let db: D1Database;
let stop: () => Promise<void>;

const env = () => makeEnv(db, SECRETS);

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
  ({ db, stop } = await startD1());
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

afterAll(() => stop());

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

  it("refuses a day that does not exist", async () => {
    const headers = { Authorization: `Bearer ${TOKEN}` };
    const res = await app.request("/v1/weekly?week=2026-02-30", { headers }, env());
    expect(res.status).toBe(400);
    expect(await res.json()).toEqual({ error: "invalid_week", format: "YYYY-MM-DD" });
  });

  it("gives the last complete week when no day is asked for", () => {
    const week = { from: "2026-12-14", to: "2026-12-21" };
    expect(weekOf(undefined, new Date("2026-12-21T06:00:00Z"))).toEqual(week);
    expect(weekOf(undefined, new Date("2026-12-27T23:00:00Z"))).toEqual(week);
    expect(weekOf("2026-12-20")).toEqual(week);
  });
});

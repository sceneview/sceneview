import { afterAll, beforeAll, beforeEach, expect, it } from "vitest";
import worker from "../src/index.js";
import { brokenD1, daysAgo, insertEvent, makeEnv, OWN, SECRETS, startD1 } from "./helpers/env.js";

let db: D1Database;
let stop: () => Promise<void>;

beforeAll(async () => {
  ({ db, stop } = await startD1());
}, 60_000);
afterAll(() => stop());

beforeEach(async () => {
  await db.batch([db.prepare("DELETE FROM events"), db.prepare("DELETE FROM daily_rollups")]);
  await insertEvent(db, 0, { client: "today" });
  await insertEvent(db, 1, { event: "init", tool: null });
  for (let i = 0; i < 2; i++) await insertEvent(db, 1);
  await insertEvent(db, 1, { client: "ours", install_id: OWN });
  await insertEvent(db, 2, { client: "two-days" });
  await insertEvent(db, 89, { client: "89-days" });
  await insertEvent(db, 91, { client: "91-days" });
});

/** Runs the cron job as Cloudflare does. */
async function runCron(DB = db) {
  let job: Promise<unknown> = Promise.resolve();
  const context = { waitUntil: (promise: Promise<unknown>) => (job = promise) };
  await worker.scheduled({} as ScheduledEvent, makeEnv(DB, SECRETS), context as unknown as ExecutionContext);
  await job;
}

const rollups = async () =>
  (await db.prepare("SELECT * FROM daily_rollups ORDER BY event").all()).results;
const clients = async () =>
  (await db.prepare("SELECT DISTINCT client FROM events ORDER BY id").all()).results.map((row) => row.client);

it("counts yesterday without our own events, then deletes what is older than 90 days", async () => {
  const yesterday = {
    date: daysAgo(1).slice(0, 10),
    client: "claude-code",
    mcp_ver: "4.13.0",
    tier: "free",
  };
  // Twice: running it again the same day changes nothing.
  for (let run = 0; run < 2; run++) {
    await runCron();
    expect(await rollups()).toEqual([
      { ...yesterday, event: "init", tool: "", count: 1 },
      { ...yesterday, event: "tool", tool: "get_sample", count: 2 },
    ]);
    expect(await clients()).toEqual(["today", "claude-code", "ours", "two-days", "89-days"]);
  }
});

it("keeps the old events when yesterday could not be counted", async () => {
  const noInsert = {
    prepare: (sql: string) => (sql.includes("daily_rollups") ? brokenD1 : db).prepare(sql),
    batch: brokenD1.batch,
  } as unknown as D1Database;
  await expect(runCron(noInsert)).rejects.toThrow("D1 is down");
  expect(await rollups()).toEqual([]);
  expect(await clients()).toContain("91-days");
});

it("fails when the old events could not be deleted, so that Cloudflare shows it", async () => {
  const noDelete = {
    prepare: (sql: string) => (sql.startsWith("DELETE FROM events") ? brokenD1 : db).prepare(sql),
  } as unknown as D1Database;
  await expect(runCron(noDelete)).rejects.toThrow("D1 is down");
  expect(await rollups()).toHaveLength(2);
  expect(await clients()).toContain("91-days");
});

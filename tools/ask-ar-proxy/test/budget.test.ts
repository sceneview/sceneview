import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { reserveCall, type BudgetDatabase } from "../src/budget";
import worker, { type Env } from "../src/index";

const stream = vi.hoisted(() => vi.fn());
vi.mock("@anthropic-ai/sdk", () => ({ default: class { messages = { stream }; } }));

const migration = readFileSync(new URL("../migrations/0001_ask_budget.sql", import.meta.url), "utf8");
let directory: string;
let db: DatabaseSync;

function open() {
  const connection = new DatabaseSync(join(directory, "budget.sqlite"));
  // Control SQLite's one-argument date('now') alongside the Worker's clock.
  connection.function("date", (argument) => {
    if (argument !== "now") throw new Error("Expected the database clock");
    return new Date().toISOString().slice(0, 10);
  });
  return connection;
}

function binding(connection: DatabaseSync): BudgetDatabase {
  return { prepare: (sql) => ({ first: async () => connection.prepare(sql).get() ?? null }) };
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date("2028-02-28T23:59:59.000Z"));
  directory = mkdtempSync(join(tmpdir(), "ask-budget-"));
  db = open();
  db.exec(migration);
  stream.mockReset();
});
afterEach(() => {
  db.close();
  rmSync(directory, { recursive: true, force: true });
  vi.useRealTimers();
});

function usage() {
  return db.prepare("SELECT day_used, month_used FROM ask_budget").get();
}

it("shares the last slots across callers and persists both counts after reopening", async () => {
  db.exec("UPDATE ask_budget SET day_limit = 3");
  const other = open();
  try {
    const pending = Array.from({ length: 24 }, (_, i) => reserveCall(binding(i % 2 ? db : other)));
    const results = await Promise.all(pending);
    expect(results.filter((r) => typeof r === "object")).toHaveLength(3);
    expect(results.filter((r) => r === "exhausted")).toHaveLength(21);
  } finally {
    other.close();
  }
  db.close();
  db = open();
  expect(await reserveCall(binding(db))).toBe("exhausted");
  expect(usage()).toEqual({ day_used: 3, month_used: 3 });
});

it("rolls the UTC day and month independently, including leap day", async () => {
  db.exec("UPDATE ask_budget SET day_limit = 2, month_limit = 3");
  const reserve = () => reserveCall(binding(db));
  expect(await reserve()).toEqual({ day: "2028-02-28" });
  expect(await reserve()).toEqual({ day: "2028-02-28" });
  expect(await reserve()).toBe("exhausted");
  vi.setSystemTime(new Date("2028-02-29T00:00:00Z"));
  expect(await reserve()).toEqual({ day: "2028-02-29" });
  expect(await reserve()).toBe("exhausted");
  expect(usage()).toEqual({ day_used: 1, month_used: 3 });
  vi.setSystemTime(new Date("2028-03-01T00:00:00Z"));
  expect(await reserve()).toEqual({ day: "2028-03-01" });
  expect(usage()).toEqual({ day_used: 1, month_used: 1 });
});

it.each([
  "DELETE FROM ask_budget", "DROP TABLE ask_budget",
  "UPDATE ask_budget SET last_day = 'not-a-date'", "UPDATE ask_budget SET last_day = '2027-02-30'",
  "UPDATE ask_budget SET last_day = '2028-03-01'", "UPDATE ask_budget SET day_used = -1",
  "UPDATE ask_budget SET day_used = 2, month_used = 1", "UPDATE ask_budget SET month_limit = -5",
])("fails closed on missing or invalid state (%s)", async (sql) => {
  db.exec("PRAGMA ignore_check_constraints = ON");
  db.exec(sql);
  expect(await reserveCall(binding(db))).toBe("unavailable");
});

it("uses the existing counts after a cap change and supports a zero limit", async () => {
  expect(await reserveCall(binding(db))).toEqual({ day: "2028-02-28" });
  db.exec("UPDATE ask_budget SET month_limit = 0");
  expect(await reserveCall(binding(db))).toBe("exhausted");
  expect(usage()).toEqual({ day_used: 1, month_used: 1 });
});

function ask(database: BudgetDatabase) {
  const env: Env = { ASK_CLIENT_TAG: "test", ANTHROPIC_API_KEY: "test",
    ASK_RATE_LIMITER: { limit: async () => ({ success: true }) }, ASK_BUDGET: database };
  return worker.fetch(new Request("https://example.test/ask", {
    method: "POST", body: '{"question":"Hello?"}', headers: {
      "Content-Type": "application/json", "X-Ask-Client": "test", "CF-Connecting-IP": "192.0.2.1",
    },
  }), env);
}

it("charges before the model attempt, retains failed attempts, and emits an Android terminal error", async () => {
  db.exec("UPDATE ask_budget SET day_limit = 1");
  let atDispatch: ReturnType<typeof usage>;
  stream.mockImplementation(() => {
    atDispatch = usage();
    throw new Error("provider failed");
  });
  expect(await (await ask(binding(db))).text()).toContain("Live answer unavailable");
  expect(atDispatch).toEqual({ day_used: 1, month_used: 1 });
  const denied = await ask(binding(db));
  expect(denied.status).toBe(200);
  expect(denied.headers.get("Content-Type")).toContain("text/event-stream");
  expect(await denied.text()).toBe(
    'data: {"error":"Live question limit reached. Please try again later.","code":"budget_exhausted"}\n\n',
  );
  expect(stream).toHaveBeenCalledTimes(1);
});

it("withholds model access on a missing binding or an ambiguous acknowledgement", async () => {
  for (const database of [undefined, { prepare: () => ({ first: async () => ({}) }) }]) {
    expect(await (await ask(database as BudgetDatabase)).text()).toBe(
      'data: {"error":"Live question budget unavailable.","code":"budget_unavailable"}\n\n',
    );
  }
  expect(stream).not.toHaveBeenCalled();
});

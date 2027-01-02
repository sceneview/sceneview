import { readdirSync, readFileSync } from "node:fs";
import { Miniflare } from "miniflare";

export const TOKEN = "test-stats-token";

/** The install ID of one of our own machines. */
export const OWN = "11111111-1111-4111-8111-111111111111";

/** Both secrets, the second one with another case and with text that must not reach the SQL. */
export const SECRETS = { STATS_TOKEN: TOKEN, OWN_INSTALL_IDS: `${OWN.toUpperCase()}, not-an-id' OR 1=1 --` };

/** A real D1 with the real migrations. Call `stop` once the tests are over. */
export async function startD1() {
  const miniflare = new Miniflare({
    modules: true,
    script: "export default { fetch: () => new Response() }",
    d1Databases: ["DB"],
  });
  const db = (await miniflare.getD1Database("DB")) as unknown as D1Database;
  for (const file of readdirSync("migrations").sort()) {
    const sql = readFileSync(`migrations/${file}`, "utf8").replace(/--.*$/gm, "");
    for (const statement of sql.split(";").filter((part) => part.trim())) {
      await db.prepare(statement).run();
    }
  }
  return { db, stop: () => miniflare.dispose() };
}

const down = async () => {
  throw new Error("D1 is down");
};
const downStatement = { bind: () => downStatement, run: down, all: down, first: down };

/** A D1 that refuses every statement. */
export const brokenD1 = { prepare: () => downStatement, batch: down } as unknown as D1Database;

/** The worker's bindings, with a rate limiter that has counted nothing yet. */
export function makeEnv(DB: D1Database, secrets: { STATS_TOKEN?: string; OWN_INSTALL_IDS?: string } = {}) {
  const store = new Map<string, string>();
  const RL_KV = {
    get: async (key: string) => store.get(key) ?? null,
    put: async (key: string, value: string) => void store.set(key, value),
  };
  return { DB, RL_KV: RL_KV as unknown as KVNamespace, ...secrets };
}

const DAY_MS = 86_400_000;

/** The date and time D1 stores, `days` days ago. */
export const daysAgo = (days: number) =>
  new Date(Date.now() - days * DAY_MS).toISOString().slice(0, 19).replace("T", " ");

/** Stores an event received `days` days ago. */
export async function insertEvent(db: D1Database, days: number, fields: Record<string, unknown> = {}) {
  const row = {
    timestamp: "2026-10-20T10:00:00.000Z",
    ingested: daysAgo(days),
    event: "tool",
    client: "claude-code",
    client_ver: "2.1.0",
    mcp_ver: "4.13.0",
    tier: "free",
    tool: "get_sample",
    ...fields,
  };
  const columns = Object.keys(row);
  await db
    .prepare(`INSERT INTO events (${columns}) VALUES (${columns.map(() => "?")})`)
    .bind(...Object.values(row))
    .run();
}

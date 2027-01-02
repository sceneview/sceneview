import type { MockInstance } from "vitest";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { app } from "../src/index.js";
import { brokenD1, makeEnv, startD1, TOKEN } from "./helpers/env.js";

let db: D1Database;
let stop: () => Promise<void>;
let consoleError: MockInstance<typeof console.error>;

beforeAll(async () => {
  ({ db, stop } = await startD1());
}, 60_000);
afterAll(() => stop());
beforeEach(() => {
  consoleError = vi.spyOn(console, "error").mockImplementation(() => {});
});
afterEach(() => {
  consoleError.mockRestore();
});

const REFUSED: [string, Record<string, string>][] = [
  ["no Authorization header", {}],
  ["a wrong token", { Authorization: "Bearer wrong-token" }],
  ["a prefix of the token", { Authorization: `Bearer ${TOKEN.slice(0, -1)}` }],
  ["the token plus a suffix", { Authorization: `Bearer ${TOKEN}x` }],
  ["the token without a scheme", { Authorization: TOKEN }],
  ["the scheme alone", { Authorization: "Bearer " }],
  ["the scheme glued to the token", { Authorization: `Bearer${TOKEN}` }],
  ["another scheme", { Authorization: `Basic ${TOKEN}` }],
  ["a scheme that only starts with bearer", { Authorization: `Bearerx ${TOKEN}` }],
];

const ROUTES = ["stats", "timeseries", "top-clients", "funnel", "weekly", "export"];

describe.each(ROUTES.map((name) => `/v1/${name}`))("GET %s", (route) => {
  // D1 is down here, so a query that ran before the refusal would answer 500.
  async function expectRefused(headers: Record<string, string>, secrets: object, worker = app) {
    const init = { headers: { ...headers, Origin: "https://example.com" } };
    const res = await worker.request(route, init, makeEnv(brokenD1, secrets));
    expect(res.status).toBe(401);
    expect(Object.fromEntries(res.headers)).toEqual({
      "content-type": "application/json",
      "www-authenticate": "Bearer",
    });
    expect(await res.json()).toEqual({ error: "unauthorized" });
  }

  it.each(REFUSED)("refuses %s", async (_what, headers) => {
    await expectRefused(headers, { STATS_TOKEN: TOKEN });
    expect(consoleError).not.toHaveBeenCalled();
  });

  it.each([
    ["the exact scheme", `Bearer ${TOKEN}`],
    ["a lowercase scheme", `bearer ${TOKEN}`],
    ["an uppercase scheme", `BEARER ${TOKEN}`],
    ["several spaces after the scheme", `Bearer   ${TOKEN}`],
  ])("accepts the token with %s, and sends no CORS headers", async (_what, Authorization) => {
    const headers = { Authorization, Origin: "https://example.com" };
    const res = await app.request(route, { headers }, makeEnv(db, { STATS_TOKEN: TOKEN }));
    expect(res.status).toBe(200);
    expect(res.headers.get("access-control-allow-origin")).toBeNull();
  });

  it("does not answer a CORS preflight", async () => {
    const headers = { Origin: "https://example.com", "Access-Control-Request-Method": "GET" };
    const init = { method: "OPTIONS", headers };
    const res = await app.request(route, init, makeEnv(db, { STATS_TOKEN: TOKEN }));
    expect(res.headers.get("access-control-allow-origin")).toBeNull();
    expect(res.headers.get("access-control-allow-headers")).toBeNull();
  });

  it.each([undefined, ""])(
    "answers as for a wrong token when STATS_TOKEN is %j, and logs it once per isolate",
    async (STATS_TOKEN) => {
      // A fresh copy of the module, as a new isolate loads it.
      vi.resetModules();
      const isolate = (await import("../src/index.js")).app;
      const right: [string, Record<string, string>] = ["", { Authorization: `Bearer ${TOKEN}` }];
      for (const [, headers] of [right, ...REFUSED]) {
        await expectRefused(headers, { STATS_TOKEN }, isolate);
      }
      expect(consoleError).toHaveBeenCalledOnce();
      const logged = consoleError.mock.calls[0].join(" ");
      expect(logged).toContain("STATS_TOKEN is not configured");
      expect(logged).not.toContain(TOKEN);
    },
  );
});

it("GET /health is public", async () => {
  const res = await app.request("/health", {}, makeEnv(db));
  expect(res.status).toBe(200);
  expect(res.headers.get("access-control-allow-origin")).toBe("*");
  expect(await res.json()).toEqual({ ok: true, service: "sceneview-telemetry", version: "1.0.0" });
});

it("answers 404 on an unknown route", async () => {
  const res = await app.request("/unknown", {}, makeEnv(db));
  expect(res.status).toBe(404);
  expect(await res.json()).toEqual({ error: "not_found" });
});

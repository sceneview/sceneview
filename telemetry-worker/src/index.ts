import { Hono } from "hono";
import { audienceFilter } from "./audience.js";
import type { Env } from "./env.js";
import { ingest } from "./ingest.js";
import { LANDING_PAGE } from "./landing.js";
import { read } from "./read.js";
import { rollupYesterday } from "./rollup.js";

export const app = new Hono<{ Bindings: Env }>();

app.get("/", (c) => c.html(LANDING_PAGE));
app.get("/health", (c) => {
  c.header("Access-Control-Allow-Origin", "*");
  return c.json({ ok: true, service: "sceneview-telemetry", version: "1.0.0" });
});
app.route("/", ingest);
app.route("/", read);
app.all("*", (c) => c.json({ error: "not_found" }, 404));

export default {
  fetch: app.fetch,
  async scheduled(_event: ScheduledEvent, env: Env, ctx: ExecutionContext) {
    ctx.waitUntil(rollupYesterday(env.DB, audienceFilter(env)));
  },
};

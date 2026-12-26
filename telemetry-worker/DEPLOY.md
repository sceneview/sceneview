# Deploying sceneview-telemetry

Cloudflare Worker that ingests anonymous telemetry events from `sceneview-mcp`.

## Local development

No Cloudflare account or real IDs needed. `wrangler dev` automatically uses local
SQLite for D1 and an in-memory store for KV — the `TODO_REPLACE_*` placeholders in
`wrangler.toml` are ignored in local mode.

### Quick start

```bash
# One-shot: apply migrations + start worker + send test event
bash scripts/dev-setup.sh
```

### Manual steps (if you prefer)

```bash
# 1. Apply migrations to local SQLite
npx wrangler d1 migrations apply sceneview-telemetry --local

# 2. Start the dev server (port 8787)
npx wrangler dev

# 3. Send a test event
curl -X POST http://localhost:8787/v1/events \
  -H "Content-Type: application/json" \
  -d '{"timestamp":"2026-04-12T10:00:00Z","event":"init","client":"test","clientVersion":"1.0","mcpVersion":"4.0.0-rc.1","tier":"free"}'

# 4. Check stats (needs STATS_TOKEN in .dev.vars, see below)
curl -H "Authorization: Bearer dev-token" http://localhost:8787/v1/stats
```

The `[dev]` section in `wrangler.toml` pins the local server to port 8787 over HTTP.
The read routes fail closed, locally too: without `STATS_TOKEN` they refuse every
request with `401`.
For local work, put a throwaway value in `.dev.vars` (gitignored), which `wrangler dev`
loads automatically:

```bash
echo 'STATS_TOKEN=dev-token' > .dev.vars
```

---

## Prerequisites (production)

- Cloudflare account
- `wrangler` CLI authenticated (`wrangler login`)

## Step 1 — Create D1 database

```bash
wrangler d1 create sceneview-telemetry
```

Copy the returned `database_id` into `wrangler.toml` (replace `TODO_REPLACE_AFTER_D1_CREATE`).

## Step 2 — Create KV namespace

```bash
wrangler kv namespace create RL_KV
```

Copy the returned `id` into `wrangler.toml` (replace `TODO_REPLACE_AFTER_KV_CREATE`).

## Step 3 — Run D1 migration

```bash
wrangler d1 migrations apply sceneview-telemetry --remote
```

This creates the `events` table + indexes.

## Step 4 — Deploy

Set `STATS_TOKEN` first (see [Required secret — STATS_TOKEN](#required-secret--stats_token)):
without it the read routes refuse every request with `401`. Ingestion works either way.

```bash
wrangler secret put STATS_TOKEN
wrangler deploy
```

The worker will be live at `sceneview-telemetry.<account>.workers.dev`.

## Step 4b — Enable cron trigger

Edit `wrangler.toml` to uncomment the `[triggers]` section:

```toml
[triggers]
crons = ["0 2 * * *"]
```

Then redeploy:

```bash
wrangler deploy
```

This enables the daily rollup at 02:00 UTC that aggregates events into `daily_rollups` and purges raw events older than 90 days. Without this, raw events accumulate indefinitely.

## Step 5 — Verify

```bash
# Health check
curl https://sceneview-telemetry.mcp-tools-lab.workers.dev/health

# Send a test event
curl -X POST https://sceneview-telemetry.mcp-tools-lab.workers.dev/v1/events \
  -H "Content-Type: application/json" \
  -d '{"timestamp":"2026-04-12T10:00:00Z","event":"init","client":"test","clientVersion":"1.0","mcpVersion":"4.0.0-rc.1","tier":"free"}'

# Check stats
curl -H "Authorization: Bearer $STATS_TOKEN" \
  https://sceneview-telemetry.mcp-tools-lab.workers.dev/v1/stats
```

## Updating a live worker

Always in this order. The worker writes the new columns as soon as it is deployed: without
the migration every insert fails, the client still gets `202`, and the events are lost.

```bash
cd telemetry-worker && npm ci

# 1. What is pending. For the first weekly report: 0004_answers.sql, alone.
npx wrangler d1 migrations list sceneview-telemetry --remote

# 2. Migrate. The worker in production keeps working: it names the columns it writes.
npx wrangler d1 migrations apply sceneview-telemetry --remote

# 3. Your own machines, once (see "Optional secret" below)

# 4. Deploy
npx wrangler deploy

# 5. Check that events are stored: the reply must be {"ok":true}, without "stored":false
curl -X POST https://sceneview-telemetry.mcp-tools-lab.workers.dev/v1/events \
  -H "Content-Type: application/json" \
  -d '{"timestamp":"2026-12-26T10:00:00Z","event":"tool","client":"claude-desktop","clientVersion":"0.11.0","mcpVersion":"check","tier":"free","tool":"get_setup","outcome":"found","answerSize":8000}'

# 6. Read the last complete week
curl -H "Authorization: Bearer $STATS_TOKEN" \
  https://sceneview-telemetry.mcp-tools-lab.workers.dev/v1/weekly
```

The event of step 5 introduces itself as our own test suite, so it stays out of the counts.

Deploy the worker before publishing the `sceneview-mcp` version that sends new fields. The
other way round loses nothing but the new fields: an older worker ignores them.

To go back, run `npx wrangler rollback`. The migration can stay: the columns are nullable.

## Required secret — STATS_TOKEN

Every read route — `/v1/stats`, `/v1/timeseries`, `/v1/top-clients`, `/v1/funnel`,
`/v1/weekly` and `/v1/export` — requires a bearer token:

```bash
wrangler secret put STATS_TOKEN
```

Requests must include the header:

```
Authorization: Bearer <your-token>
```

- Missing or wrong token → `401 {"error":"unauthorized"}` with `WWW-Authenticate: Bearer`.
  The token is compared in constant time. The scheme name is case-insensitive
  (`bearer <token>` works too).
- `STATS_TOKEN` not configured → the same `401` for every request, with or without a
  token. The read routes fail closed, and a caller cannot tell a missing secret from a
  wrong token. The worker logs `STATS_TOKEN is not configured` once per isolate, not
  once per request, so callers cannot flood the logs (`wrangler tail` shows it).

The read routes send no CORS headers, so a web page on another origin cannot read them
from a visitor's browser. Only the ingestion routes (`/v1/events`, `/v1/batch`) and
`/health` answer with `Access-Control-Allow-Origin: *`. Ingestion never needs the token.

## Optional secret — OWN_INSTALL_IDS

The maintainers use the server every day, which hides what everyone else does. List the
install IDs of their machines, separated by commas:

```bash
# On each machine; copies the ID without printing it
node -p 'JSON.parse(require("fs").readFileSync(require("os").homedir() + "/.config/sceneview-mcp/install.json")).installId' | pbcopy

npx wrangler secret put OWN_INSTALL_IDS
```

Their events are still stored. The read routes and the daily rollups leave them out, as
they do for the events of our own test suite: until `sceneview-mcp` 4.12 it sent four at each
run, as `claude-desktop` `0.11.0` with a new install ID. Pass `?include_own=1` to a read
route to count both. Rollups written before this secret still hold them, because a rollup has
no install ID to filter on.

## Endpoints

| Method | Path | Description |
|--------|------|-------------|
| GET | `/health` | Health check |
| POST | `/v1/events` | Single event ingestion |
| POST | `/v1/batch` | Batch ingestion (up to 50 events) |
| GET | `/v1/stats` | Aggregated stats (bearer token) |
| GET | `/v1/timeseries` | Daily series (bearer token) |
| GET | `/v1/top-clients` | Most active clients (bearer token) |
| GET | `/v1/funnel` | Usage funnel (bearer token) |
| GET | `/v1/weekly` | One week in one answer (bearer token) — see below |
| GET | `/v1/export` | Event CSV without `install_id` (bearer token) — see below |

### `/v1/weekly`

`GET /v1/weekly` gives the last complete week, Monday to Monday in UTC. `?week=2026-12-16`
gives the week of that day, as far back as raw events go (90 days). It holds:

- `totals` and `week_before`: installs seen, installs that called a tool, sessions, calls;
- `answers`: how many calls were `found`, `partial` (some of the names asked for),
  `not_found` or `error`, and the size of the answers: half are at most `typical`, none is
  above `largest`. `not_reported` counts servers released before these fields;
- `tools`: the same for each tool, most called first. Start with those where `not_found` is
  high, then those whose `largest` is 32000 or more;
- `clients`: the same totals for each MCP client.

Sizes are steps, never the exact length of an answer.

### `/v1/export`

`GET /v1/export?days=7&event_type=tool` returns up to 10,000 events from the last 1–30 days
(default 7) as CSV, with the columns
`timestamp,event,client,client_ver,mcp_ver,tier,tool,bot_likelihood`.

`client`, `tool` and the version strings come from the public ingestion routes. A field
that starts with `=`, `+`, `-`, `@`, a tab or a carriage return is written with a leading
apostrophe (`'=1+1`), so a spreadsheet shows it as text instead of running it as a
formula. Strip the apostrophe if you load the CSV into something other than a spreadsheet.

The export does not include `install_id`, raw or hashed. Its rows are close to unique
(millisecond timestamp, client, versions, tool), so two exports with overlapping windows
share rows: a per-install value in them, even a hash salted per export, could be chained
from one file to the next. Counts of distinct installs come from the aggregate routes,
which compute them inside the worker: `unique_installs` in `/v1/stats` and
`/v1/top-clients`, and the stages of `/v1/funnel`.

## Rate limits

30 requests/minute per IP (hashed, never stored raw). KV-backed sliding window.

## After deployment

The `TELEMETRY_ENDPOINT` in `mcp/src/telemetry.ts` is already set to `https://sceneview-telemetry.mcp-tools-lab.workers.dev/v1/events`.

## Dashboards

No dashboard ships in this repository. A dashboard, a Grafana JSON datasource or any
other client of the read routes must:

1. send `Authorization: Bearer <STATS_TOKEN>` on every request;
2. fetch server-side, or through a same-origin proxy. The read routes send no CORS
   headers, so a page opened from `file://` or from another origin cannot call them from
   the browser.

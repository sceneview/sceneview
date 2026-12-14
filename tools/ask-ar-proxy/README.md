# Ask in AR proxy

A small native-app-only Cloudflare Worker. The phone never receives a model key.
This directory is deployment-ready source. Nothing is deployed by installing or
testing it: deploying it, and holding its model key, is the deployer's job.

## Deploy

Use Node.js 22.13 or newer. The Worker uses the existing per-IP rate limiter and
one D1 database. Workers Free includes D1. Exhausting its free allowance closes
the live path until service resumes. [D1 pricing](https://developers.cloudflare.com/d1/platform/pricing/)

In this directory, install and verify the package locally:

```sh
npm ci
npm test -- --maxWorkers=2
npm run typecheck
```

For the first deployment, create the budget database in the owner's account:

```sh
npx wrangler login
npx wrangler d1 create ask-ar-budget
```

The production database already exists and its ID is committed in `wrangler.toml`.
Only a new account needs `d1 create` and a new ID there. Apply the migration to
that database, then deploy the Worker and set its model key at the secret prompt.
A `wrangler rollback` to a version older than this budget removes the ceiling:

```sh
npx wrangler d1 migrations apply ASK_BUDGET --remote
npx wrangler deploy
npx wrangler secret put ANTHROPIC_API_KEY
```

Keep the same database for every production route, version and redeployment.
The migration seeds the single counter once. To change limits at any time,
update the existing row (the numbers below are the defaults):

```sh
npx wrangler d1 execute ASK_BUDGET --remote --command "UPDATE ask_budget SET day_limit = 50, month_limit = 500 WHERE id = 1"
```

Both limits are nonnegative integers. Zero pauses paid calls. A limit change
preserves usage already charged to the period. When replacing an older,
unmetered proxy, allow for earlier spending when setting the remaining allowance.
Keep the database and counters intact during the accounting period, including
during rollbacks. Replacing the database or restoring an earlier counter gives
the proxy a new allowance. Keep the key only in the Worker's secrets.

Wrangler prints an origin like `https://ask-ar-proxy.<your-subdomain>.workers.dev`.
Give that **origin** to the demo build (no `/ask` suffix and no key): a debug
build takes it at launch with `--es ask_proxy <origin>`, and a release build
from the opt-in `samples/android-demo/ask-ar-live.init.gradle`. Without it, the
demo answers from its scripted, on-device answers.

## Wire protocol

```http
POST /ask
Content-Type: application/json
X-Ask-Client: sceneview-ask-ar-v1

{"question":"How far is that wall?","context":{"distanceAheadMeters":2.4}}
```

Successful requests return `text/event-stream; charset=utf-8`. Every SSE event
is one JSON object followed by a blank line. JSON escaping keeps embedded
newlines and quotes inside text deltas valid:

```text
data: {"t":"About *2.5"}

data: {"t":" metres*. Mind the wall!"}

data: {"done":true,"doodle":"circle","emphasis":"2.5 metres"}

```

The official `@anthropic-ai/sdk` client calls `client.messages.stream()` with
`claude-haiku-5-5`, `max_tokens: 200`, `output_config: {effort: "low"}`, and
`thinking: {type: "disabled"}`. Only text deltas are forwarded. The final message
must have `stop_reason: "end_turn"`; refusal, truncation and empty answers emit
`data: {"error":"..."}` instead of `done`. Transport and SDK errors are generic.
Validation errors use the same error-event shape with an appropriate HTTP status.
Cancellation aborts the SDK stream. When either global cap is reached, the response
is HTTP 200 with `Content-Type: text/event-stream; charset=utf-8` and exactly one
terminal event followed by a blank line:

```text
data: {"error":"Live question limit reached. Please try again later.","code":"budget_exhausted"}

```

A counter failure uses the same framing with `Live question budget unavailable.` and
`"code":"budget_unavailable"`. `code` is the stable field clients branch on; `error` is
human text and may change. Android's `ProxyStreamingAnswerProvider` reads SSE bodies on
2xx only, and `AskSseParser` turns the event into `AnswerChunk.Failed(reason, code)`. On
either budget code, Ask in AR says that live answers are used up for today and plays the
offline answer below the notice. Older app builds ignore `code` and fall back silently.
The separate per-IP throttle returns HTTP 429, which Android handles as a generic HTTP
failure.

The prompt asks for ASCII, at most 14 words, 1–2 short sentences, a neutral
tone and no formatting beyond optional `*emphasis*`. This is prompt guidance,
not a post-generation rewrite: raw deltas arrive immediately. Facts are in a delimited `<room_facts>` JSON block, explicitly data rather than
instructions. Numbers must come from those facts, with unit conversion/rounding
only (cm below 1 m, otherwise m to one decimal). Missing measurements prompt a
request for the needed information. An image can support visible descriptions;
people must never be identified. The answer follows the question's language,
regardless of locale. These are model instructions, not a numeric output validator.

Doodles are deterministic, chosen from the final text: any number wins `circle`;
otherwise a recommendation keyword (`try`, `take`, `choose`, `use`, `recommend`,
`should`, `go for`, `pick`) selects `underline`; otherwise `arrow`. Emphasis is
the first asterisk-delimited phrase, else the first number with optional units,
else the full reply. Asterisks stay in streamed text and are hidden by Android.
No trailing tag needs buffering. The protocol also accepts `none` on Android.

## Real context and privacy

`context` is optional. Accepted fields (omitted facts remain unknown):

```json
{
  "distanceAheadMeters": 2.4,
  "surface": {"kind": "wall", "widthMeters": 2.1, "heightMeters": 1.3},
  "cameraHeightMeters": 1.6,
  "localTime": "2026-11-25T14:30:00+01:00",
  "locale": "fr-FR",
  "image": {"mediaType": "image/jpeg", "data": "<base64 JPEG>"}
}
```

Surface kinds are `wall`, `floor`, `table`, `ceiling`, `other`. Extents describe
only the detected plane, not the full wall or room. Android scales the frame to
at most 768 px on the long side and encodes JPEG at quality 70. The Worker
independently checks the media type, base64 size and syntax, then reads the decoded JPEG markers through the
end of the final scan. It accepts a single sequential or progressive DCT frame
of 1–768 pixels per side and rejects extra frames, trailing data and height
overrides. The provider still decodes the compressed pixels.

Only when live mode is on, each question sends its text, available AR measurements,
phone local time/offset and locale, and **one camera frame per question** if ARCore
makes it available. There is no continuous video upload. Scripted mode sends
nothing. The Worker sends the frame and facts to Anthropic to answer that question.
No device GPS permission or GPS fix is used. Cloudflare supplies approximate IP
location, city and country. Coordinates are never added to the model facts.

Weather-related/outdoor keywords in English or French trigger an Open-Meteo current
conditions lookup. Both coordinates are rounded to one decimal before the request
and Cache API key; the normalized result is cached for 10 minutes. Open-Meteo sees
only those rounded coordinates, never the question or image. The entire lookup has
an 800 ms deadline; missing location, errors or timeouts silently omit weather.
Unrelated questions do not read the weather cache or contact Open-Meteo. Conditions
are approximate, outdoors and current; they cannot establish indoor temperature
or predict later rain. Code descriptions follow [Open-Meteo's WMO table](https://open-meteo.com/en/docs).

The Worker never logs questions, frames, coordinates or upstream error bodies.
The weather cache holds normalized conditions under a key containing the rounded
coordinates. The per-IP limiter receives the IP. D1 stores a singleton ID, the
last reservation's UTC date, two aggregate counts and their limits. It receives
no IP, question, image or location. Questions and images are sent to the
model only after reservation and are never saved by the Worker. Cloudflare and
the upstream providers apply their own data handling policies.

## Abuse limits and cost

- `X-Ask-Client` is a public static filter, **not authentication**. Change
  `ASK_CLIENT_TAG` and `AskArLiveConfig.CLIENT_TAG` together if needed.
- Cloudflare's Workers Rate Limiting binding allows about 10 requests per IP per
  60 seconds, keyed by Cloudflare's `CF-Connecting-IP`, not forwarded client data.
  This is approximate and local to each Cloudflare location, not a global spend cap.
  `namespace_id = "735501"` must be unused by other rate limiters in the account;
  choose another integer before deployment if it is already assigned.
- Missing IP or unavailable limiter fails closed. Questions are nonempty and at
  most 200 UTF-16 code units (matching Android); actual JSON bodies are capped at
  512 KB (524,288 bytes), even without `Content-Length`. Optional JPEG base64 is
  capped separately at 400 KB (409,600 ASCII characters).
- CORS is off: no access-control headers, no OPTIONS handler, and requests carrying
  `Origin` are rejected. Non-browser clients can still imitate the public tag.
- The model receives up to 4,096 UTF-8 bytes of text in total (system prompt,
  delimiters, question and serialized facts), one optional JPEG up to 307,200
  decoded bytes and 768 × 768 pixels, and a ceiling of 200 output tokens.
- **50 paid attempts per UTC day and 500 per UTC calendar month** are shared by
  all callers and Cloudflare locations using this database. One conditional
  SQLite update at the D1 primary rolls the periods and increments both counts
  before the SDK runs. Concurrent requests compete for the same row. A missing
  binding, missing or invalid row, or failed write prevents the model call.
  Unused periods need no scheduled reset. [D1 concurrency](https://developers.cloudflare.com/d1/reference/faq/)
- The reservation buys one outbound attempt on its UTC date. The transport
  rejects reuse, midnight rollover and redirects. SDK retries are disabled.
  Failures, timeouts and cancellations after reservation consume the slot.

### Pricing the ceiling

The repository gives no price for `claude-haiku-5-5`. Let `I` be an upper
bound on billable input tokens for the bounded text **plus** one maximum-size
image and provider message overhead. The model's published maximum input
tokens per request is a conservative value if a tighter documented vision
bound is unavailable. Image bytes and pixels are not token counts.

At rates `P_in` and `P_out` in USD per million tokens, the provider cost is at
most `C = (I × P_in + 200 × P_out) / 1,000,000` dollars per attempt. Use the
highest applicable rates and add any fixed per-call charge to `C`. This assumes
token billing for a single Messages request, with no tools or other paid
features. **Daily ≤ 50 × C USD and monthly ≤ 500 × C USD.** For example, if the
owner verifies a worst case of $0.01 per attempt, those bounds are **$0.50/day
and $5/month**. The example is conditional. These limits cover model calls
dispatched by this proxy. Separate key usage and Cloudflare plan charges have
their own billing.

## Smoke test after deployment

```sh
curl --no-buffer 'https://ask-ar-proxy.<your-subdomain>.workers.dev/ask' \
  -H 'Content-Type: application/json' \
  -H 'X-Ask-Client: sceneview-ask-ar-v1' \
  --data '{"question":"How far is that wall?","context":{"distanceAheadMeters":2.4}}'
```

Expect multiple text events before one terminal `done` (or an `error`). Tests mock
the SDK and do not spend API credits or demonstrate real account/model access.

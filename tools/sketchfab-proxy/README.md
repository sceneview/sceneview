# Sketchfab proxy

Cloudflare Worker for the Android and iOS demo apps. The personal Sketchfab
token stays in the Worker secret store. Apps send no Authorization header and
download model files directly from Sketchfab's temporary signed CDN URLs.

## Migration and deployment — Thomas

Run these steps in order. No deployment, secret upload or live Sketchfab call
was performed while implementing this change.

1. **Copy the current Sketchfab API token** from Settings → Password & API.
   **Do not reset it.** The account has a single token, with no regenerate
   button; Sketchfab resets it through the password reset flow, which revokes
   the old one at once and breaks Explore in the published apps. The
   token is moved first and rotated last (step 6). Keep it private: never put
   it in GitHub, an app build, a shell command argument or this repository.

2. **Store the token once in the account's Secrets Store** under the name
   `SKETCHFAB_API_KEY` (scope `workers`). `wrangler.toml` binds it, so no
   `wrangler secret put` is needed. Enter the value at the private prompt; never
   append it to the command:

   ```sh
   wrangler secrets-store secret create b77ba5071cc143088f768589cba1999a \
     --name SKETCHFAB_API_KEY --scopes workers --remote
   ```

3. **Deploy the Worker** from this directory with an authenticated Wrangler CLI
   (`wrangler login` first if needed). No custom route or domain is needed:

   ```sh
   cd tools/sketchfab-proxy
   wrangler deploy
   ```

   Wrangler prints `https://sketchfab-proxy.mcp-tools-lab.workers.dev`.
   If the secret is missing, allowed requests return 503. `wrangler.toml` has
   the same native `ratelimits` binding pattern as `tools/ask-ar-proxy`, with a
   separate namespace and a limit of 60 requests per IP per 60 seconds.
   JavaScript uses only Worker APIs, so no npm dependencies are needed.

4. **Verify the proxy without a client token**. Substitute the origin printed
   by Wrangler; no Authorization header should be supplied:

   ```sh
   curl --fail-with-body --get \
     'https://sketchfab-proxy.mcp-tools-lab.workers.dev/v3/search' \
     --data-urlencode 'type=models' --data-urlencode 'q=chair' \
     --data-urlencode 'downloadable=true' --data-urlencode 'count=1'
   ```

   Expect HTTP 200 and JSON with a `results` array. Both apps already point at
   `https://sketchfab-proxy.mcp-tools-lab.workers.dev/v3/` (the account's workers.dev
   subdomain, shared with `arcamera-api` and `sceneview-telemetry`) in
   `SketchfabConfig.kt` and `SketchfabConfig.swift`; if the worker is deployed under
   another name, change both constants. Both files carry a TODO for a later
   `https://sketchfab.sceneview.dev/v3/` custom domain.

5. **Publish the Android and iOS apps** with that verified proxy URL, after PR
   CI and app tests pass. No Sketchfab secret is passed to either build. Confirm
   Explore, curated feeds, a model detail and a signed model download on the
   updated apps. iOS is end of life, so use the explicitly requested final
   maintenance release rather than restoring automatic iOS publishing.

6. **Rotate the token** once both updated apps are live. Reset the Sketchfab
   password, which resets the API token
   ([help center](https://help.sketchfab.com/en/articles/16152189-finding-your-api-token))
   and revokes the copy older builds carry; if the token does not change, ask
   Sketchfab support to revoke it. then store the new
   value under the same Secrets Store name and redeploy (steps 2 to 4). Older
   installed versions then lose Explore search, feeds and new model
   resolutions until users update; models already downloaded stay usable.

7. **Delete the GitHub Actions secret `SKETCHFAB_API_KEY`**. The store, APK,
   internal deployment and device-QA workflows no longer use it. Remove any
   obsolete local app-build settings too; never copy them into the Worker code.

## Allowed protocol

Only GET requests below are forwarded, always to `https://api.sketchfab.com`:

| Route | Allowed parameters |
| --- | --- |
| `/v3/search` | Required `type=models`, `q` (0–200 characters), `downloadable=true\|false`, `count=1..24`; optional `categories` |
| `/v3/models` | Required `type=models`, `downloadable=true`, `count=1..24`, `sort_by`; optional `staffpicked=true`, `animated=true\|false`, `categories` |
| `/v3/models/{uid}` | None |
| `/v3/models/{uid}/download` | None |

`uid` is exactly 32 lowercase hexadecimal characters. Categories are at most
10 comma-separated lowercase alphanumeric/hyphen slugs (256 characters total).
The only sort values are `-likeCount`, `-staffPickedAt`, `-viewCount` and
`-publishedAt`: featured, staff picks, popular and recently added respectively.

All other routes, parameters, duplicate parameters, invalid values and methods
return **404**. In particular there is no user/account API, write API, arbitrary
upstream URL, pagination cursor, collections, likes or binary-file proxy. Native
clients do not send Origin; browser requests return 404 and no CORS is enabled.
The URL is public and the limiter is an abuse throttle, not user authentication.

## Upstream handling, caching and privacy

The Worker creates its own `Authorization: Token …`, identifying `User-Agent:
SceneViewDemo/1.0 (SketchfabProxy; +https://sceneview.dev)`, `Accept:
application/json` and `Accept-Charset: utf-8`. The UA and Accept preserve the
Sketchfab WAF behavior documented in the Android client. No incoming auth,
cookies or user-agent is forwarded. Redirects are refused, so the token cannot
follow a redirect to another host. Each upstream call has a 15-second timeout.

Successful metadata responses use the Cache API for **60 seconds**. The per-IP
limiter is checked before cache reads. Download-resolution responses use
`Cache-Control: no-store`; their JSON format (`glb`, `gltf`, `usdz` with `url`,
`size`, `expires`) is preserved for both clients. No large model file is fetched
by the Worker. Only JSON objects up to 2 MiB are accepted. Upstream headers and
error bodies are discarded; JSON that echoes the token is rejected before
returning or caching it. WAF challenges become a generic 503, and upstream
401/403, 404, 408, 429 and 5xx statuses remain distinguishable by clients.

Missing secret/limiter failures return 503; missing Cloudflare client IP returns
403; per-IP throttling returns 429 with `Retry-After: 60`. The Worker has no
request/IP logging, storage or analytics code. Worker observability is disabled
in configuration. `CF-Connecting-IP` is used only as the native limiter key.

## Offline validation

```sh
node --test
```

No install, credentials, deployment or live network is needed. Tests inject
Sketchfab responses, the Cache API and the per-IP limiter. CI runs the same
command. Android's MockWebServer cancellation/retry/download tests and iOS's
URLProtocol tests simulate the public proxy and assert no client Authorization
header. The Android PR CI runs the JVM suites, and `ios-unit-tests.yml` runs the iOS
demo's `SceneViewDemoTests`, Sketchfab classes included, on PRs that touch
`samples/ios-demo/`.

The legacy device-QA scripts outside this directory may still mark their
key-gated Sketchfab sub-leg as skipped without the removed GitHub secret. The
new Worker tests and app unit tests provide the offline regression coverage;
that harness needs a separate proxy-aware migration if it is used for live QA.

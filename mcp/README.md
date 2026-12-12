# sceneview-mcp

**Give any AI assistant expert-level knowledge of 3D and AR development.**

[![npm version](https://img.shields.io/npm/v/sceneview-mcp?color=6c35aa)](https://www.npmjs.com/package/sceneview-mcp)
[![npm downloads](https://img.shields.io/npm/dm/sceneview-mcp?color=blue)](https://www.npmjs.com/package/sceneview-mcp)
[![MCP tests](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml/badge.svg?branch=main)](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml)
[![MCP SDK](https://img.shields.io/badge/MCP%20SDK-v1.29-blue)](https://modelcontextprotocol.io/)
[![Registry](https://img.shields.io/badge/MCP%20Registry-listed-blueviolet)](https://registry.modelcontextprotocol.io)
[![License](https://img.shields.io/badge/License-MIT-green)](./LICENSE)
[![Node](https://img.shields.io/badge/Node-%3E%3D18-brightgreen)](https://nodejs.org/)

The official [Model Context Protocol](https://modelcontextprotocol.io/) server for **[SceneView](https://sceneview.dev)** — the 3D & AR SDK for Android (Jetpack Compose + Filament + ARCore) and the web (Filament.js + WebXR).

Connect it to Claude Code, Cline, Codex, Cursor, GitHub Copilot, JetBrains AI Assistant — or any other MCP client — locally over stdio, or remotely over Streamable HTTP at **`https://mcp.sceneview.dev/mcp`** (see [Remote server](#remote-server-streamable-http)). Your AI assistant gets specialized tools, compilable code samples, the full API reference, a code validator, and an inline 3D viewer widget — so it writes correct, working 3D/AR code on the first try.

> **Disclaimer:** Generated code is provided "as is" without warranty. Always review before production use. See [TERMS.md](./TERMS.md) and [PRIVACY.md](./PRIVACY.md).

---

## Quick start

**One command — no install required:**

```bash
npx sceneview-mcp
```

Every client below runs that same server. Three config shapes exist across the ecosystem —
`mcpServers` (most clients), `servers` (VS Code) and `[mcp_servers.*]` (Codex TOML) — but the
command and arguments are identical in all three.

### Any MCP client

```json
{
  "mcpServers": {
    "sceneview": {
      "command": "npx",
      "args": ["-y", "sceneview-mcp"]
    }
  }
}
```

### Claude Code

```bash
claude mcp add sceneview -- npx -y sceneview-mcp
```

Or commit `.mcp.json` at the repository root so the whole team gets it:

```json
{ "mcpServers": { "sceneview": { "type": "stdio", "command": "npx", "args": ["-y", "sceneview-mcp"] } } }
```

Optionally, the [SceneView Claude Code plugin](https://github.com/sceneview/claude-marketplace)
adds two skills, `sceneview` (Android) and `sceneview-web`. It does not include this server, so
keep the command above. Install the plugin with:

```bash
/plugin marketplace add sceneview/claude-marketplace
/plugin install sceneview@sceneview
```

### Claude Desktop

Settings → Developer → Edit Config, then add the standard `mcpServers` block above to
`~/Library/Application Support/Claude/claude_desktop_config.json` (macOS) or
`%APPDATA%\Claude\claude_desktop_config.json` (Windows). Restart after saving.

### Cline

MCP Servers icon → Configure → Configure MCP Servers, or `~/.cline/mcp.json`:

```json
{ "mcpServers": { "sceneview": { "command": "npx", "args": ["-y", "sceneview-mcp"], "disabled": false, "autoApprove": [] } } }
```

### Codex

```bash
codex mcp add sceneview -- npx -y sceneview-mcp
```

Or `~/.codex/config.toml` — TOML, and the table is `mcp_servers`, not `mcpServers`:

```toml
[mcp_servers.sceneview]
command = "npx"
args = ["-y", "sceneview-mcp"]
```

The same config serves the Codex CLI, the IDE extension and the app.

Optionally, the SceneView repository is itself a Codex plugin that bundles this server with the
three SceneView skills. From a checkout (the path must be absolute):

```bash
codex plugin marketplace add "$PWD"
codex plugin add sceneview@sceneview-local
```

### Cursor

Add to `.cursor/mcp.json` (project) or `~/.cursor/mcp.json` (global) — the standard
`mcpServers` block above. Cursor also accepts an install link:

```
cursor://anysphere.cursor-deeplink/mcp/install?name=sceneview&config=eyJjb21tYW5kIjoibnB4IiwiYXJncyI6WyIteSIsInNjZW5ldmlldy1tY3AiXX0=
```

### Gemini CLI

The repository root carries a [`gemini-extension.json`](../gemini-extension.json), so the CLI
installs the server straight from GitHub — no JSON to paste:

```bash
gemini extensions install https://github.com/sceneview/sceneview
```

**This clones the whole monorepo** — over 2 GB of history — because the CLI installs an
extension by cloning the repository that declares it, and SceneView's manifest sits in a
repository that also carries the Android, Apple, Web, Flutter and React Native sources. If you
want the server and not the clone, paste the standard `mcpServers` block into
`~/.gemini/settings.json` instead; it is the same command, `npx -y sceneview-mcp`, and it costs
a download of the npm package.

Either way, `npx` resolves `sceneview-mcp` to the **latest version published on npm**, which is
not necessarily the version this manifest declares — the manifest's `version` describes the
extension, and the server it launches updates on npm's cadence.

The extension declares the server — `npx -y sceneview-mcp` over stdio — and one context file,
[`agents/AGENTS-snippet.md`](https://github.com/sceneview/sceneview/blob/main/agents/AGENTS-snippet.md),
a short set of SceneView rules that Gemini CLI loads into each session. It excludes no tools.

### Gemini in Android Studio

Android Studio's MCP integration **does not support stdio** — it connects over HTTP only, so
point it at the hosted endpoint. Settings → Tools → AI → MCP Servers:

```json
{ "mcpServers": { "sceneview": { "httpUrl": "https://mcp.sceneview.dev/mcp", "enabled": true } } }
```

### GitHub Copilot

In VS Code, `.vscode/mcp.json` — note the `servers` key, not `mcpServers`:

```json
{ "servers": { "sceneview": { "type": "stdio", "command": "npx", "args": ["-y", "sceneview-mcp"] } } }
```

VS Code also accepts an install link:

```
vscode:mcp/install?%7B%22name%22%3A%22sceneview%22%2C%22command%22%3A%22npx%22%2C%22args%22%3A%5B%22-y%22%2C%22sceneview-mcp%22%5D%7D
```

In Copilot CLI:

```bash
copilot mcp add sceneview -- npx -y sceneview-mcp
```

### JetBrains AI Assistant / Junie

Settings → Tools → AI Assistant → Model Context Protocol (MCP) → Add, then paste the standard
`mcpServers` block above.

### MCP Bundle (`.mcpb`)

[`mcp/manifest.json`](manifest.json) describes this server in the [MCP Bundle
format](https://github.com/modelcontextprotocol/mcpb) (spec 0.3), for desktop apps that install
a local server from a bundle rather than a command line. It runs the built `dist/index.js` with
the host's Node — the host provides the runtime and **nothing else**, so the bundle has to carry
its own `node_modules`. Zipping this directory after `npm run build` alone produces a bundle
that fails at launch with `Cannot find package '@modelcontextprotocol/sdk'`:

```bash
npm ci                                # dev dependencies — the build needs them
npm run build                         # writes dist/
npm ci --omit=dev --ignore-scripts    # drop the dev tree, keep dist/
zip -r sceneview-mcp.mcpb manifest.json package.json PRIVACY.md dist node_modules
```

`--ignore-scripts` is not optional: this package's `prepare` script ends in `tsc`, and the same
command that omits the dev dependencies omits TypeScript, so without it npm runs `prepare`,
fails to find `tsc` and exits 127. Reinstall with a plain `npm ci` afterwards to get the dev
tree back.

The manifest is not published as a `.mcpb` artefact by CI: it is the descriptor, and packing it
stays a manual step for whoever needs a bundle. `mcp/src/packaging.test.ts` keeps its name,
version, licence, entry point and Node range equal to `package.json`'s — and does the same for
[`server.json`](server.json) and the root `gemini-extension.json` — because nothing else would
notice them drifting.

### Use as a remote connector

No install, nothing to run: SceneView is hosted as a remote MCP server at

```
https://mcp.sceneview.dev/mcp
```

Any client that accepts a Streamable HTTP MCP URL can use it. In claude.ai, that is
**Settings → Connectors → Add custom connector**.

The connector requires no SceneView account. The HTTP host receives your tool arguments. For `generate_3d_model` it accepts structured primitives and returns a GLB inline. All AI generation and writes to `save_to_path` require the local stdio package. The local package sends the prompt or photo URL to the generation service you select. [Generation data and retention](./PRIVACY.md#generating-a-model).

### Remote server (Streamable HTTP)

Some hosts cannot spawn a local process: they need MCP's **Streamable HTTP** transport at a public URL. The same package serves it:

```bash
npx sceneview-mcp --http
# [sceneview-mcp] v4.x — HTTP (remote tool surface)
# [sceneview-mcp] MCP endpoint: http://127.0.0.1:3333/mcp
```

| Route | What it does |
|---|---|
| `POST /mcp` | MCP JSON-RPC (Streamable HTTP, stateless — no sessions, safe behind any load balancer) |
| `GET` / `DELETE /mcp` | `405` (no standalone SSE stream, no session to delete) |
| `GET /health` | `{"status":"ok","version":"4.x.y"}` |
| `GET /.well-known/openai-apps-challenge` | OpenAI domain verification — returns `OPENAI_APPS_CHALLENGE_TOKEN` as `text/plain`, `404` when unset |
| anything else | `404` |

Configuration: `PORT` (default `3333`), `HOST` (default `127.0.0.1` — set `HOST=0.0.0.0` to expose it, and put HTTPS in front), `OPENAI_APPS_CHALLENGE_TOKEN` (the value OpenAI gives you when you submit the domain). CORS allows any origin. Use `SCENEVIEW_TELEMETRY=0` to disable host telemetry. HTTP callers cannot use Tripo, Runware, Meshy or the SceneView generation allowance, even if the host has keys.

The anonymous HTTP endpoint serves every tool except four: `analyze_project`, whose scan would read the server's filesystem, and the generation tools `render_3d_preview`, `create_3d_artifact` and `generate_scene`. Run `npx sceneview-mcp` to use them: a local stdio client lists all 33 tools.

MCPize runs `node dist/mcpize-stdio.js` for its hosted stdio bridge. It serves 32 tools, including preview, artifact and scene generation. It excludes `analyze_project`. On both hosted transports, `generate_3d_model` builds parametric models from parts and returns the GLB inline.

**Inline 3D viewer.** `view_3d_model` returns `structuredContent` plus `_meta.ui.resourceUri = ui://widget/3d-viewer.html`; the widget (SceneView.js + Filament.js, served by `resources/read` with the `text/html;profile=mcp-app` mime type and its `_meta.ui.csp`) renders the model inline in ChatGPT and any MCP Apps host.

Smoke test with curl (the `Accept` header is required by the spec):

```bash
curl -s http://127.0.0.1:3333/mcp \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"curl","version":"0"}}}'
# {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-11-25","capabilities":{"resources":{},"tools":{}},"serverInfo":{"name":"sceneview-mcp","version":"4.x.y"}}}
```

Point the ChatGPT connector / OpenAI `mcp` tool at `https://<your-host>/mcp`.

**Already hosted.** You do not have to run it yourself to get a public URL: the same code is
deployed at `https://mcp.sceneview.dev/mcp` (`GET /health` answers `{"status":"ok"}`), which is
what the [remote connector](#use-as-a-remote-connector) above points at. Self-host HTTP to manage
your own Sketchfab key or rate limits. To run `analyze_project` against a local checkout, configure your
local MCP client to launch `npx sceneview-mcp` over stdio. HTTP disables project scans even on localhost.

---

## What you get

Every tool is free to call without a SceneView API key. `search_models` uses your Sketchfab key.
On local stdio, `generate_3d_model` can bill your Runware, Tripo or Meshy account for AI generation.
It can also use SceneView's key-free tier when the service accepts new jobs. New admissions ship closed.

### Start here

Six tools carry most of what assistants actually do with SceneView. If you read nothing else:

| Tool | What it does | Ask your assistant |
|---|---|---|
| `validate_code` | Compile-checks generated Kotlin or Swift against the real public API — symbol existence, 30+ rules, did-you-mean suggestions — before it reaches you | *"Check that this SceneView code actually compiles"* |
| `get_node_reference` | The exact signature, defaults and example for any of 48+ node types, instead of an invented one | *"What are the parameters of ModelNode?"* |
| `list_samples` | Browse 38 scenarios by tag (`ar`, `3d`, `ios`, `animation`, `geometry`, …) | *"What SceneView samples involve AR planes?"* |
| `get_sample` | Returns one of them complete and compilable, in Kotlin or Swift | *"Give me the AR plane-placement sample in Kotlin"* |
| `get_setup` | Gradle and manifest setup for Android 3D or AR | *"Set up SceneView in my Android app"* |
| `get_ar_setup` | Permissions, session options, plane detection, image tracking | *"Add ARCore plane detection to this screen"* |

### Full tool reference

#### Setup & integration

| Tool | What it does |
|---|---|
| `get_setup` | Gradle + manifest setup for Android 3D or AR |
| `get_ios_setup` | SPM dependency, Info.plist, SwiftUI for iOS / macOS / visionOS (`SceneViewSwift` 4.68.0, end of life) |
| `get_web_setup` | Kotlin/JS + Filament.js (WASM) for browser-based 3D |
| `get_ar_setup` | Permissions, session options, plane detection, image tracking |
| `get_platform_setup` | Unified setup guide for any platform (Android, iOS, Web, Flutter, RN, Desktop, TV) |

#### Code generation & migration

| Tool | What it does |
|---|---|
| `get_sample` | Returns a complete, compilable code sample for any of 38 scenarios (Kotlin or Swift) |
| `list_samples` | Browse all samples, filter by tag (`ar`, `3d`, `ios`, `animation`, `geometry`, ...) |
| `validate_code` | Checks generated code against 30+ rules — including symbol existence against the real public API, with did-you-mean suggestions — before presenting it to the user |
| `migrate_code` | Automatically migrates SceneView 2.x / 3.x code with detailed changelog |
| `get_migration_guide` | Every breaking change with before/after code |
| `generate_scene` | Turns a scene description into a compilable `SceneView { }` or `ARSceneView { }` Kotlin composable |
| `render_3d_preview` | Returns a sceneview.dev/preview link that shows a model URL or a code snippet in the browser |
| `create_3d_artifact` | Returns a self-contained HTML page with an interactive 3D viewer, 3D chart or product 360 |

#### API reference

| Tool | What it does |
|---|---|
| `get_node_reference` | Full API reference for any of 48+ node types — exact signatures, defaults, examples |
| `list_platforms` | Supported platforms with their status, renderer, and framework |
| `get_platform_roadmap` | Multi-platform status and timeline |

#### Guides

`get_best_practices` · `get_animation_guide` · `get_gesture_guide` · `get_performance_tips` · `get_material_guide` · `get_collision_guide` · `get_model_optimization_guide` · `get_web_rendering_guide` · `get_troubleshooting` · `debug_issue`

#### Discovery & analysis

| Tool | What it does |
|---|---|
| `search_models` | Searches Sketchfab for free 3D models (BYOK — set `SKETCHFAB_API_KEY`) |
| `generate_3d_model` | Generates a brand-new GLB at real-world scale (metres): deterministic parametric primitives with no key, or a text prompt / image via SceneView's free tier or your Runware, Tripo AI or Meshy account (all AI modes are local stdio only). Optional `targetSize` and `save_to_path` |
| `analyze_project` | Scans a local SceneView project on disk — detects platform, extracts version, flags outdated deps and known anti-patterns |
| `search_android_docs` | Searches Google's stock Android docs knowledge base (needs the `android` CLI on PATH) |
| `fetch_android_doc` | Fetches a full Android docs entry by its `kb://...` URI (needs the `android` CLI on PATH) |

#### Inline 3D viewer (MCP Apps widget)

| Tool | What it does |
|---|---|
| `show_in_space` | Builds one link to show a box at real scale in the SceneView Android app, or its size on the web page with an app offer. Supply width, height and depth in cm, a label, optional floor/table placement and user/estimated dimension source. No fit detection or accuracy claim. Available locally and remotely. |
| `view_3d_model` | Renders a public GLB / glTF URL in an interactive SceneView.js + Filament.js viewer inline in ChatGPT and any MCP Apps host (orbit, auto-rotate). For an https model it adds an "Open in AR on your phone" action (an `ar.sceneview.dev/open` link to the 3D AR Model Viewer app, with a QR code on desktop). Returns `structuredContent` + `_meta.ui.resourceUri` |

### 5 resources

| Resource URI | What it provides |
|---|---|
| `sceneview://api` | Complete SceneView 4.x API reference (the full `llms.txt`) |
| `sceneview://known-issues` | Live open issues from GitHub (cached 10 min) |
| `examples://demo-with-settings` | DemoScaffold v2 pattern — full-screen scene + Material 3 bottom sheet |
| `examples://sketchfab-streaming` | Streaming Sketchfab CC-BY models into a demo instead of bundling GLBs |
| `ui://widget/3d-viewer.html` | The 3D viewer widget (`text/html;profile=mcp-app`) that `view_3d_model` renders into |

---

## `search_models` — find real 3D assets from the AI

Generated SceneView code is only useful if it points at an asset that actually exists. `search_models` queries Sketchfab's public search API and returns a shortlist with names, authors, licenses, thumbnails, triangle counts, and viewer/embed URLs that the assistant can drop straight into `rememberModelInstance(modelLoader, ...)` or embed as a live preview.

**Bring your own key (BYOK).** SceneView never proxies the request — you keep the rate limit and the cost stays at zero. To set it up:

1. Create a free account at [sketchfab.com/register](https://sketchfab.com/register)
2. Copy your API token from [sketchfab.com/settings/password](https://sketchfab.com/settings/password)
3. Set `SKETCHFAB_API_KEY` in your MCP client config:

```json
{
  "mcpServers": {
    "sceneview": {
      "command": "npx",
      "args": ["-y", "sceneview-mcp"],
      "env": { "SKETCHFAB_API_KEY": "YOUR_TOKEN_HERE" }
    }
  }
}
```

Call it like `search_models({ query: "red sports car", category: "cars-vehicles", maxResults: 6 })`. If the key is missing, the tool returns a clear message explaining how to get one instead of failing silently.

## `generate_3d_model` — create brand-new 3D assets from the AI

When no existing model fits, `generate_3d_model` closes the other half of the asset loop: it generates a fresh GLB from a **structured list of primitives** (parametric), a **text prompt** (text→3D) or a **source image** (image→3D) — ready for `rememberModelInstance(modelLoader, ...)` and AR placement.

Build from `parts` on either transport. For AI generation, run the local package (`npx -y sceneview-mcp`). Select `provider: "free"`, `"trellis"` (Runware), `"tripo"` or `"meshy"`. With no provider specified, a new request uses Tripo, then Runware, then Meshy if their key is configured, then the free service if enabled.

### Start and resume an AI generation

```js
generate_3d_model({ provider: "free", prompt: "A wooden chair with a red cushion" })
// After the returned pollAfterMs, use the jobId from the response:
generate_3d_model({ jobId: "<returned jobId>", save_to_path: "/absolute/path/chair.glb" })
```

A pending call returns the job ID and when to check again. If the response is lost, repeat the original call from the same installation. The client records the request before contacting the service and resumes the saved provider and job across process restarts. To save or scale on a later call, pass the output options again. To deliberately order another model from the same input, supply a new `requestId` (1–128 ASCII letters, digits, periods, underscores or hyphens) and reuse that value on every retry of that order. A new order can incur a new charge.

If free admission is refused, repeat the same call after the service opens or the quota resets. The client reuses the admission key within its ten-minute window. Outside that window, callers share one replacement when the journal or the service confirms that the old job bought nothing. A missing job after the service's seven-day retention period can also be an expired result.

For Tripo, Runware and Meshy, a recognized refusal to a submission releases that step. Correct the key, balance or input, or wait for the rate limit to reset. A refused Runware model step can reuse its already purchased concept with the original key. A lost reply, server error or conflicting receipt keeps the original submission claim.

The client retains inputs, job IDs and recovery records under `$XDG_CONFIG_HOME/sceneview-mcp` (default `~/.config/sceneview-mcp`) until you delete them. Keep these files for as long as you may need to resume. For provider-specific data flows, local fields, remote storage and expiry, see [Privacy](./PRIVACY.md#generating-a-model).

### Free tier

SceneView's maintainer funds a limited TRELLIS.2 service at `ar.sceneview.dev`. New admissions ship closed. Explicit `provider: "free"` selects it even if a provider key is configured. Set `SCENEVIEW_FREE_GENERATION=0` to disable it locally. If an earlier install configured a different `SCENEVIEW_FREE_GENERATION_ENDPOINT`, free requests stop until you remove that setting and choose the canonical service.

The service receives your prompt or image URL, an installation UUID, job ID, and package name and version. OpenAI creates a concept image for text input. Runware processes that concept or the photo downloaded by the service. Prompts accept 1–1,000 UTF-16 units after trimming. Photo URLs accept up to 2,048 units, must be public HTTPS on port 443 without credentials, and must serve a JPEG or PNG of at most 10 MiB. The Worker fetches and validates the photo after admission, allowing a 15-second download and up to three public redirects. The entire submission must fit in 8,192 UTF-8 bytes. The free model uses resolution 512 for either quality setting.

A successful call returns a GLB download link and an **Open model** link for desktop or phone. Both grant access to anyone holding the link, until the returned `expiresAt`, seven days after admission. Save the file before then. If a limit is reached or admissions are closed, the response gives the reason.

### Parametric mode — no key, no network

`provider: "parametric"` (or just passing `parts`) builds a deterministic GLB from primitives — `box`, `cylinder` (with optional `radiusTop`), `cone`, `sphere`, `torus` — each with a size, a centre `position`, an Euler `rotation` in degrees and a `"#rrggbb"` colour. Parts are combined by composition (one node per part, no boolean subtraction), up to 64 per model. Sizes are given in `units` (`m` by default, or `cm`, `mm`, `in`, `ft`) and the GLB is always written in metres. The same description always gives the same bytes, which makes it a good fit for blockouts, placeholders and furniture whose dimensions are known:

```js
generate_3d_model({
  units: "cm",
  parts: [
    { shape: "box", size: [120, 4, 60], position: [0, 73, 0], color: "#8b5a2b" },
    { shape: "cylinder", radius: 2, height: 71, position: [-55, 35.5, -25] },
    { shape: "cylinder", radius: 2, height: 71, position: [55, 35.5, -25] },
    { shape: "cylinder", radius: 2, height: 71, position: [-55, 35.5, 25] },
    { shape: "cylinder", radius: 2, height: 71, position: [55, 35.5, 25] },
  ],
  save_to_path: "/absolute/path/to/app/src/main/assets/models/desk.glb",
})
```

Without `save_to_path`, the parametric GLB (up to 512 KB) comes back base64-encoded in `structuredContent.glbBase64`. Parametric mode also works on the hosted connector, which cannot write to your disk.

### Real-world scale and `save_to_path` (every mode)

- **Units.** glTF's unit is the metre, and SceneView renders 1 unit as 1 m. Parametric results and AI models downloaded for saving or scaling report the bounding-box size in metres (`dimensions`, `bounds`, `units: "meters"`).
- **`targetSize`.** Set exactly one of `heightMeters`, `widthMeters`, `depthMeters` or `maxDimensionMeters` and the model is scaled uniformly so that dimension matches (AI meshes usually come out about one unit across). The scale is applied on a new root node, so compressed or quantized meshes are left intact; the result reports the scale factor and the original size.
- **`save_to_path`.** An absolute path to a `.glb` file. The parent directory must already exist, `..` segments, symlinks and directories are refused, and an existing file is never replaced unless you pass `overwrite: true`. The path is checked *before* any generation runs, so a bad path never costs provider credits. Once an AI job succeeds, the tool can download its GLB, apply `targetSize` if given, and write the file before the link expires. Only the local package (`npx -y sceneview-mcp`) accepts `save_to_path`.

### AI modes — bring your own key

Three providers, all bring-your-own-key:

| `provider` | Key | Model | Approx. cost per model |
|---|---|---|---|
| `"trellis"` | `RUNWARE_API_KEY` ([my.runware.ai/keys](https://my.runware.ai/keys)) | Microsoft [TRELLIS.2](https://github.com/microsoft/TRELLIS.2) (MIT weights) on [Runware](https://runware.ai) — `fast` = 1024³, `hd` = 1536³ | ~$0.01–0.03, billed by compute time (November 2026) |
| `"tripo"` | `TRIPO_API_KEY` ([platform.tripo3d.ai/api-keys](https://platform.tripo3d.ai/api-keys)) | [Tripo AI](https://www.tripo3d.ai) P1 / H3.1 | ~$0.10–0.41 (July 2026) |
| `"meshy"` | `MESHY_API_KEY` ([meshy.ai/developers/keys](https://www.meshy.ai/developers/keys)) | [Meshy](https://www.meshy.ai) — `fast` = Meshy 6 Lite (remeshed), `hd` = Meshy 7.1 with Meshy 7 textures; PBR textures | 15 (`fast`) / 30 (`hd`) Meshy credits (December 2026; API task creation needs a paid Meshy plan) |

Without `provider`, the tool uses Tripo when `TRIPO_API_KEY` is set, otherwise TRELLIS.2 when `RUNWARE_API_KEY` is set, otherwise Meshy when `MESHY_API_KEY` is set. TRELLIS.2 is image→3D only, so a text prompt first renders a single-object concept image with FLUX.1 [schnell] on the same Runware key. The result can include the concept link and costs reported by Runware. Meshy runs one textured task on API v2 (text→3D or image→3D) on the same key; the result reports the Meshy credits it used.

Tripo's two quality tiers:

| `quality` | Tripo model | Topology | Latency | Approx. cost (July 2026) |
|---|---|---|---|---|
| `"fast"` (default) | P1 (`P1-20260311`) | low-poly, AR-ready | ~25–30 s | ~$0.10–0.25 of your credits |
| `"hd"` | H3.1 (`v3.1-20260211`) | quad mesh, detailed geometry + textures | up to ~100 s | ~$0.41 of your credits |

**Bring your own key (BYOK).** Exactly like `search_models`: SceneView never proxies the request or holds your key — generations are billed to **your** Runware, Tripo or Meshy account. To set it up:

1. Create an API key at [my.runware.ai/keys](https://my.runware.ai/keys) (TRELLIS.2) or [platform.tripo3d.ai/api-keys](https://platform.tripo3d.ai/api-keys) (Tripo) or [meshy.ai/developers/keys](https://www.meshy.ai/developers/keys) (Meshy)
2. Set `RUNWARE_API_KEY`, `TRIPO_API_KEY` or `MESHY_API_KEY` in your MCP client config:

```json
{
  "mcpServers": {
    "sceneview": {
      "command": "npx",
      "args": ["-y", "sceneview-mcp"],
      "env": { "RUNWARE_API_KEY": "YOUR_KEY_HERE" }
    }
  }
}
```

For a new AI job use `generate_3d_model({ prompt: "a low-poly cactus in a striped pot" })` or `generate_3d_model({ imageUrl: "https://example.com/chair.jpg", quality: "hd", provider: "trellis", targetSize: { heightMeters: 0.9 }, save_to_path: "/abs/path/chair.glb" })`. Supply exactly one of `prompt` and `imageUrl` to start an AI job.

Tripo, Runware and Meshy supply temporary download URLs. Save the GLB promptly (Tripo links are typically valid for about five minutes; Meshy keeps the files for 3 days). With a known task ID the tool can check the same provider task. If Tripo or Meshy accepted a submission and its task ID was lost, the response identifies the possible charge and directs you to your Tripo or Meshy account. For Runware, the concept and the model can be billed separately. A text-to-3D order requires its original Runware key to purchase the model after the concept. A replacement key for the same account can still read a previously submitted task. If a result is uncertain, use the supplied stage and task identifiers to check your account before placing another order. Provider availability and retention determine whether a file can still be recovered.

## `analyze_project` — local project scan

Because the MCP server runs on the user's machine, `analyze_project` can read their project files directly. Given a `path` (default: `process.cwd()`), it:

- Detects the project type by looking for `build.gradle(.kts)` with `io.github.sceneview:sceneview` (Android), `Package.swift` with `SceneViewSwift` (iOS), or `package.json` with `sceneview-web` (Web).
- Extracts the SceneView dependency version and compares it against the latest release known to this MCP build, flagging outdated projects.
- Walks up to **30** source files (`.kt`, `.kts`, `.swift`, `.js`, `.ts`) and up to **500 KB** total, scanning for well-known anti-patterns: Filament/ModelLoader calls inside background coroutines, the `LightNode(...) { ... }` trailing-lambda bug, deprecated 2.x APIs (`ArSceneView`, `TransformableNode`, `PlacementNode`, `ViewRenderable`, `loadModelAsync`), and `com.google.ar.sceneform.*` imports.
- Returns a structured `{ projectType, sceneViewVersion, latestVersion, isOutdated, warnings, suggestions }` report, plus a Markdown summary.

The tool is read-only, never writes to disk, and gracefully handles missing directories. Use it when the user asks "is my project up to date?" or as a quick sanity check before generating new code for an existing codebase.

---

## Examples

### "Build me an AR app"

The assistant calls `get_ar_setup` + `get_sample("ar-model-viewer")` and returns a complete, compilable Kotlin composable with all imports, Gradle dependencies, and manifest entries. Ready to paste into Android Studio.

### "What parameters does LightNode accept?"

The assistant calls `get_node_reference("LightNode")` and returns the exact function signature, parameter types, defaults, and a usage example — including the critical detail that `apply` is a named parameter, not a trailing lambda.

### "Validate this code before I use it"

The assistant calls `validate_code` with the generated snippet and checks it against 30+ rules: symbol existence against the real public API (unknown imports, made-up node types, nonexistent loader methods — each with did-you-mean suggestions), threading violations, null safety, API correctness, lifecycle issues, deprecated APIs. Problems are flagged with explanations before the code reaches the user.

---

## Why this exists

**Without** this MCP server, AI assistants regularly:
- Recommend deprecated **Sceneform** (abandoned 2021) instead of SceneView
- Generate imperative **View-based** code instead of Jetpack Compose
- Use **wrong API signatures** or outdated parameter names
- Miss the `LightNode` named-parameter gotcha (`apply =` not trailing lambda)
- Forget null-checks on `rememberModelInstance` (it returns `null` while loading)

**With** this MCP server, AI assistants:
- Always use the current SceneView 4.x API surface
- Generate correct **Compose-native** 3D/AR code for Android
- Know about all 48+ node types and their exact parameters
- Validate code against 30+ rules before presenting it
- Provide working, tested sample code for 38 scenarios

---

## Quality

The MCP server's unit tests run in CI on every change ([mcp-tests.yml](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml)) and cover:

- Every tool response (correct output, error handling, edge cases)
- All 38 code samples (compilable structure, correct imports, no deprecated APIs)
- Code validator rules (true positives and false-positive resistance)
- Node reference parsing (all node types extracted correctly from `llms.txt`)
- Resource responses (API reference, GitHub issues integration, the 3D viewer widget)
- The Streamable HTTP surface end to end (initialize, the remote tools/list, widget resource, health, OpenAI challenge)

The bundled API reference works offline, as does parametric GLB construction. AI generation, model downloads, Sketchfab searches and live GitHub issues need network access. Telemetry also makes network requests when enabled. [Telemetry settings](#telemetry).

---

## Troubleshooting

### "MCP server not found" or connection errors

1. Ensure Node.js 18+ is installed: `node --version`
2. Test manually: `npx sceneview-mcp` — should start without errors
3. Restart your AI client after changing the MCP configuration

### "npx command not found"

Install Node.js from [nodejs.org](https://nodejs.org/) (LTS recommended). npm and npx are included.

### Server starts but tools are not available

- **Claude Desktop:** check the MCP icon in the input bar — it should show "sceneview" as connected
- **Cursor:** check **Settings > MCP** for green status
- Restart the AI client to force a reconnect

### Firewall or proxy issues

For AI generation, allow HTTPS to the selected service (`ar.sceneview.dev`, `api.tripo3d.ai`, `api.runware.ai` or `api.meshy.ai`) and the GLB host when downloading. The free service makes its own upstream calls to photo hosts, OpenAI, Runware and file storage. Other features use GitHub, Sketchfab or the telemetry endpoint. [Data flows and recipients](./PRIVACY.md).

```json
{
  "mcpServers": {
    "sceneview": {
      "command": "npx",
      "args": ["-y", "sceneview-mcp"],
      "env": {
        "HTTPS_PROXY": "http://proxy.example.com:8080"
      }
    }
  }
}
```

---

## Sponsor

If sceneview-mcp saves you time, you can [sponsor SceneView on Open Collective](https://opencollective.com/sceneview), or through [GitHub Sponsors](https://github.com/sponsors/sceneview). Sponsorship is optional. BYOK generation is billed by the selected provider. [How sponsorship works](https://sceneview.dev/sponsors.html).

---

## Telemetry

By default, telemetry sends timestamps, handshake and tool names, the MCP client and package versions, a pseudonymous installation UUID when available, and an automation-likelihood score. Telemetry omits prompts and tool arguments. Set `SCENEVIEW_TELEMETRY=0` to disable it. [Fields, recipients and retention](./PRIVACY.md#telemetry).

---

## Development

```bash
cd mcp
npm install
npm run prepare  # Copy llms.txt + build TypeScript
npm test         # vitest suite
npm run lint     # Biome (repo-root biome.json) — lint + format + import assists
npm run lint:fix # same, applying the safe fixes
npm run dev      # Start with tsx (hot reload)
```

### Project structure

```
mcp/
  src/
    index.ts             # CLI entry point — stdio, or Streamable HTTP with --http
    server.ts            # The MCP Server (resources + tools), shared by both transports
    http.ts              # Streamable HTTP entrypoint (/mcp, /health, OpenAI challenge)
    widgets.ts           # MCP Apps widget: ui://widget/3d-viewer.html (SceneView.js + Filament.js)
    tools/handler.ts     # Tool dispatcher
    surfaces.ts          # Which tools the anonymous remote surface serves
    samples.ts           # 38 compilable code samples (Kotlin + Swift)
    validator.ts         # Code validator (30+ rules)
    node-reference.ts    # Node type parser
    guides.ts            # Best practices, AR setup, roadmap, troubleshooting
    migration.ts         # v2 -> v3 -> v4 migration guide
    preview.ts           # 3D preview URL generator
    artifact.ts          # HTML artifact generator (model-viewer, charts, product 360)
    issues.ts            # GitHub issues fetcher (cached)
    search-models.ts     # Sketchfab BYOK search
    generate-model.ts    # Tripo BYOK text/image -> GLB generation
    analyze-project.ts   # Local project scanner
  llms.txt               # Bundled API reference (copied from repo root)
```

## Contributing

1. Fork the repository
2. Create a feature branch
3. Add tests for new tools or rules
4. Run `npm test` — all tests must pass
5. Submit a pull request

See [CONTRIBUTING.md](../CONTRIBUTING.md) for the full guide.

## Legal

- [LICENSE](./LICENSE) — MIT License
- [TERMS.md](./TERMS.md) — Terms of Service
- [PRIVACY.md](./PRIVACY.md) — Privacy Policy

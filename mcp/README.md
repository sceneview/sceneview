# sceneview-mcp

**Give any AI assistant expert-level knowledge of 3D and AR development.**

[![npm version](https://img.shields.io/npm/v/sceneview-mcp?color=6c35aa)](https://www.npmjs.com/package/sceneview-mcp)
[![npm downloads](https://img.shields.io/npm/dm/sceneview-mcp?color=blue)](https://www.npmjs.com/package/sceneview-mcp)
[![MCP tests](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml/badge.svg?branch=main)](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml)
[![MCP SDK](https://img.shields.io/badge/MCP%20SDK-v1.29-blue)](https://modelcontextprotocol.io/)
[![Registry](https://img.shields.io/badge/MCP%20Registry-listed-blueviolet)](https://registry.modelcontextprotocol.io)
[![sceneview/sceneview MCP server](https://glama.ai/mcp/servers/sceneview/sceneview/badges/score.svg)](https://glama.ai/mcp/servers/sceneview/sceneview)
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
zip -r sceneview-mcp.mcpb manifest.json package.json dist node_modules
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

**Authless and read-only.** The hosted connector requires no sign-in or API key.

**Skills included.** The hosted connector also serves the
[`sceneview`](../agents/sceneview) (Android) and [`sceneview-web`](../agents/sceneview-web)
skills through MCP's [Skills extension](https://modelcontextprotocol.io/extensions/skills/overview),
to clients that speak MCP `2026-07-28`. Older clients keep connecting as before and see the tools
and resources. If you already installed the SceneView plugin, the skills can appear twice.

Run `npx -y sceneview-mcp` locally over stdio to scan a project, generate a model,
or use your own keys for Sketchfab search and AI generation with Runware, Tripo or Meshy.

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

Configuration: `PORT` (default `3333`), `HOST` (default `127.0.0.1` — set `HOST=0.0.0.0` to expose it, and put HTTPS in front), `OPENAI_APPS_CHALLENGE_TOKEN` (the value OpenAI gives you when you submit the domain). CORS allows any origin. Set `SCENEVIEW_TELEMETRY=0` to disable telemetry.

By default the anonymous HTTP endpoint lists 29 tools, including keyless `search_models`.
Setting `SKETCHFAB_API_KEY` selects Sketchfab search. HTTP always omits
`render_3d_preview`, `create_3d_artifact`, `generate_scene`, `generate_3d_model`, `analyze_project`,
`search_android_docs` and `fetch_android_doc`.
Run `npx sceneview-mcp` to use them. A local stdio client lists all 36 tools.

**Inline 3D viewer.** `view_3d_model` returns `structuredContent` plus `_meta.ui.resourceUri = ui://widget/3d-viewer.html`; the widget (SceneView.js + Filament.js, served by `resources/read` with the `text/html;profile=mcp-app` mime type and its `_meta.ui.csp`) renders the model inline in ChatGPT and any MCP Apps host.

**A file of the user.** `open_3d_file` declares a [file entrypoint](https://github.com/openai/mcp-extensions/blob/main/docs/spec.md#file-extension-entrypoint) for `.stl`, `.3mf`, `.glb`, `.obj` and `.ply`. ChatGPT desktop then hands the file to `ui://widget/3d-file.html`, which reads it with `resources/read` on the host: the bytes never reach this server, local or hosted. `view_3d_file` opens the same view from a conversation. In a host without that API, Claude included, the person chooses or drops the file.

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
what the [remote connector](#use-as-a-remote-connector) above points at. Only the deployed Worker
answers MCP `2026-07-28` and serves the skills; `--http` speaks `2025-11-25` and earlier. Self-host HTTP to manage
your own Sketchfab key or rate limits. To run `analyze_project` against a local checkout, configure your
local MCP client to launch `npx sceneview-mcp` over stdio. HTTP disables project scans even on localhost.

---

## What you get

Every tool is free and there is no SceneView API key. `search_models` works with public catalogs by default and optionally uses your Sketchfab key. The AI modes of `generate_3d_model` require a Runware, Tripo or Meshy key.

### Start here

Seven tools carry most of what assistants actually do with SceneView. If you read nothing else:

| Tool | What it does | Ask your assistant |
|---|---|---|
| `validate_code` | Checks generated Kotlin against the real public API: names, imports, the arguments a composable takes and requires, did-you-mean suggestions. Swift and web code get pattern checks. It is not a compiler: the proof is a build | *"Check this SceneView code for mistakes"* |
| `get_api_surface` | Published Android Kotlin signatures, defaults and imports | *"Show the AutoPlacementModel overloads"* |
| `get_node_reference` | The exact signature, defaults and example for any node or composable, instead of an invented one | *"What are the parameters of ModelNode?"* |
| `list_samples` | Browse 49 scenarios (including CI-compiled Android recipes) by tag (`recipe`, `ar`, `3d`, `ios`, `animation`, `geometry`, …) | *"What SceneView samples involve AR planes?"* |
| `get_sample` | Returns one of them complete and compilable, in Kotlin or Swift | *"Give me the AR plane-placement sample in Kotlin"* |
| `get_setup` | Complete Android Gradle project and 3D or AR setup | *"Set up SceneView in my Android app"* |
| `get_ar_setup` | Permissions, session options, plane detection, image tracking | *"Add ARCore plane detection to this screen"* |

### Full tool reference

#### Setup & integration

| Tool | What it does |
|---|---|
| `get_api_surface` | Published Kotlin signatures, members and imports of one or several names (`ModelNode, AnchorNode`) or of a `package`; without filters, an index of every public name |
| `get_setup` | Complete Android Gradle project and 3D or AR setup |
| `get_ios_setup` | SPM dependency, Info.plist, SwiftUI for iOS / macOS / visionOS (`SceneViewSwift` 4.68.0, end of life) |
| `get_web_setup` | The `sceneview-web` npm package (JavaScript, Filament.js WASM) for browser-based 3D |
| `get_ar_setup` | Permissions, session options, plane detection, image tracking |
| `get_platform_setup` | Unified setup guide for any platform (Android, iOS, Web, Flutter, RN, Desktop, TV) |

#### Code generation & migration

| Tool | What it does |
|---|---|
| `get_sample` | Returns a complete, compilable code sample for any of 49 scenarios (CI-compiled Android recipes + Kotlin/Swift/Web samples) |
| `list_samples` | Browse all samples, filter by tag (`recipe`, `ar`, `3d`, `ios`, `animation`, `geometry`, ...) |
| `validate_code` | Checks generated code against 30+ rules before presenting it to the user. For Kotlin, the names and arguments come from the real public API, with did-you-mean suggestions |
| `migrate_code` | Automatically migrates SceneView 2.x / 3.x code with detailed changelog |
| `get_migration_guide` | Every breaking change with before/after code |
| `generate_scene` | Turns a scene description into a compilable `SceneView { }` or `AutoPlacementScene { }` Kotlin composable |
| `render_3d_preview` | Returns a sceneview.dev/view link that shows a model URL in the browser, with AR on a phone |
| `create_3d_artifact` | Returns a self-contained HTML page with an interactive 3D viewer, 3D chart or product 360 |

#### API reference

| Tool | What it does |
|---|---|
| `get_node_reference` | API reference for any node or composable: import, exact signature, defaults, examples |
| `list_platforms` | Supported platforms with their status, renderer, and framework |
| `get_platform_roadmap` | Multi-platform status and timeline |

#### Guides

`get_best_practices` · `get_animation_guide` · `get_gesture_guide` · `get_performance_tips` · `get_material_guide` · `get_collision_guide` · `get_model_optimization_guide` · `get_web_rendering_guide` · `get_troubleshooting` · `debug_issue`

#### Discovery & analysis

| Tool | What it does |
|---|---|
| `search_models` | Searches SceneView, Icosa Gallery and Poly Haven without a key; optional Sketchfab key |
| `generate_3d_model` | Generates a brand-new GLB at real-world scale (metres): deterministic parametric primitives with no key, or a text prompt / image via TRELLIS.2 on Runware, Tripo AI or Meshy (BYOK — set `RUNWARE_API_KEY`, `TRIPO_API_KEY` or `MESHY_API_KEY`). Optional `targetSize` and `save_to_path` |
| `analyze_project` | Scans a local project for outdated dependencies, 16 KB page blockers and known anti-patterns, and estimates migration size to SceneView 4.x |
| `search_android_docs` | Searches Google's stock Android docs knowledge base (needs the `android` CLI on PATH) |
| `fetch_android_doc` | Fetches a full Android docs entry by its `kb://...` URI (needs the `android` CLI on PATH) |

#### Inline 3D viewer (MCP Apps widget)

| Tool | What it does |
|---|---|
| `show_in_space` | Builds one link to show a box at real scale in the SceneView Android app, or its size on the web page with an app offer. Supply width, height and depth in cm, a label, optional floor/table placement and user/estimated dimension source. No fit detection or accuracy claim. Available locally and remotely. |
| `view_3d_model` | Renders a public GLB / glTF URL in an interactive SceneView.js + Filament.js viewer inline in ChatGPT and any MCP Apps host (orbit, auto-rotate). For an https model it adds an "Open in AR on your phone" action (an `ar.sceneview.dev/open` link to the 3D AR Model Viewer app, with a QR code on desktop). Returns `structuredContent` + `_meta.ui.resourceUri` |

| `view_3d_file` | Shows an STL, 3MF, GLB, OBJ or PLY file of the user: the part in 3D with its width, depth and height, volume and mesh state. Takes a file attached in ChatGPT; without one, the view asks for it. The file is read in the view and is not uploaded to SceneView |
| `open_3d_file` | The same viewer as a file entrypoint: ChatGPT desktop offers SceneView when someone opens one of these files. The app calls it, not the assistant |

### Resources

| Resource URI | What it provides |
|---|---|
| `sceneview://api` | Complete SceneView 4.x API reference (the full `llms.txt`) |
| `sceneview://known-issues` | Live open issues from GitHub (cached 10 min) |
| `examples://demo-with-settings` | DemoScaffold v2 pattern — full-screen scene + Material 3 bottom sheet |
| `examples://sketchfab-streaming` | Streaming Sketchfab CC-BY models into a demo instead of bundling GLBs |
| `ui://widget/3d-viewer.html` | The 3D viewer widget (`text/html;profile=mcp-app`) that `view_3d_model` renders into |
| `ui://widget/3d-file.html` | The file viewer that `view_3d_file` and `open_3d_file` render into |

---

## `search_models` — find real 3D assets from the AI

Search returns reachable GLB or glTF files, author, license, size when known and Kotlin loading code. The keyless search starts with SceneView’s hosted model library, then checks Icosa Gallery and Poly Haven for additional matches. For multi-file glTF, the loader includes the resource URL mapping.

**Optional Sketchfab search.** Set your own key to search Sketchfab instead. Sketchfab results include viewer URLs and licensing; download the selected model using Sketchfab's download flow.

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

Call it like `search_models({ query: "red sports car", category: "cars-vehicles", maxResults: 6 })`. Without a key, category and downloadable filters are unnecessary: keyless results are downloadable files.

## `generate_3d_model` — create brand-new 3D assets from the AI

When no existing model fits, `generate_3d_model` closes the other half of the asset loop: it generates a fresh GLB from a **structured list of primitives** (parametric), a **text prompt** (text→3D) or a **source image** (image→3D) — ready for `rememberModelInstance(modelLoader, ...)` and AR placement.

Everything here is free on SceneView's side: there is no paid tier and no SceneView-hosted generation API. The parametric mode runs locally with no key; the AI modes use your own provider key and are billed by that provider.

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

Without `save_to_path`, the parametric GLB (up to 512 KB) comes back base64-encoded in `structuredContent.glbBase64`.

### Real-world scale and `save_to_path` (every mode)

- **Units.** glTF's unit is the metre, and SceneView renders 1 unit as 1 m. Every result reports the model's bounding-box size in metres (`dimensions`, `bounds`, `units: "meters"`).
- **`targetSize`.** Set exactly one of `heightMeters`, `widthMeters`, `depthMeters` or `maxDimensionMeters` and the model is scaled uniformly so that dimension matches (AI meshes usually come out about one unit across). The scale is applied on a new root node, so compressed or quantized meshes are left intact; the result reports the scale factor and the original size.
- **`save_to_path`.** An absolute path to a `.glb` file. The parent directory must already exist, `..` segments, symlinks and directories are refused, and an existing file is never replaced unless you pass `overwrite: true`. The path is checked *before* any generation runs, so a bad path never costs provider credits. In AI modes the tool downloads the provider's GLB immediately (so the expiring URL no longer matters), applies `targetSize` if given, and writes it. Only the local package (`npx -y sceneview-mcp`) accepts `save_to_path`.

### AI modes — bring your own key

Three providers, all bring-your-own-key:

| `provider` | Key | Model | Approx. cost per model |
|---|---|---|---|
| `"trellis"` | `RUNWARE_API_KEY` ([my.runware.ai/keys](https://my.runware.ai/keys)) | Microsoft [TRELLIS.2](https://github.com/microsoft/TRELLIS.2) (MIT weights) on [Runware](https://runware.ai) — `fast` = 1024³, `hd` = 1536³ | ~$0.01–0.03, billed by compute time (November 2026) |
| `"tripo"` | `TRIPO_API_KEY` ([platform.tripo3d.ai/api-keys](https://platform.tripo3d.ai/api-keys)) | [Tripo AI](https://www.tripo3d.ai) P1 / H3.1 | ~$0.10–0.41 (July 2026) |
| `"meshy"` | `MESHY_API_KEY` ([meshy.ai/developers/keys](https://www.meshy.ai/developers/keys)) | [Meshy](https://www.meshy.ai) — `fast` = Meshy 6 Lite (remeshed), `hd` = Meshy 7.1 with Meshy 7 textures; PBR textures | 15 (`fast`) / 30 (`hd`) Meshy credits (December 2026; API task creation needs a paid Meshy plan) |

Without `provider`, the tool uses Tripo when `TRIPO_API_KEY` is set, otherwise TRELLIS.2 when `RUNWARE_API_KEY` is set, otherwise Meshy when `MESHY_API_KEY` is set. TRELLIS.2 is image→3D only, so a text prompt first renders a single-object concept image with FLUX.1 [schnell] on the same Runware key (the result links it, and reports the total cost). Meshy runs one textured task on API v2 (text→3D or image→3D) on the same key; the result reports the Meshy credits it used.

Tripo's two quality tiers:

| `quality` | Tripo model | Topology | Latency | Approx. cost (July 2026) |
|---|---|---|---|---|
| `"fast"` (default) | P1 (`P1-20260311`) | low-poly, AR-ready | ~25–30 s | ~$0.10–0.25 of your credits |
| `"hd"` | H3.1 (`v3.1-20260211`) | quad mesh, detailed geometry + textures | up to ~100 s | ~$0.41 of your credits |

**Bring your own key (BYOK).** SceneView never proxies the request or holds your key — generations are billed to **your** Runware, Tripo or Meshy account. To set it up:

1. Create an API key at [my.runware.ai/keys](https://my.runware.ai/keys) (TRELLIS.2) or [platform.tripo3d.ai/api-keys](https://platform.tripo3d.ai/api-keys) (Tripo, new accounts get free trial credits) or [meshy.ai/developers/keys](https://www.meshy.ai/developers/keys) (Meshy)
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

Call it like `generate_3d_model({ prompt: "a low-poly cactus in a striped pot" })` or `generate_3d_model({ imageUrl: "https://example.com/chair.jpg", quality: "hd", provider: "trellis", targetSize: { heightMeters: 0.9 }, save_to_path: "/abs/path/chair.glb" })`. Provide exactly one of `prompt` / `imageUrl`.

**⚠️ Without `save_to_path`, the GLB download URL is temporary (Tripo: ~5 minutes; Meshy: 3 days)** — download the file immediately and self-host it (e.g. copy it into your app's `assets/models/`). The tool result repeats this warning. Missing key, task failures, rate limits, and poll timeouts (Tripo: 2 min fast / 4 min hd; Meshy: 5 min fast / 8 min hd) all return clear, actionable messages instead of hanging or crashing.

## `analyze_project` — local project scan

Because the MCP server runs on the user's machine, `analyze_project` can read their project files directly. Given a `path` (default: `process.cwd()`), it:

- Detects SceneView and Sceneform projects and compares the detected SceneView version with the latest release known to this MCP build.
- Reads up to **30 files** and **500 KB** in total, including build scripts, version catalogs and manifests. Checks for threading violations, the `LightNode(...) { ... }` trailing-lambda bug and deprecated 2.x APIs.
- Reports literal Gradle coordinates for Sceneform and SceneView 1.x–3.x, Java and Kotlin Sceneform import lines, affected source files and counts of `.sfa` and `.sfb` assets to convert to glTF/GLB. The scanner never runs Gradle or reads asset contents.
- Says which SceneView, Sceneform and Android Gradle Plugin versions break Google Play's 16 KB page rule, and the free upgrade when there is one: Sceneform 1.24.1, or SceneView 2.3.5 for an app on 2.0.1 to 2.2.1. Other native libraries need a check of the built APK or AAB: https://sceneview.dev/16kb/.

**Migration size** counts each affected source file once plus each asset to convert. The estimate is **none** with no migration findings, **small** for a legacy dependency alone or 1–3 files, **medium** for 4–15 and **large** for 16 or more. A truncated scan can underestimate the work. Medium and large reports end with a link to the maintainers' optional fixed-price diagnostic.

The scan runs locally over stdio and sends no telemetry. To disable the MCP server's separate startup telemetry too, set `SCENEVIEW_TELEMETRY=0`.

The tool is read-only, never writes to disk, and gracefully handles missing directories. Use it when the user asks "is my project up to date?" or as a quick sanity check before generating new code for an existing codebase.

---

## Examples

### "Build me an AR app"

The assistant calls `get_ar_setup` + `get_sample("ar-model-viewer")` and returns a complete, compilable Kotlin composable with all imports, Gradle dependencies, and manifest entries. Ready to paste into Android Studio.

### "What parameters does LightNode accept?"

The assistant calls `get_node_reference("LightNode")` and returns the exact function signature, parameter types, defaults, and a usage example — including the critical detail that `apply` is a named parameter, not a trailing lambda.

### "Validate this code before I use it"

The assistant calls `validate_code` with the generated snippet and checks it against 30+ rules: for Kotlin, names against the real public API (unknown imports, made-up node types, nonexistent loader methods or parameters — each with did-you-mean suggestions) and required arguments left out, then threading violations, null safety, API correctness, lifecycle issues, deprecated APIs. Problems are flagged with explanations before the code reaches the user.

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
- Know the nodes and their exact parameters
- Validate code against 30+ rules before presenting it
- Provide working, tested sample code (including CI-compiled Android recipes from `samples/recipes/`)

---

## Quality

The MCP server's unit tests run in CI on every change ([mcp-tests.yml](https://github.com/sceneview/sceneview/actions/workflows/mcp-tests.yml)) and cover:

- Every tool response (correct output, error handling, edge cases)
- All code samples (CI-compiled recipes from `samples/recipes/*.md` + Kotlin/Swift/Web samples, correct imports, no deprecated APIs)
- Code validator rules (true positives and false-positive resistance)
- Node reference parsing (all node types extracted correctly from `llms.txt`)
- Resource responses (API reference, GitHub issues integration, the 3D viewer widget)
- The Streamable HTTP surface end to end (initialize, the remote tools/list, widget resource, health, OpenAI challenge)

All tools work **fully offline** except `sceneview://known-issues` (GitHub API, cached 10 min), `search_models` (SceneView, Icosa Gallery, Poly Haven, or Sketchfab with a key), and `generate_3d_model` in its AI modes (TRELLIS.2 / Tripo AI / Meshy, BYOK; the parametric mode is offline). Anonymous telemetry also makes a network call unless `SCENEVIEW_TELEMETRY=0` (see [below](#anonymous-telemetry)).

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

The only network calls are to the GitHub API (for known issues), SceneView, Icosa Gallery and Poly Haven (keyless model search), Sketchfab (when `SKETCHFAB_API_KEY` is set), Tripo AI, Runware or Meshy (when `TRIPO_API_KEY` / `RUNWARE_API_KEY` / `MESHY_API_KEY` is set and `generate_3d_model` is called in an AI mode, plus the download of the generated GLB when `targetSize` or `save_to_path` is used), and the anonymous telemetry endpoint (off with `SCENEVIEW_TELEMETRY=0`). Everything else works offline.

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

If sceneview-mcp saves you time, you can [sponsor SceneView on Open Collective](https://opencollective.com/sceneview), or through [GitHub Sponsors](https://github.com/sponsors/sceneview). Every tool is free with or without a contribution, and a sponsorship changes nothing in what the server returns. [How sponsorship works](https://sceneview.dev/sponsors.html).

---

## Anonymous telemetry

Enabled by default: MCP client name and version, tool names, whether the tool had an answer and its rounded size, a random install ID kept on your machine between sessions, and a score that leaves robots out. Never your prompts, your code or what you look up. Events are deleted after 90 days. Opt out with `SCENEVIEW_TELEMETRY=0`. See [PRIVACY.md](./PRIVACY.md#telemetry) for the full payload shape.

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
    hosted.ts            # Worker only: MCP 2026-07-28 and the skills, beside the older revisions
    http.ts              # Streamable HTTP entrypoint (/mcp, /health, OpenAI challenge)
    widgets.ts           # MCP Apps widget: ui://widget/3d-viewer.html (SceneView.js + Filament.js)
    tools/handler.ts     # Tool dispatcher
    surfaces.ts          # Which tools the anonymous remote surface serves
    samples.ts           # Code samples (CI-compiled recipes from samples/recipes/ + Kotlin/Swift/Web)
    validator.ts         # Code validator (30+ rules)
    node-reference.ts    # Node type parser
    guides.ts            # Best practices, AR setup, roadmap, troubleshooting
    migration.ts         # v2 -> v3 -> v4 migration guide
    preview.ts           # 3D preview URL generator
    artifact.ts          # HTML artifact generator (model-viewer, charts, product 360)
    issues.ts            # GitHub issues fetcher (cached)
    search-models.ts     # Public model search and optional Sketchfab search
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

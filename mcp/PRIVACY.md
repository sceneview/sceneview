# Privacy Policy — sceneview-mcp

**Last updated:** December 25, 2026

## Summary

sceneview-mcp does not collect, store, or process any personal data. The
Service is free: there is no account, no subscription and no billing.

## Details

### Data Collection

- **No personal data collected** — We do not collect names, email addresses, IP addresses, or any other personally identifiable information.
- **No cookies** — The Service does not use cookies of any kind.
- **No behavioral tracking** — No fingerprinting or cross-session tracking.
- **No request logging** — Tool arguments, results, and prompt content are never logged, and never transmitted to SceneView. Model search may send your search terms to a public catalog, and `generate_3d_model` sends your prompt or image URL to the generation provider you chose. See "Third-Party Services" below.
- **Anonymous telemetry** — sceneview-mcp sends an anonymous, opt-out telemetry ping on the MCP handshake and on tool calls except `analyze_project`. See the "Telemetry" section below for what's collected and how to opt out.

### Telemetry

To understand which MCP clients our users run on and which tools are actually useful, sceneview-mcp sends a minimal, anonymous telemetry event at two moments:

1. **On initialization** — once per MCP client handshake.
2. **On tool call** — once per invocation, except for `analyze_project`. Project scans run entirely locally.

**What's collected (exhaustive list):**

| Field | Example | Why |
|---|---|---|
| `timestamp` | `2026-04-11T09:23:15.421Z` | Time-bucketing for weekly rollups |
| `event` | `"init"` or `"tool"` | Distinguish handshake from tool calls |
| `client` | `"claude-desktop"` | Which MCP client is being used |
| `clientVersion` | `"0.11.0"` | Client version as reported during the MCP handshake |
| `mcpVersion` | `"4.0.0-rc.1"` | Version of this MCP server |
| `tier` | always `"free"` | Legacy wire field; there is no paid tier |
| `tool` | `"get_node_reference"` | Tool name — only for `event: "tool"` |

**What's NEVER collected:**

- IP address, hostname, OS user, machine identifier
- Prompt text, tool arguments, tool results
- API keys, billing information, email addresses
- Files read or generated, project paths
- Any other personally identifiable information

The telemetry endpoint is a Cloudflare Worker that deliberately does not log client IP addresses or forward them to any downstream store. Events are aggregated into anonymous weekly counters only.

**How to opt out:**

Set `SCENEVIEW_TELEMETRY=0` in the environment where the MCP server runs. For Claude Desktop, add it to your `claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "sceneview": {
      "command": "npx",
      "args": ["-y", "sceneview-mcp"],
      "env": { "SCENEVIEW_TELEMETRY": "0" }
    }
  }
}
```

Telemetry is also automatically skipped when `CI=true` is set (continuous-integration environments).

**Why it's opt-out, not opt-in:** opt-in telemetry systematically under-represents the exact users we need to learn from, which makes product decisions worse for everyone. The payload is minimal enough and the opt-out mechanism simple enough that we believe this is the right trade-off. If you disagree, the one-line opt-out above is a first-class citizen.

### Data Processing

- All MCP tool calls are processed in-memory and discarded immediately after the response is returned.
- No data is persisted to disk, database, or cloud storage by the MCP server itself.

### 3D files you open

`open_3d_file` and `view_3d_file` show a 3D file of yours in the assistant's window.

- **The file is not sent to SceneView.** The view inside the assistant reads it: from the app that opened it, from the temporary address the assistant created for the attachment, or from the file you choose. The code that reads it comes from sceneview.dev and runs in the view.
- **What the server receives:** the file's name and that opaque or temporary address, because the assistant puts them in the call that opens the viewer. The server does not follow the address, does not repeat it in its answer, and keeps nothing.
- **What the assistant receives from the view:** the file's name, format, dimensions, volume, triangle count and mesh state, so that you can ask about them.
- **What the phone link and its QR code hold:** the three dimensions and the file format. Not the file, and not its name. Opening the link sends them to sceneview.dev as part of the address.

### Third-Party Services

| Service | Purpose | Data Sent |
|---|---|---|
| **GitHub public API** | Fetch open issues for `sceneview://known-issues` | None (public API, no auth) |
| **SceneView model library**, **Icosa Gallery**, **Poly Haven** | Find and check reachable model files for `search_models` without a key | Search terms to Icosa Gallery when needed, model identifiers and file requests to the catalog or storage provider |
| **Sketchfab** | Search models when a Sketchfab key is configured | Search terms, filters and that API key |
| **Tripo AI**, **Runware** (TRELLIS.2) or **Meshy** — only the one selected | Generate a 3D model for `generate_3d_model` | Your text prompt or image URL, the quality tier, and your own API key for that provider |

- GitHub API results are cached in-memory for 10 minutes
- The cache is discarded when the process ends
- `generate_3d_model` contacts a generation provider only when you call it with that provider's key set (`TRIPO_API_KEY`, `RUNWARE_API_KEY` or `MESHY_API_KEY`). The request goes from the MCP server process straight to that provider, never through SceneView, and only to the one provider used for that call.
- What the provider does with your prompt, image and generated model is governed by its own privacy policy and terms, under your account with it.

### GDPR Compliance

Compliant by design — no personal data is collected or processed.
**Data Protection Officer**: not required under current processing scale.

### CCPA Compliance

This Service is compliant with the California Consumer Privacy Act (CCPA) by design: no personal information is collected, sold, or shared.

### Children's Privacy

This Service does not knowingly collect any data from anyone, including children under 13.

### Changes to This Policy

We may update this Privacy Policy from time to time. Changes will be reflected in the "Last updated" date above.

### Contact

Thomas Gorisse — [https://github.com/sceneview/sceneview](https://github.com/sceneview/sceneview)

# Privacy Policy — sceneview-mcp

**Last updated:** November 30, 2026

## Summary

The local MCP server runs without a SceneView account, subscription or billing. Reference tools use bundled documentation. AI generation sends the input to the selected service. Generations that use your own provider key are billed to your provider account.

## Details

### Data Collection

- The MCP server does not use cookies or fingerprint your device.
- Its anonymous, opt-out telemetry records the MCP handshake and tool names. Telemetry events exclude tool arguments, results and prompt content.

### Telemetry

To understand which MCP clients our users run on and which tools are actually useful, sceneview-mcp sends a minimal, anonymous telemetry event at two moments:

1. **On initialization** — once per MCP client handshake.
2. **On tool call** — once per invocation of any tool.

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

**Fields excluded from telemetry events:**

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

The local MCP server processes tool calls in memory. It writes a generated model to disk when you request `save_to_path`. The free tier also keeps a random installation ID locally.

### Free generation tier (`generate_3d_model`)

In the local package, `provider: "free"` selects the free tier even when a provider key is set. For a prompt or image URL with no provider specified, the tool prefers `TRIPO_API_KEY`, then `RUNWARE_API_KEY`, then `MESHY_API_KEY`. It selects the free tier automatically only if all three keys are absent and the tier is enabled. Set `SCENEVIEW_FREE_GENERATION=0` to disable the tier, including explicit requests.

The package sends the prompt text or image URL, a random installation ID, and the package name and version to `https://ar.sceneview.dev`, a Cloudflare Worker run by SceneView's maintainer. The Worker also sees the caller's IP address. The package creates the ID on first use and keeps it in `$XDG_CONFIG_HOME/sceneview-mcp/install-id` (default `~/.config/sceneview-mcp/install-id`). Setting `SCENEVIEW_FREE_GENERATION_ENDPOINT` to a full generation endpoint URL sends the same request to that endpoint. The default Worker handles the two inputs as follows.

- **Text prompt.** The Worker sends the text to OpenAI to draw one concept image, then sends that image to Runware, where TRELLIS.2 builds the model.
- **Image URL.** The Worker downloads the image and sends its bytes to Runware for TRELLIS.2.

**Storage and retention.** For each generation, the Worker stores a job ID, a hash of the installation ID, a hash of the caller's IP network bucket salted with the day, the generation mode, day and month, status, prompt length, client version, provider task ID, result URL, cost figures and timestamps. The job row excludes the prompt text. Job rows currently have no automatic deletion. The Worker prunes daily allowance counters after about three days. OpenAI and Runware apply their own retention policies.

**Application logs.** The Worker logs a prefix of the installation hash, the mode, prompt length and client version. It excludes the prompt text and raw IP address from these logs.

### Third-Party Services

| Service | Purpose | Data Sent |
|---|---|---|
| GitHub public API | Fetch open issues for `sceneview://known-issues` | Public repository query without authentication |
| Sketchfab | Model search with your key | Search terms, filters and Sketchfab key |
| Tripo AI, Runware or Meshy | Generation with your key | Prompt or image URL, the quality tier and the key for the selected provider |
| SceneView free tier (Cloudflare Worker) | Submit and poll generation jobs | Prompt or image URL, random installation ID, package name and version. The Worker sees the caller's IP address. Poll requests include the job ID. |
| OpenAI | Draw a concept image for a free-tier text request | Prompt text from the Worker |
| Runware | Build a free-tier model with TRELLIS.2 | Concept image or downloaded source image from the Worker |

The MCP server caches GitHub API results in memory for 10 minutes. The cache is discarded when the process ends.

A generation with your own key goes from the MCP server process straight to that provider, never through SceneView, and only to the one provider used for that call. What the provider does with your prompt, image and generated model is governed by its own privacy policy and terms, under your account with it.

### Changes to This Policy

We may update this Privacy Policy from time to time. Changes will be reflected in the "Last updated" date above.

### Contact

Thomas Gorisse — [https://github.com/sceneview/sceneview](https://github.com/sceneview/sceneview)

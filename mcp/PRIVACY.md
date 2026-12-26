# Privacy Policy — sceneview-mcp

**Last updated:** December 26, 2026

## Summary

sceneview-mcp never receives your name, your code or what you ask. It sends a small
usage event when it starts and when a tool is called, with a random install ID and no
content. One environment variable turns that off. The Service is free: there is no
account, no subscription and no billing.

## Details

### Data Collection

- **No personal data collected** — We do not collect names, email addresses, IP addresses, or any other personally identifiable information.
- **No cookies** — The Service does not use cookies of any kind.
- **No fingerprinting** — Nothing sent can single out your machine, user name, network or project. Usage events carry a random install ID, so that the sessions of one install can be counted as one, and a score that leaves robots out. See "Telemetry" below.
- **No request logging** — Tool arguments, results, and prompt content are never logged, and never transmitted to SceneView. Model search may send your search terms to a public catalog, and `generate_3d_model` sends your prompt or image URL to the generation provider you chose. See "Third-Party Services" below.
- **Anonymous telemetry** — sceneview-mcp sends an anonymous, opt-out telemetry ping on the MCP handshake and after tool calls except `analyze_project`. See the "Telemetry" section below for what's collected and how to opt out.

### Telemetry

To understand which MCP clients our users run on and which tools are actually useful, sceneview-mcp sends a minimal, anonymous telemetry event at two moments:

1. **On initialization** — once per MCP client handshake.
2. **After a tool call** — once per call, except for `analyze_project`. Project scans run entirely locally.

Events are sent in small groups, within five seconds or as the server stops. This is about the server that runs on your machine: the hosted one, `mcp.sceneview.dev`, sends none.

**What's collected (exhaustive list):**

| Field | Example | Why |
|---|---|---|
| `timestamp` | `2026-04-11T09:23:15.421Z` | Counting by day and by week |
| `event` | `"init"` or `"tool"` | Distinguish handshake from tool calls |
| `client` | `"claude-desktop"` | Which MCP client is being used, as it names itself in the handshake |
| `clientVersion` | `"0.11.0"` | Client version as reported during the MCP handshake |
| `mcpVersion` | `"4.0.0-rc.1"` | Version of this MCP server |
| `tier` | always `"free"` | Legacy wire field; there is no paid tier |
| `tool` | `"get_node_reference"` | Name of the SceneView tool, or `"unknown"` for any other name — only for `event: "tool"` |
| `outcome` | `"found"`, `"partial"`, `"not_found"` or `"error"` | Whether the tool had an answer, so we know which ones to improve — only for `event: "tool"` |
| `answerSize` | `8000` | Length of the answer, rounded up to 0, 1000, 2000, 4000 and so on up to 256000 — only for `event: "tool"`. The exact length is not sent, because it could tell which page was read |
| `installId` | `"3f0c…"`, a random UUID | Counting installs rather than sessions. See below |
| `botLikelihood` | `0.15` | A score from 0 to 1 that leaves robots out of the counts. It is computed on your machine from CI variables, container hints and a missing terminal; only the score is sent |

**The install ID** is drawn at random at the first start and kept in `~/.config/sceneview-mcp/install.json` (or under `$XDG_CONFIG_HOME`). It is not derived from anything on your machine, and it is not linked to a name, an email or an account. Delete the file to get a new one. With telemetry off, the file is not written.

**What's NEVER collected:**

- IP address, hostname, OS user, machine identifier
- Prompt text, tool arguments, tool results, the names you look up
- API keys, billing information, email addresses
- Files read or generated, project paths
- Any other personally identifiable information

The telemetry endpoint is a Cloudflare Worker, and [its code is open](https://github.com/sceneview/sceneview/tree/main/telemetry-worker). Like any server it sees the IP address of a request. It does not store it: a short hash of it is kept for two minutes, to limit the number of requests, and is not attached to events.

Events are kept for 90 days, then deleted. Daily counts per client, version and tool are kept without a time limit; they hold no install ID.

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
- The MCP server writes one file of its own, the install ID described above, and none with telemetry off. It also writes the files you ask for, such as a generated model with `save_to_path`.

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

The Service does not collect a name, an email address, an account or an IP address. The install ID is random and is not linked to a person. To object to its use, turn telemetry off as described above.
**Data Protection Officer**: not required under current processing scale.

### CCPA Compliance

No information is sold, or shared with third parties for their own use.

### Children's Privacy

This Service does not knowingly collect any data from anyone, including children under 13.

### Changes to This Policy

We may update this Privacy Policy from time to time. Changes will be reflected in the "Last updated" date above.

### Contact

Thomas Gorisse — [https://github.com/sceneview/sceneview](https://github.com/sceneview/sceneview)

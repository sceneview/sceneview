---
title: Use SceneView with your AI coding agent
description: "One-step setup for SceneView 4.x in Claude Code, Codex, Cursor, Gemini CLI, and any AGENTS.md-compatible coding agent."
---

# Use SceneView with your AI coding agent

The SceneView MCP server provides API references, setup instructions, code examples and validation tools for coding agents. Every option below uses the same `sceneview-mcp` server (`npx -y sceneview-mcp`) and the same 4.x API contract (`https://sceneview.dev/llms.txt`).

`sceneview-mcp` sends anonymous usage events (MCP client name, tool names, a random install ID;
no prompts or code). Set `SCENEVIEW_TELEMETRY=0` in the server's environment to turn them off;
see [Privacy](privacy.md).

SceneView targets Android (Jetpack Compose), Android TV, the web and Compose Multiplatform desktop. **On iOS**, use Apple's RealityKit (or AR Quick Look to show a `.usdz` in AR) — SceneView has no maintained iOS SDK. For one codebase across platforms, use SceneView for the web (`sceneview-web`) or Compose Multiplatform (`sceneview-compose`, viewer only).

---

## Claude Code

Install the SceneView plugin from the marketplace (the `sceneview` and `sceneview-web` skills):

```text
/plugin marketplace add sceneview/claude-marketplace
/plugin install sceneview@sceneview
```

The marketplace plugin supplies skills; add the MCP server separately for tools:

```bash
claude mcp add --transport stdio sceneview -- npx -y sceneview-mcp
```

---

## Codex

The repository also includes a [Codex / ChatGPT plugin](https://github.com/sceneview/sceneview/blob/main/agents/OPENAI-PLUGIN.md) with skills and MCP tools. Use the plugin or the manual MCP configuration below to avoid duplicate registrations.

Add `sceneview-mcp` to `~/.codex/config.toml` (shared by the Codex CLI, IDE extension, and app):

```toml
[mcp_servers.sceneview]
command = "npx"
args = ["-y", "sceneview-mcp"]
```

Or add the same entry from the CLI:

```bash
codex mcp add sceneview -- npx -y sceneview-mcp
```


---

## Cursor

The repository includes a [Cursor plugin](https://github.com/sceneview/sceneview/blob/main/.cursor-plugin/plugin.json) bundling the `sceneview` and `sceneview-web` skills, the Kotlin rule and MCP. For manual setup:

1. **Install the MCP server** — click to open the pre-filled install dialog in Cursor:

    [Add to Cursor](cursor://anysphere.cursor-deeplink/mcp/install?name=sceneview&config=eyJjb21tYW5kIjoibnB4IiwiYXJncyI6WyIteSIsInNjZW5ldmlldy1tY3AiXX0=)

    Or add it manually to `.cursor/mcp.json` (one project) or `~/.cursor/mcp.json` (all projects):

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

2. **Add the SceneView rule to your project** — copy [`agents/cursor/sceneview.mdc`](https://github.com/sceneview/sceneview/blob/main/agents/cursor/sceneview.mdc) into `.cursor/rules/`:

    ```bash
    mkdir -p .cursor/rules && curl -fsSL https://raw.githubusercontent.com/sceneview/sceneview/main/agents/cursor/sceneview.mdc -o .cursor/rules/sceneview.mdc
    ```

    The rule scopes to `**/*.kt, **/*.kts` with `alwaysApply: false` so Cursor loads it when working on Kotlin files.

---

## Gemini CLI

Install the SceneView Gemini CLI extension to register the MCP server and API instructions:

```bash
gemini extensions install https://github.com/sceneview/sceneview
```

Prefer not to clone the repository? Add `sceneview-mcp` directly to `~/.gemini/settings.json`:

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

---

## Other coding agents

Paste [SceneView project instructions](https://github.com/sceneview/sceneview/blob/main/agents/AGENTS-snippet.md) into your project's `AGENTS.md` (or `CLAUDE.md`, `GEMINI.md`, or `.github/copilot-instructions.md`).

For tool access (API lookup, samples, `validate_code`), connect `npx -y sceneview-mcp` in your client. For assistants without MCP support, point them at:

- Complete API reference (about 670 kB): `https://sceneview.dev/llms.txt`
- Compact overview (about 15 kB): `https://sceneview.dev/llms-full.txt`

The two names are the reverse of the llmstxt.org convention, on purpose: agents that read only
`llms.txt` get the whole API.

## Reference and prompts

The complete API reference is `https://sceneview.dev/llms.txt`; the compact linked
index is `https://sceneview.dev/llms-full.txt`. You can provide these URLs directly
when your assistant has no MCP support.

For example: “Build an Android Compose screen using the current SceneView API that
loads my GLB, shows loading and failure states, and supports orbit and zoom.”
Specify the platform, model URL or asset path, and the interaction you need.

The Claude marketplace plugin supplies Android and Web skills. Skills are instructions;
MCP exposes tools and is configured separately with `claude mcp add` above.

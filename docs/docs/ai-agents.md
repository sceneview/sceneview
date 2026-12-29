---
title: Use SceneView with your AI coding agent
description: "One-step setup for SceneView 4.x in Claude Code, Codex, Cursor, Gemini CLI, and any AGENTS.md-compatible coding agent."
---

# Use SceneView with your AI coding agent

The SceneView MCP server provides API references, setup instructions, code examples and validation tools for coding agents. Use the hosted server in Claude with nothing to install, or run `npx -y sceneview-mcp` next to your coding agent. Both follow the same [4.x API contract](https://sceneview.dev/llms-full.txt).

The local `sceneview-mcp` sends anonymous usage events (MCP client name, tool names, whether a tool had an answer and its
rounded size, a random install ID; no prompts or code). The hosted server sends none. Set `SCENEVIEW_TELEMETRY=0` in the server's environment to turn them off;
see [Privacy](privacy.md).

SceneView targets Android (Jetpack Compose), Android TV, the web and Compose Multiplatform desktop. **On iOS**, use Apple's RealityKit (or AR Quick Look to show a `.usdz` in AR) — SceneView has no maintained iOS SDK. For one codebase across platforms, use SceneView for the web (`sceneview-web`) or Compose Multiplatform (`sceneview-compose`, viewer only).

---

## Claude (web, desktop and mobile)

Add a custom connector with this address. It is free and needs no account or key.

```text
https://mcp.sceneview.dev/mcp
```

Then ask in your own words, for example:

- “Write a Jetpack Compose screen that shows `https://sceneview.dev/models/platforms/ToyCar.glb` and lets me orbit around it with SceneView.”
- “Check this SceneView code and fix what is wrong,” followed by your Kotlin code.
- “Migrate this Sceneform code to SceneView 4,” followed by the code.
- “Show me this model in 3D: `https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/SheenChair/glTF-Binary/SheenChair.glb`.”
- “How big is a desk of 140 × 75 × 70 cm next to a person?”

All its tools only read or compute: they cannot change your files or accounts.

| Problem | What to do |
|---|---|
| The connector does not connect | Open [mcp.sceneview.dev/health](https://mcp.sceneview.dev/health). If it answers `"status":"ok"`, remove the connector and add it again. The address must end with `/mcp`. |
| Claude answers without the tools | Check that the connector is on in the conversation, and name SceneView in your request. |
| The 3D preview stays empty | Give `view_3d_model` a public HTTPS link on a supported host with CORS enabled. It opens GLB, glTF, 3MF, STL, OBJ and PLY meshes. For an attached file use `view_3d_file`. |
| A tool is missing | Tools that read your project or generate models exist only in the local server, `npx -y sceneview-mcp`. |

Still stuck? [Open an issue](https://github.com/sceneview/sceneview/issues) or write to [hello@sceneview.dev](mailto:hello@sceneview.dev).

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

For tool access (API lookup, samples, `validate_code`), connect `npx -y sceneview-mcp` in your client.

## First Android project with MCP

1. Call `get_setup` with `type: "3d"` for a 3D viewer or `type: "ar"` for 3D plus optional AR. The response includes the complete Gradle project and a URL-backed launcher.
2. Call `search_models` for other assets. Public SceneView, Icosa Gallery and Poly Haven results include reachable file URLs, author, license, size when known and Kotlin loader code. No API key is needed.
3. Call `get_sample` for a screen, such as `model-viewer`, `animated-model` (single-clip pause and resume) or `ar-model-viewer` (automatic placement). Read `get_api_surface` for exact signatures.
4. Call `validate_code` before building. It checks SDK usage; compile the app with Gradle and run it on the target device.

## Reference and prompts

If your assistant lacks MCP support, give it one of these links with your prompt.

- [API index](https://sceneview.dev/llms.txt) (about 20 kB) for a quick overview and links to individual topics
- [Complete API reference](https://sceneview.dev/llms-full.txt) (about 730 kB) for the signatures and the recipes in one file

For example: “Build an Android Compose screen using the current SceneView API that
loads my GLB, shows loading and failure states, and supports orbit and zoom.”
Specify the platform, model URL or asset path, and the interaction you need.

The Claude marketplace plugin supplies Android and Web skills. Skills are instructions;
MCP exposes tools and is configured separately with `claude mcp add` above.

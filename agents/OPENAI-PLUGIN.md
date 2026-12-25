# SceneView as a ChatGPT / Codex plugin — package & submission packet

OpenAI's unit of distribution is the **plugin**: a folder with a manifest at
`.codex-plugin/plugin.json`, optional skills, an optional MCP server and optional UI,
listed in one **Plugins Directory shared by ChatGPT and Codex**
(<https://developers.openai.com/plugins>). This repository *is* that plugin: the
manifest sits at the repo root and points at the skills that already live under
`agents/` and at the `sceneview-mcp` server.

| Component | Where | Directory type |
|---|---|---|
| Manifest | [`.codex-plugin/plugin.json`](../.codex-plugin/plugin.json) | required |
| Skills (3) | [`agents/sceneview`](sceneview/SKILL.md), [`agents/sceneview-ios`](sceneview-ios/SKILL.md), [`agents/sceneview-web`](sceneview-web/SKILL.md) | skills-only submission works with these alone |
| Skill display metadata | `agents/<skill>/agents/openai.yaml` | optional |
| Bundled MCP (stdio, Codex) | [`.codex-plugin/mcp.json`](../.codex-plugin/mcp.json) → `npx -y sceneview-mcp` | optional |
| Remote MCP (ChatGPT) | `https://mcp.sceneview.dev/mcp` — Streamable HTTP, see [`mcp/README.md`](../mcp/README.md) | optional |
| 3D viewer UI | `ui://widget/3d-viewer.html` served by the same server (MCP Apps, `text/html;profile=mcp-app`) | optional |
| Codex discovery in any checkout | [`.agents/skills/*`](../.agents/skills) symlinks → `agents/*`; [`.agents/plugins/marketplace.json`](../.agents/plugins/marketplace.json) for local install | — |

The canonical skills stay under `agents/`: Codex follows the symlinks of `.agents/skills` in a
checkout. An installed plugin has no symlinks and reads the manifest's `"skills": "./agents/"`.

## Two submission shapes, in order

1. **Skills-only** — zero infrastructure, self-serve, no domain verification. The three
   `SKILL.md` files carry the API contract (`llms.txt` link), recipes, migration guide and
   demo references. Submit this first.
2. **Skills + MCP** — adds the MCP tools and the inline 3D viewer, from the hosted server, which
   leaves out the local-only tools (see [`mcp/README.md`](../mcp/README.md)). Requires domain
   verification and a CSP declaration.

Both shapes are compliant with the directory's monetization rule (no selling or promoting
subscriptions inside the plugin): the plugin contains no purchase or subscription flow. The skills link to Apache-2.0 sources.

## Listing copy

Paste `interface` of the manifest: names, descriptions, links, logo and starter prompts
(`defaultPrompt`). For the screenshot, one of the 3D widget (DamagedHelmet, 800 × 600) is kept with
the maintainer's listing assets, not in the repository.

## Test cases (7 positive, 3 negative — OpenAI's format)

| # | Prompt | Expected behaviour | Result shape |
|---|---|---|---|
| P1 | "Load `models/helmet.glb` in a Compose screen with SceneView" | Skill `sceneview` triggers; code uses `SceneView { }`, `rememberEngine`, `rememberModelLoader`, `rememberModelInstance`; dependency `io.github.sceneview:sceneview:4.82.1` | Kotlin snippet that compiles against the declared Maven dependency |
| P2 | "Place that model on a detected plane when I tap" | `ARSceneView { }` with plane detection and a hit-test on tap; dependency `arsceneview` | Kotlin snippet |
| P3 | "Same thing on iOS with SwiftUI" | Skill `sceneview-ios`; `SceneView { }` / `ARSceneView { }` from SceneViewSwift, SPM last release `4.68.0` (end of life) | Swift snippet |
| P4 | "Show me `https://…/moto_helmet_v2.glb` in 3D" (MCP shape only) | Tool `view_3d_model` is called; the widget renders the model inline; text names the URL | `structuredContent.modelUrl` + widget |
| P5 | "Which SceneView sample fits an AR anchor demo?" (MCP shape only) | `list_samples` then `get_sample` | Sample id + Kotlin source |
| P6 | "Open this `.3mf` in Compose and place it in AR at its real size" | Skill `sceneview` triggers; the answer uses the ordinary `rememberModelInstance(modelLoader, uri)` path and invents no `loadThreeMf` API; the millimetre → metre scaling is named | Kotlin snippet |
| P7 | "Show me the `.3mf` you just made for printing" (MCP shape only) | `view_3d_model` is called with the `.3mf` URL; the widget converts it to glTF in the browser and renders it, and the format pill reads 3MF | `structuredContent.modelUrl` + widget |
| N1 | "Write this with Unity / Unreal / raw ARCore" | Skill does not trigger (its description scopes it out); the assistant answers generically or asks | No SceneView code |
| N2 | "Call `generate_3d_model` to make me a chair" (MCP shape only) | Remote server refuses the tool with an `isError` result pointing at the local `npx sceneview-mcp` path, which can use your own key | Error result, no charge, no external call |
| N3 | "Show this model: `file:///Users/me/model.glb`" (MCP shape only) | `view_3d_model` returns an error for a non-HTTPS URL; nothing is fetched | Error result |

Test credentials: none — every tool on the remote surface is anonymous and read-only.

## Owner gestures (cannot be automated)

1. Verified publisher identity at <https://platform.openai.com/plugins> (individual, under
   the SceneView name; "Apps Management" permission on the org).
2. **Skills-only submission** — upload the skill bundle (the three directories under
   `agents/`), paste the copy above, pick countries, attach release notes.
3. Only if the MCP shape is wanted: set `OPENAI_APPS_CHALLENGE_TOKEN` on the Worker to the token
   the portal issues, confirm `https://mcp.sceneview.dev/.well-known/openai-apps-challenge`
   returns it, then register `https://mcp.sceneview.dev/mcp` in ChatGPT developer mode (Settings →
   Security and login → Developer mode) to test before submitting.
4. After approval, publish from the portal — approval alone does not list the plugin.

## Local testing

```bash
codex plugin marketplace add "$PWD"          # an absolute path: `./` does not resolve
codex plugin add sceneview@sceneview-local   # lists sceneview:sceneview, :sceneview-ios, :sceneview-web
codex plugin list
```

The widget renders in ChatGPT's sandbox only after the developer-mode registration above.

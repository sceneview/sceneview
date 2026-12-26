# SceneView agent skills — registry & submission

This directory ships the SceneView SDK as **agent skills** and **project rule
files** for AI coding assistants. Each skill is a self-contained `SKILL.md`
(with `references/`) that an agent loads to get the API contract, recipes, and
migration guide for one SceneView platform.

For the user-facing per-tool setup page (Claude Code, Codex, Cursor, Gemini CLI,
and `AGENTS.md` tools), see [`docs/docs/ai-agents.md`](../docs/docs/ai-agents.md)
(published at <https://sceneview.dev/docs/ai-agents/>).

## User-project rule files and extension context

Files intended for developers to copy into their own repositories (or loaded
automatically by an installed extension):

| File | Target tool | Notes |
|---|---|---|
| [`agents/cursor/sceneview.mdc`](cursor/sceneview.mdc) | Cursor | Copy to `.cursor/rules/sceneview.mdc` (`globs: **/*.kt, **/*.kts`, `alwaysApply: false`). Root `.cursorrules` remains for contributors working in this repo. |
| [`agents/AGENTS-snippet.md`](AGENTS-snippet.md) | Any `AGENTS.md` tool (Junie, Cline, Copilot, Windsurf, …) and Gemini CLI | Drop-in block (< 60 lines) to paste into a project's `AGENTS.md` / `CLAUDE.md` / `GEMINI.md`. Also loaded by [`gemini-extension.json`](../gemini-extension.json) via `contextFileName` when installed with `gemini extensions install https://github.com/sceneview/sceneview`. |

The Kotlin snippets in `agents/sceneview/SKILL.md`, `agents/cursor/sceneview.mdc`,
and `agents/AGENTS-snippet.md` are extracted by `tools/extract-doc-snippets.js`
and compiled in CI by `:snippets-check`. Their Maven coordinates are kept in sync
with `gradle.properties` by `.claude/scripts/sync-versions.sh`.

## Skills in this directory

| Skill | Platform | Install script |
|---|---|---|
| [`sceneview`](sceneview/SKILL.md) | Android — Jetpack Compose + Filament + ARCore | `.claude/scripts/install-sceneview-skill.sh` |
| [`sceneview-ios`](sceneview-ios/SKILL.md) | Apple — end of life at 4.68.0; retained SwiftUI + RealityKit reference | `.claude/scripts/install-sceneview-ios-skill.sh` |
| [`sceneview-web`](sceneview-web/SKILL.md) | Web — Filament.js (WebGL2/WASM) + WebXR | `.claude/scripts/install-sceneview-web-skill.sh` |

All three are Apache-2.0 (see each `SKILL.md` frontmatter `license` field) and
available in this repository; the Apple skill documents the end-of-life 4.68.0 package ([DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md)). Android and web skills are maintained by the [`sceneview`](https://github.com/sceneview) org.

## Local install

Each script of the table copies its skill to `~/.android/cli/skills/xr/<skill>/`, the registry of
the Android CLI (`bash .claude/scripts/install-sceneview-skill.sh`). `android skills list` then
shows it. Run the script again after a pull.

`bash .claude/scripts/check-sceneview-skill.sh` checks the three skills against the library source
(frontmatter, API identifiers, demo files). Run it by hand: no CI job does.

## OpenAI Plugins Directory (ChatGPT + Codex)

The same three skills ship as an OpenAI **plugin** — the manifest is
[`.codex-plugin/plugin.json`](../.codex-plugin/plugin.json) at the repo root, and
Codex discovers the skills in any checkout through the
[`.agents/skills/`](../.agents/skills) symlinks. Each skill carries its display
metadata in `agents/<skill>/agents/openai.yaml`. Listing copy, starter prompts, test
cases and the owner gestures for the submission portal live in
[`OPENAI-PLUGIN.md`](OPENAI-PLUGIN.md).

## Antigravity plugin

The Android and web skills and the `sceneview-mcp` server ship as one Antigravity
plugin in [`plugins/antigravity/sceneview/`](../plugins/antigravity/sceneview).
Antigravity loads a plugin from its own folder only, so that folder is generated
from `agents/sceneview`, `agents/sceneview-web` and `.claude-plugin/plugin.json` by
`tools/sync-antigravity-plugin.sh`; CI fails when it is out of date. Install:

```
agy plugin install https://github.com/sceneview/sceneview/tree/main/plugins/antigravity/sceneview
```

## Claude Code plugin

The Android and web skills ship in the `sceneview` plugin of the
[`sceneview/claude-marketplace`](https://github.com/sceneview/claude-marketplace)
repository. The plugin carries skills only and starts no server; add the MCP
server separately (`claude mcp add sceneview -- npx -y sceneview-mcp`):

```
/plugin marketplace add sceneview/claude-marketplace
/plugin install sceneview@sceneview
```

The marketplace holds copies of `SKILL.md` and `references/` (not the Codex-only
`agents/openai.yaml`). Its `scripts/sync-plugin-versions.sh` diffs them against
this directory on `main`, and `--fix` refreshes them, so an edit here reaches the
plugin through a marketplace PR. Contributor commands live in a separate plugin
there, `sceneview-contrib`.

## Hosted MCP server

`https://mcp.sceneview.dev/mcp` serves `sceneview` and `sceneview-web` through the MCP
[Skills extension](https://modelcontextprotocol.io/extensions/skills/overview).
`mcp/scripts/generate-skills.js` embeds `SKILL.md` and `references/` from this directory
at build time, so an edit here goes live with the next deploy of the Worker. Over MCP,
links resolve from the skill's root folder: write `references/recipes.md`, also inside
a reference file. `metadata` values must be strings. `mcp/src/hosted.test.ts` checks both.

## Cursor plugin

[`.cursor-plugin/plugin.json`](../.cursor-plugin/plugin.json) makes the repository
root a Cursor plugin: the `sceneview` and `sceneview-web` skills, the
[`agents/cursor/sceneview.mdc`](cursor/sceneview.mdc) rule and the `sceneview-mcp`
server ([`.cursor-plugin/mcp.json`](../.cursor-plugin/mcp.json)). The manifest
validates against `schemas/plugin.schema.json` in
[`cursor/plugins`](https://github.com/cursor/plugins), and
`.claude/scripts/sync-versions.sh` keeps its version on `VERSION_NAME` with the
Claude Code and Codex manifests.

Listing it in the official Cursor Marketplace is an owner gesture: the form at
<https://cursor.com/marketplace/publish> (reviewed by hand; a listed plugin is
pinned to a commit and does not follow `main` on its own).

## Google `android-cli` registry

`android skills add sceneview` would need the skill in Google's hosted registry, which had no public
submission flow in CLI v0.7. A request was filed in Google's Issue Tracker
([#1082](https://github.com/sceneview/sceneview/issues/1082), closed).

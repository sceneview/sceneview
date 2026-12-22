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

## Local install (primary distribution)

The primary, supported way to use these skills is the **local install** — each
script copies the skill into the Android CLI skill registry at
`~/.android/cli/skills/xr/<skill>/`:

```bash
bash .claude/scripts/install-sceneview-skill.sh         # sceneview (Android)
bash .claude/scripts/install-sceneview-ios-skill.sh     # sceneview-ios
bash .claude/scripts/install-sceneview-web-skill.sh     # sceneview-web
```

After install, `android skills list` shows each skill under the `xr` category.
Re-run a script after pulling new commits to refresh the installed copy.

`bash .claude/scripts/check-sceneview-skill.sh` validates all three skills
against the live library source (frontmatter, API identifiers, demo refs) and
runs manually; the CI workflows that used to invoke it have been removed.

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

## Google `android-cli` registry submission (#1082)

Getting the skills into Google's **hosted** `android-cli` skill registry would
make `android skills add sceneview` Just Work for every agent-tool user, with
no repo clone. This is a **parallel track** — the local install stays primary
and is never blocked on the registry outcome.

### Submission packet

The submission packet for the `sceneview` Android skill (the first candidate —
iOS and web follow once the Android one is accepted):

- **Skill name:** `sceneview`
- **Category:** `xr`
- **Content:** [`agents/sceneview/SKILL.md`](sceneview/SKILL.md) + everything
  under [`agents/sceneview/references/`](sceneview/references/).
- **License:** Apache-2.0 (declared in the `SKILL.md` frontmatter).
- **Source of truth:** <https://github.com/sceneview/sceneview> — `llms.txt`
  and the demos under `samples/android-demo/`.
- **Maintenance contact:** the `sceneview` org
  (<https://github.com/sceneview>); issues at
  <https://github.com/sceneview/sceneview/issues>.
- **Drift check:** `check-sceneview-skill.sh` validates the skill against the
  library source; maintainers run it by hand before each plugin release.

### Submission steps

The `android-cli` docs at
<https://developer.android.com/tools/agents/android-cli> do **not** yet
describe a public skill-submission flow (verified for CLI v0.7). Until Google
publishes one, the submission proceeds through Google's issue tracker:

1. Confirm no public flow has appeared — re-check the `android-cli` docs page
   and `android skills --help` for an `add`/`publish`/`submit` verb.
2. File a feature request on Google's Issue Tracker under the Android Studio /
   developer-tools component (start at
   <https://issuetracker.google.com/issues/new?component=2091212>), titled
   e.g. *"Add `sceneview` 3D/AR skill to the android-cli hosted skill
   registry"*, attaching the submission packet above.
3. Link this `REGISTRY.md` and the repo so reviewers can inspect the skill,
   its references, and the CI drift guard.
4. Once accepted, repeat for `sceneview-ios` and `sceneview-web`.

### Status

| Skill | Registry status |
|---|---|
| `sceneview` | Pending — submission filed via Issue Tracker; awaiting a public `android-cli` registry flow |
| `sceneview-ios` | Retained reference — package end of life at 4.68.0 |
| `sceneview-web` | Not yet submitted — follows `sceneview` acceptance |

Update this table and [issue #1082](https://github.com/sceneview/sceneview/issues/1082)
as the submission progresses (accepted / pending / declined).

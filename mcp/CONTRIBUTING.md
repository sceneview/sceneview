# Contributing to `sceneview-mcp`

This document covers the day-to-day mechanics specific to the MCP package.
For project-wide guidelines (commit style, multi-platform sync, release
flow) see the repo-root [`CONTRIBUTING.md`](../CONTRIBUTING.md).

---

## Generated files — never hand-edit

The scripts of `scripts/` write `src/generated/` from the sources below. `npm install`,
`npm run build`, `npm test` and `npm publish` run them all: edit the source, and commit nothing
else but `version.ts`.

| `src/generated/` | `scripts/` | Source |
|---|---|---|
| `llms-txt.ts` | `generate-llms-txt.js` | `llms.txt` |
| `api-surface.ts` | `embed-api-surface.js` | `api-surface/sceneview-api.kt` |
| `symbols.ts` | `generate-symbols.js` | `<module>/api/<module>.api` and the Kotlin sources |
| `recipes.ts` | `generate-recipes.js` | `samples/recipes/*.md` |
| `android-starter.ts` | `generate-android-starter.js` | `samples/android-starter`, `tools/consumer-floor` |
| `model-catalog.ts` | `generate-model-catalog.js` | `assets/catalog.json`, `assets/manifest.json` |
| `skills.ts` (hosted Worker only) | `generate-skills.js` | `agents/sceneview`, `agents/sceneview-web` |
| `version.ts` (committed) | `generate-version.js` | `mcp/package.json`, `gradle.properties`, `gradle/libs.versions.toml`, `flutter/sceneview_flutter/README.md`, `SceneViewSwift/Sources` |

---

## Tests

```bash
cd mcp
npm test
```

`scripts/bundle.js` puts the server and the packages it uses in one file.
`src/package-files.test.ts` checks that this file answers from an empty folder.

---

## Publishing

`sceneview-mcp` is on its own version track: it is published from
`mcp/package.json`'s version, never from the SDK's `VERSION_NAME`. The
`publish-mcp` job in [`release.yml`](../.github/workflows/release.yml) is the
only thing that can publish it — npm Trusted Publishing accepts one workflow
per package, and that workflow is `release.yml`.

To ship the MCP between SDK releases, merge the `mcp/package.json` bump
(`manifest.json`, `server.json` and the root `gemini-extension.json` move with
it — `src/packaging.test.ts` holds them together), then dispatch the release
workflow on `main`, scoped to the MCP:

```bash
gh workflow run release.yml --ref main -f mcp_only=true
```

`mcp_only=true` skips every other publisher (Maven Central, `sceneview-web`,
React Native, pub.dev), the SPM check, the API-docs job and the GitHub Release:
`publish-mcp` is the only job that can publish. Without the input, a dispatch
on `main` publishes every package whose version is not on its registry yet —
the SDK too, on a `main` whose `VERSION_NAME` is bumped but not tagged.

A dispatch on any ref other than `main` or a `v*` tag publishes nothing: the
guard job every publisher needs is skipped there. That holds for a branch that
carries this version of `release.yml`; a dispatch runs the workflow file of the
ref it is sent to.

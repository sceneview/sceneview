# Contributing to `sceneview-mcp`

This document covers the day-to-day mechanics specific to the MCP package.
For project-wide guidelines (commit style, multi-platform sync, release
flow) see the repo-root [`CONTRIBUTING.md`](../CONTRIBUTING.md).

---

## Generated files — never hand-edit, never commit

Four files under `src/generated/` are **build artefacts**, recreated from
their sources by the npm lifecycle scripts — never edited by hand:

| File | Generator | Source | Committed? | Purpose |
|---|---|---|---|---|
| `src/generated/llms-txt.ts`  | `scripts/generate-llms-txt.js` | repo-root `llms.txt`          | **No** — `.gitignore`d | Embeds the full SceneView API reference as a TS string constant so the gateway (which runs on Cloudflare Workers and has no filesystem) and the stdio npm package both ship a byte-identical bundle. |
| `src/generated/recipes.ts`   | `scripts/generate-recipes.js`  | `../samples/recipes/*.md`     | **No** — `.gitignore`d | Embeds the CI-compiled Android recipes (title, prompt, demo id, GitHub URL, first `## Android` Kotlin block) so `get_sample` and `list_samples` serve the single source of truth without runtime filesystem reads. |
| `src/generated/skills.ts`    | `scripts/generate-skills.js`   | `../agents/sceneview`, `../agents/sceneview-web` | **No** — `.gitignore`d | Embeds the skills (`SKILL.md` + `references/`) the hosted Worker serves through the MCP Skills extension. Not in the npm tarball. |
| `src/generated/version.ts`   | `scripts/generate-version.js`  | `package.json` + `../gradle.properties` | Yes | Snapshots the MCP package version and the SceneView SDK version (`VERSION_NAME`) at build time so the MCP server advertises the *actually-published* numbers — never a hardcoded stale literal. |

`src/generated/llms-txt.ts` is **not committed to git** (issue #1928). It
embeds the entire ~230 KB root `llms.txt` as a single string literal, so a
committed copy produced a guaranteed merge conflict on *every* parallel PR
that also touched `llms.txt` — even when the `llms.txt` edits were in
non-overlapping sections. It is now generated fresh by the npm lifecycle:

- `prebuild` → runs before `npm run build`
- `prepare` → runs after `npm install` **and** before `npm publish`
- `test` → regenerates before `vitest run`

So a clean checkout has the file the moment you run `npm install`, and the
published tarball always ships the freshly-generated `dist/generated/llms-txt.js`.

### Editing the LLMs bundle

There is **no manual regen step and nothing to commit**. Edit the
repo-root `llms.txt`; the build regenerates `src/generated/llms-txt.ts`
from it automatically. If you want to inspect the result locally:

```bash
cd mcp
npm run build   # the prebuild hook runs scripts/generate-llms-txt.js, then tsc
```

### The docs mirror

`docs/docs/llms.txt` is not committed. It is `.gitignore`d and written from
root `llms.txt` at docs-build time, by the "Mirror root llms.txt into docs"
step in `.github/workflows/docs.yml`, so the mkdocs site serves the same bytes
as the raw GitHub URL LLM clients fetch and there is nothing that can drift.

Nothing checks this. An earlier version of this section credited
`.claude/scripts/check-llms-drift.sh`, run by `quality-gate.sh` and a `ci.yml`
`quality-gate` job; the scripts and the job all went with the local harness in
#3244 and nothing replaced them. `.gitignore` is what keeps a committed copy
from reappearing.

`src/generated/llms-txt.ts` no longer needs a drift check: being generated
fresh on every build, publish and test run, it cannot drift from root
`llms.txt`.

---

## Tests

```bash
cd mcp
npm test
```

`vitest run` covers ~1800 unit tests including the bundle round-trip
(`src/generated.test.ts`) and the npm package check
(`src/package-files.test.ts`): `scripts/bundle.js` puts the server and the packages it uses in one
file, and that file must answer from an empty folder. The `pretest` step regenerates both
files so a stale local checkout never masks a real drift.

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

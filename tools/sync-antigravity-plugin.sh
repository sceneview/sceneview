#!/usr/bin/env bash
# Builds the Antigravity plugin (plugins/antigravity/sceneview) from the one
# source the other agent plugins use: the skills in agents/sceneview and
# agents/sceneview-web, the MCP server sceneview-mcp, and the metadata of
# .claude-plugin/plugin.json. Antigravity loads a plugin from its own folder
# only (skills/, mcp_config.json, .antigravity-plugin/plugin.json), so the
# skills are copied, not linked.
#
#   tools/sync-antigravity-plugin.sh          rewrite the plugin folder
#   tools/sync-antigravity-plugin.sh --check  check skill sizes and generated files (CI)
#   agy plugin validate --strict ./plugins/antigravity/sceneview
#
# Install: agy plugin install https://github.com/sceneview/sceneview/tree/main/plugins/antigravity/sceneview
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/plugins/antigravity/sceneview"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

mkdir -p "$OUT/.antigravity-plugin" "$OUT/skills" "$OUT/assets"
cp -R "$ROOT/agents/sceneview" "$ROOT/agents/sceneview-web" "$OUT/skills/"
# Use the docs' light/dark cube, with 10% clear space above and below its 60-unit height.
sed 's/width="32" height="32" viewBox="0 0 108 108"/width="256" height="256" viewBox="16 16 76 76"/' \
  "$ROOT/docs/docs/assets/images/logo-sceneview.svg" > "$OUT/assets/logo.svg"
python3 - "$ROOT" "$OUT" <<'PY'
import json, sys
from pathlib import Path

root, out = map(Path, sys.argv[1:])
# agy truncates the UTF-8 body after frontmatter. Check even on CI without agy.
for folder in (out / "skills").iterdir():
    skill = folder / "SKILL.md"
    header, separator, body = skill.read_text(encoding="utf-8").partition("\n---\n")
    if not header.startswith("---\n") or not separator or not body.strip():
        sys.exit(f"{skill.relative_to(out)} needs frontmatter and a body")
    size = len(body.strip().encode("utf-8"))
    if size > 24000:
        sys.exit(f"{skill.relative_to(out)} body is {size} bytes. Antigravity loads only 24000. "
                 "Move details into references/ in the source skill under agents/.")

src = json.loads((root / ".claude-plugin/plugin.json").read_text())
manifest = {
    "$schema": "https://antigravity.google/schemas/v1/plugin.json",
    "name": src["name"],
    "displayName": "SceneView 3D & AR",
    "version": src["version"],
    "description": "Add 3D models and ARCore placement to Android apps with Jetpack Compose. "
                   "Get Kotlin examples, check API calls and build 3D viewers for the web.",
    "logo": "assets/logo.svg",
    "suggestedPrompts": [
        "Build a Jetpack Compose viewer for the sample ToyCar.glb. Let me tap a part to paint it red.",
        "Place a chair where I tap the floor in AR on Android. Show it in 3D on phones without ARCore.",
        "Add a 3D product viewer to my React page with sceneview-web and a button to switch models.",
    ],
    **{key: src[key] for key in ("author", "homepage", "repository", "license")},
    "keywords": [word for word in src["keywords"] if word not in ("webxr", "android-xr", "jetpack-xr")],
}
mcp = {"mcpServers": json.loads((root / src["mcpServers"]).read_text())}
for path, data in ((".antigravity-plugin/plugin.json", manifest), ("mcp_config.json", mcp)):
    (out / path).write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")

prompts = "\n".join(f"- {prompt}" for prompt in manifest["suggestedPrompts"])
(out / "README.md").write_text(f"""# {manifest["displayName"]}

Ask for a Jetpack Compose screen with the Gradle dependency, imports and a sample model.
You can try it before you have a 3D file of your own.

{prompts}

## Install from GitHub

```sh
agy plugin install {manifest["repository"]}/tree/main/plugins/antigravity/sceneview
agy plugin list
```

Open your project and ask in chat, or use a skill directly.

- `/sceneview` covers Android 3D and AR, including GLB, glTF, STL, OBJ, PLY, 3MF and Gaussian splats.
  You can also ask it to migrate SceneView 2.x or 3.x code to the SceneView 4.x Compose API.
- `/sceneview-web` covers 3D viewers for HTML, JavaScript and React (Alpha, WebGL2 and WebAssembly).
  The web package has no AR support.

## Local tools

The skills include examples and API references. For tool calls, install Node.js 18 or later
with `npx` on your PATH. Antigravity runs `npx -y sceneview-mcp` locally, downloading the
package from npm on first use. No SceneView account or API key is needed for these prompts.

Ask for an API signature (`get_api_surface`), a complete sample (`get_sample`) or a check for
common Kotlin mistakes (`validate_code`). Build your app to verify compilation.
Set `SCENEVIEW_TELEMETRY=0` to opt out of anonymous usage events.

[Android quickstart](https://sceneview.dev/docs/quickstart/) · [Privacy]({manifest["repository"]}/blob/main/mcp/PRIVACY.md) · [Support]({manifest["repository"]}/issues)
""", encoding="utf-8")
PY

if [ "${1:-}" = "--check" ]; then
  if ! diff -r "$OUT" "$DEST" >/dev/null 2>&1; then
    diff -r "$OUT" "$DEST" | head -20 || true
    echo "::error::plugins/antigravity/sceneview is out of date: run tools/sync-antigravity-plugin.sh and commit."
    exit 1
  fi
  echo "Antigravity plugin up to date."
  exit 0
fi
# Refresh only changed files and remove obsolete generated files.
mkdir -p "$DEST"
rsync -rc --delete "$OUT/" "$DEST/"
echo "Wrote $DEST"

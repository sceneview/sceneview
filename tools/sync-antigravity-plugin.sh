#!/usr/bin/env bash
# Builds the Antigravity plugin (plugins/antigravity/sceneview) from the one
# source the other agent plugins use: the skills in agents/sceneview and
# agents/sceneview-web, the MCP server sceneview-mcp, and the metadata of
# .claude-plugin/plugin.json. Antigravity loads a plugin from its own folder
# only (skills/, mcp_config.json, .antigravity-plugin/plugin.json), so the
# skills are copied, not linked.
#
#   tools/sync-antigravity-plugin.sh          rewrite the plugin folder
#   tools/sync-antigravity-plugin.sh --check  fail if it is out of date (CI)
#
# Install: agy plugin install https://github.com/sceneview/sceneview/tree/main/plugins/antigravity/sceneview
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/plugins/antigravity/sceneview"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

mkdir -p "$OUT/.antigravity-plugin" "$OUT/skills" "$OUT/assets"
cp -R "$ROOT/agents/sceneview" "$ROOT/agents/sceneview-web" "$OUT/skills/"
cp "$ROOT/branding/exports/logo/logo-256.png" "$OUT/assets/logo.png"
python3 - "$ROOT" "$OUT" <<'PY'
import json, sys
root, out = sys.argv[1], sys.argv[2]
src = json.load(open(f"{root}/.claude-plugin/plugin.json"))
manifest = {k: v for k, v in src.items() if k not in ("skills", "mcpServers")}
manifest["logo"] = "assets/logo.png"
mcp = {"mcpServers": {"sceneview": {"command": "npx", "args": ["-y", "sceneview-mcp"]}}}
for path, data in ((f"{out}/.antigravity-plugin/plugin.json", manifest), (f"{out}/mcp_config.json", mcp)):
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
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
rm -rf "$DEST"
mkdir -p "$(dirname "$DEST")"
cp -R "$OUT" "$DEST"
echo "Wrote $DEST"

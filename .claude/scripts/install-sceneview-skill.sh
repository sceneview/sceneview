#!/usr/bin/env bash
# Copies a SceneView agent skill into the Android CLI registry, where AI agents find it with
# `android skills list` (category `xr`). A copy, not a link: android CLI v0.7 does not follow
# symlinks there. Run it again after a `git pull` to refresh the installed skill.
#
# Usage:
#   bash .claude/scripts/install-sceneview-skill.sh           # install (copy)
#   bash .claude/scripts/install-sceneview-skill.sh --uninstall
#
# install-sceneview-ios-skill.sh and install-sceneview-web-skill.sh call it with their skill.

set -euo pipefail

SKILL="sceneview"
case "${1:-}" in sceneview-ios|sceneview-web) SKILL="$1"; shift ;; esac
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SRC="$(cd "$SCRIPT_DIR/../.." && pwd)/agents/$SKILL"
DST="$HOME/.android/cli/skills/xr/$SKILL"
say() { echo "[install-$SKILL-skill] $*"; }

# shellcheck source=lib/android-cli.sh
source "$SCRIPT_DIR/lib/android-cli.sh"   # finds `android` in ~/.local/bin too

action="install"
for arg in "$@"; do
  case "$arg" in
    --uninstall) action="uninstall" ;;
    -h|--help) sed -n '2,10p' "$0"; exit 0 ;;
    *) echo "Unknown arg: $arg" >&2; exit 2 ;;
  esac
done

if [[ ! -f "$SRC/SKILL.md" ]]; then
  say "$SRC/SKILL.md not found — wrong worktree?" >&2
  exit 1
fi

if [[ "$action" == uninstall ]]; then
  if [[ -e "$DST" || -L "$DST" ]]; then
    rm -rf "$DST"
    say "removed $DST"
  else
    say "nothing to remove at $DST"
  fi
  exit 0
fi

mkdir -p "$(dirname "$DST")"
if [[ -e "$DST" || -L "$DST" ]]; then
  rm -rf "$DST"
fi
cp -R "$SRC" "$DST"
say "copied $SRC → $DST"
say "✓ SKILL.md installed at $DST/SKILL.md"
if ! android_cli_locate; then
  say "note: the \`android\` CLI is not installed yet — install it from https://developer.android.com/tools/agents/android-cli"
elif grep -qw "$SKILL" <<< "$("$ANDROID_CLI_BIN" --no-metrics skills list 2>/dev/null)"; then
  say "✓ \`android skills list\` shows '$SKILL'"
else
  say "note: '$SKILL' not visible in \`android skills list\` output — run it manually to confirm"
fi

#!/usr/bin/env bash
# Brings a release back to main: the CHANGELOG section, without the fragments it collected, and the
# new version numbers when main has older ones. It is written again on top of main as it is now, so it
# never conflicts and can be run twice. Pushes nothing.
#
#   back-to-main.sh <X.Y.Z> <commit of the release> <folder>      the folder becomes a worktree of main
source "$(dirname "$0")/../checks/lib.sh"
version="$1" release="$2" scripts="$PWD/.github/release"
if [ -n "${GITHUB_ACTIONS:-}" ]; then
  git config user.name 'github-actions[bot]'
  git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
fi
main="$(git rev-parse origin/main)"
base="$(git merge-base "$main" "$release")"
git worktree add --quiet -B "back-to-main/$version" "$3" "$main"
cd "$3"
if grep -q "^## v$version\b" CHANGELOG.md; then echo "main already has $version."; exit 0; fi

released="$(mktemp)"
git show "$release:CHANGELOG.md" > "$released"
VERSION="$version" RELEASED="$released" python3 - <<'PY'
import os, re
version, main = os.environ["VERSION"], open("CHANGELOG.md", encoding="utf-8").read()
released = open(os.environ["RELEASED"], encoding="utf-8").read()
section = re.search(rf"^## v{re.escape(version)}\b.*?(?=^## |\Z)", released, re.M | re.S)[0]
number = lambda text: tuple(map(int, text.split(".")))
older = next(m.start() for m in re.finditer(r"^## v(\d+\.\d+\.\d+)", main, re.M) if number(m[1]) < number(version))
open("CHANGELOG.md", "w", encoding="utf-8").write(main[:older] + section + main[older:])
PY
git log --format= --name-only --diff-filter=D --no-renames "$base..$release" -- 'changelog.d/*.md' | sort -u |
  while IFS= read -r fragment; do git rm -q --ignore-unmatch "$fragment"; done

whatsnew=samples/android-demo/whatsnew
if git cat-file -e "$release:$whatsnew/$version" 2>/dev/null; then
  git checkout "$release" -- "$whatsnew/$version"
  if git diff --quiet "$base" "$main" -- "$whatsnew/unreleased"; then git rm -rq --ignore-unmatch "$whatsnew/unreleased"; fi
fi

# main may already carry a later version, when an older line gets a fix.
current="$(sed -n 's/^VERSION_NAME=//p' gradle.properties)"
if [ "$(printf '%s\n' "$current" "$version" | sort -V | tail -1)" = "$version" ]; then
  sed -i.bak "s/^VERSION_NAME=.*/VERSION_NAME=$version/" gradle.properties && rm gradle.properties.bak
  node "$scripts/mcp-version.mjs" "$version" \
    "$(git show "$release:mcp/package.json" | python3 -c 'import json, sys; print(json.load(sys.stdin)["version"])')"
  bash .claude/scripts/sync-versions.sh --fix >/dev/null || true
  node mcp/packages/shared/generate-sceneview-version.mjs
  node tools/api-surface/generate.mjs --ref "$release" --version "$version"
fi
git add -A
git commit --quiet -m "release: $version, back on main"
git show --stat --format='%h %s' HEAD | tail -15

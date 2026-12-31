#!/usr/bin/env bash
# What needs no build: changelog fragments, generated files, and the tests of our own scripts.
# BASE is the commit the change starts from; without it, every changelog fragment is checked.
source "$(dirname "$0")/lib.sh"

fragments=()
while IFS= read -r file; do fragments+=("$file"); done < <(
  if [ -n "${BASE:-}" ]; then
    git cat-file -e "$BASE" 2>/dev/null || git fetch --quiet --depth=1 origin "$BASE"
    git diff --name-only --no-renames --diff-filter=AM "$BASE" HEAD -- 'changelog.d/*.md'
  else
    git ls-files 'changelog.d/*.md'
  fi | grep -vx 'changelog.d/README.md'
)
if [ "${#fragments[@]}" -gt 0 ]; then bash .claude/scripts/check-changelog-fragments.sh "${fragments[@]}"; fi

# Every place that shows the version shows the one of gradle.properties.
bash .claude/scripts/sync-versions.sh

# Generated files match their sources.
bash samples/android-demo/scripts/collate-demos.sh --check
node tools/generate-recipes-index.mjs --check
node tools/generate-gpt-knowledge.js --check
bash tools/sync-antigravity-plugin.sh --check
bash .claude/scripts/check-web-filamat-abi.sh

# The scripts that release, publish and check.
if ! command -v actionlint >/dev/null; then
  curl -fsSL --retry 3 -o "$RUNNER_TEMP/actionlint.tar.gz" \
    https://github.com/rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_linux_amd64.tar.gz
  echo "8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8  $RUNNER_TEMP/actionlint.tar.gz" | sha256sum -c -
  tar -xzf "$RUNNER_TEMP/actionlint.tar.gz" -C "$RUNNER_TEMP" actionlint
  PATH="$RUNNER_TEMP:$PATH"
fi
actionlint -ignore SC2086 -ignore SC2046
shellcheck --severity=warning --exclude=SC2164 .github/*.sh .github/checks/*.sh .github/release/*.sh .github/scripts/*.sh
for test in .github/scripts/test_*.py .github/release/test_*.py tools/test_a*.py tools/test_demo_tools.py tools/test_generate_sitemap.py tools/test_split_blend_glb.py \
  samples/android-demo/src/test/python/test_*.py .claude/scripts/store-sync/test/test_*.py; do
  python3 "$test"
done
node --test .github/release/*.test.mjs tools/test-recipes-index.mjs tools/test-recipe-pages.mjs
bash .github/scripts/test-pages-build-ensure.sh
bash .claude/scripts/test-sync-versions-agent-rules.sh
bash .claude/scripts/test-sync-versions-eol.sh
bash .claude/scripts/test-validate-demo-assets.sh

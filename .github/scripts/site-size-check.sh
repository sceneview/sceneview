#!/usr/bin/env bash
# Fail a release whose API docs would push sceneview.github.io past the
# budget below GitHub Pages' documented 1 GB limit (#5587). The site reached
# 4.46 GB once, and Pages builds then failed at random.
#
# Usage: site-size-check.sh TREE_JSON API_DIR [LIMIT_BYTES]
#   TREE_JSON    GET /repos/sceneview/sceneview.github.io/git/trees/main?recursive=1
#   API_DIR      the api/sceneview/ tree about to be deployed
#   LIMIT_BYTES  default 950000000 (950 MB)
# Published total = every file of the live site outside api/sceneview/,
# plus API_DIR, which replaces the live api/sceneview/. An unreadable
# listing (API error) is a warning: the size cannot be measured. A truncated
# one fails: GitHub truncates past 100,000 entries, ten times today's site.
set -euo pipefail
tree="${1:?TREE_JSON}"
api="${2:?API_DIR}"
limit="${3:-950000000}"

if ! jq -e '.tree | type == "array"' "$tree" >/dev/null 2>&1; then
  echo "::warning::Could not read the site's file listing; size not checked."
  exit 0
fi
if [ "$(jq -r '.truncated' "$tree")" = "true" ]; then
  echo "::error::sceneview.github.io has over 100,000 files (its git tree listing is truncated), far past its usual size: check it against GitHub Pages' 1 GB limit before releasing (#5587)."
  exit 1
fi
sum() { jq -r "[.tree[] | select(.type == \"blob\") | select($1) | .size] | add // 0 | tostring" "$tree" | awk '{ printf "%.0f\n", $1 }'; }
outside=$(sum '(.path | startswith("api/sceneview/")) | not')
models=$(sum '.path | startswith("models/")')
new_api=$(find "$api" -type f -exec wc -c {} + | awk '$2 != "total" { s += $1 } END { printf "%.0f\n", s }')
total=$((outside + new_api))
mb() { awk -v b="$1" 'BEGIN { printf "%.0f MB", b / 1000000 }'; }
echo "Published site after this deploy: $(mb "$total") (API $(mb "$new_api"), rest $(mb "$outside"), models/ $(mb "$models")); limit $(mb "$limit")."
if [ "$total" -gt "$limit" ]; then
  echo "::error::sceneview.github.io would be $(mb "$total"), over the $(mb "$limit") budget under GitHub Pages' 1 GB limit. The next thing to move out is models/ ($(mb "$models")), to R2 (#5587)."
  exit 1
fi

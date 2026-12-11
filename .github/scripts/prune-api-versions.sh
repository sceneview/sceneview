#!/usr/bin/env bash
# Keep `latest/` and the newest patch of the last KEEP_MINORS minor versions
# under the API reference folder; delete every other version folder.
#
# Why (#5587): sceneview.github.io reached 4.46 GB, 3.8 GB of it 66 Dokka
# snapshots under api/sceneview/, and GitHub Pages documents a 1 GB limit.
# Page builds started failing at random. release.yml deployed with
# `keep_files: true`, so no deploy ever removed an old version.
#
# Usage: prune-api-versions.sh API_DIR KEEP_MINORS [CURRENT_VERSION]
#   API_DIR          e.g. site-repo/api/sceneview
#   KEEP_MINORS      number of minor versions to keep (>= 1)
#   CURRENT_VERSION  the version published as latest/: every folder of its
#                    minor is deleted (latest/ documents it), and the
#                    KEEP_MINORS minors kept are the ones before it
# Only folders named MAJOR.MINOR.PATCH are candidates: `latest/` and anything
# else is left alone. Prints one `keep` or `delete` line per version folder.
set -euo pipefail

dir="${1:?API_DIR}"
keep="${2:?KEEP_MINORS}"
current="${3:-}"
case "$keep" in ''|*[!0-9]*) echo "KEEP_MINORS must be a positive integer" >&2; exit 2 ;; esac
[ "$keep" -ge 1 ] || { echo "KEEP_MINORS must be at least 1" >&2; exit 2; }
[ -d "$dir" ] || { echo "no such directory: $dir" >&2; exit 2; }
[ -d "$dir/latest" ] || { echo "refusing to prune: $dir/latest is missing" >&2; exit 2; }

versions="$(for d in "$dir"/*/; do basename "$d"; done |
  grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -V || true)"
[ -n "$versions" ] || exit 0
current_minor=""
if [ -n "$current" ]; then
  echo "$current" | grep -qE '^[0-9]+\.[0-9]+\.[0-9]+$' || { echo "CURRENT_VERSION must be MAJOR.MINOR.PATCH" >&2; exit 2; }
  current_minor="${current%.*}"
fi

# Newest patch of each minor, for the last KEEP_MINORS minors.
# Archives are minors older than the current release: a newer numbered
# folder (an out-of-order deploy) is never kept, and never takes a slot.
cur_major="${current_minor%.*}"; cur_min="${current_minor#*.}"
kept="$(echo "$versions" | awk -F. -v has="${current_minor:+1}" -v M="${cur_major:-0}" -v m="${cur_min:-0}" '
  has && ($1 + 0 > M + 0 || ($1 + 0 == M + 0 && $2 + 0 >= m + 0)) { next } { best[$1"."$2] = $0; if (!seen[$1"."$2]++) order[++n] = $1"."$2 }
  END { for (i = 1; i <= n; i++) print best[order[i]] }' | sort -V | tail -n "$keep")"

echo "$versions" | while read -r v; do
  if echo "$kept" | grep -qxF "$v"; then
    echo "keep   $v"
  else
    echo "delete $v"
    rm -rf "${dir:?}/$v"
  fi
done

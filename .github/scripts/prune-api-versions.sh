#!/usr/bin/env bash
# Keep only `latest/` and the newest patch of the last KEEP_MINORS minor
# versions under the API reference folder; delete every other version folder.
#
# Why (#5587): sceneview.github.io reached 4.46 GB, 3.8 GB of it 66 Dokka
# snapshots under api/sceneview/, and GitHub Pages documents a 1 GB limit.
# Page builds started failing at random. release.yml deployed with
# `keep_files: true`, so no deploy ever removed an old version.
#
# Usage: prune-api-versions.sh API_DIR KEEP_MINORS [ALWAYS_KEEP_VERSION]
#   API_DIR              e.g. site-repo/api/sceneview
#   KEEP_MINORS          number of minor versions to keep (>= 1)
#   ALWAYS_KEEP_VERSION  a version folder never deleted (the one just deployed,
#                        even when it is a patch of an older minor)
# Only folders named MAJOR.MINOR.PATCH are candidates: `latest/` and anything
# else is left alone. Prints one `keep` or `delete` line per version folder.
set -euo pipefail

dir="${1:?API_DIR}"
keep="${2:?KEEP_MINORS}"
always="${3:-}"
case "$keep" in ''|*[!0-9]*) echo "KEEP_MINORS must be a positive integer" >&2; exit 2 ;; esac
[ "$keep" -ge 1 ] || { echo "KEEP_MINORS must be at least 1" >&2; exit 2; }
[ -d "$dir" ] || { echo "no such directory: $dir" >&2; exit 2; }
[ -d "$dir/latest" ] || { echo "refusing to prune: $dir/latest is missing" >&2; exit 2; }

versions="$(for d in "$dir"/*/; do basename "$d"; done |
  grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -V || true)"
[ -n "$versions" ] || exit 0

# Newest patch of each minor, for the last KEEP_MINORS minors.
kept="$(echo "$versions" | awk -F. '{ best[$1"."$2] = $0; if (!seen[$1"."$2]++) order[++n] = $1"."$2 }
  END { for (i = 1; i <= n; i++) print best[order[i]] }' | sort -V | tail -n "$keep")"

echo "$versions" | while read -r v; do
  if [ "$v" = "$always" ] || echo "$kept" | grep -qxF "$v"; then
    echo "keep   $v"
  else
    echo "delete $v"
    rm -rf "${dir:?}/$v"
  fi
done

#!/usr/bin/env bash
# served.sh <X.Y.Z> <minutes> [release|prepare]
# Wait for every POM and, with 'release', the GitHub release page. Before publication,
# 'prepare' only determines whether this version already exists on Central.
set -euo pipefail
version="$1" end=$((SECONDS + $2 * 60)) mode="${3:-}"

check_file() {
  local url="$1" purl="${2:-}" code source mirror="" published=false
  local sources=("$url")
  if [[ -n "$purl" ]]; then
    mirror="${url/repo1.maven.org/maven-central.storage-download.googleapis.com}"
    sources+=("${url/repo1.maven.org/repo.maven.apache.org}" "$mirror")
    if [[ "$mode" != prepare && ${PUBLISHED_PURLS:-} == *"\"$purl\""* ]]; then
      published=true
    fi
  fi
  while :; do
    for source in "${sources[@]}"; do
      # Only a 429 advances to the next source. Prefer the publisher over a lagging mirror.
      if [[ "$source" == "$mirror" && "$published" == true ]]; then
        echo "::warning::Both endpoints answered 429 for $url. Central confirmed $purl as PUBLISHED."
        return
      fi
      code="$(curl -sSIL --max-time 20 -o /dev/null -w '%{http_code}' "$source")" || code=000
      if [[ "$code" != 429 ]]; then break; fi
      echo "$source answers 429."
    done
    # A lagging mirror must never tell prepare to publish the same version twice.
    if [[ "$mode" == prepare && "$code" == 404 && "$source" != "$mirror" ]]; then
      echo "maven=new" >> "$GITHUB_OUTPUT"
      return
    fi
    if [[ "$code" == 200 ]]; then
      echo "$source is there."
      if [[ "$mode" == prepare ]]; then echo "maven=published" >> "$GITHUB_OUTPUT"; fi
      return
    fi
    # Once a download check actually failed, only a successful download can clear it.
    published=false
    if (( SECONDS >= end )); then echo "::error::$source answers $code. Cannot verify $version."; exit 1; fi
    echo "$source answers $code, waiting."
    sleep 30
  done
}

for module in sceneview arsceneview sceneview-core sceneview-compose; do
  check_file "https://repo1.maven.org/maven2/io/github/sceneview/$module/$version/$module-$version.pom" \
    "pkg:maven/io.github.sceneview/$module@$version"
  if [[ "$mode" == prepare ]]; then break; fi
done
if [[ "$mode" == release ]]; then check_file "https://github.com/sceneview/sceneview/releases/tag/v$version"; fi

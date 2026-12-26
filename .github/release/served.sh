#!/usr/bin/env bash
# Waits until anyone can download SceneView <X.Y.Z>: Maven Central answers 200 for the libraries and,
# with `release`, GitHub has the release page. Red after <minutes>: whatever names a version waits for
# this, so that the site never shows a line of Gradle that does not work yet.
#
#   served.sh <X.Y.Z> <minutes> [release]
set -euo pipefail
version="$1" end=$((SECONDS + $2 * 60))
urls=()
for module in sceneview arsceneview sceneview-core sceneview-compose; do
  urls+=("https://repo1.maven.org/maven2/io/github/sceneview/$module/$version/$module-$version.pom")
done
if [ "${3:-}" = release ]; then urls+=("https://github.com/sceneview/sceneview/releases/tag/v$version"); fi
for url in "${urls[@]}"; do
  until code="$(curl -sSIL --max-time 20 -o /dev/null -w '%{http_code}' "$url")" && [ "$code" = 200 ]; do
    if [ $SECONDS -ge $end ]; then echo "::error::$url answers ${code:-nothing}: $version is not there for everybody."; exit 1; fi
    echo "$url answers ${code:-nothing}, waiting."
    sleep 30
  done
  echo "$url is there."
done

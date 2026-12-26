#!/usr/bin/env bash
# The public API of the published modules is the one in their .api files, on every target
# (Android, JS, iOS), and detekt accepts the library code.
source "$(dirname "$0")/lib.sh"
gradle apiCheck || {
  echo "::error::If this API change is intended, run './gradlew apiDump' and commit the .api files (CONTRIBUTING.md, Public API changes)."
  exit 1
}
gradle :sceneview:detekt :arsceneview:detekt :sceneview-core:detekt :sceneview-compose:detekt :sceneview-web:detekt

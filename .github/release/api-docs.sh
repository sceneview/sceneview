#!/usr/bin/env bash
# The API reference of sceneview and arsceneview (Dokka), at sceneview.dev/api/sceneview/<X.Y.Z>.
#
#   api-docs.sh build <folder>
#   api-docs.sh deploy <folder> <X.Y.Z> <checkout of sceneview.github.io>     DRY_RUN=true pushes nothing
source "$(dirname "$0")/../checks/lib.sh"
case "$1" in
  build)
    gradle :sceneview:dokkaGenerateHtml :arsceneview:dokkaGenerateHtml --no-configuration-cache
    mkdir -p "$2"
    for module in sceneview arsceneview; do
      [ -f "$module/build/dokka/html/index.html" ] || { echo "::error::Dokka wrote no $module/build/dokka/html/index.html"; exit 1; }
      cp -r "$module/build/dokka/html" "$2/$module"
    done
    python3 tools/add-dokka-navigation.py "$2/sceneview" "$2/arsceneview"
    ;;
  deploy)
    python3 tools/prune_dokka.py "$4" "$3" "$2/sceneview" "$2/arsceneview"
    bash .github/scripts/push-site.sh "$4" "deploy: API docs for v$3"
    ;;
esac

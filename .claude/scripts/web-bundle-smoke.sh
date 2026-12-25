#!/usr/bin/env bash
# Builds the production Kotlin/JS bundle (what npm and the CDN ship), puts it next to the
# filament.js/.wasm it was compiled against, and runs the bundle specs in headless Chromium.
# jsTest stubs Filament, so it cannot see a crash in the real init path (#2410).
#
# Usage: bash .claude/scripts/web-bundle-smoke.sh
# Exit: 0 it boots and renders, 1 the bundle is broken, 2 no node/npm/npx on this machine.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$REPO_ROOT"

# ─── Tooling ───────────────────────────────────────────────────────────────
# Without this, `set -e` would exit 127, which reads like "the bundle is broken".
for tool in node npm npx; do
  command -v "$tool" >/dev/null 2>&1 || {
    echo "[web-bundle-smoke] CANNOT RUN: '$tool' is not available." >&2
    echo "  This smoke test drives Playwright through npm; without node it cannot" >&2
    echo "  run. That is a tooling gap, not a defect in the web bundle." >&2
    exit 2
  }
done

WEBDIR="samples/web-demo"
STAGE="$WEBDIR/site/kotlin-bundle"
BUNDLE_OUT="sceneview-web/build/kotlin-webpack/js/productionExecutable/sceneview-web.js"
FILAMENT_DIR="build/js/node_modules/filament"

log() { printf '[web-bundle-smoke] %s\n' "$*"; }

# 1. Build the production bundle (the artifact that actually ships).
log "building :sceneview-web:jsBrowserProductionWebpack"
./gradlew :sceneview-web:jsBrowserProductionWebpack --console=plain

[[ -f "$BUNDLE_OUT" ]] || { echo "[web-bundle-smoke] FATAL: bundle not produced at $BUNDLE_OUT" >&2; exit 1; }

# 2. Stage bundle + version-matched filament.js/.wasm beside the fixture page.
#    filament.js resolves filament.wasm relative to its own URL, so all three
#    must sit together in $STAGE (the fixture index.html + splat.html are checked
#    in there).
mkdir -p "$STAGE"
cp "$BUNDLE_OUT" "$STAGE/sceneview-web.js"
if [[ -f "$FILAMENT_DIR/filament.js" && -f "$FILAMENT_DIR/filament.wasm" ]]; then
  cp "$FILAMENT_DIR/filament.js" "$STAGE/filament.js"
  cp "$FILAMENT_DIR/filament.wasm" "$STAGE/filament.wasm"
else
  echo "[web-bundle-smoke] FATAL: version-matched filament not found under $FILAMENT_DIR" >&2
  echo "  (the Kotlin/JS build downloads it — did the gradle build above succeed?)" >&2
  exit 1
fi
log "staged: $(cd "$STAGE" && ls -1 sceneview-web.js filament.js filament.wasm | tr '\n' ' ')"

# 3. Ensure Playwright + chromium. `@playwright/test` + `http-server` are
#    already declared devDependencies, so a plain `npm install` materialises
#    them WITHOUT rewriting package.json/lock (no `--save-dev`, which would dirty
#    the tree with an incidental version bump).
log "ensuring Playwright + chromium ($WEBDIR)"
(
  cd "$WEBDIR"
  npm install --no-audit --no-fund >/dev/null 2>&1
  npx playwright install chromium --with-deps >/dev/null 2>&1 \
    || npx playwright install chromium >/dev/null 2>&1
)

# 4. Run the bundle specs. playwright.config.ts starts http-server on :8080 (WEB_DEMO_URL
#    overrides it). They skip themselves when the bundle is not staged, so the Playwright leg of
#    render-tests.yml skips them: this script is what really runs them.
log "running tests/kotlin-bundle.spec.ts + tests/splat-bundle.spec.ts + tests/threemf-bundle.spec.ts"
( cd "$WEBDIR" && npx playwright test \
    tests/kotlin-bundle.spec.ts tests/splat-bundle.spec.ts tests/threemf-bundle.spec.ts )

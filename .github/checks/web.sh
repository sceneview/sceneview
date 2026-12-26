#!/usr/bin/env bash
# sceneview-web: unit tests, then the real bundle in a browser, then the packed npm package in Vite and webpack.
source "$(dirname "$0")/lib.sh"
node --test tools/test-web-*.cjs
gradle :sceneview-core:jsTest :sceneview-web:jsTest
ran_tests sceneview-core/build/test-results/jsBrowserTest sceneview-web/build/test-results/jsBrowserTest
bash .claude/scripts/web-bundle-smoke.sh
cd sceneview-web
npm ci --ignore-scripts --no-audit --no-fund
npm test

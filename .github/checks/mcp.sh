#!/usr/bin/env bash
# The MCP server and its packages: API signatures, lint, types, tests.
source "$(dirname "$0")/lib.sh"
# On a release commit the signatures come from the commit itself: its tag does not exist yet.
version="$(sed -n 's/^VERSION_NAME=//p' gradle.properties)"
ref=(--ref HEAD)
if git ls-remote --exit-code --tags origin "v$version" >/dev/null; then ref=(); else export API_SURFACE_REF=HEAD; fi
node tools/api-surface/generate.mjs --check "${ref[@]}"
(cd tools/api-surface && npm test)

cd mcp
npm ci --no-audit --no-fund
node scripts/generate-recipes.js --check
npm run lint
npm run build
npm test
for package in automotive gaming healthcare interior rerun; do
  npx vitest run --root "packages/$package"
done
# The packed server starts and answers. A release tries it on Windows and macOS too.
bash ../.github/release/npm-packages.sh "$(mktemp -d)" mcp

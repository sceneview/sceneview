#!/usr/bin/env bash
# The MCP server and its packages: API signatures, lint, types, tests.
source "$(dirname "$0")/lib.sh"
# The signatures are those of the version this checkout says it is, not of the newest one: a release
# turned every open branch red. On a release commit they come from the commit: it has no tag yet.
version="$(sed -n 's/^VERSION_NAME=//p' gradle.properties)"
export API_SURFACE_REF="v$version"
git ls-remote --exit-code --tags origin "v$version" >/dev/null || API_SURFACE_REF=HEAD
node tools/api-surface/generate.mjs --check --ref "$API_SURFACE_REF"
(cd tools/api-surface && npm test)

cd mcp
npm ci --no-audit --no-fund
node scripts/generate-recipes.js --check
npm run lint
npm run build
npm test
npx vitest run --root packages/rerun
# The packed server starts and answers. A release tries it on Windows and macOS too.
bash ../.github/release/npm-packages.sh "$(mktemp -d)" mcp

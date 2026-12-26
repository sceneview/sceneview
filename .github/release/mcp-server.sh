#!/usr/bin/env bash
# Deploys the hosted server, mcp.sceneview.dev, with the sceneview-mcp of this commit, then asks it for
# its version. PUBLISH other than `true` only builds the Worker. Without CLOUDFLARE_API_TOKEN it warns
# and says which command to run by hand.
source "$(dirname "$0")/../checks/lib.sh"
cd mcp
npm ci --no-audit --no-fund
npm run build
npx wrangler deploy --dry-run
[ "${PUBLISH:-}" = true ] || exit 0

version="$(node -p 'require("./package.json").version')"
live() { curl -fsS --max-time 20 https://mcp.sceneview.dev/health | jq -r .version; }
if [ "$(live || true)" = "$version" ]; then echo "mcp.sceneview.dev already runs $version."; exit 0; fi
if [ -z "${CLOUDFLARE_API_TOKEN:-}" ]; then
  message="mcp.sceneview.dev still runs $(live || echo nothing), not $version: the repository has no CLOUDFLARE_API_TOKEN. By hand, on this commit: cd mcp && npm ci && npm run deploy"
  echo "::warning::$message"
  echo "$message" >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi
npx wrangler deploy
for _ in $(seq 1 12); do
  if [ "$(live || true)" = "$version" ]; then echo "mcp.sceneview.dev runs $version."; exit 0; fi
  sleep 10
done
echo "::error::mcp.sceneview.dev does not answer $version two minutes after its deployment."
exit 1

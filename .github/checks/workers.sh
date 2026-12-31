#!/usr/bin/env bash
# The three Cloudflare Workers.
source "$(dirname "$0")/lib.sh"
for worker in telemetry-worker tools/ask-ar-proxy; do
  (cd "$worker" && npm ci --no-audit --no-fund && npx tsc --noEmit && npx vitest run --maxWorkers=2)
done
(cd tools/sketchfab-proxy && npm test)

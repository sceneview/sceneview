#!/usr/bin/env bash
# Every page of the web demo in Chromium.
source "$(dirname "$0")/lib.sh"
cd samples/web-demo
npm ci --no-audit --no-fund
npx playwright install --with-deps chromium
npx playwright test

#!/usr/bin/env bash
# The Kotlin that people copy compiles: docs, README, llms.txt, recipes, and what the MCP server answers.
source "$(dirname "$0")/lib.sh"
node tools/check-doc-signatures.mjs
out="$(mktemp -d)"
(
  cd mcp
  npm ci --no-audit --no-fund
  npx tsx packages/shared/emit-kotlin-templates.ts --out "$out/templates"
  npx tsx packages/shared/emit-tool-answers.ts --out "$out/answers"
)
gradle :snippets-check:compileDebugKotlin -PmcpTemplatesDir="$out/templates" -PmcpAnswersDir="$out/answers"

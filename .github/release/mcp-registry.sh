#!/usr/bin/env bash
# Lists the published sceneview-mcp in the MCP Registry (registry.modelcontextprotocol.io).
source "$(dirname "$0")/../checks/lib.sh"
cd mcp
read -r name version < <(node -p 'const s = require("./server.json"); `${encodeURIComponent(s.name)} ${s.version}`')
if curl -fsS --retry 3 -o /dev/null "https://registry.modelcontextprotocol.io/v0/servers/$name/versions/$version" 2>/dev/null; then
  echo "$version is already listed."; exit 0
fi
curl -fsSL --retry 3 -o "$RUNNER_TEMP/mcp-publisher.tar.gz" \
  https://github.com/modelcontextprotocol/registry/releases/download/v1.8.8/mcp-publisher_linux_amd64.tar.gz
echo "09f1fa70ee146b640584274a1a6b2b8a0310b05d4321fa9224e6df6a016d67f4  $RUNNER_TEMP/mcp-publisher.tar.gz" | sha256sum -c -
tar -xzf "$RUNNER_TEMP/mcp-publisher.tar.gz" -C "$RUNNER_TEMP" mcp-publisher
"$RUNNER_TEMP/mcp-publisher" login github-oidc
"$RUNNER_TEMP/mcp-publisher" publish

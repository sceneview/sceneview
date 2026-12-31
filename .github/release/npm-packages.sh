#!/usr/bin/env bash
# Packs the npm packages once, installs the files in a new project and uses them there.
#
#   npm-packages.sh <folder> web mcp      or one of the two
source "$(dirname "$0")/../checks/lib.sh"
mkdir -p "$1"
out="$(cd "$1" && pwd)"
root="$PWD"
work="$(mktemp -d)"
shift

for package in "$@"; do
  case "$package" in
    web)
      gradle :sceneview-web:jsBrowserProductionWebpack
      (cd sceneview-web && npm ci --ignore-scripts --no-audit --no-fund)
      bash sceneview-web/npm/assemble-package.sh "$(sed -n 's/^VERSION_NAME=//p' gradle.properties)" "$work/web"
      (cd "$work/web" && npm pack --pack-destination "$out")
      ;;
    mcp) (cd mcp && npm ci --no-audit --no-fund && npm pack --pack-destination "$out") ;;
  esac
done

mkdir "$work/project" && cd "$work/project"
npm init -y >/dev/null
npm install --no-audit --no-fund "$out"/*.tgz

for package in "$@"; do
  case "$package" in
    web)
      [ "$(node -p "JSON.parse(require('fs').readFileSync('node_modules/sceneview-web/package.json')).version")" = "$(sed -n 's/^VERSION_NAME=//p' "$root/gradle.properties")" ]
      # The bundle draws in a browser, where the `web` check tries it; here, every entry point must be there.
      node -e '
        const fs = require("fs"), dir = "node_modules/sceneview-web/", p = JSON.parse(fs.readFileSync(dir + "package.json"));
        const files = (v) => typeof v === "string" ? [v] : Object.values(v ?? {}).flatMap(files);
        const missing = [p.main, p.types, ...files(p.exports)].filter((f) => f && !f.includes("*") && !fs.existsSync(dir + f));
        if (missing.length) throw new Error("sceneview-web lacks " + missing);
        console.log("sceneview-web", p.version, "has its entry points")'
      ;;
    mcp)
      # `mcp-starts` of release.yml does the same on the other systems and versions of Node.
      node "$root/mcp/scripts/check-start.mjs" npx sceneview-mcp
      ;;
  esac
done
ls -l "$out"

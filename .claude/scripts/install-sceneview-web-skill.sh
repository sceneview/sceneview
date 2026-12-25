#!/usr/bin/env bash
# Installs agents/sceneview-web: bash .claude/scripts/install-sceneview-web-skill.sh [--uninstall]
exec bash "$(dirname "${BASH_SOURCE[0]}")/install-sceneview-skill.sh" sceneview-web "$@"

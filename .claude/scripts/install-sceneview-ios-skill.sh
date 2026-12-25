#!/usr/bin/env bash
# Installs agents/sceneview-ios: bash .claude/scripts/install-sceneview-ios-skill.sh [--uninstall]
exec bash "$(dirname "${BASH_SOURCE[0]}")/install-sceneview-skill.sh" sceneview-ios "$@"

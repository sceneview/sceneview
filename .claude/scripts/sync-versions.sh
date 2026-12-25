#!/usr/bin/env bash
# Check every version string the repository carries, or rewrite the stale ones with --fix.
# release-fast.yml and the docs call this name; the rules are in sync_versions.py.
set -euo pipefail
command -v python3 >/dev/null || { echo "sync-versions: python3 is required" >&2; exit 2; }
exec python3 "$(dirname "${BASH_SOURCE[0]}")/sync_versions.py" "$@"

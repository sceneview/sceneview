#!/usr/bin/env bash
# Commits and pushes a checkout of sceneview/sceneview.github.io. The site and the API reference are
# pushed by two workflows into separate folders, so a push that comes second goes on top of the first.
#
#   push-site.sh <checkout> <message>      DRY_RUN=true does everything but the push
set -euo pipefail
cd "$1"
git config user.name 'github-actions[bot]'
git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
git add -A
if git diff --cached --quiet; then echo "Nothing new to deploy."; exit 0; fi
git diff --cached --shortstat
git commit --quiet -m "$2"
bytes="$(git ls-tree -rl HEAD | awk '{sum += $4} END {printf "%.0f", sum}')"
echo "The site weighs $bytes bytes."
[ "$bytes" -le "${MAX_BYTES:-1000000000}" ] || { echo "::error::GitHub Pages stops at 1 GB."; exit 1; }
if [ "${DRY_RUN:-}" = true ]; then git push --dry-run origin HEAD:main; exit; fi
for _ in 1 2 3 4 5; do
  if git push origin HEAD:main; then exit 0; fi
  git pull --rebase origin main
done
exit 1

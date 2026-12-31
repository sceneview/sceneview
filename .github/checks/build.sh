#!/usr/bin/env bash
# Every Android module and sample compiles, with the assets and credits they ship.
source "$(dirname "$0")/lib.sh"
# On main this check writes the Gradle cache that every other run restores, so it first downloads
# the dependencies of every module.
if [ "${GITHUB_REF:-}" = refs/heads/main ]; then
  gradle --init-script .github/actions/setup-gradle/warm-gradle-cache.gradle warmCiGradleCache --no-configuration-cache
fi
gradle assembleDebug
bash tools/fetch-assets.sh --check --scope android --scope tv
python3 .claude/scripts/generate-credits.py --check

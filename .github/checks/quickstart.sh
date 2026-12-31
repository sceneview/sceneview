#!/usr/bin/env bash
# What a reader of docs/docs/quickstart.md does, on the published release: Google's current new-project
# template, untouched, with the dependency line and the file copied from the page. The template moves
# with the Android CLI, so a requirement that it does not meet shows up here.
source "$(dirname "$0")/lib.sh"
work="$(mktemp -d)"
curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh | bash
export PATH="$HOME/.local/bin:$PATH"
for module in sceneview arsceneview; do
  android create --name=My3D --output="$work/$module" empty-activity
  python3 tools/consumer-floor/follow-quickstart.py "$work/$module" "$module"
  (cd "$work/$module" && bash "$OLDPWD/.github/scripts/retry-on-429.sh" ./gradlew :app:assembleDebug --stacktrace)
done

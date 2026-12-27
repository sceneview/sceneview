#!/usr/bin/env bash
# Changes the language of the running emulator: emulator_locale.sh fr-FR
#
# Android 11 has no command for it. The language is read when the framework starts, so this sets it and
# starts the framework again. It needs an image with root, such as google_apis.
set -euo pipefail

tag="${1:?usage: emulator_locale.sh <language>-<REGION>}"
[[ "$tag" =~ ^[a-z]{2}-[A-Z]{2}$ ]] || { echo "::error::A language looks like fr-FR, not '$tag'"; exit 1; }

timeout 60 adb root
timeout 60 adb wait-for-device
timeout 60 adb shell "setprop persist.sys.locale $tag; setprop sys.boot_completed 0; stop; start"
for _ in $(seq 1 150); do
  if [ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" = 1 ] &&
    timeout 10 adb shell am get-config 2>/dev/null | grep -q -- "${tag/-/-r}"; then
    sleep 20 # The launcher draws itself again.
    echo "The phone speaks $tag"
    exit 0
  fi
  sleep 2
done
echo "::error::The phone did not come back in $tag"
exit 1

#!/usr/bin/env bash
# Opens a 3D scene and an AR scene in the minified app of tools/consumer-floor, which has no R8 rule
# of its own: what SceneView's consumer rules forget crashes here.
# Runs inside ar-emulator-bench.yml: the emulator and ARCore are ready, $APK_DIR and $AR_OUT are set.
source "$(dirname "$0")/lib.sh"
package=io.github.sceneview.floor
adb uninstall "$package" >/dev/null 2>&1 || true
adb install -g "$APK_DIR/app-release.apk" || { echo infra > "$AR_OUT/verdict.txt"; exit 1; }

opens() { # <screen> <line that says it works> <seconds>
  local log="$AR_OUT/$1.txt" end=$((SECONDS + $3))
  adb logcat -c || true
  adb shell am start -S -W -n "$package/.MinifiedActivity" --es screen "$1"
  until adb logcat -d > "$log" && grep "Minified: $2" "$log"; do
    if grep -E "FATAL EXCEPTION|>>> $package <<<" "$log" || [ "$SECONDS" -gt "$end" ]; then
      adb exec-out screencap -p > "$AR_OUT/$1.png" || true
      grep -A30 -E "FATAL EXCEPTION|>>> $package <<<" "$log" || true
      echo "::error::The minified app does not open its $1 screen. The log is in the captures artifact."
      return 1
    fi
    sleep 5
  done
  for picture in 1 2 3 4; do  # The recorded camera moves on, and the model leaves the picture.
    adb exec-out screencap -p > "$AR_OUT/$1-$picture.png"
    sleep 3
  done
  adb logcat -d > "$log"
  adb shell pidof "$package" >/dev/null || { echo "::error::The $1 screen closed after it opened."; return 1; }
}
failed=0
opens 3d "3D works" 180 || failed=1
opens ar "AR works" 420 || failed=1
exit "$failed"

#!/usr/bin/env bash
# Plays one UX tour on the running emulator and films it: run-tour.sh <tour> <out-dir>
# <tour> is a .github/qa-tours/sceneview-demo-<tour>-complet.sh scenario (accueil | demos).
# Audit branch only (qa/ux-video-tours): never merged.
set -u
TOUR="$1"; OUT="$2"; mkdir -p "$OUT"
APK=$(ls apks/*x86_64*.apk apks/*universal*.apk apks/*.apk 2>/dev/null | grep -v androidTest | head -1)
echo "apk: $APK"
adb uninstall io.github.sceneview.demo.qa >/dev/null 2>&1
adb install "$APK" || { echo "install failed"; exit 1; }
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb shell screenrecord --bit-rate 6000000 --time-limit 180 /sdcard/tour.mp4 &
REC=$!
sleep 1
SORTIE="$OUT" APK="" timeout 175 bash ".github/qa-tours/sceneview-demo-$TOUR-complet.sh" > "$OUT/scenario.log" 2>&1
echo "scenario exit: $?"
kill -INT "$REC" 2>/dev/null; sleep 4; wait "$REC" 2>/dev/null
adb pull /sdcard/tour.mp4 "$OUT/tour-$TOUR.mp4" || true
adb logcat -d -b crash > "$OUT/crash.txt" 2>/dev/null || true
tail -40 "$OUT/scenario.log"
exit 0

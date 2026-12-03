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
# screenrecord stops at 180 s: record back-to-back segments, joined after the tour.
( i=0; while :; do i=$((i+1)); adb shell screenrecord --bit-rate 6000000 --time-limit 170 /sdcard/tour-$(printf %02d $i).mp4 || break; done ) &
REC=$!
sleep 1
SORTIE="$OUT" APK="" timeout 600 bash ".github/qa-tours/sceneview-demo-$TOUR-complet.sh" > "$OUT/scenario.log" 2>&1
echo "scenario exit: $?"
kill "$REC" 2>/dev/null; adb shell pkill -INT screenrecord; sleep 4
for f in $(adb shell ls /sdcard/ | tr -d '\r' | grep '^tour-[0-9]*\.mp4$' | sort); do adb pull "/sdcard/$f" "$OUT/$TOUR-$f"; done  # segments, joined locally
adb logcat -d -b crash > "$OUT/crash.txt" 2>/dev/null || true
tail -40 "$OUT/scenario.log"
exit 0

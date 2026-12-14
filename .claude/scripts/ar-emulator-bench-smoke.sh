#!/usr/bin/env bash
# ar-emulator-bench-smoke.sh — the `command` ar-emulator.yml passes to the
# reusable ar-emulator-bench.yml, so the bench is proven end to end the way
# ARMV or Will It Fit call it: their APK artifact in $APK_DIR, the clip in
# $AR_CLIP, captures in $AR_OUT, the emulator and ARCore already ready.
#
# Checks the plumbing, then replays one demo on the clip:
#   1. $APK_DIR holds the demo APK, $AR_CLIP is a non-empty file;
#   2. the debug demo copies its bundled clip into its own files dir (the shell
#      cannot write Android/data/<pkg> on API 30);
#   3. ar-pool replays that clip; after 45 s the screen must not report a
#      missing capability and the capture must not be empty.
set -uo pipefail
log() { echo "[bench-smoke] $*"; }
fail() { log "FAIL: $*"; exit 1; }

APK="$APK_DIR/android-demo-debug.apk"
[[ -f "$APK" ]] || APK="$(find "$APK_DIR" -name 'android-demo-debug.apk' | head -1)"
[[ -f "$APK" ]] || fail "no android-demo-debug.apk under APK_DIR=$APK_DIR"
[[ -s "$AR_CLIP" ]] || fail "AR_CLIP is missing or empty: $AR_CLIP"
log "apk $(basename "$APK"), clip $(wc -c < "$AR_CLIP" | tr -d ' ') bytes"

PKG=io.github.sceneview.demo.qa
# Uninstall first: every CI run signs with a fresh debug key, so `install -r` over an older build
# fails on the signature, and a piped `| tail -1` hid it: the old app was the one tested (ARMV,
# 02/12). A failed install is infrastructure, not an AR verdict.
timeout 60 adb uninstall "$PKG" >/dev/null 2>&1 || true
out=$(timeout 300 adb install -t "$APK" 2>&1 | tail -1); log "install: $out"
if [[ "$out" != *Success* ]]; then echo infra > "$AR_OUT/verdict.txt"; fail "install failed: $out"; fi
ACT="$PKG/io.github.sceneview.demo.MainActivity"
CLIP="/storage/emulated/0/Android/data/$PKG/files/ar-recordings/bundled-pixel9-sample.mp4"
timeout 30 adb shell pm grant "$PKG" android.permission.CAMERA

timeout 30 adb shell am start -n "$ACT" --es demo ar-rerun --es tab 1 >/dev/null
sleep 20
timeout 30 adb shell am force-stop "$PKG"

timeout 30 adb shell am start -n "$ACT" --es demo ar-pool --es ar_playback_file "$CLIP" >/dev/null
sleep 45
timeout 20 adb exec-out screencap -p > "$AR_OUT/ar-pool-45s.png"
timeout 30 adb shell uiautomator dump /sdcard/bench-ui.xml >/dev/null 2>&1
timeout 15 adb shell cat /sdcard/bench-ui.xml > "$AR_OUT/ar-pool-ui.xml" 2>/dev/null
timeout 30 adb shell am force-stop "$PKG"

[[ -s "$AR_OUT/ar-pool-45s.png" ]] || fail "empty capture"
grep -q "available on this device" "$AR_OUT/ar-pool-ui.xml" && fail "the demo reports a missing AR capability"
log "PASS: ar-pool-45s.png ($(wc -c < "$AR_OUT/ar-pool-45s.png" | tr -d ' ') bytes)"

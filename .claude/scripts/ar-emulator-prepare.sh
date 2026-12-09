#!/usr/bin/env bash
# ar-emulator-prepare.sh — make a booted x86_64 emulator ready for ARCore.
#
# 1. Waits for boot.
# 2. Checks the camera topology: ARCore opens the back camera at id 0, even for
#    a recorded-session replay. An AVD without `-camera-back virtualscene`
#    (only camera 1), or an API 34+ image (cameras 1 and 10), can never create
#    an ARCore session: every replay advances 0 frames. Fails loudly (exit 3)
#    instead of letting a harness report `skipped` behind a green job.
# 3. Installs Google Play Services for AR for the emulator (x86).
#
# Writes camera-dumpsys.txt and getprop.txt into $1 (default: ar-emulator-out).
# Used by ar-emulator-ci.sh (SceneView demo) and by the reusable
# ar-emulator-bench.yml (any app: ARMV, Will It Fit).

set -uo pipefail
OUT="${1:-ar-emulator-out}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mkdir -p "$OUT"
log() { echo "[ar-emulator-prepare] $*"; }

timeout 180 adb wait-for-device || { log "emulator never came online"; exit 2; }
for _ in $(seq 1 90); do
  [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" == "1" ]] && break
  sleep 2
done

adb shell dumpsys media.camera > "$OUT/camera-dumpsys.txt" 2>&1 || true
adb shell getprop > "$OUT/getprop.txt" 2>&1 || true
IDS="$(grep -oE '== Camera device [0-9]+' "$OUT/camera-dumpsys.txt" | grep -oE '[0-9]+$' | sort -u | tr '\n' ' ')"
log "camera ids: ${IDS:-none} · api $(adb shell getprop ro.build.version.sdk | tr -d '\r') · abi $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
if ! grep -qE '== Camera device 0\b' "$OUT/camera-dumpsys.txt"; then
  log "NO CAMERA 0: ARCore cannot create a session here (start the AVD with -camera-back virtualscene, API 27..33)."
  exit 3
fi

bash "$HERE/sideload-arcore.sh" || { log "ARCore sideload failed"; exit 2; }
adb shell dumpsys package com.google.ar.core | grep -m1 -E 'versionName' | sed 's/^ */[ar-emulator-prepare] arcore /'

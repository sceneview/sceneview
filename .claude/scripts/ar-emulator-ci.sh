#!/usr/bin/env bash
# ar-emulator-ci.sh — run the AR replay harness on a CI x86_64 emulator and
# fail unless ARCore really replayed the recording.
#
# Called once, as a single line, from the `script:` of
# ReactiveCircus/android-emulator-runner in `.github/workflows/ar-emulator.yml`
# (that action runs each script line in its own `sh -c`, so the logic lives
# here instead).
#
# Why a separate script from device-qa.sh's `ar` leg: that leg booted an AVD
# with no back camera. ARCore 1.57 refuses to create a session without camera
# id 0 ("supportsCameraApi: Unknown camera ID 0"), even for dataset playback,
# so every demo replayed 0 frames and was graded `skipped` while the job stayed
# green. This script proves the camera topology first, then demands a real
# `replayed` verdict: frames, a plane and an anchor.
#
# Usage: bash .claude/scripts/ar-emulator-ci.sh <out-dir> <demo-ids>
# Env:   AR_REQUIRE_REPLAYED (default 1) — exit 1 unless at least one demo is
#        `replayed` with a tracked plane and an anchor.
#        APK_DIR — directory holding android-demo-debug.apk and
#        android-demo-debug-androidTest.apk.

set -uo pipefail

OUT="${1:?out dir}"
DEMOS="${2:?demo ids}"
APK_DIR="${APK_DIR:-apks}"
REQUIRE="${AR_REQUIRE_REPLAYED:-1}"
mkdir -p "$OUT"

log() { echo "[ar-emulator-ci] $*"; }
summary() { [[ -n "${GITHUB_STEP_SUMMARY:-}" ]] && echo "$*" >> "$GITHUB_STEP_SUMMARY"; echo "$*"; }

timeout 180 adb wait-for-device || { log "emulator never came online"; exit 2; }
for _ in $(seq 1 90); do
  [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" == "1" ]] && break
  sleep 2
done

# 1. Camera topology. ARCore needs a back camera at id 0.
adb shell dumpsys media.camera > "$OUT/camera-dumpsys.txt" 2>&1 || true
adb shell getprop > "$OUT/getprop.txt" 2>&1 || true
CAMS="$(grep -oE 'Device [0-9]+ is open|== Camera HAL device [^ ]+|Camera ID: [0-9]+' "$OUT/camera-dumpsys.txt" | sort -u | tr '\n' ' ')"
NUM="$(grep -m1 -oE 'Number of camera devices: [0-9]+' "$OUT/camera-dumpsys.txt" || true)"
log "camera HAL: ${NUM:-?} — $CAMS"
GL="$(adb shell dumpsys SurfaceFlinger 2>/dev/null | grep -m1 -E 'GLES:' || true)"
log "renderer: $GL"

# 2. ARCore for emulator (x86).
bash .claude/scripts/sideload-arcore.sh || log "ARCore sideload failed"
adb shell dumpsys package com.google.ar.core | grep -m2 -E 'versionName|versionCode' | sed 's/^ */[ar-emulator-ci] arcore /'

# 3. The demo + test APKs (never installDebug: install the prebuilt files).
adb install -r -d "$APK_DIR/android-demo-debug.apk" || { log "demo APK install failed"; exit 2; }
adb install -r -d "$APK_DIR/android-demo-debug-androidTest.apk" || { log "test APK install failed"; exit 2; }

# 4. Film the run (screenrecord stops at 180 s; restart it in a loop).
adb shell 'rm -f /sdcard/ar-run-*.mp4' >/dev/null 2>&1 || true
(
  i=0
  while :; do
    adb shell screenrecord --bit-rate 4000000 --time-limit 170 "/sdcard/ar-run-$i.mp4" >/dev/null 2>&1 || break
    i=$((i + 1))
  done
) &
REC_PID=$!

# 5. The harness.
set +e
AR_SHARD_COUNT="${AR_SHARD_COUNT:-1}" ANDROID_SERIAL="$(adb get-serialno | tr -d '\r\n')" \
  bash .claude/scripts/ar-replay-qa.sh --no-install --demos "$DEMOS" --out "$OUT"
RC=$?

kill "$REC_PID" >/dev/null 2>&1
adb shell pkill -INT screenrecord >/dev/null 2>&1 || true
sleep 3
for f in $(adb shell 'ls /sdcard/ar-run-*.mp4 2>/dev/null' | tr -d '\r'); do
  adb pull "$f" "$OUT/" >/dev/null 2>&1 || true
done

# 5b. Rendering controls. The harness grades each demo at its first plane and
# measures coverage from projected bounds, not pixels, so the screenshots alone
# say whether Filament actually drew the camera feed and the model.
PKG=io.github.sceneview.demo.qa
ACT="$PKG/io.github.sceneview.demo.MainActivity"
CLIP="/storage/emulated/0/Android/data/$PKG/files/ar-recordings/bundled-pixel9-sample.mp4"
mkdir -p "$OUT/controls"
adb shell am force-stop "$PKG" >/dev/null 2>&1
adb shell am start -n "$ACT" --es demo model-viewer >/dev/null 2>&1
sleep 25; adb exec-out screencap -p > "$OUT/controls/3d-model-viewer-25s.png"
adb shell am force-stop "$PKG" >/dev/null 2>&1
adb shell am start -n "$ACT" --es demo ar-depth-occlusion --es ar_playback_file "$CLIP" >/dev/null 2>&1
sleep 20; adb exec-out screencap -p > "$OUT/controls/ar-depth-occlusion-20s.png"
sleep 25; adb exec-out screencap -p > "$OUT/controls/ar-depth-occlusion-45s.png"
adb shell am force-stop "$PKG" >/dev/null 2>&1

# 6. Verdict: the job is only green on a real replay.
SUM="$OUT/ar-qa-summary.json"
if [[ ! -f "$SUM" ]]; then
  summary "### AR emulator: no verdict (harness rc=$RC)"
  exit 1
fi
python3 - "$SUM" "$REQUIRE" "$RC" <<'PY'
import json, os, sys
path, require, rc = sys.argv[1], sys.argv[2] == "1", sys.argv[3]
d = json.load(open(path))
rows = ["| Demo | Verdict | Frames | First plane | Anchors | Models |", "|---|---|---|---|---|---|"]
good = 0
for e in d.get("demos", []):
    m = e.get("metrics") or {}
    rows.append(f"| {e.get('key', e.get('id'))} | {e.get('verdict')} | {e.get('replayedFrames')} | "
                f"{m.get('firstPlaneFrame')} | {m.get('trackedAnchors')} | {m.get('visibleModels')} |")
    if e.get("verdict") == "replayed" and (e.get("replayedFrames") or 0) > 0 \
            and m.get("firstPlaneFrame") is not None and (m.get("trackedAnchors") or 0) >= 1:
        good += 1
text = "\n".join([f"### AR replay on the emulator ({os.environ.get('AR_MATRIX_LABEL', '')})",
                  f"harness rc={rc} · replayed={d.get('replayed')} skipped={d.get('skipped')} "
                  f"failed={d.get('failed')} total={d.get('total')} · **replayed with plane + anchor: {good}**",
                  "", *rows])
print(text)
s = os.environ.get("GITHUB_STEP_SUMMARY")
if s:
    open(s, "a").write(text + "\n")
sys.exit(0 if (good > 0 or not require) else 1)
PY

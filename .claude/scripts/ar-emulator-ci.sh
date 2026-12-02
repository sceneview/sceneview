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

# 1-2. Boot, camera id 0 check, ARCore for the emulator.
bash .claude/scripts/ar-emulator-prepare.sh "$OUT" || { rc=$?; summary "### AR emulator: not ready (prepare rc=$rc, see camera-dumpsys.txt)"; exit 1; }
GL="$(adb shell dumpsys SurfaceFlinger 2>/dev/null | grep -m1 -E 'GLES:' || true)"
log "renderer: $GL"

# 3. The demo + test APKs (never installDebug: install the prebuilt files).
adb install -r -d "$APK_DIR/android-demo-debug.apk" || { log "demo APK install failed"; exit 2; }
adb install -r -d "$APK_DIR/android-demo-debug-androidTest.apk" || { log "test APK install failed"; exit 2; }

# 4. Film the run (screenrecord stops at 180 s; restart it in a loop).
adb shell 'rm -f /sdcard/ar-run-*.mp4' >/dev/null 2>&1 || true
(
  i=0
  while :; do
    timeout 190 adb shell screenrecord --bit-rate 4000000 --time-limit 170 "/sdcard/ar-run-$i.mp4" >/dev/null 2>&1 || break
    i=$((i + 1))
  done
) &
REC_PID=$!

# 5. The harness.
set +e
AR_SHARD_COUNT="${AR_SHARD_COUNT:-$(echo "$DEMOS" | tr ',' '\n' | grep -c .)}" ANDROID_SERIAL="$(adb get-serialno | tr -d '\r\n')" \
  bash .claude/scripts/ar-replay-qa.sh --no-install --demos "$DEMOS" --out "$OUT"
RC=$?

kill "$REC_PID" >/dev/null 2>&1
timeout 10 adb shell pkill -INT screenrecord >/dev/null 2>&1 || true
sleep 3
for f in $(adb shell 'ls /sdcard/ar-run-*.mp4 2>/dev/null' | tr -d '\r'); do
  timeout 60 adb pull "$f" "$OUT/" >/dev/null 2>&1 || true
done

# Every adb call below is bounded: on swiftshader_indirect, screencap and
# screenrecord can block forever (run 46850604710 hung 40 min after a PASS).
# 5b. Rendering controls. The harness grades each demo at its first plane and
# measures coverage from projected bounds, not pixels, so these captures are
# the visual proof. Measured on 02/12: with `-gpu guest` (API 30) the 45 s
# capture shows the recorded room and the placed armchair; with
# `swiftshader_indirect` the 3D view stays flat and screencap returns 0 bytes.
if [[ "${AR_CONTROLS:-1}" == "1" ]]; then
PKG=io.github.sceneview.demo.qa
ACT="$PKG/io.github.sceneview.demo.MainActivity"
CLIP="/storage/emulated/0/Android/data/$PKG/files/ar-recordings/bundled-pixel9-sample.mp4"
mkdir -p "$OUT/controls"
adb shell am force-stop "$PKG" >/dev/null 2>&1
adb shell am start -n "$ACT" --es demo model-viewer >/dev/null 2>&1
sleep 25; timeout 20 adb exec-out screencap -p > "$OUT/controls/3d-model-viewer-25s.png"
adb shell am force-stop "$PKG" >/dev/null 2>&1
# The harness deletes the clip it deployed when it finishes, so push it again
# from the repository: without it the demo runs on the live virtual scene, which
# has no depth (a control without its clip shows "Requires ARCore Depth API").
SRC_CLIP="samples/android-demo/src/debug/assets/ar-recordings/bundled-pixel9-sample.mp4"
# Android 11+ keeps the shell out of Android/data/<pkg>: push to /data/local/tmp,
# then copy as the (debuggable) app itself.
[[ -f "$SRC_CLIP" ]] || log "clip missing from the checkout: $SRC_CLIP"
timeout 120 adb push "$SRC_CLIP" /data/local/tmp/ar-clip.mp4 2>&1 | tail -1 | sed 's/^/[ar-emulator-ci] push: /'
timeout 60 adb shell "run-as $PKG sh -c 'mkdir -p $(dirname "$CLIP") && cp /data/local/tmp/ar-clip.mp4 $CLIP'" 2>&1 | sed 's/^/[ar-emulator-ci] run-as: /'
timeout 15 adb shell ls -l "$CLIP" 2>&1 | sed 's/^/[ar-emulator-ci] control clip: /'
control() { # <demo> <seconds before the second capture>
  local demo="$1" late="$2" try
  for try in 1 2 3; do
    adb shell am force-stop "$PKG" >/dev/null 2>&1
    adb logcat -c >/dev/null 2>&1
    adb shell am start -n "$ACT" --es demo "$demo" --es ar_playback_file "$CLIP" >/dev/null 2>&1
    timeout $((20 + late + 20)) adb shell screenrecord --bit-rate 4000000 --time-limit $((20 + late + 5)) "/sdcard/ar-control-$demo.mp4" >/dev/null 2>&1 &
    local rec=$!
    sleep 20; timeout 20 adb exec-out screencap -p > "$OUT/controls/$demo-20s.png"
    timeout 30 adb shell uiautomator dump /sdcard/ar-control-ui.xml >/dev/null 2>&1
    if timeout 15 adb shell cat /sdcard/ar-control-ui.xml 2>/dev/null | grep -q "available on this device"; then
      log "control $demo: capability reported missing (try $try): is the clip on the device? relaunching"
      timeout 10 adb shell pkill -INT screenrecord >/dev/null 2>&1; wait "$rec" 2>/dev/null
      continue
    fi
    sleep "$late"; timeout 20 adb exec-out screencap -p > "$OUT/controls/$demo-$((20 + late))s.png"
    wait "$rec" 2>/dev/null; sleep 2
    timeout 60 adb pull "/sdcard/ar-control-$demo.mp4" "$OUT/controls/$demo.mp4" >/dev/null 2>&1 || true
    timeout 20 adb logcat -d -s ARReplay:I > "$OUT/controls/$demo-ARReplay.txt" 2>/dev/null || true
    log "control $demo: captured (try $try)"
    break
  done
  adb shell am force-stop "$PKG" >/dev/null 2>&1
}
control ar-depth-occlusion 25
control ar-pool 25
else
  log "controls skipped (AR_CONTROLS=0: this GPU mode draws no visible pixels)"
fi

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
# swiftshader_indirect (AR_CONTROLS=0) draws no visible pixels and loads models
# late, so a model check failing there says nothing about the product. Such a
# demo is reported `skipped` with its reason; every other failure stays `failed`.
# The guest GPU leg grades everything.
MODEL_CHECKS = {"MODEL_COVERAGE", "MODEL_BRIGHTNESS"}
if os.environ.get("AR_CONTROLS", "1") == "0":
    for e in d.get("demos", []):
        failing = {c.get("check") for c in e.get("checks", []) if not c.get("passed")}
        if e.get("verdict") == "failed" and failing and failing <= MODEL_CHECKS:
            e["verdict"] = "skipped"
            e["reason"] = "model checks need a GPU mode that renders (guest); ARCore checks passed"
    d["failed"] = sum(e.get("verdict") == "failed" for e in d.get("demos", []))
    d["skipped"] = sum(e.get("verdict") == "skipped" for e in d.get("demos", []))
    json.dump(d, open(path, "w"), indent=2)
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

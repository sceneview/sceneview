#!/usr/bin/env bash
# ar-emulator-ci.sh — run the AR replay harness on a CI x86_64 emulator and
# fail unless ARCore really replayed the recording.
#
# Called once, as a single line, from the `script:` of
# ReactiveCircus/android-emulator-runner in `.github/workflows/ar-emulator-bench.yml`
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
#        `replayed` (real frames, every check of its set passed), none crashed
#        or failed, no harness shard was lost, every requested demo has a verdict,
#        and every non-`alive` demo advanced at least 5 frames (including
#        `skipped` demos). Each demo is graded on its own
#        checks (ARReplayHarnessTest.CHECKS: plane, anchor, model coverage and
#        brightness for the placement demos).
#        AR_FINAL_HOLD_MS (default 25000) — each demo keeps replaying this long
#        after grading; its last image goes into contact-sheet.png.
#        AR_CONTROLS (default 1) — the visual control captures; 0 in a GPU mode
#        that draws no visible pixels.
#        AR_MODEL_CHECKS_ADVISORY — read by ar-replay-qa.sh (model-only
#        failures become `skipped` with their reason).
#        APK_DIR — directory holding android-demo-debug.apk and
#        android-demo-debug-androidTest.apk.
#
# <out>/verdict.txt says which kind of outcome this was, for the workflow:
#   pass  — a real replay, every demo green;
#   fail  — a real AR verdict: a demo crashed or failed a check (no plane, no
#           anchor, model absent or dark), a session demo advanced fewer than
#           5 frames, or no demo replayed although the
#           emulator's camera and ARCore were proven ready;
#   infra — the bench never got to grade: emulator or camera not ready, APK
#           install failed, the harness left no summary or lost a shard. The
#           workflow retries once, then reports "not measured", never red.

set -uo pipefail

OUT="${1:?out dir}"
DEMOS="${2:?demo ids}"
APK_DIR="${APK_DIR:-apks}"
REQUIRE="${AR_REQUIRE_REPLAYED:-1}"
mkdir -p "$OUT"
verdict() { echo "$1" > "$OUT/verdict.txt"; }
verdict infra

log() { echo "[ar-emulator-ci] $*"; }
summary() { [[ -n "${GITHUB_STEP_SUMMARY:-}" ]] && echo "$*" >> "$GITHUB_STEP_SUMMARY"; echo "$*"; }

# 1-2. Boot, camera id 0 check, ARCore for the emulator.
bash .claude/scripts/ar-emulator-prepare.sh "$OUT" || { rc=$?; summary "### AR emulator: not ready (prepare rc=$rc, see camera-dumpsys.txt)"; exit 1; }
GL="$(adb shell dumpsys SurfaceFlinger 2>/dev/null | grep -m1 -E 'GLES:' || true)"
log "renderer: $GL"

# 3. The demo + test APKs (never installDebug: install the prebuilt files).
# Uninstall first: a build signed with another debug key fails `install -r` (each CI run has its
# own key); on a fresh AVD this is a no-op, on a reused one it avoids testing the old app.
adb uninstall io.github.sceneview.demo.qa >/dev/null 2>&1 || true
adb uninstall io.github.sceneview.demo.qa.test >/dev/null 2>&1 || true
adb install -r -d "$APK_DIR/android-demo-debug.apk" || { log "demo APK install failed (infra)"; exit 2; }
adb install -r -d "$APK_DIR/android-demo-debug-androidTest.apk" || { log "test APK install failed (infra)"; exit 2; }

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
# Preserve evidence for the next slow shard: a zygote/apexd boot kill alone
# does not establish that the app ran out of memory.
guest_memory() {
  timeout 15 adb shell cat /proc/meminfo > "$OUT/guest-memory-$1.txt" 2>&1 || true
  timeout 20 adb shell dumpsys meminfo >> "$OUT/guest-memory-$1.txt" 2>&1 || true
}
guest_memory before
# The sweep budget follows the harness window (ReplayHarnessPolicy.MAX_WINDOW_MILLIS = 360 s per
# attempt): 420 s per demo plus 300 s of launch and pull overhead. A flat 1500 s let a few stalled
# demos kill ar-replay-qa.sh before it merged and wrote the shard summary. One more demo covers
# the single replay after a stall.
SWEEP_TIMEOUT=$(( $(echo "$DEMOS" | tr ',' '\n' | grep -c .) * 420 + 420 + 300 ))
if [[ "${AR_OVERLAY_PAUSE:-0}" == 1 ]]; then
  SWEEP_TIMEOUT=$((SWEEP_TIMEOUT + 480))
  cp overlay-fixture/LICENSE "$OUT/AR-Auto-Test-LICENSE"
fi
echo "[ar-emulator-ci] sweep timeout: ${SWEEP_TIMEOUT}s"
set +e
# 25 s: at about one frame a second the placed model shows 30-45 s after launch (run
# 46887600248: with 10 s the last images had the room but not yet the armchair or the pool).
AR_FINAL_HOLD_MS="${AR_FINAL_HOLD_MS:-25000}" \
AR_SHARD_COUNT="${AR_SHARD_COUNT:-$(echo "$DEMOS" | tr ',' '\n' | grep -c .)}" ANDROID_SERIAL="$(adb get-serialno | tr -d '\r\n')" \
  timeout "$SWEEP_TIMEOUT" bash .claude/scripts/ar-replay-qa.sh --no-install --demos "$DEMOS" --out "$OUT"
RC=$?
guest_memory after

kill "$REC_PID" >/dev/null 2>&1
timeout 10 adb shell pkill -INT screenrecord >/dev/null 2>&1 || true
sleep 3
for f in $(adb shell 'ls /sdcard/ar-run-*.mp4 2>/dev/null' | tr -d '\r'); do
  timeout 60 adb pull "$f" "$OUT/" >/dev/null 2>&1 || true
done

# 6. Verdict: the job is only green on a real replay.
# Computed before the controls, so a control that hangs cannot hide it.
SUM="$OUT/ar-qa-summary.json"
VERDICT_RC=1
if [[ ! -f "$SUM" ]]; then
  summary "### AR emulator: no verdict (harness rc=$RC)"
else
python3 - "$SUM" "$REQUIRE" "$RC" "$DEMOS" <<'PY'
import json, os, sys
path, require, rc = sys.argv[1], sys.argv[2] == "1", sys.argv[3]
requested = [i.strip() for i in sys.argv[4].split(",") if i.strip()]
d = json.load(open(path))
rows = ["| Demo | Verdict | Checks | Frames | First plane | Anchors | Models | Coverage |",
        "|---|---|---|---|---|---|---|---|"]
good = anchored = 0
for e in d.get("demos", []):
    m = e.get("metrics") or {}
    checks = e.get("checks") or []
    shown = " ".join(("✅" if c.get("passed") else "❌") + str(c.get("check", "")).lower() for c in checks)
    if e.get("verdict") == "failed" and e.get("reason"):
        shown = f"{shown} {e['reason']}"
    drawn = e.get("modelDrawn") or {}
    if drawn and not drawn.get("graded"):
        shown += f" ⚪model_drawn not graded: {drawn.get('measured')}"
    cov = m.get("coverage")
    rows.append(f"| {e.get('key', e.get('id'))} | {e.get('verdict')} | {shown or e.get('reason', '')} | "
                f"{e.get('replayedFrames')} | {m.get('firstPlaneFrame')} | {m.get('trackedAnchors')} | "
                f"{m.get('visibleModels')} | {'' if cov is None else f'{cov:.0%}'} |")
    for attempt in e.get("attempts", []):
        am = attempt.get("metrics") or {}
        ac = " ".join(("✅" if c.get("passed") else "❌") + str(c.get("check", "")).lower()
                      for c in attempt.get("checks", []))
        if attempt.get("verdict") == "not-responding":
            ac = attempt.get("reason", "")
        cov = am.get("coverage")
        rows.append(f"| ↳ attempt {attempt.get('attempt')} | {attempt.get('verdict')} | {ac} | "
                    f"{attempt.get('replayedFrames')} | {am.get('firstPlaneFrame')} | {am.get('trackedAnchors')} | "
                    f"{am.get('visibleModels')} | {'' if cov is None else f'{cov:.0%}'} |")
    if e.get("verdict") in ("replayed", "flaky-retried") and (e.get("replayedFrames") or 0) > 0:
        good += 1
        if m.get("firstPlaneFrame") is not None and (m.get("trackedAnchors") or 0) >= 1:
            anchored += 1
for stall in d.get("stalls", []):
    print(f"::warning::AR replay {stall['key']}: {stall['reason']}" + (". Replayed once." if stall["retried"] else ""))
overlay = next((e["overlayPause"] for e in d.get("demos", []) if "overlayPause" in e), None)
overlay_failed = False
if overlay is not None:
    samples = overlay["rows"]
    min_under, min_after = overlay.get("minUnder", 2), overlay.get("minAfter", 4)
    camera_ms = overlay.get("cameraMs", "—")
    rows.extend(["", "### #4493 · AR Image · emulator playback",
                 f"Black = mean surface luma below {overlay['blackBelow']} (0–1). "
                 f"Require {min_under} valid samples under each overlay and {min_after} in the first 3 s "
                 f"after resume. The camera must advance within {camera_ms} ms. Timeouts do not count as copies. "
                 "Black late counts black copies from 3 s until camera recovery or the deadline, for diagnosis only. "
                 "First fresh is the delay from resume to the first camera advance observed, even on a timeout. "
                 "First delay and max gap are diagnostic. The gap includes the transition from the last copy "
                 "under the overlay and the tail of the 3 s window.", "",
                 "| Overlay | Black under | Black after | Black late | Samples under | Samples after | Skipped | Fresh after (3 s) | Pause (ms) | First after (ms) | Max gap (ms) | First fresh (ms) | Camera recovered |",
                 "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|"])
    columns = ("blackUnder", "blackAfter", "blackLate", "under", "after", "skipped", "freshAfter", "pausedMs")
    details = ("firstAfterMs", "maxGapMs", "firstFreshMs", "cameraRecovered")
    for sample in samples:
        sample.setdefault("skipped", 0)  # Older harness summaries predate skipped copies.
        values = [str(sample[k]) if sample.get(k) is not None else "—" for k in columns + details]
        rows.append(f"| {sample['overlay']} | " + " | ".join(values) + " |")
    if samples:
        totals = [str(sum(s[k] for s in samples)) if all(s.get(k) is not None for s in samples) else "—"
                  for k in columns]
        rows.append("| Total | " + " | ".join(totals) + " | —" * len(details) + " |")
    if overlay.get("failure"):
        rows.extend(["", overlay["failure"]])
    overlay_failed = bool(overlay.get("failure")) or len(samples) != 10 or any(
        s["blackUnder"] or s["blackAfter"] or s["under"] < min_under or s["after"] < min_after
        or s.get("cameraRecovered") is not True
        for s in samples)
elif os.environ.get("AR_OVERLAY_PAUSE") == "1":
    rows.extend(["", "**#4493 · overlay measurement missing**"])
    overlay_failed = True
text = "\n".join([f"### AR replay on the emulator ({os.environ.get('AR_MATRIX_LABEL', '')})",
                  f"harness rc={rc} · replayed={d.get('replayed')} skipped={d.get('skipped')} "
                  f"failed={d.get('failed')} total={d.get('total')} retried={d.get('flakyRetried', 0)} · **replayed: {good}** "
                  f"(with plane + anchor: {anchored})",
                  "", *rows, "",
                  "The contact sheet in this job's artifact shows the last available image for each demo."])
print(text)
s = os.environ.get("GITHUB_STEP_SUMMARY")
if s:
    open(s, "a").write(text + "\n")
crashed = sum(e.get("verdict") == "crashed" for e in d.get("demos", []))
failed = sum(e.get("verdict") == "failed" for e in d.get("demos", []))
lost = d.get("missingShards") or []
out = os.path.dirname(path)
def kind(k):
    open(os.path.join(out, "verdict.txt"), "w").write(k + "\n")
if crashed or failed:
    print(f"red: crashed={crashed} failed={failed}")
    kind("fail"); sys.exit(1)
if lost:
    print(f"not measured: harness shards lost {lost} (adb connection severed)")
    kind("infra"); sys.exit(1)
if overlay_failed:
    print("red: overlay replay failed or incomplete (#4493)")
    kind("fail"); sys.exit(1)
unreplayed = [e.get("key", e.get("id")) for e in d.get("demos", [])
              if e.get("verdict") != "alive" and (e.get("replayedFrames") or 0) < 5]
if require and unreplayed:
    print(f"red: demos replayed fewer than 5 frames: {', '.join(map(str, unreplayed))}")
    kind("fail"); sys.exit(1)
graded = {e.get("id") for e in d.get("demos", [])}
absent = [i for i in requested if i not in graded]
if require and absent:
    print(f"red: requested demos with no verdict at all: {', '.join(absent)}")
    kind("fail"); sys.exit(1)
if good > 0 or not require:
    kind("pass"); sys.exit(0)
print("red: no demo replayed, although the camera and ARCore were ready")
kind("fail"); sys.exit(1)
PY
VERDICT_RC=$?
python3 .claude/scripts/ar-contact-sheet.py "$OUT" "AR replay ${AR_MATRIX_LABEL:-} - last image of each demo" || true
fi

# Every screencap, screenrecord and pull below is bounded: on
# swiftshader_indirect they can block forever (run 46850604710 hung 40 min after a PASS).
# 7. Rendering controls. The harness grades each demo at its first plane and
# measures coverage from projected bounds, not pixels, so these captures are
# the visual proof. Measured on 2026-12-02: with `-gpu guest` (API 30) the 45 s
# capture shows the recorded room and the placed model; with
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
# The harness deletes the clip it deployed when it finishes; without it a demo
# runs on the live virtual scene, which has no depth (a control without its clip
# shows "Requires ARCore Depth API"). Neither `adb push` nor `run-as` can write
# Android/data/<pkg> on this image (measured: "Permission denied"), so the app
# writes it itself: the session-mp4 tab of ar-rerun extracts the clip bundled in
# the debug build into files/ar-recordings/ (extractBundledRecordings, #934).
timeout 10 adb shell ls -ld "/sdcard/Android/data/$PKG" "/sdcard/Android/data/$PKG/files" 2>&1 | sed 's/^/[ar-emulator-ci] shell view: /'
adb shell am start -n "$ACT" --es demo ar-rerun --es tab 1 >/dev/null 2>&1
sleep 20
adb shell am force-stop "$PKG" >/dev/null 2>&1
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
    [[ -s "$OUT/controls/$demo-$((20 + late))s.png" ]] || log "control $demo: the late capture is EMPTY (0 bytes)"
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

exit $VERDICT_RC

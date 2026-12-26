#!/usr/bin/env bash
# ar-emulator-gestures.sh — drag a placed object, and record a take, on the AR bench.
#
# The replay harness (ar-emulator-ci.sh) never touches an object nor records: ARGesturesAndRecordingTest
# does. This script is a `command` of the reusable ar-emulator-bench.yml: the emulator and ARCore are
# ready, $APK_DIR holds the demo and its test APK, $AR_OUT is uploaded.
#
# Each test runs in its own process, so a native crash names its culprit and the others still run.
# The names come from the test source: a new test is never forgotten here.
#
# The display is small (AR_DISPLAY, 360x800): the emulator draws in software, and ARCore needs the CPU.
#
# Nothing films the screen: screenrecord takes the frames that the drag needs.
#
# $AR_OUT: results.md, <test>.txt (instrumentation), logcat-<test>.txt.gz, captures/, and verdict.txt:
# `fail` when a test failed or crashed, `infra` when an install failed or when no test could measure
# anything. A test the device cannot run (assumption) is listed as "not measured", never as passed.
# A known limit of the emulator that a test got past (`limit:` in its log) is listed next to it.
set -uo pipefail
: "${APK_DIR:?}" "${AR_OUT:?}"
PKG=io.github.sceneview.demo.qa
CLASS=io.github.sceneview.demo.ar.ARGesturesAndRecordingTest
SRC="${AR_GESTURES_SOURCE:-samples/android-demo/src/androidTest/java/io/github/sceneview/demo/ar/ARGesturesAndRecordingTest.kt}"
CAPTURES=/sdcard/Download/SceneView/ar-gestures
DISPLAY_SIZE="${AR_DISPLAY:-360x800}"
log() { echo "[ar-gestures] $*"; }
infra() { log "not measured: $*"; echo infra > "$AR_OUT/verdict.txt"; exit 1; }
mkdir -p "$AR_OUT/captures"

TESTS=()
while IFS= read -r name; do TESTS+=("$name"); done < <(grep -A1 -E '^ +@Test$' "$SRC" | grep -oE 'fun [A-Za-z0-9_]+' | cut -d' ' -f2)
[[ ${#TESTS[@]} -gt 0 ]] || { log "no test found in $SRC"; exit 1; }

for apk in android-demo-debug.apk android-demo-debug-androidTest.apk; do
  file="$(find "$APK_DIR" -name "$apk" | head -1)"
  [[ -f "$file" ]] || infra "no $apk under $APK_DIR"
  # A build signed with another debug key fails `install -r`.
  timeout 60 adb uninstall "$PKG$([[ $apk == *androidTest* ]] && echo .test)" >/dev/null 2>&1 || true
  out="$(timeout 300 adb install -r -d -t "$file" 2>&1 | tail -1)"
  [[ "$out" == *Success* ]] || infra "$apk install failed: $out"
done

adb shell wm size "$DISPLAY_SIZE"
adb shell wm density $(( ${DISPLAY_SIZE%x*} * 420 / 1080 ))
adb logcat -G 16M
# Moves the camera about the virtual room: a take of a still image proves less.
MACRO="${ANDROID_HOME:-}/emulator/resources/macros/Track_horizontal_plane"

{ echo "### Drag and record on the emulator"; echo; echo "| Test | Verdict | Seconds | Why |"; echo "|---|---|---:|---|"; } > "$AR_OUT/results.md"
FAILED=0
PASSED=0
for test in "${TESTS[@]}"; do
  adb logcat -c >/dev/null 2>&1
  [[ "$test" == take* && -f "$MACRO" ]] && adb emu automation play "$MACRO" >/dev/null 2>&1
  start=$SECONDS
  timeout 420 adb shell am instrument -w -r -e class "$CLASS#$test" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" \
    > "$AR_OUT/$test.txt" 2>&1
  took=$((SECONDS - start))
  timeout 60 adb logcat -d -v time > "$AR_OUT/logcat-$test.txt" 2>/dev/null
  grep -a "ARGestures" "$AR_OUT/logcat-$test.txt" | cut -d: -f4- | sed "s/^/[$test]/"
  limit="$(grep -a "ARGestures" "$AR_OUT/logcat-$test.txt" | grep -m1 -oE 'limit: .*' | tr -d '\r' | tr '|' '/')"
  gzip -f "$AR_OUT/logcat-$test.txt"
  # The status code of the finished test: 0 passed, -4 assumption (the device cannot), else failed.
  code="$(grep -oE 'INSTRUMENTATION_STATUS_CODE: -?[0-9]+' "$AR_OUT/$test.txt" | tail -1 | grep -oE '\-?[0-9]+$')"
  why="$(grep -m1 -E 'INSTRUMENTATION_STATUS: stack=' "$AR_OUT/$test.txt" | cut -d= -f2- | tr '|' '/' | cut -c1-300)"
  case "$code" in
    0) verdict=passed; PASSED=$((PASSED + 1)); why="$limit" ;;
    -3|-4) verdict="not measured" ;;
    *) verdict=failed; FAILED=$((FAILED + 1)); [[ -n "$why" ]] || why="crashed or timed out: $(tail -1 "$AR_OUT/$test.txt" | cut -c1-200)" ;;
  esac
  log "$verdict ($took s): $test $why"
  echo "| $test | $verdict | $took | $why |" >> "$AR_OUT/results.md"
  timeout 20 adb shell am force-stop "$PKG" >/dev/null 2>&1
done
timeout 120 adb pull "$CAPTURES/." "$AR_OUT/captures/" >/dev/null 2>&1
[[ -n "${GITHUB_STEP_SUMMARY:-}" ]] && cat "$AR_OUT/results.md" >> "$GITHUB_STEP_SUMMARY"
cat "$AR_OUT/results.md"
[[ $FAILED -gt 0 ]] && { echo fail > "$AR_OUT/verdict.txt"; exit 1; }
[[ $PASSED -gt 0 ]] || infra "no test could run on this device"
echo pass > "$AR_OUT/verdict.txt"

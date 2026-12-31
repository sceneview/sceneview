#!/usr/bin/env bash
# Drags a placed object, records takes, and shows AR in a part of a page:
# ARGesturesAndRecordingTest, one process per test, so that a native crash names its culprit and
# the others still run.
# Runs inside ar-emulator-bench.yml: the emulator and ARCore are ready, $APK_DIR and $AR_OUT are set.
source "$(dirname "$0")/lib.sh"
app=io.github.sceneview.demo.qa
class=io.github.sceneview.demo.ar.ARGesturesAndRecordingTest
kotlin="samples/android-demo/src/androidTest/java/${class//.//}.kt"

echo infra > "$AR_OUT/verdict.txt" # Until every test has had its turn: the bench tries again.
adb install -r -d "$APK_DIR/android-demo-debug.apk"
adb install -r -d "$APK_DIR/android-demo-debug-androidTest.apk"
# The emulator draws in software: on a small screen, ARCore gets the CPU it needs.
adb shell wm size 360x800
adb shell wm density 140
adb logcat -G 16M

verdict=pass
results="$AR_OUT/results.md"
printf '### Drag and record\n\n| Test | Verdict | Seconds | Why |\n|---|---|---:|---|\n' > "$results"
for test in $(grep -A1 '^    @Test$' "$kotlin" | grep -oE 'fun \w+' | cut -c5-); do
  adb logcat -c
  start=$SECONDS
  timeout 420 adb shell am instrument -w -r -e class "$class#$test" \
    "$app.test/androidx.test.runner.AndroidJUnitRunner" > "$AR_OUT/$test.txt" 2>&1 || true
  adb logcat -d -v time > "$AR_OUT/$test.log"
  grep '/ARGestures(' "$AR_OUT/$test.log" || true
  # A limit of the emulator that the test got past is told, not red.
  why="$(sed -n 's/^INSTRUMENTATION_STATUS: \(limit\)=/\1: /p' "$AR_OUT/$test.txt" | head -1)"
  result=passed
  if ! grep -q '^OK (1 test)' "$AR_OUT/$test.txt"; then
    result=failed verdict=fail
    # Keep the rendered replay for frame-by-frame inspection if the visual check failed.
    if [ "$test" = photoAndVideo_holdTheRoomAndTheObject ] &&
        adb shell run-as "$app" ls files/video.mp4 >/dev/null 2>&1; then
      adb exec-out run-as "$app" cat files/video.mp4 > "$AR_OUT/video.mp4" || true
    fi
    why="$(sed -nE 's/^INSTRUMENTATION_(STATUS: stack|RESULT: shortMsg)=//p' "$AR_OUT/$test.txt" | head -1)"
    why="${why:-no answer in seven minutes}"
  fi
  why="${why//|//}"
  echo "| $test | $result | $((SECONDS - start)) | ${why:0:300} |" >> "$results"
  adb shell am force-stop "$app"
done
for image in photo video toy-before toy-after page; do # Look at them.
  adb exec-out run-as "$app" cat "files/$image.png" > "$AR_OUT/$image.png" || true
done
cat "$results"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then cat "$results" >> "$GITHUB_STEP_SUMMARY"; fi
echo "$verdict" > "$AR_OUT/verdict.txt"
[ "$verdict" = pass ]

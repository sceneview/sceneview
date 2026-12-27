#!/usr/bin/env bash
#
# trials.sh — what the first display of a model costs the picture, with the loader building its
# shader programs ahead (`ahead`, 4.84.0) and with the first draw building them (`atDraw`, before).
#
#   bash tools/first-frame/trials.sh <sceneview-debug-androidTest.apk> <out-dir>
#
# Runs `FirstFrameBenchmark` on the device adb sees (`ANDROID_SERIAL` to pick one): one process per
# trial, the app data cleared before each so the driver's shader cache starts empty. A trial is one
# model, one scenario (`swap`, `firstScreen`) and one mode.
#
#   MODELS     assets of the test APK under first-frame/, without .glb (default: the five below)
#   SCENARIOS  default "swap firstScreen"
#   MODES      default "atDraw ahead": the order the two modes run in for each model.
#              `aheadBackground` is `ahead` with Filament's compiler thread in the background,
#              its default: MODES="atDraw aheadBackground ahead" tells what the priority is worth.
#   PASSES     default 1
#
# An emulator's software GPU keeps what it compiled for as long as it lives, whatever is cleared
# on the Android side: only the first trial of a model on a fresh emulator is cold. Each result
# carries `seen`, how many trials of that model the emulator ran before; `summary.py` keeps the
# cold ones apart. For cold trials of every mode and scenario, run each order on fresh emulators.
#
# The test APK must hold the models: before `./gradlew :sceneview:assembleDebugAndroidTest`,
#   bash tools/fetch-assets.sh --scope android
#   bash tools/first-frame/trials.sh --stage
# copies them from the Android demo into sceneview/src/androidTest/assets/first-frame/ (ignored
# by git).
#
# Each trial appends one JSON line to <out-dir>/trials.jsonl; `summary.py` turns them into a table.
#
# On Firebase Test Lab, one run for all of it, each test in its own process with cleared data
# (the test APK instruments itself; --app is only there because Test Lab asks for one, give it
# another APK, the Android demo's for instance):
#   gcloud firebase test android run --type instrumentation \
#     --app android-demo-debug.apk --test sceneview-debug-androidTest.apk \
#     --device model=a05s,version=34 --use-orchestrator --timeout 20m \
#     --test-targets "class io.github.sceneview.perf.FirstFrameBenchmark" \
#     --environment-variables clearPackageData=true,models=khronos_fox+khronos_lantern+khronos_toy_car+khronos_sunglasses+phoenix_bird
# then `summary.py` on the run's logcat: it reads the `FirstFrame` lines.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEFAULT_MODELS="khronos_fox khronos_lantern khronos_toy_car khronos_sunglasses phoenix_bird"
MODELS="${MODELS:-$DEFAULT_MODELS}"

if [ "${1:-}" = "--stage" ]; then
  mkdir -p "$ROOT/sceneview/src/androidTest/assets/first-frame"
  for model in $MODELS; do
    cp "$ROOT/samples/android-demo/src/main/assets/models/$model.glb" "$ROOT/sceneview/src/androidTest/assets/first-frame/"
  done
  exit 0
fi

APK="$1"
OUT="$2"
PACKAGE=io.github.sceneview.test
mkdir -p "$OUT"

adb install -r -t "$APK" >/dev/null
seen_file="$OUT/seen.txt"
: > "$seen_file"
for pass in $(seq 1 "${PASSES:-1}"); do
  for scenario in ${SCENARIOS:-swap firstScreen}; do
    for model in $MODELS; do
      for mode in ${MODES:-atDraw ahead}; do
        seen=$(grep -c "^$model$" "$seen_file" || true)
        echo "$model" >> "$seen_file"
        adb shell pm clear "$PACKAGE" >/dev/null
        log="$OUT/$scenario-$model-$mode-$pass.txt"
        adb shell am instrument -w -r \
          -e class "io.github.sceneview.perf.FirstFrameBenchmark#$scenario" \
          -e models "$model" -e shaders "$mode" \
          "$PACKAGE/androidx.test.runner.AndroidJUnitRunner" > "$log" 2>&1 || true
        result=$(sed -n 's/^INSTRUMENTATION_STATUS: firstFrame=//p' "$log" | tr -d '\r' | tail -1)
        if [ -n "$result" ]; then
          echo "${result%\}},\"pass\":$pass,\"seen\":$seen}" | tee -a "$OUT/trials.jsonl"
        else
          echo "no result: $scenario $model $mode pass $pass (see $log)" >&2
        fi
      done
    done
  done
done

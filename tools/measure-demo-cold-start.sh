#!/usr/bin/env bash
# measure-demo-cold-start.sh — cold-start timings of the Android demo app.
#
# For each run: force-stop the app, `am start -W` it, record LaunchState and
# TotalTime/WaitTime (launch request -> first frame drawn).
# Prints one TSV row per run, then median / p90 / min / max per column.
#
# Usage: bash tools/measure-demo-cold-start.sh [runs=10] [serial=emulator-5554]
# The demo must already be installed. Use the emulator, never a personal device;
# a debuggable (debug) build overstates every number — measure a release build.
set -euo pipefail

RUNS="${1:-10}"
SERIAL="${2:-emulator-5554}"
PKG="io.github.sceneview.demo"
ACTIVITY="$PKG/.MainActivity"
ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
adb() { "$ADB" -s "$SERIAL" "$@"; }

printf 'run\tstate\ttotal\twait\n'
rows=""
for i in $(seq 1 "$RUNS"); do
  adb shell am force-stop "$PKG"
  sleep 2
  out="$(adb shell am start -W -n "$ACTIVITY")"
  total="$(printf '%s\n' "$out" | sed -n 's/^TotalTime: \([0-9]*\).*/\1/p')"
  wait_ms="$(printf '%s\n' "$out" | sed -n 's/^WaitTime: \([0-9]*\).*/\1/p')"
  state="$(printf '%s\n' "$out" | sed -n 's/^LaunchState: \([A-Z]*\).*/\1/p')"
  row="$i	${state:--}	${total:--}	${wait_ms:--}"
  printf '%s\n' "$row"
  rows+="$row"$'\n'
done
adb shell am force-stop "$PKG"

# Median and p90 (nearest rank) per column, ignoring missing values.
printf '%s' "$rows" | awk -F'\t' '
  function stats(col, name,   n, i, j, t, v, med, p90) {
    n = 0
    for (i = 1; i <= NR; i++) if (cell[i, col] != "-") v[++n] = cell[i, col] + 0
    if (n == 0) { printf "%-15s n=0\n", name; return }
    for (i = 1; i <= n; i++) for (j = i + 1; j <= n; j++) if (v[j] < v[i]) { t = v[i]; v[i] = v[j]; v[j] = t }
    med = (n % 2) ? v[(n + 1) / 2] : (v[n / 2] + v[n / 2 + 1]) / 2
    p90 = v[int(0.9 * n + 0.999999)]
    printf "%-15s n=%d median=%dms p90=%dms min=%dms max=%dms\n", name, n, med, p90, v[1], v[n]
  }
  { for (c = 1; c <= NF; c++) cell[NR, c] = $c }
  END {
    print ""
    stats(3, "total"); stats(4, "wait")
  }'

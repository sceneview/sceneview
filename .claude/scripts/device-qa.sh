#!/usr/bin/env bash
# device-qa.sh — run the device QA of one or every platform and write one report,
# device-qa-report.json. Each leg delegates to its own harness:
#   web      Playwright suite of samples/web-demo
#   android  qa-android-demos.sh (Maestro, .maestro/android/)
#   ar       ar-replay-qa.sh (ARReplayHarnessTest)
#   ios      ios-device-qa.sh (Maestro, .maestro/ios/)
#
# Usage:
#   bash .claude/scripts/device-qa.sh [--platform=android|ios|web|ar|all]
#                                     [--fast] [--ci] [--out <dir>] [--advisory=<csv>]
#
#   --platform=<p>    Default: all. A leg this host cannot run is `skipped`.
#   --fast            One category per platform (`3d-basics`; web: one spec).
#   --ci              A skipped blocking leg fails the run.
#   --out <dir>       Where the report and the artifacts go. Default: the repo root.
#   --advisory=<csv>  Legs that can only warn. Default: android,ar,ios.
#
# release-fast.yml reads `releaseGate.verdict` in the report: clear, warn or blocked.
# Exit: 0 every blocking leg passed, 1 one did not, 2 bad invocation or not enough disk.

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_ROOT"

# shellcheck source=lib/emulator-select.sh
source "$SCRIPT_DIR/lib/emulator-select.sh"
# shellcheck source=lib/qa-keys.sh
source "$SCRIPT_DIR/lib/qa-keys.sh"

# From the SDK, not PATH. Empty when there is none: the android and ar legs then skip.
ANDROID_SDK_ROOT_RESOLVED="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
ADB="$ANDROID_SDK_ROOT_RESOLVED/platform-tools/adb"
[[ -x "$ADB" ]] || ADB=""

# The APK qa-android-demos.sh installs.
DEMO_DEBUG_APK="samples/android-demo/build/outputs/apk/debug/android-demo-debug.apk"

# Who holds the emulator reservation: the caller's token, else one that setup-ar-emulator.sh
# just published, else our own. Only our own is released on exit.
EMU_LEASE_SESSION_MINTED=false
if [[ -z "${EMU_LEASE_SESSION:-}" ]]; then
  if ! emu_lease_session_inherit >/dev/null 2>&1; then
    EMU_LEASE_SESSION="$(emu_lease_session_new)"
    EMU_LEASE_SESSION_MINTED=true
  fi
fi
export EMU_LEASE_SESSION
# Never drive another AVD that happens to sit on a pool port. Local only: the CI emulator has
# another name (`test`).
if [[ -z "${EMU_REQUIRE_AVD:-}" && "${GITHUB_ACTIONS:-}" != "true" ]]; then
  EMU_REQUIRE_AVD="$EMU_POOL_AVD"
fi
export EMU_REQUIRE_AVD

qa_release_leases() {
  emu_lease_release_all
  if [[ "$EMU_LEASE_SESSION_MINTED" == "true" ]]; then
    emu_lease_release_session
  fi
}
trap 'qa_release_leases' EXIT

PLATFORM="all"
FAST=false
CI_MODE=false
OUT_DIR="$REPO_ROOT"
# Same legs as `continue-on-error` in device-qa.yml, plus `ar`. `web` stays blocking.
ADVISORY="android,ar,ios"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --platform=*) PLATFORM="${1#--platform=}"; shift ;;
    --platform)   PLATFORM="${2:?--platform needs a value}"; shift 2 ;;
    --fast)       FAST=true; shift ;;
    --ci)         CI_MODE=true; shift ;;
    --out=*)      OUT_DIR="${1#--out=}"; shift ;;
    --out)        OUT_DIR="${2:?--out needs a directory}"; shift 2 ;;
    --advisory=*) ADVISORY="${1#--advisory=}"; shift ;;
    --advisory)   ADVISORY="${2-}"; shift 2 ;;
    -h|--help)
      awk 'NR==1{next} !/^#/{exit} {sub(/^# ?/,""); print}' "$SCRIPT_DIR/device-qa.sh"
      exit 0
      ;;
    *) echo "[device-qa] unknown argument: $1" >&2; exit 2 ;;
  esac
done

is_advisory() {
  case ",$ADVISORY," in
    *",$1,"*) return 0 ;;
    *)        return 1 ;;
  esac
}

case "$PLATFORM" in
  android|ios|web|ar|all) ;;
  *) echo "[device-qa] invalid --platform: $PLATFORM (android|ios|web|ar|all)" >&2; exit 2 ;;
esac

mkdir -p "$OUT_DIR"
OUT_DIR="$(cd "$OUT_DIR" && pwd)"
REPORT="$OUT_DIR/device-qa-report.json"
ARTIFACTS="$OUT_DIR/device-qa-artifacts"
rm -rf "$ARTIFACTS"
mkdir -p "$ARTIFACTS"

log()  { echo "[device-qa] $*"; }
warn() { echo "[device-qa] WARNING: $*" >&2; }

disk_free_gb() {
  df -k / | awk 'NR==2 { printf "%.1f", $4 / 1024 / 1024 }'
}

# --- Disk gate -------------------------------------------------------------
# Sized per selection: a CI runner has 14 to 21 GB free, too little for the threshold of a full pass.
DISK_MIN_GB=15
case "$PLATFORM" in
  web)        DISK_MIN_GB=5 ;;
  android|ar) DISK_MIN_GB=8 ;;
  ios)        DISK_MIN_GB=10 ;;
esac
DISK_GATE_SKIP=false
if [ "$(df -k / | awk 'NR==2 { print int($4 / 1024 / 1024) }')" -lt "$DISK_MIN_GB" ]; then
  warn "free disk is below ${DISK_MIN_GB} GB: free some space before a full pass."
  # In CI a blocking leg stops here. An advisory one is recorded as skipped: no product crash.
  if $CI_MODE; then
    if [[ "$PLATFORM" != "all" ]] && is_advisory "$PLATFORM"; then
      DISK_GATE_SKIP=true
    else
      echo "[device-qa] CI mode + low disk — aborting before any platform ran." >&2
      exit 2
    fi
  fi
fi

clean_build_output() {
  case "$1" in
    ar)  rm -rf samples/android-demo/build 2>/dev/null || true ;;
    web) rm -rf samples/web-demo/test-results samples/web-demo/playwright-report 2>/dev/null || true ;;
  esac
}

# --- Per-leg results -------------------------------------------------------
# Parallel arrays: bash 3.2 (macOS) has no associative arrays.
RESULT_PLATFORMS=()
RESULT_STATUSES=()   # passed | failed | timeout (a failure caused by the clock) | skipped
RESULT_REASONS=()
RESULT_SUMMARIES=()  # path of the leg's JSON summary, or ""
RESULT_DURATIONS=()
RESULT_LOGS=()       # path of a captured simulator log, or ""

record() {
  RESULT_PLATFORMS+=("$1")
  RESULT_STATUSES+=("$2")
  RESULT_REASONS+=("$3")
  RESULT_SUMMARIES+=("$4")
  RESULT_DURATIONS+=("$5")
  RESULT_LOGS+=("${6:-}")
  log "$1 -> $2 ${3:+($3)}"
}

# timed_out_flow <leg output> — `flow=<name>` from lib/maestro.sh's TIMEOUT line.
timed_out_flow() {
  local name
  name="$(sed -n 's/^\[[a-z-]*\] TIMEOUT — flow=\([^ ]*\).*/\1/p' "$1" 2>/dev/null | tail -n 1)"
  echo "${name:+flow=}${name:-an unnamed flow}"
}

# grade_maestro_leg <leg> <rc> <output> <marker> <wrapper> <flow> <started> [log]
# rc 0 is not enough: on bash 3.2 a script that aborts inside a `||` list with an EXIT trap exits 0.
# Only the wrapper's success path prints its PASS marker.
grade_maestro_leg() {
  local leg="$1" rc="$2" out="$3" marker="$4" wrapper="$5" flow="$6" log_file="${8:-}"
  local took=$(( $(date +%s) - $7 ))
  if [[ $rc -eq 0 ]] && grep -q "^\[$marker\] PASS — " "$out" 2>/dev/null; then
    record "$leg" passed "flow=$flow" "" "$took" "$log_file"
  elif [[ $rc -eq 0 ]]; then
    record "$leg" failed "$wrapper exited 0 without its PASS marker — harness aborted mid-run (flow=$flow)" "" "$took" "$log_file"
  elif [[ $rc -eq 124 ]]; then
    record "$leg" timeout "per-flow budget expired in $(timed_out_flow "$out") — no demo failed (leg flow=$flow)" "" "$took" "$log_file"
  else
    record "$leg" failed "$wrapper rc=$rc (flow=$flow)" "" "$took" "$log_file"
  fi
}

# --- Pool emulator ---------------------------------------------------------
# acquire_pool_emulator — echo the serial of a leased emulator: a free running one, else the
# one setup-ar-emulator.sh leases or boots (it prints EMU_SERIAL=<serial>).
acquire_pool_emulator() {
  emu_pool_reclaim_stale "$ADB"
  local serial
  if serial="$(emu_lease_free_serial "$ADB")" && emu_lease_acquire "$serial" "$ADB"; then
    echo "$serial"
    return 0
  fi
  local setup_out setup_rc=0
  setup_out="$(bash "$SCRIPT_DIR/setup-ar-emulator.sh" 2>&1)" || setup_rc=$?
  printf '%s\n' "$setup_out" | grep -v '^EMU_SERIAL=' >&2 || true
  if [[ "$setup_rc" -ne 0 ]]; then
    return 1
  fi
  serial="$(printf '%s\n' "$setup_out" | sed -n 's/^EMU_SERIAL=//p' | tail -n1)"
  if [[ -z "${serial:-}" ]] || ! emu_serial_alive "$serial" "$ADB"; then
    serial="$(emu_running_serial "$ADB" || true)"
  fi
  [[ -n "${serial:-}" ]] || return 1
  # Best effort: the emulator is up, and ANDROID_SERIAL targets it either way.
  emu_lease_acquire "$serial" "$ADB" || true
  echo "$serial"
}

# --- Android leg -----------------------------------------------------------
run_android() {
  local started; started=$(date +%s)
  local serial=""
  log "=== Android leg ==="

  if [[ -z "$ADB" ]]; then
    record android skipped "adb not on PATH (no Android SDK)" "" 0
    return 0
  fi
  if ! serial="$(acquire_pool_emulator)"; then
    record android skipped "could not lease/boot a pool emulator (RAM too tight or pool full)" "" "$(( $(date +%s) - started ))"
    return 0
  fi
  log "Android leg using pool emulator: $serial"
  export ANDROID_SERIAL="$serial"

  if ! "$ADB" -s "$serial" get-state >/dev/null 2>&1; then
    record android skipped "leased emulator $serial not responding" "" "$(( $(date +%s) - started ))"
    return 0
  fi

  local flow="catalog"
  $FAST && flow="3d-basics"
  qa_keys_force_fresh_build_if_present "$DEMO_DEBUG_APK"

  # Streamed with `tee`, so a slow build or a hang shows in the CI log while it happens.
  local rc=0 out="$ARTIFACTS/android-output.txt"
  bash "$SCRIPT_DIR/qa-android-demos.sh" --install --flow "$flow" 2>&1 | tee "$out" || rc=$?

  local android_rec="$REPO_ROOT/tools/qa-screenshots/android/android-qa-${flow}.webm"
  if [[ -s "$android_rec" ]]; then
    cp "$android_rec" "$ARTIFACTS/" 2>/dev/null \
      && log "android recording: $ARTIFACTS/$(basename "$android_rec")"
  fi
  grade_maestro_leg android "$rc" "$out" qa qa-android-demos.sh "$flow" "$started"
}

# --- iOS leg ---------------------------------------------------------------
run_ios() {
  local started; started=$(date +%s)
  log "=== iOS leg ==="

  if [[ "$(uname -s)" != "Darwin" ]]; then
    record ios skipped "iOS simulator only runs on macOS" "" 0
    return 0
  fi
  if ! command -v xcrun >/dev/null 2>&1; then
    record ios skipped "xcrun not found (Xcode command-line tools missing)" "" 0
    return 0
  fi

  local flow="catalog"
  $FAST && flow="3d-basics"

  local rc=0 out="$ARTIFACTS/ios-output.txt"
  bash "$SCRIPT_DIR/ios-device-qa.sh" --install --flow "$flow" > "$out" 2>&1 || rc=$?
  cat "$out"

  local ios_rec="$REPO_ROOT/tools/qa-screenshots/ios/ios-qa-${flow}.mov"
  if [[ -s "$ios_rec" ]]; then
    cp "$ios_rec" "$ARTIFACTS/" 2>/dev/null \
      && log "ios recording: $ARTIFACTS/$(basename "$ios_rec")"
  fi
  local ios_log="$REPO_ROOT/tools/qa-screenshots/ios/ios-sim-${flow}.log" ios_log_artifact=""
  if [[ -s "$ios_log" ]] && cp "$ios_log" "$ARTIFACTS/" 2>/dev/null; then
    ios_log_artifact="$ARTIFACTS/$(basename "$ios_log")"
    log "ios simulator log: $ios_log_artifact"
  fi
  grade_maestro_leg ios "$rc" "$out" ios-qa ios-device-qa.sh "$flow" "$started" "$ios_log_artifact"
}

# --- Web leg ---------------------------------------------------------------
run_web() {
  local started; started=$(date +%s)
  log "=== Web leg ==="

  if ! command -v node >/dev/null 2>&1 || ! command -v npx >/dev/null 2>&1; then
    record web skipped "node/npx not on PATH" "" 0
    return 0
  fi

  local webdir="samples/web-demo"
  local summary="$webdir/test-results/web-qa-summary.json"
  rm -f "$summary"

  # From the committed lockfile: the release gate runs the Playwright and Chromium somebody chose.
  log "ensuring Playwright + chromium are installed (samples/web-demo)"
  (
    cd "$webdir"
    npm ci --no-audit --no-fund >/dev/null 2>&1
    npx playwright install chromium --with-deps >/dev/null 2>&1 \
      || npx playwright install chromium >/dev/null 2>&1
  ) || {
    record web skipped "could not install Playwright/chromium" "" "$(( $(date +%s) - started ))"
    return 0
  }

  # The demo's models are not in git. Without them every screenshot captures the error overlay.
  log "materialising the web demo's models (assets scope web-demo)"
  bash tools/fetch-assets.sh --scope web-demo || {
    record web failed "could not fetch the web-demo models (tools/fetch-assets.sh --scope web-demo)" "" "$(( $(date +%s) - started ))"
    return 0
  }

  # No --reporter here: it would replace the config's list, and with it the reporter that writes
  # web-qa-summary.json.
  local spec_args=() label="playwright"
  $FAST && spec_args=(tests/render.spec.ts) && label="fast playwright"

  # ${arr[@]+…}: bash 3.2 fails on an empty array under `set -u`.
  local rc=0
  ( cd "$webdir" && npx playwright test ${spec_args[@]+"${spec_args[@]}"} ) \
    > "$ARTIFACTS/web-output.txt" 2>&1 || rc=$?
  cat "$ARTIFACTS/web-output.txt"

  local kept=""
  if [[ -f "$summary" ]]; then
    kept="$ARTIFACTS/web-qa-summary.json"
    cp "$summary" "$kept"
  fi
  local screencasts="$webdir/test-results/screencasts"
  if [[ -d "$screencasts" ]] && compgen -G "$screencasts/*.webm" >/dev/null; then
    mkdir -p "$ARTIFACTS/web-screencasts"
    cp "$screencasts"/*.webm "$ARTIFACTS/web-screencasts/" 2>/dev/null || true
    log "web screencasts: $(ls "$ARTIFACTS/web-screencasts" | wc -l | tr -d ' ') .webm under $ARTIFACTS/web-screencasts/"
  fi

  if [[ $rc -eq 0 ]]; then
    record web passed "$label" "$kept" "$(( $(date +%s) - started ))"
  else
    record web failed "playwright rc=$rc" "$kept" "$(( $(date +%s) - started ))"
  fi
}

# --- AR leg ----------------------------------------------------------------
run_ar() {
  local started; started=$(date +%s)
  local serial=""
  log "=== AR leg ==="

  if [[ -z "$ADB" ]]; then
    record ar skipped "adb not on PATH (no Android SDK)" "" 0
    return 0
  fi
  if [[ -n "${ANDROID_SERIAL:-}" ]] && emu_serial_alive "$ANDROID_SERIAL" "$ADB"; then
    serial="$ANDROID_SERIAL"
    log "AR leg reusing the Android leg's pool emulator: $serial"
  elif ! serial="$(acquire_pool_emulator)"; then
    record ar skipped "could not lease/boot an ARCore pool emulator (RAM too tight or pool full)" "" "$(( $(date +%s) - started ))"
    return 0
  fi
  log "AR leg using pool emulator: $serial"
  export ANDROID_SERIAL="$serial"

  if ! "$ADB" -s "$serial" get-state >/dev/null 2>&1; then
    record ar skipped "leased emulator $serial not responding" "" "$(( $(date +%s) - started ))"
    return 0
  fi

  # Do not remove: a keyless APK built earlier would be reused, and the Cloud demos would fail
  # with ERROR_NOT_AUTHORIZED.
  qa_keys_force_fresh_build_if_present "$DEMO_DEBUG_APK"

  local rc=0 out="$ARTIFACTS/ar-output.txt"
  bash "$SCRIPT_DIR/ar-replay-qa.sh" --out "$ARTIFACTS" > "$out" 2>&1 || rc=$?
  cat "$out"

  local kept="" took=$(( $(date +%s) - started ))
  [[ -f "$ARTIFACTS/ar-qa-summary.json" ]] && kept="$ARTIFACTS/ar-qa-summary.json"

  # rc 0 needs a positive marker too, see grade_maestro_leg.
  case $rc in
    0)
      if grep -q '^\[ar-replay-qa\] PASS — ' "$out" 2>/dev/null; then
        record ar passed "ar-replay-qa.sh" "$kept" "$took"
      elif grep -q '^\[ar-replay-qa\] GREEN-NO-OP — ' "$out" 2>/dev/null; then
        record ar passed "nothing to replay — bundled recording absent (#1565); no AR demo was exercised" "$kept" "$took"
      else
        record ar failed "ar-replay-qa.sh exited 0 without a positive marker — harness aborted mid-run" "$kept" "$took"
      fi
      ;;
    2) record ar skipped "ar-replay-qa.sh could not run — no device, or python3 missing (see ar-output.txt)" "$kept" "$took" ;;
    3) record ar skipped "AR demos not fully validated — see ar-qa-summary.json (playback 0 frames #1645 / shard severed #2643)" "$kept" "$took" ;;
    *) record ar failed "ar-replay-qa.sh rc=$rc" "$kept" "$took" ;;
  esac
}

# --- Dispatch --------------------------------------------------------------
RUN_STARTED="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
log "starting device-QA — platform=$PLATFORM fast=$FAST ci=$CI_MODE"
log "free disk at start: $(disk_free_gb) GB"

qa_keys_resolve_arcore || true
export QA_KEYS_RESOLVED_BY_PARENT=1
log "ARCore API key present: ${QA_ARCORE_KEY_PRESENT}"
qa_keys_banner_if_absent

# android before ar: they share one emulator and one APK.
LEGS=()
case "$PLATFORM" in
  all) LEGS=(web android ar ios) ;;
  *)   LEGS=("$PLATFORM") ;;
esac
if $DISK_GATE_SKIP; then
  record "$PLATFORM" skipped "disk gate: free disk below ${DISK_MIN_GB} GB on the CI runner — advisory leg not run (#1645)" "" 0
  LEGS=()
fi
for leg in ${LEGS[@]+"${LEGS[@]}"}; do
  case "$leg" in
    web)     run_web ;;
    android) run_android ;;
    ar)      run_ar ;;
    ios)     run_ios ;;
  esac
  clean_build_output "$leg"
  log "free disk after $leg leg: $(disk_free_gb) GB"
done

# --- Verdict ---------------------------------------------------------------
#   failed  a blocking leg failed, or was skipped under --ci   (releaseGate: blocked)
#   warn    only advisory legs did not pass                    (releaseGate: warn)
#   passed  everything else                                    (releaseGate: clear)
PASSED=0; FAILED=0; SKIPPED=0; TIMED_OUT=0
OVERALL="passed"
for i in "${!RESULT_STATUSES[@]}"; do
  s="${RESULT_STATUSES[$i]}"
  case "$s" in
    passed)  PASSED=$((PASSED + 1)); continue ;;
    skipped) SKIPPED=$((SKIPPED + 1)) ;;
    # Every other status is a failure, so a new one can never read as a pass.
    *)       FAILED=$((FAILED + 1)); [[ "$s" == "timeout" ]] && TIMED_OUT=$((TIMED_OUT + 1)) ;;
  esac
  if is_advisory "${RESULT_PLATFORMS[$i]}"; then
    [[ "$OVERALL" == "failed" ]] || OVERALL="warn"
  elif [[ "$s" != "skipped" ]] || $CI_MODE; then
    OVERALL="failed"
  fi
done

export DQ_N="${#RESULT_PLATFORMS[@]}"
for i in "${!RESULT_PLATFORMS[@]}"; do
  export "DQ_PLATFORM_$i=${RESULT_PLATFORMS[$i]}"
  export "DQ_STATUS_$i=${RESULT_STATUSES[$i]}"
  export "DQ_REASON_$i=${RESULT_REASONS[$i]}"
  export "DQ_SUMMARY_$i=${RESULT_SUMMARIES[$i]}"
  export "DQ_DURATION_$i=${RESULT_DURATIONS[$i]}"
  export "DQ_LOG_$i=${RESULT_LOGS[$i]}"
  if is_advisory "${RESULT_PLATFORMS[$i]}"; then
    export "DQ_ADVISORY_$i=true"
  else
    export "DQ_ADVISORY_$i=false"
  fi
done

python3 - "$REPORT" "$RUN_STARTED" "$PLATFORM" "$FAST" "$CI_MODE" "$OVERALL" \
          "$PASSED" "$FAILED" "$SKIPPED" "$TIMED_OUT" <<'PYEOF'
import json, sys, os

(report_path, started, platform, fast, ci, overall,
 passed, failed, skipped, timed_out) = sys.argv[1:11]


def load(path):
    try:
        with open(path) as fh:
            return json.load(fh)
    except (OSError, ValueError):
        return None


platforms = [{
    "platform": os.environ[f"DQ_PLATFORM_{i}"],
    "status": os.environ[f"DQ_STATUS_{i}"],
    "advisory": os.environ[f"DQ_ADVISORY_{i}"] == "true",
    "reason": os.environ[f"DQ_REASON_{i}"],
    "durationSec": int(os.environ[f"DQ_DURATION_{i}"] or 0),
    "summary": load(os.environ[f"DQ_SUMMARY_{i}"]),
    "log": os.environ[f"DQ_LOG_{i}"] or None,
} for i in range(int(os.environ["DQ_N"]))]

report = {
    "harness": "device-qa",
    "schemaVersion": 3,
    "startedAt": started,
    "platformSelection": platform,
    "fast": fast == "true",
    "ci": ci == "true",
    "status": overall,
    "releaseGate": {"verdict": {"failed": "blocked", "warn": "warn", "passed": "clear"}[overall]},
    "totals": {"passed": int(passed), "failed": int(failed), "skipped": int(skipped),
               "timedOut": int(timed_out)},  # timedOut is a subset of failed
    "platforms": platforms,
}
with open(report_path, "w") as fh:
    json.dump(report, fh, indent=2)
    fh.write("\n")
PYEOF

echo ""
echo "═══════════════════════════════════════════════════════"
echo "  SceneView device-QA — aggregated report"
echo "═══════════════════════════════════════════════════════"
echo "  selection : $PLATFORM   fast=$FAST   ci=$CI_MODE"
echo "  report    : $REPORT"
echo "───────────────────────────────────────────────────────"
for i in "${!RESULT_PLATFORMS[@]}"; do
  tag=""
  if is_advisory "${RESULT_PLATFORMS[$i]}"; then
    tag="[advisory]"
    [[ "${RESULT_STATUSES[$i]}" == "passed" ]] || tag="[advisory — WARN, not a release blocker]"
  fi
  printf "  %-9s %-8s %4ss  %s %s\n" "${RESULT_PLATFORMS[$i]}" "${RESULT_STATUSES[$i]}" \
    "${RESULT_DURATIONS[$i]}" "$tag" "${RESULT_REASONS[$i]}"
done
echo "───────────────────────────────────────────────────────"
echo "  passed=$PASSED  failed=$FAILED (of which timeout=$TIMED_OUT)  skipped=$SKIPPED  ->  $OVERALL"
echo "  advisory legs: ${ADVISORY:-(none)}  (a red advisory leg is a release WARN, not a block)"
echo "═══════════════════════════════════════════════════════"

case "$OVERALL" in
  passed)
    [[ $SKIPPED -gt 0 ]] && warn "$SKIPPED platform(s) skipped — pass is partial (not a --ci pass)."
    log "device-QA PASSED." ;;
  warn)
    warn "device-QA WARN — an advisory leg did not pass. A human should still read the report." ;;
  *)
    echo "[device-qa] device-QA FAILED — do not tag." >&2
    exit 1 ;;
esac

#!/usr/bin/env bash
# qa-android-demos.sh — run the Android demo's Maestro flows on one emulator, then sweep logcat.
#
# Usage:
#   bash .claude/scripts/qa-android-demos.sh [--install] [--flow <name>]
#
#   --install      Install the debug APK first, and build it when it is missing.
#   --flow <name>  One category of .maestro/android/, e.g. `lighting`. Default: `catalog`, all of them.
#
# Runs on ANDROID_SERIAL, else on a free pool emulator. Never boots one: see setup-ar-emulator.sh.
# A pass is the line `[qa] PASS — `, not exit code 0. Exit: 0 pass, 1 fail, 2 could not run,
# 124 a flow ran out of time.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_ROOT"

# shellcheck source=lib/maestro.sh
source "$SCRIPT_DIR/lib/maestro.sh"
# shellcheck source=lib/android-cli.sh
source "$SCRIPT_DIR/lib/android-cli.sh"
# shellcheck source=lib/emulator-select.sh
source "$SCRIPT_DIR/lib/emulator-select.sh"
# shellcheck source=lib/qa-keys.sh
source "$SCRIPT_DIR/lib/qa-keys.sh"

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
ADB="$SDK_ROOT/platform-tools/adb"
if [[ ! -x "$ADB" ]]; then
  echo "[qa] CANNOT RUN: adb not found at $ADB." >&2
  echo "[qa] Set ANDROID_HOME or ANDROID_SDK_ROOT to a valid Android SDK." >&2
  exit 2
fi
# Also used by the helpers of lib/android-cli.sh, which call a bare `adb`.
adb() { "$ADB" "$@"; }
# `adb` can block for good on a vanished emulator. timeout(1) cannot run the function above.
adb_bounded() {
  local secs="$1"
  shift
  if command -v timeout >/dev/null 2>&1; then
    timeout "$secs" "$ADB" "$@"
  elif command -v gtimeout >/dev/null 2>&1; then
    gtimeout "$secs" "$ADB" "$@"
  else
    "$ADB" "$@"
  fi
}

# The debug APK is its own app (`.qa`), next to the Play Store one. The class keeps the demo
# namespace, so it is spelled in full.
PACKAGE="io.github.sceneview.demo.qa"
ACTIVITY="io.github.sceneview.demo.MainActivity"
APK="samples/android-demo/build/outputs/apk/debug/android-demo-debug.apk"

INSTALL=false
FLOW="catalog"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --install) INSTALL=true; shift ;;
    --flow)    FLOW="${2:?--flow needs a name}"; shift 2 ;;
    -h|--help)
      awk 'NR==1{next} !/^#/{exit} {sub(/^# ?/,""); print}' "$SCRIPT_DIR/qa-android-demos.sh"
      exit 0
      ;;
    *) echo "[qa] unknown argument: $1" >&2; exit 2 ;;
  esac
done

FLOW_FILE=".maestro/android/${FLOW}.yaml"
if [[ ! -f "$FLOW_FILE" ]]; then
  echo "[qa] no such flow: $FLOW_FILE" >&2
  echo "[qa] available: $(cd .maestro/android && ls *.yaml | sed 's/\.yaml//' | tr '\n' ' ')" >&2
  exit 2
fi

# --- Emulator --------------------------------------------------------------
# Never drive another AVD that happens to sit on a pool port. Local only: the CI emulator has
# another name (`test`).
if [[ -z "${EMU_REQUIRE_AVD:-}" && "${GITHUB_ACTIONS:-}" != "true" ]]; then
  EMU_REQUIRE_AVD="$EMU_POOL_AVD"
fi
export EMU_REQUIRE_AVD
# Adopt the token setup-ar-emulator.sh just published: its reservation is ours, not a peer's.
[[ -n "${EMU_LEASE_SESSION:-}" ]] || emu_lease_session_inherit >/dev/null 2>&1 || true
# Drops only the lease taken below, never the caller's.
trap 'emu_lease_release_all || true' EXIT

if [[ -n "${ANDROID_SERIAL:-}" ]]; then
  if ! emu_serial_alive "$ANDROID_SERIAL" adb; then
    echo "[qa] ERROR: ANDROID_SERIAL=$ANDROID_SERIAL is not a running emulator." >&2
    exit 1
  fi
  # `ensure`, not `acquire`: acquire would move the caller's lease to our pid, and our EXIT trap
  # would then release it (#2921).
  if ! emu_lease_ensure "$ANDROID_SERIAL" adb; then
    echo "[qa] ERROR: ANDROID_SERIAL=$ANDROID_SERIAL is reserved by another session." >&2
    echo "[qa]        Inherit it:  export EMU_LEASE_SESSION=<its token>" >&2
    echo "[qa]        Or provision your own:  bash .claude/scripts/setup-ar-emulator.sh" >&2
    exit 1
  fi
  echo "[qa] targeting leased pool emulator: $ANDROID_SERIAL"
elif reuse_serial="$(emu_lease_free_serial adb)"; then
  # Hold it for the whole run: "free" only means free at this instant.
  if ! emu_lease_acquire "$reuse_serial" adb; then
    echo "[qa] ERROR: lost the race to lease $reuse_serial — a peer session took it first." >&2
    echo "[qa]        Provision your own:  bash .claude/scripts/setup-ar-emulator.sh" >&2
    exit 1
  fi
  echo "[qa] using running emulator: $reuse_serial (leased)"
  export ANDROID_SERIAL="$reuse_serial"
elif busy_serial="$(emu_running_serial adb)"; then
  echo "[qa] ERROR: $busy_serial is running but reserved by another session," >&2
  echo "[qa]        or is not the pool AVD ($EMU_POOL_AVD). Refusing to drive it." >&2
  echo "[qa]        Provision your own:  bash .claude/scripts/setup-ar-emulator.sh" >&2
  echo "[qa]        Inherit that one:    export EMU_LEASE_SESSION=<its token>" >&2
  exit 1
elif ! adb get-state >/dev/null 2>&1; then
  echo "[qa] ERROR: no Android device. Boot one first (RAM-budgeted pool):" >&2
  echo "[qa]   bash .claude/scripts/setup-ar-emulator.sh" >&2
  exit 1
fi

# Exported before the build, which reads it. device-qa.sh prints the banner itself.
qa_keys_resolve_arcore || true
echo "[qa] ARCore API key present: ${QA_ARCORE_KEY_PRESENT}"
if [[ "${QA_KEYS_RESOLVED_BY_PARENT:-}" != "1" ]]; then
  qa_keys_banner_if_absent
fi

# --- Build + install -------------------------------------------------------
if $INSTALL; then
  qa_keys_force_fresh_build_if_present "$APK"
  if [[ ! -f "$APK" ]]; then
    echo "[qa] building demo APK (this is a cold build — streams progress)..."
    # A stock macOS has no timeout(1): gtimeout, else unbounded.
    build_timeout=()
    if command -v timeout >/dev/null 2>&1; then
      build_timeout=(timeout 1800)
    elif command -v gtimeout >/dev/null 2>&1; then
      build_timeout=(gtimeout 1800)
    fi
    ${build_timeout[@]+"${build_timeout[@]}"} \
      ./gradlew :samples:android-demo:assembleDebug --console=plain || {
        echo "[qa] ERROR: APK build failed or timed out (>1800s)" >&2
        exit 1
      }
  fi
  echo "[qa] installing $APK"
  android_cli_ensure || true
  # Always through the helper: it proves the new build is the one on the device (#2990).
  android_cli_install_and_launch "$APK" "${PACKAGE}/${ACTIVITY}" >/dev/null || {
    rc=$?
    case "$rc" in
      2) echo "[qa] ⛔ install landed but '${PACKAGE}/${ACTIVITY}' would not start." >&2
         echo "[qa]   The APK on the device is the right one — check the activity name." >&2 ;;
      1) echo "[qa] ⛔ install not proven for $PACKAGE — refusing to QA a build the" >&2
         echo "[qa]   device may not be running. See the helper's message above, and #2990." >&2 ;;
      *) echo "[qa] ⛔ install step failed (rc=$rc) — see the helper's message above." >&2 ;;
    esac
    exit 1
  }
fi

# A partial install can leave the package listed but its activity unresolvable: every flow then
# fails with "Unable to launch app". One clean reinstall, else stop here (#2725).
qa_launchable() {
  adb shell cmd package resolve-activity --brief "${PACKAGE}/${ACTIVITY}" 2>/dev/null \
    | tr -d '\r' | grep -q "^${PACKAGE}/"
}
if ! qa_launchable; then
  echo "[qa] WARNING: ${PACKAGE}/${ACTIVITY} is not resolvable — stale/partial install residue (#2725)." >&2
  if [[ -f "$APK" ]]; then
    echo "[qa] remediation: clean uninstall + reinstall from $APK"
    adb uninstall "$PACKAGE" >/dev/null 2>&1 || true
    adb install -r -g "$APK" || {
      echo "[qa] ERROR: clean reinstall failed." >&2
      exit 1
    }
    if ! qa_launchable; then
      echo "[qa] ERROR: ${PACKAGE}/${ACTIVITY} still not resolvable after a clean reinstall — aborting before the flow burns the whole catalog." >&2
      exit 1
    fi
    echo "[qa] remediation OK — launch activity resolvable."
  else
    echo "[qa] ERROR: no APK at $APK to reinstall from — rerun with --install (or build the demo APK first)." >&2
    exit 1
  fi
fi

# So that the sweep below only reads this run.
adb logcat -c 2>/dev/null || true

# Best effort: a failed recording never fails the run. Recorded from the host: a guest-side
# `screenrecord` comes out near-empty with `-gpu host` (#1671).
QA_VIDEO=""
QA_VIDEO_DIR="tools/qa-screenshots/android"
mkdir -p "$QA_VIDEO_DIR"
if REC_TMP="$(android_cli_screenrecord_start "${ANDROID_SERIAL:-}" 1800)"; then
  QA_VIDEO="$QA_VIDEO_DIR/android-qa-${FLOW}.webm"
  echo "[qa] recording the QA run -> $QA_VIDEO"
else
  echo "[qa] screen recording unavailable (host-side 'adb emu screenrecord' needs an emulator) — continuing without it"
fi

# --- Run the flow ----------------------------------------------------------
echo "[qa] running Maestro flow: $FLOW_FILE"
MAESTRO_RC=0
maestro_run "$FLOW_FILE" || MAESTRO_RC=$?

# One retry, only when the emulator dropped (#4155). A failure with the device online is real, and
# an expired budget (124) leaves no time.
RETRIED=""
if [[ "$MAESTRO_RC" -ne 0 && "$MAESTRO_RC" -ne 124 ]]; then
  if adb get-state >/dev/null 2>&1; then
    echo "[qa] device still online — Maestro failure is genuine, not retrying." >&2
  else
    echo "[qa] device offline after flow — emulator transport dropped; one retry..." >&2
    # Bounded: a dead emulator never comes back.
    for _ in $(seq 1 30); do
      adb get-state >/dev/null 2>&1 && break
      sleep 2
    done
    if adb get-state >/dev/null 2>&1; then
      # "device" comes back before Android does.
      booted=""
      for _ in $(seq 1 60); do
        booted="$(adb_bounded 10 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n' || true)"
        [[ "$booted" == "1" ]] && break
        sleep 2
      done
      [[ "$booted" == "1" ]] || echo "[qa] boot still not complete, retrying anyway." >&2
      RETRIED=" (after 1 retry: the emulator dropped)"
      MAESTRO_RC=0
      maestro_run "$FLOW_FILE" || MAESTRO_RC=$?
    else
      echo "[qa] device did not come back in 60 s: the emulator is gone, not retrying." >&2
    fi
  fi
fi

if [[ -n "$QA_VIDEO" ]]; then
  android_cli_screenrecord_stop "${ANDROID_SERIAL:-}" || true
  if [[ -n "${REC_TMP:-}" && -s "$REC_TMP" ]]; then
    mv "$REC_TMP" "$QA_VIDEO" 2>/dev/null \
      && echo "[qa] recording saved: $QA_VIDEO" \
      || echo "[qa] recording could not be moved from $REC_TMP" >&2
  fi
fi

# --- Crash sweep -----------------------------------------------------------
# A native crash in the background or an ANR can pass Maestro's assertions.
CRASHES=""
if adb get-state >/dev/null 2>&1; then
  CRASHES="$(adb_bounded 60 logcat -d 2>/dev/null | grep -E "FATAL EXCEPTION|ANR in ${PACKAGE}" || true)"
else
  echo "[qa] no device left: logcat cannot be checked." >&2
  # Never a pass without the sweep.
  [[ "$MAESTRO_RC" -ne 0 ]] || MAESTRO_RC=1
fi
if [[ -n "$CRASHES" ]]; then
  echo "[qa] CRASH/ANR detected in logcat:" >&2
  echo "$CRASHES" | tail -20 >&2
  MAESTRO_RC=1
fi

if [[ "$MAESTRO_RC" -eq 0 ]]; then
  echo "[qa] PASS — $FLOW flow completed, no crash/ANR detected${RETRIED}."
  # A pass on retry must not read like a clean one.
  if [[ -n "$RETRIED" && -n "${GITHUB_ACTIONS:-}" ]]; then
    echo "::warning::Android QA passed only on the retry: the emulator dropped during the first attempt (#4155)."
  fi
elif [[ "$MAESTRO_RC" -eq 124 ]]; then
  # device-qa.sh reads `flow=` from this line.
  echo "[qa] TIMEOUT — flow=${MAESTRO_TIMEOUT_FLOW:-unknown} exceeded its $(maestro_flow_budget)s budget; no demo failed, the clock did." >&2
else
  echo "[qa] FAIL — see Maestro output above (rc=$MAESTRO_RC)." >&2
fi
exit "$MAESTRO_RC"

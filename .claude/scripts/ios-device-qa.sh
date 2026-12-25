#!/usr/bin/env bash
# ios-device-qa.sh — run the iOS demo's Maestro flows on a simulator, then sweep its log.
#
# Usage:
#   bash .claude/scripts/ios-device-qa.sh [--install] [--flow <name>] [--simulator <name>]
#
#   --install           Build the demo for the simulator and install it.
#   --flow <name>       One category of .maestro/ios/, e.g. `3d-basics`. Default: `catalog`, all of them.
#   --simulator <name>  Device to boot when none is booted. Default: any iPhone of this Xcode.
#
# A pass is the line `[ios-qa] PASS — `, not exit code 0. Exit: 0 pass, 1 fail, 2 could not run,
# 124 a flow ran out of time.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_ROOT"

# shellcheck source=lib/maestro.sh
source "$SCRIPT_DIR/lib/maestro.sh"
# shellcheck source=lib/ios-simulator.sh
source "$SCRIPT_DIR/lib/ios-simulator.sh"

BUNDLE_ID="io.github.sceneview.demo"
# CFBundleExecutable, the process name in the log. The scheme is SceneViewDemo.
PROCESS_NAME="SceneView"
DEMO_DIR="samples/ios-demo"
XCODE_PROJECT="SceneViewDemo.xcodeproj"
XCODE_SCHEME="SceneViewDemo"

INSTALL=false
FLOW="catalog"
SIMULATOR=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --install)   INSTALL=true; shift ;;
    --flow)      FLOW="${2:?--flow needs a name}"; shift 2 ;;
    --simulator) SIMULATOR="${2:?--simulator needs a name}"; shift 2 ;;
    -h|--help)
      awk 'NR==1{next} !/^#/{exit} {sub(/^# ?/,""); print}' "$SCRIPT_DIR/ios-device-qa.sh"
      exit 0
      ;;
    *) echo "[ios-qa] unknown argument: $1" >&2; exit 2 ;;
  esac
done

FLOW_FILE=".maestro/ios/${FLOW}.yaml"
if [[ ! -f "$FLOW_FILE" ]]; then
  echo "[ios-qa] no such flow: $FLOW_FILE" >&2
  echo "[ios-qa] available: $(cd .maestro/ios && ls *.yaml | sed 's/\.yaml//' | tr '\n' ' ')" >&2
  exit 2
fi

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "[ios-qa] CANNOT RUN: the iOS simulator only runs on macOS." >&2
  exit 2
fi
if ! command -v xcrun >/dev/null 2>&1; then
  echo "[ios-qa] CANNOT RUN: xcrun not found — install Xcode + command-line tools." >&2
  exit 2
fi

# --- Simulator -------------------------------------------------------------
BOOTED_UDID="$(xcrun simctl list devices booted -j \
  | python3 -c 'import json,sys; ds=json.load(sys.stdin)["devices"]; \
print(next((d["udid"] for v in ds.values() for d in v if d.get("state")=="Booted"), ""))' \
  2>/dev/null || true)"

if [[ -z "$BOOTED_UDID" ]]; then
  if [[ -z "$SIMULATOR" ]]; then
    echo "[ios-qa] no booted simulator — resolving one..."
    if ! TARGET_UDID="$(ios_simulator_udid)"; then
      exit 1
    fi
  else
    echo "[ios-qa] no booted simulator — booting \"$SIMULATOR\"..."
    TARGET_UDID="$(xcrun simctl list devices available -j \
      | python3 -c "import json,sys; ds=json.load(sys.stdin)['devices']; \
print(next((d['udid'] for v in ds.values() for d in v if d.get('name')=='$SIMULATOR'), ''))" \
      2>/dev/null || true)"
    if [[ -z "$TARGET_UDID" ]]; then
      echo "[ios-qa] ERROR: no available simulator named \"$SIMULATOR\"." >&2
      echo "[ios-qa] list devices with: xcrun simctl list devices available" >&2
      exit 1
    fi
  fi
  xcrun simctl boot "$TARGET_UDID"
  BOOTED_UDID="$TARGET_UDID"
fi
echo "[ios-qa] using simulator $BOOTED_UDID"

# --- Build + install -------------------------------------------------------
if $INSTALL; then
  echo "[ios-qa] building $XCODE_SCHEME for the simulator (this is heavy)..."
  DERIVED_DATA="$(mktemp -d)"
  xcodebuild build \
    -project "$DEMO_DIR/$XCODE_PROJECT" \
    -scheme "$XCODE_SCHEME" \
    -destination "id=$BOOTED_UDID" \
    -derivedDataPath "$DERIVED_DATA" \
    | { command -v xcpretty >/dev/null 2>&1 && xcpretty || cat; }

  APP_PATH="$(find "$DERIVED_DATA/Build/Products" -name 'SceneView.app' -maxdepth 3 -print -quit)"
  if [[ -z "$APP_PATH" ]]; then
    echo "[ios-qa] ERROR: build succeeded but SceneView.app was not found." >&2
    rm -rf "$DERIVED_DATA"
    exit 1
  fi
  echo "[ios-qa] installing $APP_PATH"
  xcrun simctl install "$BOOTED_UDID" "$APP_PATH"
  rm -rf "$DERIVED_DATA"
fi

# Best effort: recordVideo needs hardware Metal, which a CI VM may lack. h264: hevc glitches.
REC_PID=""
QA_VIDEO_DIR="tools/qa-screenshots/ios"
QA_VIDEO="$QA_VIDEO_DIR/ios-qa-${FLOW}.mov"
mkdir -p "$QA_VIDEO_DIR"
xcrun simctl io "$BOOTED_UDID" recordVideo --codec h264 --force "$QA_VIDEO" \
  >/dev/null 2>&1 &
REC_PID=$!
sleep 1
if kill -0 "$REC_PID" 2>/dev/null; then
  echo "[ios-qa] recording the QA run -> $QA_VIDEO"
else
  REC_PID=""
  echo "[ios-qa] screen recording unavailable (recordVideo needs hardware Metal) — continuing without it"
fi

# The process and the subsystem carry the app's own lines. A signal death leaves only a system line
# that names the bundle id, hence the third clause.
SIM_LOG="$QA_VIDEO_DIR/ios-sim-${FLOW}.log"
: > "$SIM_LOG"
xcrun simctl spawn "$BOOTED_UDID" log stream \
  --predicate "process == \"$PROCESS_NAME\" OR subsystem == \"$BUNDLE_ID\" OR eventMessage CONTAINS \"$BUNDLE_ID\"" \
  --style compact \
  > "$SIM_LOG" 2>/dev/null &
LOG_PID=$!
# SIGINT, not SIGKILL: recordVideo must finalise the .mov.
trap 'kill -INT "${REC_PID:-}" 2>/dev/null || true; kill "$LOG_PID" 2>/dev/null || true' EXIT

# --- Run the flow ----------------------------------------------------------
# Without --udid, Maestro picks a running Android emulator and the iOS leg tests the wrong app.
echo "[ios-qa] running Maestro flow: $FLOW_FILE"
MAESTRO_RC=0
maestro_run "$FLOW_FILE" --udid "$BOOTED_UDID" || MAESTRO_RC=$?

if [[ -n "$REC_PID" ]]; then
  kill -INT "$REC_PID" 2>/dev/null || true
  wait "$REC_PID" 2>/dev/null || true
  if [[ -s "$QA_VIDEO" ]]; then
    echo "[ios-qa] recording saved: $QA_VIDEO"
  fi
fi

# Let the log stream flush.
sleep 1
kill "$LOG_PID" 2>/dev/null || true
echo "[ios-qa] simulator log: $SIM_LOG"

# --- Crash sweep -----------------------------------------------------------
# Not matched on purpose: a bare "Terminating app" and SIGKILL, which every clean stop between two
# demos logs.
CRASHES="$(grep -E "Fatal error|NSException|EXC_BAD_ACCESS|did crash|Terminating app due to|code:SIG(SEGV|ABRT|BUS|ILL|TRAP|FPE)" "$SIM_LOG" 2>/dev/null || true)"
if [[ -n "$CRASHES" ]]; then
  echo "[ios-qa] CRASH detected in the simulator log:" >&2
  echo "$CRASHES" | tail -20 >&2
  MAESTRO_RC=1
fi

if [[ "$MAESTRO_RC" -eq 0 ]]; then
  echo "[ios-qa] PASS — $FLOW flow completed, no crash detected."
elif [[ "$MAESTRO_RC" -eq 124 ]]; then
  # device-qa.sh reads `flow=` from this line.
  echo "[ios-qa] TIMEOUT — flow=${MAESTRO_TIMEOUT_FLOW:-unknown} exceeded its $(maestro_flow_budget)s budget; no demo failed, the clock did." >&2
else
  echo "[ios-qa] FAIL — see Maestro output above (rc=$MAESTRO_RC)." >&2
fi
exit "$MAESTRO_RC"

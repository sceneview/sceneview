#!/usr/bin/env bash
# ar-replay-qa.sh — autonomous AR-demo replay QA, headless, no physical device.
#
# Slice 4 of the device-QA harness umbrella (#1560, this slice #1565).
#
# What it does:
#   1. Builds + installs the android-demo *debug* APK (the debug sourceSet
#      ships the bundled ARCore recording the harness replays).
#   2. Runs the `ARReplayHarnessTest` instrumentation test, which deep-links
#      every Augmented Reality demo with a recorded ARCore session. A debug
#      build hands the recording to every `ARSceneView` through one probe
#      (`LocalARSessionProbe`), so every demo replays it, and each demo is
#      graded on real checks: frames replayed, scene brightness, plane within
#      N frames, anchor tracking, model coverage on screen, model brightness
#      (per-demo set in ARReplayHarnessTest.CHECKS). A failed check is verdict
#      `failed` with the measured value; a screenshot per demo is pulled into
#      `<out>/ar-replay/`.
#
#      Recordings: every .mp4 in the corpus dir (`--corpus`, default
#      `samples/android-demo/ar-corpus/`, gitignored — real clips never go in
#      git) is pushed to the device and replayed through every demo; with no
#      corpus, the bundled debug clip is used.
#
#      Sharded (#2643): the sweep is split into `AR_SHARD_COUNT` (default 6)
#      separate `am instrument` runs — `-e ar_shard_index <i> -e ar_shard_count
#      <n>` — with an `am force-stop` between them. A single process replaying
#      all ~32 AR demos back-to-back sustains ~4 min of Filament/GL work on the
#      software-GPU CI emulator, enough CPU/RAM pressure to sever the `am
#      instrument -w` adb connection mid-sweep (rc=255, no verdict recovered).
#      Bounding each process to a few demos keeps every shard short enough to
#      finish; a shard that is still severed costs only its own demos — the
#      others produce real per-demo verdicts. Each shard's summary is pulled and
#      the per-shard verdicts are merged; any demo a shard PLANNED but never
#      reached (severed early) is recorded `skipped` with an environmental
#      reason — never lost silently, never a fake pass.
#
#      Honesty gate (#1645): ARCore dataset playback needs camera-stream
#      support the x86 software-GPU CI emulator does not provide. When
#      `ar-record-playback` advances 0 frames the harness reports it as
#      `skipped` (with a reason) — NOT a misleading `pass` — and this script
#      exits 3 so the device-QA orchestrator records the AR leg as `skipped`.
#   3. Pulls the machine-readable verdict `ar-qa-summary.json` the test wrote
#      to `/sdcard/Download/SceneView/` and echoes its path.
#
# This is the entrypoint the slice-5 orchestrator runner (`device-qa.sh`,
# #1566) calls for the Android-AR leg. The JSON shape mirrors the device-QA
# harness convention: `{ harness, passed, total, demos: [{ id, verdict,
# replayedFrames }] }` — see ARReplayHarnessTest.writeSummary().
#
# Requirements:
#   - An ARCore-friendly emulator (or device). `setup-ar-emulator.sh`
#     provisions one with Google Play Services for AR.
#   - A connected, booted device — this script does not boot one.
#
# Usage:
#   bash .claude/scripts/ar-replay-qa.sh [--no-install] [--out <dir>]
#        [--demos id1,id2] [--hide-models] [--corpus <dir>]
#
# Options:
#   --no-install   Skip the build+install step (APK already on device).
#   --out <dir>    Directory to copy ar-qa-summary.json into. Also receives
#                  ar-logcat.txt (streamed for the whole run) and
#                  ar-instrumentation.txt (teed `am instrument` output) so a
#                  crash is diagnosable from the artifact bundle (#2620).
#                  Default: a temp dir; the resolved path is printed last.
#   --demos <ids>  Replay only these demo launch ids (comma-separated).
#   --hide-models  Hide every model during the replay: the deliberate failure
#                  that must make MODEL_COVERAGE fail (exit 1) on the
#                  placement demos — proof the coverage check bites.
#   --corpus <dir> Host dir of real ARCore .mp4 clips to replay (pushed to
#                  /sdcard/Download/SceneView/ar-corpus/). Default:
#                  samples/android-demo/ar-corpus/ when it exists.
#   -h | --help    Show this help.
#
# Exit status (computed by merging every shard's verdict):
#   0  every AR demo survived recorded-session replay AND the recorded ARCore
#      dataset genuinely replayed frames (verdict `replayed`); OR every shard
#      assumeTrue-skipped because the bundled recording is absent (sparse
#      checkout / release build) — a no-op that stays green (#1565)
#   1  one or more demos crashed (verdict `crashed` — a real product regression)
#      or failed a check (verdict `failed` — dark render, model invisible or
#      giant, no plane, no anchor),
#      OR the harness died before writing ANY verdict for ANY shard (a setUp /
#      asset-deploy crash). The merged summary names the crashed demo(s) and the
#      captured logcat holds the crash signature (#2620)
#   2  could not run — no device / emulator connected, or python3 (which merges
#      the shard verdicts) is unavailable on this host. Never a verdict about AR
#   3  SKIPPED — no demo crashed, but one or more demos were not validated:
#      `ar-record-playback` advanced 0 frames (ARCore dataset playback is
#      unsupported on this emulator — #1645), and/or a shard was severed under
#      emulator memory/CPU pressure so its demos were recorded `skipped`
#      (environmental — #2643). Reported honestly per-demo — never a fake pass.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# This script lives in `.claude/scripts/`, so the repo root is two levels up.
# Resolving it from BASH_SOURCE (not the caller's CWD) keeps every path below
# — `./gradlew`, the demo module — correct no matter where this script is
# invoked from (e.g. device-qa.sh runs it with a non-repo-root CWD, #1585).
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_ROOT"

# shellcheck source=lib/android-cli.sh
source "$SCRIPT_DIR/lib/android-cli.sh"
# RAM-budgeted adaptive emulator pool helpers (#1647 → #1654, #2862) — so a
# standalone replay run HOLDS a lease on the pool emulator it drives instead of
# injecting input into an AVD a peer session is already interpreting.
# shellcheck source=lib/emulator-select.sh
source "$SCRIPT_DIR/lib/emulator-select.sh"

INSTALL=1
OUT_DIR=""
DEMOS=""
HIDE_MODELS=0
CORPUS_DIR=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-install) INSTALL=0; shift ;;
    --out) OUT_DIR="${2:?--out needs a directory}"; shift 2 ;;
    --demos) DEMOS="${2:?--demos needs a comma-separated id list}"; shift 2 ;;
    --hide-models) HIDE_MODELS=1; shift ;;
    --corpus) CORPUS_DIR="${2:?--corpus needs a directory}"; shift 2 ;;
    -h|--help)
      sed -n '2,92p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
      exit 0
      ;;
    *) echo "[ar-replay-qa] unknown option: $1" >&2; exit 1 ;;
  esac
done

# ── Host check ─────────────────────────────────────────────────────────────
# The per-shard verdicts are merged with python3 at the end of the run. Checked
# up front so a host without it does not spend a full emulator sweep first, and
# reported as exit 2 (could not run) — never exit 1, which this script reserves
# for "a demo crashed" (#3192).
if ! command -v python3 >/dev/null 2>&1; then
  echo "[ar-replay-qa] CANNOT RUN: python3 unavailable — the shard verdicts cannot be merged." >&2
  echo "[ar-replay-qa] Tooling gap on this host, not an AR regression." >&2
  exit 2
fi

# ── Resolve adb from the Android SDK, not PATH ─────────────────────────────
# When adb isn't on PATH, every bare `adb` call below fails rc=127 and this
# script reports "harness died before writing any verdict" — a false
# product-regression red (observed 2026-09-22). Fail fast, before any build.
# Same SDK_ROOT resolution as setup-ar-emulator.sh.
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
ADB="$SDK_ROOT/platform-tools/adb"
if [[ ! -x "$ADB" ]]; then
  echo "[ar-replay-qa] CANNOT RUN: adb not found at $ADB." >&2
  echo "[ar-replay-qa] Set ANDROID_HOME or ANDROID_SDK_ROOT to a valid Android SDK." >&2
  exit 2
fi

# ── Device check ───────────────────────────────────────────────────────────
# Remember whether a parent (device-qa.sh) handed us the serial: it already
# owns the pool lease under its own pid, so we must NOT lease/release around it.
PARENT_PROVIDED_SERIAL="${ANDROID_SERIAL:-}"
SERIAL="$(android_cli_pick_serial || true)"
if [[ -z "$SERIAL" ]]; then
  echo "[ar-replay-qa] no single device/emulator connected." >&2
  echo "[ar-replay-qa] boot one first: bash .claude/scripts/setup-ar-emulator.sh" >&2
  exit 2
fi
echo "[ar-replay-qa] target device: $SERIAL"

# ── Pool-lease bookkeeping (#2862) ─────────────────────────────────────────
# Standalone, ar-replay-qa.sh used to drive whatever android_cli_pick_serial
# returned with NO notion of a reservation, so two standalone runs (or one
# racing a peer's provisioning) could inject input into the same pool emulator
# at once. HOLD a lease for the run when (a) we are standalone — a parent that
# exported ANDROID_SERIAL already holds it — and (b) the target is a pool
# emulator (a physical device is not pool-managed). The EXIT trap releases it.
if [[ -z "$PARENT_PROVIDED_SERIAL" ]]; then
  if [[ -z "${EMU_REQUIRE_AVD:-}" && "${GITHUB_ACTIONS:-}" != "true" ]]; then
    EMU_REQUIRE_AVD="$EMU_POOL_AVD"
  fi
  export EMU_REQUIRE_AVD
  # Adopt a token a `setup-ar-emulator.sh` run just published for this session,
  # so our OWN reservation is not mistaken for a peer's (no-op otherwise).
  [[ -n "${EMU_LEASE_SESSION:-}" ]] || emu_lease_session_inherit >/dev/null 2>&1 || true
  if emu_serial_alive "$SERIAL" "$ADB"; then
    # It sits on a pool console port, so it is pool-managed: it must be
    # IDENTIFIABLE as the pool AVD and leasable, or we refuse outright. Falling
    # through to "drive it unleased" would be worst-case wrong — the console
    # goes mute mainly when the emulator is already busy, i.e. exactly when a
    # peer is driving it (lib/emulator-select.sh: leasing an unidentified
    # device is the failure the guard exists for).
    if ! emu_serial_avd_matches "$SERIAL" "$ADB"; then
      echo "[ar-replay-qa] $SERIAL is on a pool port but did not identify as" >&2
      echo "[ar-replay-qa] ${EMU_REQUIRE_AVD:-$EMU_POOL_AVD} (wrong AVD, or its console did not answer)." >&2
      echo "[ar-replay-qa] Refusing to drive an emulator this run cannot identify." >&2
      echo "[ar-replay-qa]   bash .claude/scripts/setup-ar-emulator.sh" >&2
      exit 2
    fi
    if ! emu_lease_acquire "$SERIAL" "$ADB"; then
      echo "[ar-replay-qa] $SERIAL is a pool emulator reserved by another session —" >&2
      echo "[ar-replay-qa] refusing to drive it. Provision your own, or inherit the" >&2
      echo "[ar-replay-qa] reservation with: export EMU_LEASE_SESSION=<its token>" >&2
      echo "[ar-replay-qa]   bash .claude/scripts/setup-ar-emulator.sh" >&2
      exit 2
    fi
    echo "[ar-replay-qa] leased pool emulator $SERIAL for this run"
    # Arm the release NOW, not at the logcat block below: a `set -e` abort in
    # the Gradle build between here and there would otherwise leave the lease
    # file behind. (Harmless — a dead owner's lease is reclaimable — but a
    # peer would wait needlessly.) Superseded by ar_cleanup once logcat runs.
    trap 'emu_lease_release_all || true' EXIT
  fi
elif emu_serial_alive "$SERIAL" "$ADB"; then
  # A pre-set ANDROID_SERIAL was trusted outright as "my parent holds the
  # lease". device-qa.sh does; a human following setup-ar-emulator.sh's own
  # printed `export ANDROID_SERIAL=…` does not necessarily — and that is the
  # documented happy path, so the guard never ran there (#2921). Verify.
  # emu_lease_ensure is a strict no-op when the lease is already ours by pid or
  # session token, so device-qa.sh's lease is left untouched under its own pid;
  # emu_lease_acquire here would instead rewrite the owner to ours and this
  # script's EXIT trap would release the parent's lease mid-run (measured).
  if ! emu_lease_ensure "$SERIAL" "$ADB"; then
    echo "[ar-replay-qa] $SERIAL is a pool emulator reserved by another session —" >&2
    echo "[ar-replay-qa] refusing to drive it. Inherit the reservation with:" >&2
    echo "[ar-replay-qa]   export EMU_LEASE_SESSION=<its token>" >&2
    echo "[ar-replay-qa] or provision your own: bash .claude/scripts/setup-ar-emulator.sh" >&2
    exit 2
  fi
  # Deliberately NO extra EXIT trap here. Arming one this early is what widens
  # the bash 3.2 false-green window (a `||`-guarded abort under a trap exits 0),
  # and this branch does not need it: a lease that was already ours is not ours
  # to release, and one we just took is released by ar_cleanup below — an abort
  # in between leaves a dead-owner lease, which the pool reclaims on its own.
fi

# ── Build + install ────────────────────────────────────────────────────────
# The replay harness needs the *debug* APK: the bundled ARCore recording
# (bundled-pixel9-sample.mp4) ships only in the debug sourceSet so the release
# APK stays lean (#934).
if [[ "$INSTALL" -eq 1 ]]; then
  echo "[ar-replay-qa] building + installing android-demo debug APK + test APK…"
  ./gradlew --console=plain \
    :samples:android-demo:installDebug \
    :samples:android-demo:installDebugAndroidTest
  # Free the Gradle daemon's heap (~1-2 GB) before the RAM-heavy emulator sweep.
  # On the CI runner the emulator + SwiftShader + adb share the same ~16 GB as
  # this daemon; host memory pressure is one trigger for the severed
  # `am instrument` connection this script now shards around (#2643). No further
  # Gradle call follows in this script, so stopping the daemon is free here.
  ./gradlew --stop >/dev/null 2>&1 || true
else
  echo "[ar-replay-qa] --no-install: skipping build+install."
fi

# ── Resolve the output dir up-front ────────────────────────────────────────
# Needed BEFORE the run so the streamed logcat and the teed instrumentation
# output land in the artifact dir device-qa.sh uploads (device-qa-artifacts/).
if [[ -z "$OUT_DIR" ]]; then
  OUT_DIR="$(mktemp -d)"
fi
mkdir -p "$OUT_DIR"
LOCAL_SUMMARY="$OUT_DIR/ar-qa-summary.json"
LOGCAT_FILE="$OUT_DIR/ar-logcat.txt"
INSTR_FILE="$OUT_DIR/ar-instrumentation.txt"

# ── Clean logcat so a crash this run is not masked by an older one ──────────
"$ADB" -s "$SERIAL" logcat -c || true

# ── Stream logcat for the whole run ────────────────────────────────────────
# The AR demos are deep-linked into MainActivity's process, which is ALSO the
# instrumentation host (the demo manifest declares no `android:process`). A
# native crash (Filament/GL on the software-GPU swiftshader CI emulator) or an
# lmkd OOM-kill of that RAM-heavy process tears the instrumentation down
# mid-sweep: `am instrument` then exits non-zero with NO JUnit output and the
# harness never finishes writing its summary (#2620). A streamed logcat is the
# only place the real crash signature (tombstone / SIGSEGV / lowmemorykiller)
# survives — a post-hoc `logcat -d` can miss it once the ring buffer rolls over
# on a chatty multi-minute Filament run, so stream live into the artifact dir.
LOGCAT_PID=""
stop_logcat() { [[ -n "$LOGCAT_PID" ]] && kill "$LOGCAT_PID" >/dev/null 2>&1 || true; }
# Release the pool lease (if this standalone run took one) on EVERY exit path,
# together with stopping the logcat stream (#2862). emu_lease_release_all is a
# no-op when device-qa.sh owns the lease under its own pid, and it keeps a
# sticky session reservation (it only drops the plain pid lease taken above).
ar_cleanup() { stop_logcat; emu_lease_release_all || true; }
trap ar_cleanup EXIT
"$ADB" -s "$SERIAL" logcat -v threadtime > "$LOGCAT_FILE" 2>&1 &
LOGCAT_PID=$!

# ── Run the replay harness, sharded ────────────────────────────────────────
# See the header block: the sweep runs in SHARD_COUNT separate `am instrument`
# invocations with an `am force-stop` between them, so no single process replays
# every AR demo and a severed shard costs only its own demos (#2643).
SHARD_COUNT="${AR_SHARD_COUNT:-6}"
case "$SHARD_COUNT" in ''|*[!0-9]*) SHARD_COUNT=6 ;; esac
[[ "$SHARD_COUNT" -lt 1 ]] && SHARD_COUNT=1

DEVICE_SUMMARY="/sdcard/Download/SceneView/ar-qa-summary.json"
# Debug build = its own app next to the Play Store one (`applicationIdSuffix
# ".qa"`); its instrumentation package is that id + `.test` (AGP default).
PKG="io.github.sceneview.demo.qa"
ANY_SHARD_NONZERO=0
SHARDS_PULLED=0
MISSING_SHARDS=""

# ── Real recordings (optional) ─────────────────────────────────────────────
# Clips filmed on a phone live outside git; push them where the harness looks.
DEVICE_CORPUS="/sdcard/Download/SceneView/ar-corpus"
DEVICE_SHOTS="/sdcard/Download/SceneView/ar-replay"
if [[ -z "$CORPUS_DIR" && -d "$REPO_ROOT/samples/android-demo/ar-corpus" ]]; then
  CORPUS_DIR="$REPO_ROOT/samples/android-demo/ar-corpus"
fi
"$ADB" -s "$SERIAL" shell rm -rf "$DEVICE_CORPUS" "$DEVICE_SHOTS" >/dev/null 2>&1 || true
if [[ -n "$CORPUS_DIR" ]]; then
  "$ADB" -s "$SERIAL" shell mkdir -p "$DEVICE_CORPUS" >/dev/null 2>&1 || true
  pushed=0
  for clip in "$CORPUS_DIR"/*.mp4; do
    [[ -f "$clip" ]] || continue
    "$ADB" -s "$SERIAL" push "$clip" "$DEVICE_CORPUS/" >/dev/null && pushed=$((pushed + 1))
  done
  echo "[ar-replay-qa] corpus: $pushed clip(s) from $CORPUS_DIR"
else
  echo "[ar-replay-qa] corpus: none — replaying the bundled recording"
fi
EXTRA_ARGS=()
if [[ "${AR_OVERLAY_PAUSE:-0}" == 1 ]]; then
  # The shell cannot write Android/data on API 30. Instrumentation streams the
  # staged file into the app's replay directory on the ar-image shard only.
  "$ADB" -s "$SERIAL" push overlay-fixture/overlay.mp4 /data/local/tmp/ar-overlay.mp4
  EXTRA_ARGS+=(-e ar_overlay_pause true)
fi
[[ -n "$DEMOS" ]] && EXTRA_ARGS+=(-e ar_demos "$DEMOS")
[[ "$HIDE_MODELS" -eq 1 ]] && EXTRA_ARGS+=(-e ar_hide_models true)
# AR_FINAL_HOLD_MS: each demo keeps replaying that long after grading, then its last image is
# saved as ar-replay/<key>-final.png (the image that shows whether the model is really drawn).
[[ -n "${AR_FINAL_HOLD_MS:-}" ]] && EXTRA_ARGS+=(-e ar_final_hold_ms "$AR_FINAL_HOLD_MS")

echo "[ar-replay-qa] running ARReplayHarnessTest in $SHARD_COUNT shard(s)…"
# One `am instrument` of $shard, and its summary pulled to $shard_json. Returns 1 without one.
run_shard() {
  # Fresh process for this shard — nothing lingers from the previous one.
  "$ADB" -s "$SERIAL" shell am force-stop "$PKG" >/dev/null 2>&1 || true
  # Drop the previous shard's on-device summary so a failed pull cannot recover
  # a stale file and mis-attribute it to this shard.
  "$ADB" -s "$SERIAL" shell rm -f "$DEVICE_SUMMARY" >/dev/null 2>&1 || true

  # Where this process's lines start in the one logcat stream of the run.
  logcat_from="$(wc -c < "$LOGCAT_FILE" 2>/dev/null || echo 0)"

  # `tee -a` the instrumentation stream into the artifact bundle. errexit is
  # toggled off around the pipe so PIPESTATUS[0] captures `am instrument`'s own
  # status (not tee's) — a severed/crashed host exits non-zero, a plain JUnit
  # assertion failure still exits 0 and writes its summary.
  set +e
  "$ADB" -s "$SERIAL" shell am instrument -w \
    -e class io.github.sceneview.demo.ar.ARReplayHarnessTest \
    -e ar_shard_index "$shard" \
    -e ar_shard_count "$SHARD_COUNT" \
    ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"} \
    "$PKG.test/androidx.test.runner.AndroidJUnitRunner" \
    2>&1 | tee "$SHARD_INSTR" | tee -a "$INSTR_FILE"
  shard_status=${PIPESTATUS[0]}
  set -e
  [[ "$shard_status" -ne 0 ]] && ANY_SHARD_NONZERO=1

  # Calm the emulator and guarantee the summary is flushed before pulling: if
  # `am instrument` was severed the on-device test may still be running, so
  # force-stop it — that stops the Filament churn and makes `adb pull` reliable
  # (the mid-thrash pull is exactly why #2620's summary was never recovered).
  "$ADB" -s "$SERIAL" shell am force-stop "$PKG" >/dev/null 2>&1 || true

  local attempt
  for attempt in 1 2 3; do
    if "$ADB" -s "$SERIAL" pull "$DEVICE_SUMMARY" "$shard_json" >/dev/null 2>&1; then
      echo "[ar-replay-qa] shard $shard verdict pulled (am instrument rc=$shard_status)"
      return 0
    fi
    sleep 1
  done
  return 1
}

# Classifies an input timeout of the attempt that just ended into $1. 0: it may run once more.
shard_stall() {
  python3 "$SCRIPT_DIR/ar-replay-stall.py" "$LOGCAT_FILE" "${logcat_from// /}" "$SHARD_INSTR" "$shard_json" "$1"
}

SHARD_INSTR="$(mktemp)"
rm -f "$OUT_DIR"/ar-stall*.json
shard=0
while [[ "$shard" -lt "$SHARD_COUNT" ]]; do
  echo "" | tee -a "$INSTR_FILE" >/dev/null
  echo "[ar-replay-qa] ── shard $shard of $SHARD_COUNT ──" | tee -a "$INSTR_FILE"
  shard_json="$OUT_DIR/ar-shard-$shard.json"
  if run_shard; then
    SHARDS_PULLED=$((SHARDS_PULLED + 1))
    # Android kills the instrumented app at its first 5 s input timeout. When the main
    # thread was inside ARCore's native pause, and only then, the shard runs once more; the
    # first attempt stays in the summary (tools/ar-replay-qa.md). A second timeout is final.
    if shard_stall "$OUT_DIR/ar-stall-$shard-1.json"; then
      echo "[ar-replay-qa] shard $shard: replaying once after the stall" | tee -a "$INSTR_FILE"
      mv "$shard_json" "$OUT_DIR/ar-stalled-shard-$shard.json"
      # The replay writes the same image names: keep the first attempt's.
      "$ADB" -s "$SERIAL" pull "$DEVICE_SHOTS" "$OUT_DIR/ar-replay-stalled-$shard" >/dev/null 2>&1 || true
      if run_shard; then
        shard_stall "$OUT_DIR/ar-stall-$shard-2.json" || true
      else
        # Without a second summary the first one stands: its demo has no verdict.
        cp "$OUT_DIR/ar-stalled-shard-$shard.json" "$shard_json"
      fi
    fi
  else
    echo "[ar-replay-qa] shard $shard: no summary pulled (am instrument rc=$shard_status)" >&2
    MISSING_SHARDS="${MISSING_SHARDS:+$MISSING_SHARDS,}$shard"
  fi
  shard=$((shard + 1))
done
rm -f "$SHARD_INSTR"

# Stop the logcat stream now every shard is done so the file is complete.
stop_logcat
# One screenshot per graded demo, taken when it was graded.
"$ADB" -s "$SERIAL" pull "$DEVICE_SHOTS" "$OUT_DIR/" >/dev/null 2>&1 || true
# Logcat is stopped; keep only the lease-release on the exit paths below (#2862).
trap 'emu_lease_release_all || true' EXIT

# ── No shard produced a summary ────────────────────────────────────────────
# Either every shard assumeTrue-skipped (bundled recording absent — a sparse
# checkout / release build, intentionally green #1565), or the harness died
# before writing any verdict at all (a setUp / asset-deploy crash).
if [[ "$SHARDS_PULLED" -eq 0 ]]; then
  if [[ "$ANY_SHARD_NONZERO" -eq 0 ]]; then
    echo "[ar-replay-qa] no ar-qa-summary.json from any shard and every shard exited" >&2
    echo "[ar-replay-qa] cleanly — the harness assumeTrue-skipped before the sweep" >&2
    echo "[ar-replay-qa] (bundled recording absent). Nothing to replay; green (#1565)." >&2
    # Positive marker on stdout, deliberately NOT the PASS one: this run is
    # green because there was nothing to exercise, and device-qa.sh grades the
    # two apart so the report never implies demos were replayed (#2921). It
    # exists so that a green-no-op is distinguishable from a bash-3.2 exit-0
    # abort, which prints no marker at all.
    echo "[ar-replay-qa] GREEN-NO-OP — nothing to replay; no AR demo was exercised."
    exit 0
  fi
  echo "[ar-replay-qa] FAIL — no verdict from any shard and a shard exited non-zero." >&2
  echo "[ar-replay-qa] The harness died before writing any summary (setUp / asset" >&2
  echo "[ar-replay-qa] deploy crash), so no demo can be named. See logcat." >&2
  echo "[ar-replay-qa] captured logcat: $LOGCAT_FILE" >&2
  echo "[ar-replay-qa] --- logcat crash signature (grep) -------------------------" >&2
  grep -aiE 'FATAL|signal [0-9]|SIGSEGV|SIGABRT|tombstone|lowmemorykiller|lmkd|Process io.github.sceneview.demo.*(died|killed)|libfilament|JNI DETECTED' \
    "$LOGCAT_FILE" 2>/dev/null | tail -40 >&2 || true
  echo "[ar-replay-qa] -----------------------------------------------------------" >&2
  exit 1
fi

# ── Merge the per-shard verdicts ───────────────────────────────────────────
# Combine every shard's `demos[]`. Any demo a shard PLANNED but never reached
# (its process was severed early) is recorded `skipped` with an environmental
# reason — accounted for, never lost silently, never folded into `passed`.
if ! command -v python3 >/dev/null 2>&1; then
  echo "[ar-replay-qa] CANNOT RUN: python3 unavailable — cannot merge shard verdicts." >&2
  exit 2
fi

MERGE_VERDICT="$(
  OUT_DIR="$OUT_DIR" LOCAL_SUMMARY="$LOCAL_SUMMARY" \
  SHARD_COUNT="$SHARD_COUNT" MISSING_SHARDS="$MISSING_SHARDS" python3 <<'PY'
import glob, json, os

out_dir = os.environ["OUT_DIR"]
local_summary = os.environ["LOCAL_SUMMARY"]
shard_count = int(os.environ.get("SHARD_COUNT", "0") or 0)
missing_shards = [int(s) for s in os.environ.get("MISSING_SHARDS", "").split(",") if s]
ENV_REASON = ("instrumentation host severed under emulator memory/CPU pressure — "
              "demo not exercised this run (environmental, not a product crash) (#2643)")
IN_FLIGHT_REASON = ("was in-flight when its shard's instrumentation was severed — "
                    "prime suspect for the kill, see ar-logcat.txt (#2620/#2643)")


by_id = {}       # demoId -> demo verdict object
stalls = {}      # demoId -> why the app stopped answering during it
stall_list = []  # every input timeout, for the CI table
planned = set()  # every demo any shard set out to replay
in_flight = []   # inProgress demos from severed shards (final summary non-null)
recording = None

for path in sorted(glob.glob(os.path.join(out_dir, "ar-shard-*.json"))):
    try:
        with open(path) as f:
            data = json.load(f)
    except Exception:
        continue
    recording = recording or data.get("recording")
    for pid in data.get("plannedDemos", []):
        planned.add(pid)
    for d in data.get("demos", []):
        did = d.get("key") or d.get("id")
        if did:
            by_id[did] = d
    # A pulled summary whose `inProgress` is non-null is a severed shard's last
    # write: that demo was actively replaying when the process died (#2620).
    prog = data.get("inProgress")
    if prog:
        in_flight.append(prog)

# Input timeouts (ar-replay-stall.py): ar-stall-<shard>-1.json, and -2 for the replay of a shard.
for path in sorted(glob.glob(os.path.join(out_dir, "ar-stall-*.json"))):
    with open(path) as f:
        stall = json.load(f)
    key = stall.get("key")
    reason = "the app stopped answering for 5 s at " + stall["where"]
    stall_list.append({"key": key or "outside a demo", "reason": reason,
                       "retried": stall["retried"] and path.endswith("-1.json")})
    if not key:
        # After a demo got its verdict. A slow ARCore pause is only reported, once; any other
        # block and a second timeout are red. Demos never reached are red on their own.
        if not stall["arcorePause"] or path.endswith("-2.json"):
            by_id["outside a demo"] = {
                "id": "harness", "key": "outside a demo", "verdict": "failed",
                "replayedFrames": 0, "reason": reason}
        continue
    if not stall_list[-1]["retried"]:
        stalls[key] = f"{stalls[key]}; then {reason}" if key in stalls else reason
        if key in by_id:
            by_id[key]["reason"] = f"{by_id[key].get('reason') or by_id[key].get('verdict')}; {reason}"
        continue
    stalls[key] = f"{reason} (replayed once)"
    second = by_id.get(key)
    if second is None:
        continue
    # A clean replay after the stall is amber, with both attempts. The tracking retry inside the
    # harness does not add up with this one: two bad launches out of three stay red.
    attempts = second.get("attempts") or [dict(second)]
    second["attempts"] = [{"id": key.split("@")[0], "key": key, "verdict": "not-responding",
                           "replayedFrames": 0, "reason": reason}] + attempts
    for number, entry in enumerate(second["attempts"], 1):
        entry["attempt"] = number
    if second.get("verdict") == "replayed":
        second["verdict"] = "flaky-retried"
    elif second.get("verdict") == "flaky-retried":
        second.update(verdict="failed", reason="two launches out of three failed")

# A planned demo with no verdict → its shard was severed before reaching it.
# The one that was in-flight at severance keeps the sharper suspect reason.
for pid in planned:
    if pid not in by_id:
        reason = stalls[pid] if pid in stalls else IN_FLIGHT_REASON if pid in in_flight else ENV_REASON
        by_id[pid] = {"id": pid, "verdict": "skipped", "replayedFrames": 0,
                      "reason": reason}

demos = [by_id[k] for k in sorted(by_id)]

# AR_MODEL_CHECKS_ADVISORY=1: the emulator's GPU mode draws no visible pixels
# (`-gpu swiftshader_indirect`: the camera feed is a flat white or empty image)
# and loads models late, so a model or camera image check failing there says
# nothing about the product. A demo whose ONLY failing checks are those is
# reported `skipped` with that reason; ARCore failures (frames, plane, anchor),
# a dark scene and crashes stay what they are. Set by the CI legs that run in
# that mode (device-qa.yml `ar`, ar-emulator.yml swiftshader leg), never on a
# phone and never under `-gpu guest`, where these same checks are graded (#5956).
PIXEL_CHECKS = {"MODEL_COVERAGE", "MODEL_DRAWN", "NO_CAMERA_IMAGE", "BACKGROUND_TEXTURE"}
if os.environ.get("AR_MODEL_CHECKS_ADVISORY") == "1":
    for d in demos:
        failing = {c.get("check") for c in d.get("checks", []) if not c.get("passed")}
        if d.get("verdict") == "failed" and failing and failing <= PIXEL_CHECKS:
            d["verdict"] = "skipped"
            d["reason"] = ("model and camera image checks need a GPU mode that renders (-gpu guest); "
                           "ARCore checks passed (AR_MODEL_CHECKS_ADVISORY)")
passed = sum(1 for d in demos if d.get("verdict") in ("replayed", "flaky-retried", "alive"))
skipped = sum(1 for d in demos if d.get("verdict") == "skipped")
failed = sum(1 for d in demos if d.get("verdict") in ("crashed", "failed"))
replayed = sum(1 for d in demos if d.get("verdict") in ("replayed", "flaky-retried"))
env_skips = sum(1 for d in demos
                if d.get("verdict") == "skipped"
                and (d.get("reason") in (ENV_REASON, IN_FLIGHT_REASON) or d.get("id") in stalls))

merged = {
    "harness": "ar-replay",
    "recording": recording,
    "passed": passed,
    "replayed": replayed,
    "flakyRetried": sum(bool(d.get("attempts")) for d in demos),
    "skipped": skipped,
    "failed": failed,
    "total": len(demos),
    "environmentalSkips": env_skips,
    "shardCount": shard_count,
    "missingShards": missing_shards,
    "inProgress": in_flight or None,
    "stalls": stall_list,
    "demos": demos,
}
with open(local_summary, "w") as f:
    json.dump(merged, f, indent=2)

# A shard that produced NO summary leaves its demos entirely unaccounted —
# neither planned nor graded. That absence must never grade as a pass
# (#2643 review ERROR 1: the #2620 original sin recurring at shard level).
if missing_shards:
    print("shardloss")
elif failed > 0:
    print("fail")
elif len(demos) == 0:
    print("empty")
elif skipped > 0:
    print("skip")
else:
    print("pass")
PY
)"

if [[ -f "$LOCAL_SUMMARY" ]]; then
  echo "[ar-replay-qa] merged verdict summary:"
  cat "$LOCAL_SUMMARY"
  echo
  echo "[ar-replay-qa] summary written to: $LOCAL_SUMMARY"
fi

# ── Final verdict ──────────────────────────────────────────────────────────
case "$MERGE_VERDICT" in
  pass)
    echo "[ar-replay-qa] PASS — every AR demo replayed the recording and passed its checks."
    exit 0
    ;;
  skip)
    echo "[ar-replay-qa] SKIPPED — no AR demo crashed, but one or more demos were" >&2
    echo "[ar-replay-qa] not validated: a demo replayed 0 frames (ARCore" >&2
    echo "[ar-replay-qa] dataset playback unsupported on this emulator, #1645) and/or a" >&2
    echo "[ar-replay-qa] shard was severed under emulator pressure (#2643). Per-demo" >&2
    echo "[ar-replay-qa] reasons: $LOCAL_SUMMARY" >&2
    exit 3
    ;;
  empty)
    echo "[ar-replay-qa] no demos accounted for after merge — treating as skipped." >&2
    exit 3
    ;;
  shardloss)
    echo "[ar-replay-qa] FAIL — shard(s) [$MISSING_SHARDS] of $SHARD_COUNT produced no" >&2
    echo "[ar-replay-qa] summary at all: their demos are UNACCOUNTED for this run (not" >&2
    echo "[ar-replay-qa] planned, not verdict'd). Never grading that as a pass (#2643)." >&2
    echo "[ar-replay-qa] Diagnose with the per-shard instrumentation output + logcat:" >&2
    echo "[ar-replay-qa]   instrumentation: $INSTR_FILE" >&2
    echo "[ar-replay-qa]   logcat:          $LOGCAT_FILE" >&2
    echo "[ar-replay-qa] --- logcat crash signature (grep) -------------------------" >&2
    grep -aiE 'FATAL|signal [0-9]|SIGSEGV|SIGABRT|tombstone|lowmemorykiller|lmkd|Process io.github.sceneview.demo.*(died|killed)|libfilament|JNI DETECTED' \
      "$LOGCAT_FILE" 2>/dev/null | tail -40 >&2 || true
    echo "[ar-replay-qa] -----------------------------------------------------------" >&2
    exit 1
    ;;
  *)
    echo "[ar-replay-qa] FAIL — one or more AR demos crashed or failed a check during replay." >&2
    python3 -c '
import json, sys
try:
    d = json.load(open(sys.argv[1]))
except Exception:
    sys.exit(0)
for x in d.get("demos", []):
    k = x.get("key") or x.get("id")
    if x.get("verdict") == "crashed":
        print("[ar-replay-qa] crashed: " + k)
    elif x.get("verdict") == "failed":
        bad = [c["check"] + " " + c["measured"] + " (want " + c["expected"] + ")"
               for c in x.get("checks", []) if not c.get("passed")]
        print("[ar-replay-qa] failed:  " + k + " — " + "; ".join(bad))
' "$LOCAL_SUMMARY" >&2 2>/dev/null || true
    echo "[ar-replay-qa] captured logcat:        $LOGCAT_FILE" >&2
    echo "[ar-replay-qa] instrumentation output: $INSTR_FILE" >&2
    echo "[ar-replay-qa] --- logcat crash signature (grep) -------------------------" >&2
    grep -aiE 'FATAL|signal [0-9]|SIGSEGV|SIGABRT|tombstone|lowmemorykiller|lmkd|Process io.github.sceneview.demo.*(died|killed)|libfilament|JNI DETECTED' \
      "$LOGCAT_FILE" 2>/dev/null | tail -40 >&2 || true
    echo "[ar-replay-qa] -----------------------------------------------------------" >&2
    exit 1
    ;;
esac

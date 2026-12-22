#!/usr/bin/env bash
# Run a command; rerun it only when it failed on an HTTP 429 from a Maven
# repository, when a Gradle plugin could not be resolved before any project
# task ran, or when Robolectric could not download its Android runtime, at most
# RETRY_429_ATTEMPTS runs in all.
#
# The plugin case (#5584): twice on 2026-12-09, `org.jetbrains.kotlin.android`
# 2.4.21 was "not found in any of the following sources" after Gradle's own
# five network attempts, and a plain rerun minutes later passed. It fails while
# configuring the build, before compilation or tests, so a rerun cannot hide a
# red test. A real typo in a plugin version still fails after the last run.
#
# The Robolectric case: it downloads its instrumented Android jars itself, at
# test time, and Gradle reports a failed download as a failed test class. It
# cost the Flutter job of the 4.81.0 release on 2026-12-17. The run is repeated
# only when EVERY failed test is such a download, so a red test stays red.
#
# Maven Central (repo.maven.apache.org, behind Cloudflare) rate-limits GitHub
# runners. Gradle 9.9.2 counts 429 as transient, but its own retry did not
# apply to the artifact download that failed on 2026-12-03 (HEAD 429 and build
# failure 0.2 s apart, run 47149783868), and 2 of 4 PR runs that day lost
# their Unit tests job this way. Any other failure is returned at once, so a
# red test stays red on the first run.
#
# Usage: retry-on-429.sh <command> [args…]
# Environment:
#   RETRY_429_ATTEMPTS  runs in all, default 3
#   RETRY_429_WAIT      seconds before the first rerun, doubled after, default 60
#   RETRY_429_LOG       file that keeps the output of the last run (optional)
set -uo pipefail

attempts="${RETRY_429_ATTEMPTS:-3}"
wait_s="${RETRY_429_WAIT:-60}"
if [ -n "${RETRY_429_LOG:-}" ]; then
  log="$RETRY_429_LOG"
else
  log="$(mktemp)"
  trap 'rm -f "$log"' EXIT
fi

run=1
while :; do
  "$@" 2>&1 | tee "$log"
  status="${PIPESTATUS[0]}"
  [ "$status" -eq 0 ] && exit 0
  # Gradle's own failure line only: the dependency-resolution diagnostics
  # (setup-gradle) also print `status=429` for their probe, which must not
  # turn an unrelated resolution failure into a rerun.
  # An independent failure next to the network one (a compiler error from a
  # parallel worker, or several failures) is returned as it is: a rerun could
  # turn it green.
  if grep -qE '^e: |Compilation error|FAILURE: Build completed with [0-9]+ failures' "$log"; then
    exit "$status"
  fi
  if grep -qE ' > .* FAILED$' "$log"; then
    # Failed tests. Each block must hold both Robolectric's fetcher and a
    # network exception; one real failure anywhere, and the run is final.
    if ! awk '
      function check() { if (active && !(fetch && network)) bad = 1 }
      / > .* FAILED$/ { check(); active = 1; fetch = 0; network = 0; next }
      active && /java\.lang\.AssertionError at MavenArtifactFetcher\.java:[0-9]+/ { fetch = 1 }
      active && /Caused by: (java\.io|java\.net|javax\.net\.ssl)\.[A-Za-z]+Exception at / { network = 1 }
      END { check(); exit bad }
    ' "$log"; then
      exit "$status"
    fi
    reason="Robolectric could not download its Android runtime"
  elif grep -q 'could not resolve plugin artifact' "$log" &&
       [ "$(grep -E '^> Task :' "$log" | grep -cv '^> Task :buildSrc:')" = 0 ]; then
    # Plugin resolution failed while configuring: no project task has run.
    reason="a Gradle plugin could not be resolved"
    # Gradle hides the marker request's HTTP status at lifecycle log level.
    # Keep this flag on subsequent reruns too; "$@" preserves argument boundaries.
    has_info=false
    for argument in "$@"; do
      if [ "$argument" = --info ]; then has_info=true; break; fi
    done
    if [ "$has_info" = false ]; then set -- "$@" --info; fi
  elif grep -q 'Received status code 429' "$log"; then
    reason="HTTP 429 from a Maven repository"
  else
    exit "$status"
  fi
  if [ "$run" -ge "$attempts" ]; then
    echo "::error::Still failing after $run runs: $reason."
    exit "$status"
  fi
  echo "::warning::$reason (run $run/$attempts); rerunning in ${wait_s}s."
  sleep "$wait_s"
  wait_s=$((wait_s * 2))
  run=$((run + 1))
done

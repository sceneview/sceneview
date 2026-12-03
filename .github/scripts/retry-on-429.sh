#!/usr/bin/env bash
# Run a command; rerun it only when it failed on an HTTP 429 from a Maven
# repository, at most RETRY_429_ATTEMPTS runs in all.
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
  if ! grep -q 'Received status code 429' "$log"; then
    exit "$status"
  fi
  if [ "$run" -ge "$attempts" ]; then
    echo "::error::A Maven repository still answered HTTP 429 after $run runs."
    exit "$status"
  fi
  echo "::warning::HTTP 429 from a Maven repository (run $run/$attempts); rerunning in ${wait_s}s."
  sleep "$wait_s"
  wait_s=$((wait_s * 2))
  run=$((run + 1))
done

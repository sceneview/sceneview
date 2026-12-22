#!/usr/bin/env bash
# Regression suite for pages-build-ensure.sh and retry-on-429.sh.
#
# `curl`, `date` and `sleep` are stubbed: each pages case scripts what the
# GitHub API answers, call after call, and the stubbed `sleep` advances a fake
# clock that `date +%s` reads, so the 120 s grace and the 12 min build limit
# are reached in milliseconds. Run: bash .github/scripts/test-pages-build-ensure.sh
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/bin"
pass=0; fail=0

# --- stubs -----------------------------------------------------------------
# `date -u -d VALUE` (the script's created_at parser) echoes VALUE: the cases
# give created_at directly as an epoch second on the fake clock.
cat > "$WORK/bin/date" <<'EOF'
#!/usr/bin/env bash
if [ "${2:-}" = "-d" ]; then echo "$3"; exit 0; fi
cat "$STUB_DIR/clock"
EOF
cat > "$WORK/bin/sleep" <<'EOF'
#!/usr/bin/env bash
echo $(( $(cat "$STUB_DIR/clock") + ${1%s} )) > "$STUB_DIR/clock"
EOF
# curl: -o FILE body, -w code. The URL decides the answer:
#   …/commits/main       → next line of $STUB_DIR/head   (last line repeats)
#   …/pages/builds/latest → next line of $STUB_DIR/latest (last line repeats)
#   -X POST …/pages/builds → next line of $STUB_DIR/post, counted in posts
# A `latest` line is "url commit status [created_epoch]", "none" (404) or
# "down" (HTTP 500) or "trunc" (status 200, then the transfer dies mid-body,
# curl exit 28).
cat > "$WORK/bin/curl" <<'EOF'
#!/usr/bin/env bash
out=""; method=GET; url=""
while [ $# -gt 0 ]; do
  case "$1" in
    -o) out="$2"; shift 2 ;;
    -w|-H|--max-time) shift 2 ;;
    -X) method="$2"; shift 2 ;;
    -*) shift ;;
    *) url="$1"; shift ;;
  esac
done
next() { # pop the first line of $1, keep the last one
  local f="$STUB_DIR/$1" line
  line="$(head -1 "$f")"
  [ "$(wc -l < "$f")" -gt 1 ] && sed -i.bak 1d "$f"
  echo "$line"
}
case "$method $url" in
  "POST "*/pages/builds)
    echo 1 >> "$STUB_DIR/posts"
    code="$(next post)"; echo '{}' > "$out"; printf '%s' "$code" ;;
  "GET "*/commits/main)
    printf '{"sha":"%s"}' "$(next head)" > "$out"; printf 200 ;;
  "GET "*/pages/builds/latest)
    set -- $(next latest)
    if [ "$1" = none ]; then echo '{}' > "$out"; printf 404
    elif [ "$1" = down ]; then echo '{}' > "$out"; printf 500
    elif [ "$1" = trunc ]; then printf '{"url":"b1","com' > "$out"; printf 200; exit 28
    else printf '{"url":"%s","commit":"%s","status":"%s","created_at":"%s"}' "$1" "$2" "$3" "${4:-}" > "$out"; printf 200; fi ;;
  *) echo '{}' > "$out"; printf 500 ;;
esac
EOF
chmod +x "$WORK/bin/"*

# pages_case NAME EXPECTED_EXIT EXPECTED_POSTS HEAD_LINES LATEST_LINES [POST_LINES]
pages_case() {
  local name="$1" want_exit="$2" want_posts="$3"
  export STUB_DIR="$WORK/$name"
  mkdir -p "$STUB_DIR"
  echo 1000 > "$STUB_DIR/clock"
  printf '%b\n' "$4" > "$STUB_DIR/head"
  printf '%b\n' "$5" > "$STUB_DIR/latest"
  printf '%b\n' "${6:-201}" > "$STUB_DIR/post"
  : > "$STUB_DIR/posts"
  PATH="$WORK/bin:$PATH" PAGES_TOKEN=t timeout 20 bash "$HERE/pages-build-ensure.sh" > "$STUB_DIR/out" 2>&1
  local got_exit=$? got_posts
  got_posts="$(wc -l < "$STUB_DIR/posts" | tr -d ' ')"
  if [ "$got_exit" = "$want_exit" ] && [ "$got_posts" = "$want_posts" ]; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: exit $got_exit (want $want_exit), posts $got_posts (want $want_posts)"
    sed 's/^/     /' "$STUB_DIR/out"
  fi
}

pages_case already-built 0 0 "T" "b1 T built"
pages_case push-build-succeeds 0 0 "T" "b0 OLD built\nb1 T queued\nb1 T building\nb1 T built"
# The defect this replaces: never POST while the push build is still running.
pages_case slow-push-build-no-post 0 0 "T" "b1 T building\nb1 T building\nb1 T building\nb1 T building\nb1 T building\nb1 T building\nb1 T building\nb1 T building\nb1 T built"
pages_case push-build-errored-then-retry 0 1 "T" "b1 T errored\nb1 T errored\nb2 T building\nb2 T built"
pages_case no-build-starts 0 1 "T" "b0 OLD built\nb0 OLD built\nb0 OLD built\nb0 OLD built\nb0 OLD built\nb0 OLD built\nb0 OLD built\nb2 T built"
pages_case hung-build 0 1 "T" "$(for _ in $(seq 40); do printf 'b1 T building 1000\\n'; done)b2 T built"
# A build created 100 s after the deploy and running 640 s is healthy: judged
# by its own age (< 660 s), not by the 740 s this script has been waiting.
pages_case late-healthy-build-not-superseded 0 0 "T" "$(for _ in $(seq 5); do printf 'b0 OLD built\\n'; done)$(for _ in $(seq 33); do printf 'b1 T building 1100\\n'; done)b1 T built"
# An unreadable builds endpoint is not "no build": never POST over it.
pages_case endpoint-down-no-post 0 0 "T" "down"
pages_case truncated-body-then-built 0 0 "T" "trunc\ntrunc\nb1 T built"
# No created_at: the age runs from when the script first saw the build.
pages_case hung-build-without-created-at 0 1 "T" "$(for _ in $(seq 40); do printf 'b1 T building\\n'; done)b2 T built"
pages_case endpoint-blip-then-built 0 0 "T" "down\ndown\nb1 T building\nb1 T built"
pages_case always-errored 1 3 "T" "b1 T errored\nb1 T errored\nb2 T errored\nb3 T errored\nb4 T errored"
pages_case newer-deploy-takes-over 0 0 "T\nT\nNEWER" "b1 T building"
pages_case token-refused 0 1 "T" "b1 T errored" "401"
unset STUB_DIR

# --- retry-on-429.sh ----------------------------------------------------------
retry_case() { # NAME EXPECTED_EXIT EXPECTED_RUNS SCRIPT [ARGS...]
  local name="$1" want_exit="$2" want_runs="$3"
  local script="$4"; shift 4
  local d="$WORK/r-$name"; mkdir -p "$d"; : > "$d/runs"
  export STUB_DIR="$d"; echo 0 > "$d/clock"
  PATH="$WORK/bin:$PATH" RUNS="$d/runs" timeout 20 bash "$HERE/retry-on-429.sh" bash -c "$script" "$@" > "$d/out" 2>&1
  local got_exit=$? got_runs
  got_runs="$(wc -l < "$d/runs" | tr -d ' ')"
  if [ "$got_exit" = "$want_exit" ] && [ "$got_runs" = "$want_runs" ]; then
    pass=$((pass + 1)); echo "ok   retry $name"
  else
    fail=$((fail + 1)); echo "FAIL retry $name: exit $got_exit (want $want_exit), runs $got_runs (want $want_runs)"
    sed 's/^/     /' "$d/out"
  fi
}
retry_case success 0 1 'echo x >> "$RUNS"; exit 0'
retry_case test-failure-not-retried 1 1 'echo x >> "$RUNS"; echo "3 tests failed"; exit 1'
retry_case 429-then-ok 0 2 'echo x >> "$RUNS"; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; echo "> Received status code 429 from server: Too Many Requests"; exit 1'
retry_case 429-always 1 3 'echo x >> "$RUNS"; echo "> Received status code 429 from server: Too Many Requests"; exit 1'
retry_case probe-429-only-not-retried 1 1 'echo x >> "$RUNS"; echo "HTTP HEAD https://repo.maven.apache.org/x.jar status=429"; echo "> Could not find x.jar"; exit 1'
PLUGIN_MISS='echo "> Task :buildSrc:jar"; echo "Plugin [id: '"'"'org.jetbrains.kotlin.android'"'"', version: '"'"'2.4.21'"'"'] was not found in any of the following sources:"; echo "- Plugin Repositories (could not resolve plugin artifact '"'"'x'"'"')"'
retry_case plugin-miss-then-ok 0 2 'echo x >> "$RUNS"; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; '"$PLUGIN_MISS"'; exit 1'
retry_case plugin-miss-rerun-uses-info 0 2 'echo x >> "$RUNS"; if [ "$(wc -l < "$RUNS")" -ge 2 ]; then [ "$0" = --info ] && [ "$#" = 0 ]; exit $?; fi; '"$PLUGIN_MISS"'; exit 1'
retry_case plugin-and-429-rerun-uses-info 0 2 'echo x >> "$RUNS"; if [ "$(wc -l < "$RUNS")" -ge 2 ]; then [ "$0" = --info ]; exit $?; fi; echo "Received status code 429"; '"$PLUGIN_MISS"'; exit 1'
retry_case plugin-info-survives-third-run 0 3 'echo x >> "$RUNS"; n=$(wc -l < "$RUNS"); if [ "$n" -ge 2 ]; then [ "$0" = --info ] && [ "$#" = 0 ] || exit 23; fi; [ "$n" -ge 3 ] && exit 0; '"$PLUGIN_MISS"'; exit 1'
retry_case plugin-existing-info-and-spaces-preserved 0 2 'echo x >> "$RUNS"; [ "$0" = gradle ] && [ "$#" = 2 ] && [ "$1" = "argument with spaces" ] && [ "$2" = --info ] || exit 23; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; '"$PLUGIN_MISS"'; exit 1' gradle 'argument with spaces' --info
retry_case plugin-miss-always 1 3 'echo x >> "$RUNS"; '"$PLUGIN_MISS"'; exit 1'
retry_case plugin-miss-after-a-task-not-retried 1 1 'echo x >> "$RUNS"; echo "> Task :sceneview:compileDebugKotlin FAILED"; '"$PLUGIN_MISS"'; exit 1'
retry_case 429-with-compiler-error-not-retried 1 1 'echo x >> "$RUNS"; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; echo "e: file:///x/A.kt:3:1 Unresolved reference: foo"; echo "> Received status code 429 from server: Too Many Requests"; echo "FAILURE: Build completed with 2 failures."; exit 1'
# Lines of the Flutter job of 2026-12-17 (run 50121763504): Robolectric's own download failed.
ROBOLECTRIC_FETCH='printf "%s\n" "PlatformViewOwnersTest > classMethod FAILED" "    java.lang.AssertionError at MavenArtifactFetcher.java:129" "        Caused by: java.util.concurrent.ExecutionException at AbstractFuture.java:292" "            Caused by: java.io.IOException at HttpURLConnection.java:2059" "> Task :flutter_sceneview:testDebugUnitTest FAILED"'
ROBOLECTRIC_TIMEOUT="${ROBOLECTRIC_FETCH/java.io.IOException at HttpURLConnection.java:2059/java.net.SocketTimeoutException at NioSocketImpl.java:278}"
REAL_FAILURE='printf "%s\n" "OtherTest > assertion FAILED" "    java.lang.AssertionError at OtherTest.java:10"'
retry_case robolectric-fetch-then-ok 0 2 'echo x >> "$RUNS"; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; '"$ROBOLECTRIC_FETCH"'; exit 1'
retry_case robolectric-timeout-then-ok 0 2 'echo x >> "$RUNS"; [ "$(wc -l < "$RUNS")" -ge 2 ] && exit 0; '"$ROBOLECTRIC_TIMEOUT"'; exit 1'
retry_case robolectric-fetch-always 1 3 'echo x >> "$RUNS"; '"$ROBOLECTRIC_FETCH"'; exit 1'
retry_case robolectric-fetcher-without-network-not-retried 1 1 'echo x >> "$RUNS"; printf "%s\n" "PlatformViewOwnersTest > classMethod FAILED" "    java.lang.AssertionError at MavenArtifactFetcher.java:129"; exit 1'
retry_case test-own-io-error-not-retried 1 1 'echo x >> "$RUNS"; printf "%s\n" "OtherTest > readsFile FAILED" "    java.lang.AssertionError at OtherTest.java:10" "        Caused by: java.io.IOException at HttpURLConnection.java:2059"; exit 1'
retry_case robolectric-then-real-failure-not-retried 1 1 'echo x >> "$RUNS"; '"$ROBOLECTRIC_FETCH"'; '"$REAL_FAILURE"'; exit 1'
retry_case real-failure-then-robolectric-not-retried 1 1 'echo x >> "$RUNS"; '"$REAL_FAILURE"'; '"$ROBOLECTRIC_FETCH"'; exit 1'
retry_case robolectric-with-compiler-error-not-retried 1 1 'echo x >> "$RUNS"; '"$ROBOLECTRIC_FETCH"'; echo "e: file:///x/A.kt:3:1 Unresolved reference: foo"; exit 1'
retry_case real-failure-with-429-not-retried 1 1 'echo x >> "$RUNS"; '"$REAL_FAILURE"'; echo "> Received status code 429 from server: Too Many Requests"; exit 1'
LOGF="$WORK/last.log"
RETRY_429_LOG="$LOGF" retry_case log-keeps-last-run 0 2 'echo x >> "$RUNS"; n=$(wc -l < "$RUNS" | tr -d " "); echo "run $n"; [ "$n" -ge 2 ] && exit 0; echo "Received status code 429"; exit 1'
if [ "$(cat "$LOGF")" = "run 2" ]; then pass=$((pass + 1)); echo "ok   retry log holds only the last run"
else fail=$((fail + 1)); echo "FAIL retry log: $(cat "$LOGF")"; fi

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]

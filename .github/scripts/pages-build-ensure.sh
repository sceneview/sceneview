#!/usr/bin/env bash
# Make sure GitHub Pages actually built the commit docs.yml just deployed to
# sceneview/sceneview.github.io, with a bounded number of build requests.
#
# Until this script, docs.yml sent one blind `POST /pages/builds` right after
# the deploy push. That push already starts a legacy Pages build by itself (its
# pusher is the deploy key's owner), so the POST, 30-60 s later, superseded the
# build in progress, and GitHub reports a superseded build as `errored` /
# "Page build failed". Measured on 2026-12-03 over the 60 latest builds: every
# deploy produced that pair, which is why about half of all Pages builds
# showed as failed. The rare genuine failures (a build GitHub stops or errors
# on its side) were, on the other hand, never retried: the merged change stayed
# off line until the next deploy.
#
# Now: wait for the build GitHub starts for the deployed commit; request one
# only when none starts, or when it errored or hung; at most
# PAGES_MAX_REQUESTS requests. Exit 1 when the deployed commit is still not
# built after that, so a change that never reached the site shows red.
#
# Environment:
#   PAGES_TOKEN               token with Pages access to PAGES_REPO (required;
#                             missing or rejected → warning, exit 0, as before)
#   PAGES_REPO                default sceneview/sceneview.github.io
#   PAGES_MAX_REQUESTS        build requests allowed, default 3
#   PAGES_POLL_SECONDS        delay between polls, default 20
#   PAGES_START_GRACE_SECONDS how long to wait for a build of the commit to
#                             appear before requesting one, default 120
#   PAGES_BUILD_LIMIT_SECONDS how long one build may stay queued/building,
#                             counted from its own created_at, before it
#                             counts as hung, default 660 (GitHub stops a
#                             Pages build at 10 min)
#
# An API read that fails (5xx, rate limit, timeout) never counts as "no
# build": the grace clock only runs on readable answers, and an endpoint that
# stays unreadable past PAGES_BUILD_LIMIT_SECONDS ends with a warning, exit 0,
# rather than POSTing over a build that may be running.
set -euo pipefail

REPO="${PAGES_REPO:-sceneview/sceneview.github.io}"
API="${GITHUB_API_URL:-https://api.github.com}/repos/$REPO"
MAX_REQUESTS="${PAGES_MAX_REQUESTS:-3}"
POLL="${PAGES_POLL_SECONDS:-20}"
START_GRACE="${PAGES_START_GRACE_SECONDS:-120}"
BUILD_LIMIT="${PAGES_BUILD_LIMIT_SECONDS:-660}"

if [ -z "${PAGES_TOKEN:-}" ]; then
  echo "::warning::No Pages token configured — cannot check that sceneview.github.io was rebuilt."
  exit 0
fi

BODY="$(mktemp)"
trap 'rm -f "$BODY"' EXIT

# api <curl args…> → prints the HTTP status, body in $BODY. A transfer that
# fails, even after a 200 status line (timeout or reset mid-body), prints 000:
# a truncated body is never handed to jq.
api() {
  local code
  code="$(curl -sS --max-time 30 -o "$BODY" -w '%{http_code}' \
    -H "Accept: application/vnd.github+json" \
    -H "Authorization: Bearer $PAGES_TOKEN" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    "$@")" || code=000
  printf '%s' "$code"
}

# ISO 8601 UTC → epoch seconds (GNU date on runners, BSD date on macOS).
epoch() {
  date -u -d "$1" +%s 2>/dev/null || date -u -j -f '%Y-%m-%dT%H:%M:%SZ' "$1" +%s 2>/dev/null || echo ""
}

head_sha() {
  local code
  code="$(api "$API/commits/main")"
  if [ "$code" = "200" ]; then jq -r '.sha // empty' "$BODY"; fi
}

TARGET=""
for _ in 1 2 3; do
  TARGET="$(head_sha)"
  [ -n "$TARGET" ] && break
  sleep "$POLL"
done
if [ -z "$TARGET" ]; then
  echo "::warning::Cannot read $REPO main with the Pages token after 3 tries — nothing checked; see PAGES_REBUILD_TOKEN (#2014)."
  exit 0
fi
echo "Deployed commit on $REPO: $TARGET"

requests=0
skip_url=""            # a build of TARGET already judged errored or hung
waited=0               # seconds of readable polls without a usable build
unreadable=0           # seconds of polls where the builds endpoint failed
seen_url=""; seen_at=0 # first time this script saw a build (age fallback)

while :; do
  need_request=0

  head="$(head_sha)"
  if [ -n "$head" ] && [ "$head" != "$TARGET" ]; then
    echo "::notice::$REPO main moved on to $head; the build of that newer commit publishes this deploy too."
    exit 0
  fi

  code="$(api "$API/pages/builds/latest")"
  url=""; commit=""; status=""; message=""; created=""
  case "$code" in
    200)
      url="$(jq -r '.url // empty' "$BODY")"
      commit="$(jq -r '.commit // empty' "$BODY")"
      status="$(jq -r '.status // empty' "$BODY")"
      message="$(jq -r '.error.message // empty' "$BODY")"
      created="$(jq -r '.created_at // empty' "$BODY")"
      unreadable=0
      ;;
    404) unreadable=0 ;;   # no build at all yet
    *)
      unreadable=$((unreadable + POLL))
      if [ "$unreadable" -ge "$BUILD_LIMIT" ]; then
        echo "::warning::$API/pages/builds/latest unreadable for ${unreadable}s (last HTTP ${code:-none}) — cannot confirm the Pages build of $TARGET."
        exit 0
      fi
      echo "Pages builds endpoint answered HTTP ${code:-none}; polling again."
      sleep "$POLL"
      continue
      ;;
  esac

  if [ -n "$url" ] && [ "$commit" = "$TARGET" ] && [ "$url" != "$skip_url" ]; then
    case "$status" in
      built)
        echo "GitHub Pages built $TARGET (after $requests build request(s))."
        exit 0
        ;;
      errored)
        echo "::warning::Pages build of $TARGET errored: ${message:-no message}."
        skip_url="$url"
        need_request=1
        ;;
      *)
        now="$(date +%s)"
        if [ "$url" != "$seen_url" ]; then seen_url="$url"; seen_at="$now"; fi
        start=""
        [ -n "$created" ] && start="$(epoch "$created")"
        # created_at missing or unparseable: age from when this script first
        # saw the build, so a hung build is still flagged.
        age=$(( now - ${start:-$seen_at} ))
        if [ "$age" -ge "$BUILD_LIMIT" ]; then
          echo "::warning::Pages build of $TARGET still '$status' ${age}s after it was created."
          skip_url="$url"
          need_request=1
        else
          echo "Pages build of $TARGET: $status (${age}s)."
        fi
        ;;
    esac
    waited=0
  else
    waited=$((waited + POLL))
    if [ "$waited" -gt "$START_GRACE" ]; then
      echo "No new Pages build of $TARGET after ${waited}s."
      need_request=1
    fi
  fi

  if [ "$need_request" = "1" ]; then
    if [ "$requests" -ge "$MAX_REQUESTS" ]; then
      echo "::error::GitHub Pages did not build $TARGET after $requests build request(s): the merged change is not on the site. Re-run this job, or POST $API/pages/builds."
      exit 1
    fi
    requests=$((requests + 1))
    code="$(api -X POST "$API/pages/builds")"
    case "$code" in
      201) echo "Requested Pages build $requests/$MAX_REQUESTS." ;;
      401|403|404)
        echo "::warning::Pages build request refused (HTTP $code) — renew PAGES_REBUILD_TOKEN (#2014)."
        exit 0
        ;;
      *) echo "::warning::Pages build request $requests/$MAX_REQUESTS failed (HTTP ${code:-none})." ;;
    esac
    waited=0
  fi

  sleep "$POLL"
done

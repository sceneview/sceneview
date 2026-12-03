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
#   PAGES_BUILD_LIMIT_SECONDS how long one build may stay queued/building
#                             before it counts as hung, default 720 (GitHub
#                             stops a Pages build at 10 min)
set -euo pipefail

REPO="${PAGES_REPO:-sceneview/sceneview.github.io}"
API="${GITHUB_API_URL:-https://api.github.com}/repos/$REPO"
MAX_REQUESTS="${PAGES_MAX_REQUESTS:-3}"
POLL="${PAGES_POLL_SECONDS:-20}"
START_GRACE="${PAGES_START_GRACE_SECONDS:-120}"
BUILD_LIMIT="${PAGES_BUILD_LIMIT_SECONDS:-720}"

if [ -z "${PAGES_TOKEN:-}" ]; then
  echo "::warning::No Pages token configured — cannot check that sceneview.github.io was rebuilt."
  exit 0
fi

BODY="$(mktemp)"
trap 'rm -f "$BODY"' EXIT

# api <curl args…> → prints the HTTP status, body in $BODY.
api() {
  curl -sS --max-time 30 -o "$BODY" -w '%{http_code}' \
    -H "Accept: application/vnd.github+json" \
    -H "Authorization: Bearer $PAGES_TOKEN" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    "$@" || echo 000
}

head_sha() {
  local code
  code="$(api "$API/commits/main")"
  if [ "$code" = "200" ]; then jq -r '.sha // empty' "$BODY"; fi
}

TARGET="$(head_sha)"
if [ -z "$TARGET" ]; then
  echo "::warning::Cannot read $REPO main with the Pages token — check PAGES_REBUILD_TOKEN (#2014)."
  exit 0
fi
echo "Deployed commit on $REPO: $TARGET"

requests=0
skip_url=""            # a build of TARGET already judged errored or hung
phase_start="$(date +%s)"

while :; do
  now="$(date +%s)"
  elapsed=$((now - phase_start))
  need_request=0

  head="$(head_sha)"
  if [ -n "$head" ] && [ "$head" != "$TARGET" ]; then
    echo "::notice::$REPO main moved on to $head; the build of that newer commit publishes this deploy too."
    exit 0
  fi

  code="$(api "$API/pages/builds/latest")"
  url=""; commit=""; status=""; message=""
  if [ "$code" = "200" ]; then
    url="$(jq -r '.url // empty' "$BODY")"
    commit="$(jq -r '.commit // empty' "$BODY")"
    status="$(jq -r '.status // empty' "$BODY")"
    message="$(jq -r '.error.message // empty' "$BODY")"
  fi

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
        if [ "$elapsed" -ge "$BUILD_LIMIT" ]; then
          echo "::warning::Pages build of $TARGET still '$status' after ${elapsed}s."
          skip_url="$url"
          need_request=1
        else
          echo "Pages build of $TARGET: $status (${elapsed}s)."
        fi
        ;;
    esac
  elif [ "$elapsed" -ge "$START_GRACE" ]; then
    echo "No new Pages build of $TARGET after ${elapsed}s."
    need_request=1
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
      401|403)
        echo "::warning::Pages build request refused (HTTP $code) — renew PAGES_REBUILD_TOKEN (#2014)."
        exit 0
        ;;
      *) echo "::warning::Pages build request $requests/$MAX_REQUESTS failed (HTTP $code)." ;;
    esac
    phase_start="$(date +%s)"
  fi

  sleep "$POLL"
done

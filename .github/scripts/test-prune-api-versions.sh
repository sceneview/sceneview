#!/usr/bin/env bash
# Regression suite for prune-api-versions.sh. Run: bash .github/scripts/test-prune-api-versions.sh
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
pass=0; fail=0

tree() { # NAME DIR...  → fresh api dir with those folders
  local d="$WORK/$1"; shift; rm -rf "$d"; mkdir -p "$d"
  for f in "$@"; do mkdir -p "$d/$f"; echo x > "$d/$f/index.html"; done
  echo "$d"
}
left() { (cd "$1" && ls -1 | sort -V | tr '\n' ' ' | sed 's/ $//'); }
run_ok() { # DIR KEEP [ALWAYS] → prune, echo its exit status
  bash "$HERE/prune-api-versions.sh" "$@" >/dev/null 2>&1; echo "$?"
}
check() { # NAME GOT WANT
  if [ "$2" = "$3" ]; then pass=$((pass + 1)); echo "ok   $1"
  else fail=$((fail + 1)); echo "FAIL $1: got [$2], want [$3]"; fi
}

d=$(tree basic latest 4.4.0 4.76.0 4.77.0 4.78.0 4.79.0)
code=$(run_ok "$d" 3)
check keeps-last-three-minors "$code $(left "$d")" "0 4.77.0 4.78.0 4.79.0 latest"

d=$(tree patches latest 4.77.0 4.78.0 4.78.1 4.78.2 4.79.0)
code=$(run_ok "$d" 2)
check newest-patch-per-minor "$code $(left "$d")" "0 4.78.2 4.79.0 latest"

d=$(tree sorting latest 4.9.0 4.10.0 4.11.0 4.100.0)
code=$(run_ok "$d" 2)
check numeric-not-lexical "$code $(left "$d")" "0 4.11.0 4.100.0 latest"

d=$(tree other latest 4.70.0 4.79.0 assets 4.79.0-rc1)
code=$(run_ok "$d" 1)
check leaves-non-version-folders "$code $(left "$d")" "0 4.79.0 4.79.0-rc1 assets latest"

d=$(tree nolatest 4.78.0 4.79.0)
bash "$HERE/prune-api-versions.sh" "$d" 1 >/dev/null 2>&1; code=$?
check refuses-without-latest "$code $(left "$d")" "2 4.78.0 4.79.0"

d=$(tree badkeep latest 4.78.0 4.79.0)
bash "$HERE/prune-api-versions.sh" "$d" 0 >/dev/null 2>&1; code=$?
check refuses-zero-keep "$code $(left "$d")" "2 4.78.0 4.79.0 latest"

d=$(tree fewer latest 4.79.0)
code=$(run_ok "$d" 3)
check fewer-versions-than-keep "$code $(left "$d")" "0 4.79.0 latest"

d=$(tree patchrelease latest 4.77.0 4.78.0 4.79.0)
code=$(run_ok "$d" 2 4.79.1)
check patch-release-keeps-two-minors-before-it "$code $(left "$d")" "0 4.77.0 4.78.0 latest"

d=$(tree minorrelease latest 4.77.0 4.78.0 4.79.0)
code=$(run_ok "$d" 2 4.80.0)
check minor-release-keeps-two-minors-before-it "$code $(left "$d")" "0 4.78.0 4.79.0 latest"

d=$(tree newer latest 4.78.0 4.79.0 4.81.0)
code=$(run_ok "$d" 2 4.80.0)
check newer-folder-never-takes-a-slot "$code $(left "$d")" "0 4.78.0 4.79.0 latest"

d=$(tree badcurrent latest 4.78.0)
bash "$HERE/prune-api-versions.sh" "$d" 2 latest >/dev/null 2>&1; code=$?
check refuses-bad-current "$code $(left "$d")" "2 4.78.0 latest"

# ── site-size-check.sh ──────────────────────────────────────────────────
fixture() { # FILE TRUNCATED models_bytes other_bytes api_bytes
  printf '{"truncated":%s,"tree":[{"path":"models/a.glb","type":"blob","size":%s},{"path":"index.html","type":"blob","size":%s},{"path":"api/sceneview/4.1.0/x.html","type":"blob","size":%s},{"path":"models","type":"tree"}]}' "$2" "$3" "$4" "$5" > "$1"
}
api=$(tree sizeapi latest); head -c 1000 /dev/zero > "$api/latest/big.bin"  # 1000 + 2 bytes
fixture "$WORK/t.json" false 400 100 5000
out=$(bash "$HERE/site-size-check.sh" "$WORK/t.json" "$api" 2000 2>&1); code=$?
check size-under-limit-passes "$code" "0"
check size-ignores-replaced-api "$(echo "$out" | grep -c 'API 0 MB')" "1"
out=$(bash "$HERE/site-size-check.sh" "$WORK/t.json" "$api" 1400 2>&1); code=$?
check size-over-limit-fails "$code" "1"
check size-failure-names-models "$(echo "$out" | grep -c 'models/ (0 MB), to R2 (#5587)')" "1"
fixture "$WORK/t.json" false 4460000000 100 0
out=$(bash "$HERE/site-size-check.sh" "$WORK/t.json" "$api" 2>&1); code=$?
check size-multi-gigabyte-fails "$code $(echo "$out" | grep -c '4460 MB')" "1 2"
fixture "$WORK/t.json" true 400 100 5000
bash "$HERE/site-size-check.sh" "$WORK/t.json" "$api" 999999999 >/dev/null 2>&1; code=$?
check size-truncated-listing-fails "$code" "1"
echo '{"message":"Not Found"}' > "$WORK/t.json"
bash "$HERE/site-size-check.sh" "$WORK/t.json" "$api" 1 >/dev/null 2>&1; code=$?
check size-unreadable-listing-warns "$code" "0"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]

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

d=$(tree backport latest 4.70.0 4.77.0 4.78.0 4.79.0 4.70.1)
code=$(run_ok "$d" 3 4.70.1)
check always-keeps-the-deployed-version "$code $(left "$d")" "0 4.70.1 4.77.0 4.78.0 4.79.0 latest"

d=$(tree nolatest 4.78.0 4.79.0)
bash "$HERE/prune-api-versions.sh" "$d" 1 >/dev/null 2>&1; code=$?
check refuses-without-latest "$code $(left "$d")" "2 4.78.0 4.79.0"

d=$(tree badkeep latest 4.78.0 4.79.0)
bash "$HERE/prune-api-versions.sh" "$d" 0 >/dev/null 2>&1; code=$?
check refuses-zero-keep "$code $(left "$d")" "2 4.78.0 4.79.0 latest"

d=$(tree fewer latest 4.79.0)
code=$(run_ok "$d" 3)
check fewer-versions-than-keep "$code $(left "$d")" "0 4.79.0 latest"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]

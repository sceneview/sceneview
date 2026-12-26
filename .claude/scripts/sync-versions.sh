#!/usr/bin/env bash
# sync-versions.sh — Scan ALL version declarations across the entire project, report mismatches, optionally fix them
#
# Usage:
#   ./sync-versions.sh          # Report only
#   ./sync-versions.sh --fix    # Report and fix mismatches
#
# Exit codes:
#   0 = all versions aligned
#   1 = mismatches found (or fixed if --fix)
#   2 = could not run (bad invocation, missing input, missing dependency)

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
FIX_MODE="${1:-}"
ERRORS=0
WARNINGS=0

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

echo -e "${CYAN}=== SceneView Version Sync Check ===${NC}"
echo ""

# ─── Hard dependency ───────────────────────────────────────────────────────
# Every package.json / version.json read AND every --fix rewrite goes through
# `python3 -c "import json; ..."`. Those calls swallow their own failure
# (`2>/dev/null || echo "MISSING"`), so on a host without python3 the run stayed
# GREEN while silently dropping three checks and degrading five more to
# warnings — and `--fix` would have rewritten nothing while reporting success.
# A missing interpreter is "could not run" (exit 2), never a pass.
if ! command -v python3 >/dev/null 2>&1; then
    echo -e "${RED}FATAL: python3 is required to read and rewrite the JSON version files${NC}" >&2
    echo "  Every package.json / version.json check goes through python3; without it" >&2
    echo "  this scan would report a green it did not verify." >&2
    exit 2
fi

# The README summary follows dependency versions, independently of VERSION_NAME.
# Older temporary fixtures do not carry the README generator.
if [ -f "$REPO_ROOT/tools/sync-readme-dependencies.py" ]; then
    if ! python3 "$REPO_ROOT/tools/sync-readme-dependencies.py" ${FIX_MODE:+"$FIX_MODE"}; then
        ERRORS=$((ERRORS + 1))
    fi
fi

# ─── Source of truth ───────────────────────────────────────────────────────
# SceneViewSwift, Flutter and React Native ended at this release (DEPRECATION.md).
# Their install snippets must never follow the Android release version.
EOL_VERSION="4.68.0"
# The iOS/macOS demo app got App Store builds after the packages ended (4.69.7, then
# 4.69.8 to refresh its listing in December 2026, then 4.69.9 as a security-only build
# that removes the Sketchfab token, then 4.69.10 for the AR View tab freeze, #5328).
IOS_DEMO_LAST_VERSION="4.69.10"
SOURCE_VERSION=$(grep '^VERSION_NAME=' "$REPO_ROOT/gradle.properties" | cut -d= -f2)
if [ -z "$SOURCE_VERSION" ]; then
    echo -e "${RED}FATAL: Cannot read VERSION_NAME from gradle.properties${NC}"
    exit 2
fi
echo -e "Source of truth (gradle.properties): ${GREEN}$SOURCE_VERSION${NC}"
echo ""

# ─── Helper: portable in-place sed (BSD vs GNU) ──────────────────────────
# BSD sed (macOS dev machines) requires `sed -i ''` — an explicit empty
# backup suffix. GNU sed (Linux CI runners) treats `''` as a script and
# errors. Detect which flavour is on PATH once and dispatch accordingly.
# Usage: _sed_inplace "s/foo/bar/" path/to/file   (#1226)
if sed --version >/dev/null 2>&1; then
    # GNU sed — `--version` is GNU-only; BSD sed errors on it.
    _sed_inplace() { sed -i "$@"; }
else
    # BSD/macOS sed — needs the empty backup-suffix argument.
    _sed_inplace() { local script="$1"; shift; sed -i '' "$script" "$@"; }
fi

# ─── Helper: carrier-invariant guard (#3234) ─────────────────────────────
# A version bump may change version strings and NOTHING else. Every other
# digit run in a synced file (analytics ids, SVG path data, third-party pins
# like the Filament `v1.70.1` comment) is a carrier the bump must leave byte-
# identical. `_mask_versions` blanks every semver-shaped token so two
# snapshots of a file compare equal iff only version strings moved;
# `_assert_carrier_invariant` diffs the masked before/after, and on any drift
# restores the pre-fix copy and aborts with exit 2 — a corrupted carrier must
# never reach a release commit again (the GA4 stream id did, 25 times).
_mask_versions() {
    sed -E 's/[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?/<VERSION>/g' "$1"
}
_snapshot_carriers() {
    # Usage: _snapshot_carriers path/to/file  -> prints the backup path
    local file="$1" bak
    bak=$(mktemp "${TMPDIR:-/tmp}/sync-versions.XXXXXX")
    cp "$file" "$bak"
    echo "$bak"
}
_assert_carrier_invariant() {
    # Usage: _assert_carrier_invariant path/to/file backup_path
    local file="$1" bak="$2" drift
    drift=$(diff <(_mask_versions "$bak") <(_mask_versions "$file") || true)
    if [ -n "$drift" ]; then
        cp "$bak" "$file"
        rm -f "$bak"
        echo -e "${RED}FATAL: version sweep changed non-version bytes in ${file#$REPO_ROOT/} — file restored, nothing written (#3234)${NC}"
        echo "$drift"
        exit 2
    fi
    rm -f "$bak"
}

# The homepage GA4 data-stream id. Opaque, purely numeric, and NOT a version:
# it is pinned here so the check can assert the exact carrier value instead of
# merely "no dot inside" (a sweep that rewrote digits without inserting a dot
# would have slipped through the shape check).
GA4_STREAM_ID="14357002837"

# ─── Helper: check a version ─────────────────────────────────────────────
declare -a LOCATIONS=()
declare -a VERSIONS=()
declare -a STATUSES=()

add_check() {
    local location="$1"
    local version="$2"
    local critical="${3:-true}" # true = MISMATCH is error, false = WARN only
    local expected="${4:-$SOURCE_VERSION}"

    LOCATIONS+=("$location")
    VERSIONS+=("$version")

    if [ "$version" = "$expected" ]; then
        STATUSES+=("OK")
    elif [ "$version" = "MISSING" ] || [ "$version" = "NOT FOUND" ] || [ "$version" = "" ]; then
        STATUSES+=("SKIP")
        WARNINGS=$((WARNINGS + 1))
    elif [ "$critical" = "true" ]; then
        STATUSES+=("MISMATCH")
        ERRORS=$((ERRORS + 1))
    else
        STATUSES+=("WARN")
        WARNINGS=$((WARNINGS + 1))
    fi
}

# ─── Helper: check a Flutter/RN plugin's CONSUMED SceneView dependency ────
# `io.github.sceneview:(ar)sceneview:X.Y.Z` in the plugin Gradle files is NOT
# the plugin's own version — it is a dependency on the *published* Maven Central
# artifact. It MUST lag to the last released version: it cannot point at the
# in-flight release (e.g. 4.7.0 is not on Maven Central until the release PR is
# published — pointing at it breaks the `Flutter plugin + demo APK` CI check). So
# this coordinate is checked REPORT-ONLY (WARN, never MISMATCH) and is
# deliberately excluded from every `--fix` sweep below. See issue #1494.
check_plugin_sdk_dep() {
    local label="$1" file="$2"
    [ -f "$file" ] || return 0
    local v
    v=$(grep -m1 -oE 'io\.github\.sceneview:sceneview:[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$file" 2>/dev/null \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    [ "$v" = "NOT FOUND" ] && return 0
    LOCATIONS+=("$label (consumed SDK dep — lags, not bumped)")
    VERSIONS+=("$v")
    # Never MISMATCH: this coordinate is INTENTIONALLY behind SOURCE_VERSION.
    if [ "$v" = "$SOURCE_VERSION" ]; then
        STATUSES+=("OK")
    else
        STATUSES+=("WARN")
        WARNINGS=$((WARNINGS + 1))
    fi
}

# ─── 1. Gradle properties (Android modules) ──────────────────────────────
echo -e "${CYAN}--- Gradle Modules ---${NC}"
for module in sceneview arsceneview sceneview-core sceneview-compose; do
    PROPS="$REPO_ROOT/$module/gradle.properties"
    if [ -f "$PROPS" ]; then
        V=$(grep '^VERSION_NAME=' "$PROPS" 2>/dev/null | cut -d= -f2 || echo "MISSING")
        add_check "$module/gradle.properties" "$V"
    fi
done

# consumer-floor.yml reads the current release from gradle.properties at run time
# (`sv: current`), so no workflow file carries VERSION_NAME: release-fast pushes the
# bump with GITHUB_TOKEN, which may not change a workflow. Historical rows stay pinned.
FLOOR_PROPS="$REPO_ROOT/tools/consumer-floor/gradle.properties"
if [ -f "$FLOOR_PROPS" ]; then
    add_check "tools/consumer-floor/gradle.properties (sv)" "$(sed -n 's/^sv=//p' "$FLOOR_PROPS")"
fi

# ─── 2. npm packages ────────────────────────────────────────────────────
echo -e "${CYAN}--- npm Packages ---${NC}"
# NOTE: mcp/package.json is EXCLUDED from this check entirely.
# sceneview-mcp (npm) has its own independent version track (e.g. 4.0.0-rc.5)
# separate from gradle.properties VERSION_NAME (Maven Central artifacts).
# Forcing them to match caused a regression where the sync agent downgraded
# mcp/package.json behind the published npm @next tag.
for pkg in sceneview-web react-native/react-native-sceneview; do
    PKG_JSON="$REPO_ROOT/$pkg/package.json"
    if [ -f "$PKG_JSON" ]; then
        V=$(python3 -c "import json; print(json.load(open('$PKG_JSON'))['version'])" 2>/dev/null || echo "MISSING")
        EXPECTED="$SOURCE_VERSION"
        [ "$pkg" != "react-native/react-native-sceneview" ] || EXPECTED="$EOL_VERSION"
        add_check "$pkg/package.json" "$V" "true" "$EXPECTED"
    fi
done

# react-native/react-native-sceneview/package-lock.json — the lockfile sibling
# of the RN library package.json checked just above. Same two-slot drift as the
# web-demo lock (it shipped 4.3.0 while package.json was 4.17.0): `npm install`
# rewrites root `.version` + `.packages[""].version` to match package.json, so a
# stale lock dirties the tree. Both slots checked so a partial drift is caught.
RN_LIB_LOCK="$REPO_ROOT/react-native/react-native-sceneview/package-lock.json"
if [ -f "$RN_LIB_LOCK" ]; then
    while IFS= read -r V; do
        [ -n "$V" ] && add_check "react-native/.../package-lock.json" "$V" "true" "$EOL_VERSION"
    done < <(python3 -c "
import json
d = json.load(open('$RN_LIB_LOCK'))
vs = [d['version']] if 'version' in d else []
pkg = d.get('packages', {}).get('', {})
if isinstance(pkg, dict) and 'version' in pkg: vs.append(pkg['version'])
print('\n'.join(sorted(set(vs))))
" 2>/dev/null)
fi

# React Native plugin's CONSUMED SceneView dependency coordinate — same rule as
# the Flutter plugin: `io.github.sceneview:(ar)sceneview:X.Y.Z` here is a
# dependency on the published Maven Central artifact and MUST lag to the last
# released version, never the in-flight one. REPORT-ONLY (WARN), never fixed.
check_plugin_sdk_dep "react-native/.../android/build.gradle.kts" \
    "$REPO_ROOT/react-native/react-native-sceneview/android/build.gradle.kts"

# react-native/react-native-sceneview/README.md — the SwiftPM setup prose
# (`- Version: \`X.Y.Z\` (or *Up to Next Major*)`) that a host app types into
# Xcode's *Add Package Dependencies…* dialog. This module's package.json and
# package-lock.json were tracked above but this README's prose was NOT, so it
# sat at 4.14.0 while VERSION_NAME reached 4.26.0 — and the install snippet
# beside it was pinned at `#v4.0.9`. Anchored on the `Version:` list-item form
# so the surrounding prose versions (`v4.3.0` feature notes) stay untouched.
RN_LIB_README="$REPO_ROOT/react-native/react-native-sceneview/README.md"
if [ -f "$RN_LIB_README" ]; then
    # `NOT FOUND` is passed THROUGH to add_check on purpose, not guarded out:
    # add_check turns it into a visible SKIP row plus a warning. Guarding it
    # away instead made the whole check vanish silently when the anchor line
    # was reworded — no row, no warning, and the script still printed "All
    # versions are aligned". A gate that disappears when its anchor moves is
    # the drift it exists to catch.
    V=$(grep -m1 -oE '^- Version: `[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?`' "$RN_LIB_README" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "react-native/.../README.md (SwiftPM version)" "${V:-NOT FOUND}" "true" "$EOL_VERSION"
fi

# ─── 3. Flutter ──────────────────────────────────────────────────────────
echo -e "${CYAN}--- Flutter ---${NC}"
# Main plugin
PUBSPEC="$REPO_ROOT/flutter/sceneview_flutter/pubspec.yaml"
if [ -f "$PUBSPEC" ]; then
    V=$(grep '^version:' "$PUBSPEC" | awk '{print $2}' || echo "MISSING")
    add_check "flutter/sceneview_flutter/pubspec.yaml" "$V" "true" "$EOL_VERSION"
fi

# Flutter Android build.gradle
FLUTTER_ANDROID_GRADLE="$REPO_ROOT/flutter/sceneview_flutter/android/build.gradle"
if [ -f "$FLUTTER_ANDROID_GRADLE" ]; then
    V=$(grep "^version " "$FLUTTER_ANDROID_GRADLE" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "flutter/.../android/build.gradle" "$V" "true" "$EOL_VERSION"
fi

# Flutter plugin's CONSUMED SceneView dependency coordinate — see
# `check_plugin_sdk_dep` definition above. Checked WARN-only, never bumped.
check_plugin_sdk_dep "flutter/.../android/build.gradle" \
    "$REPO_ROOT/flutter/sceneview_flutter/android/build.gradle"

# Flutter iOS podspec
PODSPEC="$REPO_ROOT/flutter/sceneview_flutter/ios/flutter_sceneview.podspec"
if [ -f "$PODSPEC" ]; then
    V=$(grep "s\.version" "$PODSPEC" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "flutter/.../ios/flutter_sceneview.podspec" "$V" "true" "$EOL_VERSION"

    # The podspec's DEPENDENCY floor on SceneViewSwift, not its own version.
    # Registered because only `s.version` was watched: the floor sat at
    # '~> 4.26' through the 4.27.0 release. Both operands are in this repo, so
    # unlike the pub.dev caret this one is genuinely observable and is safe to
    # autofix. Compared on MAJOR.MINOR — a `~>` floor carries no patch.
    FLOOR=$(grep "s\.dependency 'SceneViewSwift'" "$PODSPEC" | grep -oE '[0-9]+\.[0-9]+' | head -1 || echo "")
    # Rebuild the full version by swapping EOL_VERSION's own MAJOR.MINOR for
    # the floor, so a correct floor reproduces EOL_VERSION character for
    # character whatever its shape. The first cut of this used
    # `$FLOOR.${EOL_VERSION##*.}`, which on a pre-release like `4.27.0-rc.1`
    # takes the LAST dot-segment (`1`) as the patch and reports `4.27.1` — a
    # blocking MISMATCH on a floor that was right all along.
    SV_MM="${EOL_VERSION%%-*}"; SV_MM="${SV_MM%.*}"
    add_check "flutter/.../ios/... SceneViewSwift floor" \
        "${FLOOR:+$FLOOR${EOL_VERSION#"$SV_MM"}}" "true" "$EOL_VERSION"
fi

# React Native module podspec's DEPENDENCY floor on SceneViewSwift.
#
# The module's own version comes from `package.json` (already watched); this is
# the `s.dependency "SceneViewSwift", "~> X.Y"` line added when the module moved
# off the SwiftPM route. Registered at the same time as the line itself, rather
# than after it rots: the Flutter podspec's identical floor sat at '~> 4.26'
# through the 4.27.0 release precisely because only `s.version` was watched.
# Same rules as that check — MAJOR.MINOR only (a `~>` floor carries no patch),
# both operands live in this repo so it is observable and safe to autofix.
PODSPEC_RN="$REPO_ROOT/react-native/react-native-sceneview/react-native-sceneview.podspec"
if [ -f "$PODSPEC_RN" ]; then
    FLOOR_RN=$(grep 's\.dependency "SceneViewSwift"' "$PODSPEC_RN" | grep -oE '[0-9]+\.[0-9]+' | head -1 || true)
    SV_MM_RN="${EOL_VERSION%%-*}"; SV_MM_RN="${SV_MM_RN%.*}"
    add_check "react-native/.../react-native-sceneview.podspec SceneViewSwift floor" \
        "${FLOOR_RN:+$FLOOR_RN${EOL_VERSION#"$SV_MM_RN"}}" "true" "$EOL_VERSION"
fi

# SceneViewSwift podspec (repo root)
#
# Registered because the file carries `s.version` and nothing was watching it.
# Every version-bearing surface this script does NOT enumerate drifts silently
# until someone reads it — which is exactly how the Flutter demo's About tab sat
# at v4.13.0 while the SDK shipped 4.26.0, defended by a test asserting the stale
# string. A "keep this in sync" comment in the file itself is prose; this is the
# enforcement.
PODSPEC_SWIFT="$REPO_ROOT/SceneViewSwift.podspec"
if [ -f "$PODSPEC_SWIFT" ]; then
    # Two separate hazards, one line. Under `set -euo pipefail` (line 13) a
    # `grep` that matches nothing fails the whole pipeline and kills the script
    # mid-report, so the trailing `|| true` is load-bearing, not decoration —
    # the idiom other checks spell `|| echo "NOT FOUND"`. And once the status is
    # absorbed, an empty `$V` would reach `add_check` as SKIP, downgrading this
    # gate to a warning exactly when `s.version` has drifted out of regex range.
    # Absent is not clean: the file is here, so failing to read its version is
    # an anomaly, and `UNPARSEABLE` lands as a MISMATCH that stops the release.
    V=$(grep "s\.version" "$PODSPEC_SWIFT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || true)
    add_check "SceneViewSwift.podspec" "${V:-UNPARSEABLE}" "true" "$EOL_VERSION"
fi

# Flutter demo About tab — hardcoded display string, WARN-only.
# It is user-visible chrome rather than a coordinate anyone resolves against, so
# a mismatch should not fail a release; it should stop being invisible.
#
# The version appears TWICE in this file (the header pill and the "Made with
# SceneView SDK" footer). Reading `head -1` would leave the footer unguarded:
# mutate only that line and the check stays green — a gate reporting on the
# subset it picked itself. So collapse every occurrence to a unique set. One
# value means they agree and it is the value to compare; several means they
# have drifted apart from each other, which is a finding in its own right even
# when one of them still matches VERSION_NAME.
ABOUT_PAGE="$REPO_ROOT/samples/flutter-demo/lib/pages/about_page.dart"
if [ -f "$ABOUT_PAGE" ]; then
    V=$(grep -oE "v[0-9]+\.[0-9]+\.[0-9]+" "$ABOUT_PAGE" | tr -d 'v' | sort -u || true)
    if [ "$(printf '%s' "$V" | grep -c . || true)" -gt 1 ]; then
        V="INCONSISTENT ($(printf '%s' "$V" | paste -sd, -))"
    fi
    add_check "samples/flutter-demo/lib/pages/about_page.dart" "${V:-UNPARSEABLE}" "false" "$EOL_VERSION"
fi

# Flutter example pubspec
FLUTTER_EXAMPLE="$REPO_ROOT/samples/flutter-demo/pubspec.yaml"
if [ -f "$FLUTTER_EXAMPLE" ]; then
    V=$(grep '^version:' "$FLUTTER_EXAMPLE" | awk '{print $2}' || echo "NOT FOUND")
    add_check "samples/flutter-demo/pubspec.yaml" "$V" "false" "$EOL_VERSION"
fi

# Flutter's retained install snippet names the last release, not VERSION_NAME.
# Report-only, with no --fix handler: registry install coordinates are never
# advanced automatically. Both exact pins and the historical caret form parse.
FLUTTER_README="$REPO_ROOT/flutter/sceneview_flutter/README.md"
if [ -f "$FLUTTER_README" ]; then
    # Same rule as the RN check above: `NOT FOUND` goes through to add_check so
    # a reworded anchor surfaces as a SKIP row, never as silence.
    V=$(grep -m1 -oE 'flutter_sceneview: \^?[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$FLUTTER_README" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "flutter/.../README.md (last release snippet)" "${V:-NOT FOUND}" "false" "$EOL_VERSION"
fi

# Flutter CHANGELOG
FLUTTER_CL="$REPO_ROOT/flutter/sceneview_flutter/CHANGELOG.md"
if [ -f "$FLUTTER_CL" ]; then
    V=$(grep -m1 '^## ' "$FLUTTER_CL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "flutter/.../CHANGELOG.md" "$V" "false" "$EOL_VERSION"
fi

# ─── 4. Documentation ───────────────────────────────────────────────────
echo -e "${CYAN}--- Documentation ---${NC}"

# llms.txt (root)
LLMS="$REPO_ROOT/llms.txt"
if [ -f "$LLMS" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$LLMS" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "MISSING")
    add_check "llms.txt" "$V"

    # Prose version label, e.g. "Maven artifacts (version X.Y.Z):". DISTINCT from
    # the artifact-coordinate check above — a stale prose label slipped through to
    # 4.15.0 while the coordinates were 4.16.10 (caught only by the doc-audit, PR
    # #2336), because nothing matched the parenthesised label. Only checked when
    # the label is present, so rewording it never breaks the gate.
    V=$(grep -m1 -oE '\(version [0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?\)' "$LLMS" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
    [ -n "$V" ] && add_check "llms.txt (prose version label)" "$V"
fi

# CLAUDE.md (code examples section) — ABSENCE IS THE NORMAL STATE, and is not reported.
#
# CLAUDE.md carries no dependency snippet and `test-context-budget.sh` holds it at its
# current size, so the coordinate is not coming back. Until 2026-08-13 this block called
# add_check unconditionally, so every single run scored MISSING -> SKIP and burned one of
# the warning slots — training the reader to skim past SKIP rows, which is precisely the
# signal the RN/Flutter README checks rely on to surface a genuinely reworded anchor.
#
# It is NOT deleted: #3128 settled that a CLAUDE.md which *does* carry a coordinate must
# still be compared (and a stale one must still fail), and aligned release-checklist.sh
# §4 on exactly this predicate. Deleting the block here would strip the reference that
# decision points at. So: present -> checked as before; absent -> silent.
CLAUDE_MD="$REPO_ROOT/CLAUDE.md"
if [ -f "$CLAUDE_MD" ] && grep -q 'io\.github\.sceneview:sceneview:' "$CLAUDE_MD"; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$CLAUDE_MD" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "MISSING")
    add_check "CLAUDE.md (code examples)" "$V"
fi

# Agent rules and prompts — check every Maven coordinate, including AR and
# repeated references after the first install snippet. Only Maven versions
# belong to this sweep; deprecated platform pins are handled separately.
AGENT_RULE_FILES=(
    .cursorrules
    .windsurfrules
    .github/copilot-instructions.md
    pro/gpt-store/gpt-instructions.md
    agents/OPENAI-PLUGIN.md
    agents/cursor/sceneview.mdc
    agents/AGENTS-snippet.md
    context7.json
)
AGENT_MAVEN_RE='(io\.github\.sceneview:[[:alnum:]_.-]+:)[0-9]+\.[0-9]+\.[0-9]+(-[[:alnum:].-]+)?(\+[[:alnum:].-]+)?'
for agentf in "${AGENT_RULE_FILES[@]}"; do
    F="$REPO_ROOT/$agentf"
    [ -f "$F" ] || continue
    while IFS= read -r COORDINATE; do
        add_check "$agentf (Maven ${COORDINATE%:*})" "${COORDINATE##*:}"
    done < <(grep -oE "$AGENT_MAVEN_RE" "$F" | sort -u || true)
done

# README.md
README="$REPO_ROOT/README.md"
if [ -f "$README" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$README" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "README.md (install)" "$V"
fi

# CHANGELOG.md (top entry version)
CHANGELOG="$REPO_ROOT/CHANGELOG.md"
if [ -f "$CHANGELOG" ]; then
    V=$(grep -m1 '^## ' "$CHANGELOG" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "MISSING")
    add_check "CHANGELOG.md (latest entry)" "$V" "false"
fi

# Module.md files — Dokka-rendered module landing pages.
# Pre-#1848 this check grepped the first version number in the file, which
# happens to be the Maven coordinate, but the match was UNANCHORED so a
# future version literal elsewhere in the prose would silently shadow the
# coordinate. ERROR-level (not WARN) + anchored to `io.github.sceneview:NAME:`
# so the check fails loudly if the install snippet drifts (issue #1848).
for modmd in sceneview/Module.md arsceneview/Module.md; do
    F="$REPO_ROOT/$modmd"
    if [ -f "$F" ]; then
        V=$(grep -m1 'io\.github\.sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$modmd" "$V"
        fi
    fi
done

# ─── 5. Docs site (MkDocs) ──────────────────────────────────────────────
echo -e "${CYAN}--- Docs Site ---${NC}"
# GitHub shows raw Markdown, so these two guides pin the release in both
# Gradle and **SceneView X.Y.Z** labels. Keep the 2.x/3.x "before" examples.
# migration.md uses the MkDocs token and has ONLY historical literal coordinates.
ANDROID_GUIDES="docs/docs/quickstart.md docs/docs/upgrading-from-2-3.md"
for docfile in $ANDROID_GUIDES; do
    F="$REPO_ROOT/$docfile"
    [ -f "$F" ] || continue
    for V in $(grep -oE '(io\.github\.sceneview:(ar)?sceneview:|\*\*SceneView )[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$F" \
        | grep -vE ':[23]\.' | sed -E 's/^.*[: ]//' | sort -u || true); do
        add_check "$docfile (Android release)" "$V"
    done
done
MAVEN_DOCS="docs/docs/index.md docs/docs/llms-full.txt docs/docs/cheatsheet.md docs/docs/platforms.md docs/docs/android-xr.md docs/prompts/cinematic-hero.md"
for docfile in $MAVEN_DOCS; do
    F="$REPO_ROOT/$docfile"
    if [ -f "$F" ]; then
        V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$docfile" "$V"
        fi
    fi
done

# docs/docs/llms.txt — build-generated, NOT committed. It is regenerated from
# root `llms.txt` at docs-build time and `.gitignore`d (issue #899 hardening),
# so it carries the same version as root `llms.txt` by construction and needs
# no check. The `[ -f ]` guard below skips it cleanly when it is absent (the
# committed state); if a local docs build has left a working copy, it is still
# checked WARN-only so a stale build artefact never fails the gate.
DOCS_LLMS="$REPO_ROOT/docs/docs/llms.txt"
if [ -f "$DOCS_LLMS" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$DOCS_LLMS" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/llms.txt (build artefact)" "$V" "false"
    fi
fi

# ─── 5b. docs/docs/llms.txt is build-generated (issue #899) ─────────────
# `docs/docs/llms.txt` used to be a committed byte-for-byte mirror of root
# `llms.txt` that this section diffed and `--fix`-copied. As of the CI-drift
# hardening it is NO LONGER COMMITTED: it is `.gitignore`d and regenerated
# from root `llms.txt` at docs-build time by `.github/workflows/docs.yml`
# (the "Mirror root llms.txt into docs" step, before `mkdocs build`). Being a
# fresh copy on every build it is fresh-by-construction and cannot drift, so
# there is nothing to diff or fix here — the same "no committed generated
# artefact" decision as #1928 (`mcp/src/generated/llms-txt.ts`).
#
# Nothing enforces that invariant today. `check-llms-drift.sh` and
# `quality-gate.sh`, which this comment used to credit, both went with the
# local harness in #3244 and no workflow replaced them. `.gitignore` is the
# whole mechanism: it stops a plain `git add docs/docs/llms.txt`, it does not
# stop `git add -f`, and no check would go red if a committed copy landed.

# ─── 5b-bis. MCP generated bundle (issue #1928) ───────────────────────────
# `mcp/src/generated/llms-txt.ts` used to be a committed artefact that this
# section regenerated from root `llms.txt`. As of issue #1928 it is no longer
# committed — it is generated at build time by `mcp/scripts/generate-llms-txt.js`
# (wired into the `prebuild` / `prepare` / `test` npm lifecycle scripts) and
# `.gitignore`d. Being fresh-by-construction on every build, publish and test
# run, it cannot drift from root `llms.txt`, so no check or `--fix` is needed.

# ─── 5c. Free-form docs version refs missed by the Maven-coordinate scans (#1693) ──
# The section-5 docfile loop only matches `io.github.sceneview:sceneview:X.Y.Z`
# lines. docs/docs/llms-full.txt carries the release version in a prose line the
# Maven scan never sees, so v4.10.0 shipped with it stale (#1693; it read 4.0.9).
# It is auto-fixed below in the fix-mode block. (docs/docs/index.md lost its
# "Latest Release" stat in #4943, so it has nothing left to check.)
DOCS_LLMS_FULL="$REPO_ROOT/docs/docs/llms-full.txt"
if [ -f "$DOCS_LLMS_FULL" ]; then
    V=$(grep -m1 -E '^\s*-\s*\*\*SceneView:\*\*' "$DOCS_LLMS_FULL" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/llms-full.txt (SceneView prose)" "$V"
    fi
fi
# docs/docs/faq.md — "SceneViewSwift (vX.Y.Z)" prose. No Maven coordinate and
# no SPM `from:` URL on the line, so every other scan misses it (#1693).
DOCS_FAQ="$REPO_ROOT/docs/docs/faq.md"
if [ -f "$DOCS_FAQ" ]; then
    V=$(grep -m1 -oE 'SceneViewSwift \(v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$DOCS_FAQ" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/faq.md (SceneViewSwift prose)" "$V" "true" "$EOL_VERSION"
    fi
fi
# Xcode's prose version rules must select Exact Version at the last release.
SPM_RULE_FILES=(docs/docs/quickstart-ios.md docs/docs/codelabs/codelab-3d-swiftui.md docs/docs/codelabs/codelab-ar-swiftui.md)
for codelab in "${SPM_RULE_FILES[@]}"; do
    F="$REPO_ROOT/$codelab"
    if [ -f "$F" ]; then
        RULE=$(grep -m1 -E '(version rule|Version:).*`[0-9]+\.[0-9]+\.[0-9]+' "$F" || true)
        V=$(printf '%s' "$RULE" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || true)
        if [ -n "$V" ]; then
            [[ "$RULE" == *'**Exact Version**'* ]] || V="range: $V"
            add_check "$codelab (SPM version rule)" "$V" "true" "$EOL_VERSION"
        fi
    fi
done

# README.md — the isolated Flutter usage-snippet comment
# (`// pubspec.yaml → flutter_sceneview: ^X.Y.Z`). This is NOT the same slot
# as `flutter/.../README.md`'s pub-install snippet checked above: that one is
# the line a Flutter user actually copies to run `flutter pub get`, and must
# lag to whatever is really live on pub.dev. This one is illustrative
# boilerplate atop a Dart usage example in the monorepo README, read
# alongside the Android/Compose Maven coordinates in the same file (and the
# `## Install` table below them) that already track VERSION_NAME. Nothing
# scanned it: the Maven-coordinate loop only matches
# `io\.github\.sceneview:sceneview:`, so this caret line drifted silently for
# 10 releases (^4.39.0 while the rest of the file said 4.49.0) before anyone
# noticed (#1693-style gap — see the free-form checks above). ERROR-level and
# auto-fixed like the rest of the README, unlike the Flutter README carve-out.
README_FLUTTER_SNIPPET="$REPO_ROOT/README.md"
if [ -f "$README_FLUTTER_SNIPPET" ]; then
    V=$(grep -m1 -oE '// pubspec\.yaml.*flutter_sceneview: \^[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$README_FLUTTER_SNIPPET" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "README.md (Flutter usage-snippet comment)" "${V:-NOT FOUND}" "true" "$EOL_VERSION"
fi

# Flutter's retained llms.txt install snippet follows the same last-release,
# report-only rule as the Flutter README above (no automatic registry bumps).
if [ -f "$LLMS" ]; then
    V=$(grep -m1 'flutter_sceneview:' "$LLMS" | grep -oE '\^?[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | sed 's/^\^//' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "llms.txt (Flutter last release snippet)" "$V" "false" "$EOL_VERSION"
    fi
fi

# ─── 6. Android demo app ────────────────────────────────────────────────
# The Play Store demo app's `versionName` MUST track VERSION_NAME — it is the
# user-visible release version on Google Play. Checked CRITICAL so it can
# never silently drift again (it lagged 4 releases behind at 4.9.0 because it
# was only WARN-level before — see the CLAUDE.md Version Location Map).
# `versionCode` is intentionally NOT checked: CI injects it via -PversionCode.
echo -e "${CYAN}--- Sample Apps ---${NC}"
DEMO_GRADLE="$REPO_ROOT/samples/android-demo/build.gradle"
if [ -f "$DEMO_GRADLE" ]; then
    V=$(grep "versionName" "$DEMO_GRADLE" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "samples/android-demo versionName" "$V"
fi

# ─── 7. MCP source/dist version ─────────────────────────────────────────
# The MCP's OWN npm version (PACKAGE_VERSION in mcp/src/generated/version.ts,
# mirrored from mcp/package.json) is on an INDEPENDENT track and is NOT
# checked here — forcing it to match VERSION_NAME once regressed it behind
# the published npm @next tag (issue #1705). Do NOT add PACKAGE_VERSION to
# add_check.
#
# BUT the SAME generated file also carries LATEST_SCENEVIEW_RELEASE — the SDK
# version the MCP advertises to AI agents in the install snippet it emits.
# That constant IS derived from gradle.properties:VERSION_NAME by
# mcp/scripts/generate-version.js and MUST track it. Unlike its gitignored
# siblings (llms-txt.ts / symbols.ts, regenerated fresh on every build),
# version.ts is COMMITTED, so nothing regenerated it on an SDK bump and
# v4.25.0 shipped it stale at 4.24.0 — telling agents to scaffold projects
# against a one-release-old pin. Check it CRITICAL so a future bump that
# forgets to regenerate is caught, and regenerate it in the --fix block.
echo -e "${CYAN}--- MCP (PACKAGE_VERSION independent; LATEST_SCENEVIEW_RELEASE tracks VERSION_NAME) ---${NC}"
MCP_VERSION_TS="$REPO_ROOT/mcp/src/generated/version.ts"
if [ -f "$MCP_VERSION_TS" ]; then
    V=$(grep -oE 'LATEST_SCENEVIEW_RELEASE = "[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"' "$MCP_VERSION_TS" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "mcp/src/generated/version.ts (LATEST_SCENEVIEW_RELEASE)" "$V"
fi

# ─── 7b. Claude Code & Codex plugins ─────────────────────────────────────
# Marketplace packages live in github.com/sceneview/claude-marketplace (separate
# repo); sync those there. The plugin manifests shipped in this repo track
# VERSION_NAME (gemini-extension.json stays on the independent MCP track).
CLAUDE_PLUGIN_JSON="$REPO_ROOT/.claude-plugin/plugin.json"
if [ -f "$CLAUDE_PLUGIN_JSON" ]; then
    V=$(python3 -c "import json; print(json.load(open('$CLAUDE_PLUGIN_JSON'))['version'])" 2>/dev/null || echo "MISSING")
    add_check ".claude-plugin/plugin.json" "$V"
fi
CODEX_PLUGIN_JSON="$REPO_ROOT/.codex-plugin/plugin.json"
if [ -f "$CODEX_PLUGIN_JSON" ]; then
    V=$(python3 -c "import json; print(json.load(open('$CODEX_PLUGIN_JSON'))['version'])" 2>/dev/null || echo "MISSING")
    add_check ".codex-plugin/plugin.json" "$V"
fi
CURSOR_PLUGIN_JSON="$REPO_ROOT/.cursor-plugin/plugin.json"
if [ -f "$CURSOR_PLUGIN_JSON" ]; then
    V=$(python3 -c "import json; print(json.load(open('$CURSOR_PLUGIN_JSON'))['version'])" 2>/dev/null || echo "MISSING")
    add_check ".cursor-plugin/plugin.json" "$V"
fi
AGY_PLUGIN_JSON="$REPO_ROOT/plugins/antigravity/sceneview/.antigravity-plugin/plugin.json"
if [ -f "$AGY_PLUGIN_JSON" ]; then
    V=$(python3 -c "import json; print(json.load(open('$AGY_PLUGIN_JSON'))['version'])" 2>/dev/null || echo "MISSING")
    add_check "plugins/antigravity/sceneview/.antigravity-plugin/plugin.json" "$V"
fi

# ─── 8. iOS demo ────────────────────────────────────────────────────────
IOS_ABOUT="$REPO_ROOT/SceneViewSwift/Examples/SceneViewDemo/SceneViewDemo/Views/AboutView.swift"
if [ -f "$IOS_ABOUT" ]; then
    V=$(grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$IOS_ABOUT" | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "SceneViewSwift/.../AboutView.swift" "$V" "false" "$EOL_VERSION"
    fi
fi

# samples/ios-demo Xcode project — MARKETING_VERSION drives CFBundleShortVersionString,
# i.e. the marketing version the iOS AND macOS App Store records carry (the single
# SceneViewDemo target ships to both — SUPPORTED_PLATFORMS includes macosx). It was a
# release blind spot: the pipeline only bumped CURRENT_PROJECT_VERSION (the build
# number), so every build since v4.9.0 reported marketing version 4.9.0 to the App
# Store (issue #2085). Keep this at the last App Store build, 4.69.10
# (DEPRECATION.md), independently of the Android demo version.
#
# The 3-component `[0-9]+\.[0-9]+\.[0-9]+` regex deliberately skips the test target's
# `MARKETING_VERSION = 1.0` (2 components) — test bundles are not shipped, so their
# placeholder 1.0 must NOT be flagged or rewritten. Every shipping (3-component)
# MARKETING_VERSION line is checked, not just the first, so a partial drift between
# the Debug and Release configs is still caught.
IOS_DEMO_PBXPROJ="$REPO_ROOT/samples/ios-demo/SceneViewDemo.xcodeproj/project.pbxproj"
if [ -f "$IOS_DEMO_PBXPROJ" ]; then
    while IFS= read -r V; do
        [ -n "$V" ] && add_check "samples/ios-demo MARKETING_VERSION" "$V" "false" "$IOS_DEMO_LAST_VERSION"
    done < <(grep -oE 'MARKETING_VERSION = [0-9]+\.[0-9]+\.[0-9]+' "$IOS_DEMO_PBXPROJ" \
        | awk '{print $NF}' | sort -u)
fi

# ─── 9. Website (static) ────────────────────────────────────────────────
echo -e "${CYAN}--- Website Static ---${NC}"
WEBSITE_INDEX="$REPO_ROOT/website-static/index.html"
if [ -f "$WEBSITE_INDEX" ]; then
    V=$(grep 'softwareVersion' "$WEBSITE_INDEX" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    add_check "website-static/index.html (softwareVersion)" "$V"
    # SoftwareSourceCode JSON-LD `"version"` and the hero eyebrow
    # `SceneView X.Y` — both sat at 4.76 through the 4.77 and 4.78 releases
    # because nothing checked them.
    V=$(grep -E '^  "version": "[0-9]+\.[0-9]+\.[0-9]+"' "$WEBSITE_INDEX" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "NOT FOUND")
    add_check "website-static/index.html (JSON-LD SoftwareSourceCode version)" "$V"
    V=$(grep -oE '<p class="eyebrow">SceneView [0-9]+\.[0-9]+\.[0-9]+ ' "$WEBSITE_INDEX" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "NOT FOUND")
    add_check "website-static/index.html (hero eyebrow SceneView X.Y.Z)" "$V"
fi

# Guard (#2562): a version string must NEVER appear inside SVG path data.
# The historical unescaped-dot regex sweep injected versions into arc
# commands (`a4 4 0` -> `a4.16.2 0`), and once corrupted, every later
# escaped literal replace faithfully re-bumped the corruption
# (4.16.2 -> 4.17.0 -> 4.18.0). Checking for the CURRENT version inside any
# `d="..."` attribute is deterministic (legit path data never contains it)
# and catches the whole class the moment it reappears.
SVG_CORRUPTED=$(grep -rlE "d=\"[^\"]*${SOURCE_VERSION//./\\.}" "$REPO_ROOT/website-static" --include="*.html" 2>/dev/null || true)
if [ -n "$SVG_CORRUPTED" ]; then
    add_check "website-static SVG path data (version inside d= in: $(echo "$SVG_CORRUPTED" | tr '\n' ' '))" "CORRUPTED"
else
    add_check "website-static SVG path data (no version inside d=)" "$SOURCE_VERSION"
fi

# Guard (#3234): same class as the SVG one above, on a different carrier — an
# analytics identifier. A GA4 stream id is purely numeric, so a dot inside one
# can only come from the blanket sweep. At v4.6.0 the then-unescaped `4.5.0`
# matched `43570` inside `Stream ID: 14357002837` and rewrote it to
# `14.6.002837`; from that point the comment held a literal version string, so
# 25 later releases faithfully re-bumped it up to `14.31.0`. Escaping the dots
# fixed the entry door and did nothing for the corruption already inside.
# The check pins the exact id ($GA4_STREAM_ID): any other value, dotted or
# not, is a corrupted carrier. Matching `Stream ID: <value>` with a trailing
# space/`-->` boundary means a bump that only appended digits fails too.
# #3443 moved the GA4 loader (and the `Stream ID:` comment that carries the id)
# out of every page into `website-static/assets/analytics.js`, so the carrier
# is a `.js` file now; the `.html` include alone found nothing and the gate
# blocked the 4.34.0 release on an empty read.
STREAM_ID_FOUND=$(grep -rhoE 'Stream ID: [0-9][0-9.]*' "$REPO_ROOT/website-static" --include="*.html" --include="*.js" 2>/dev/null | sed 's/^Stream ID: //' | sort -u || true)
if [ "$STREAM_ID_FOUND" = "$GA4_STREAM_ID" ]; then
    add_check "website-static GA4 stream id ($GA4_STREAM_ID, carrier intact)" "$SOURCE_VERSION"
else
    add_check "website-static GA4 stream id (expected $GA4_STREAM_ID, found: $(echo "$STREAM_ID_FOUND" | tr '\n' ' '))" "CORRUPTED"
fi

# Website surfaces that drifted in #2564 — now pinned so they can't rot again.
# iOS install-snippet comment on the homepage (`// Version: X.Y.Z`).
if [ -f "$WEBSITE_INDEX" ]; then
    V=$(grep -oE '// Version: [0-9]+\.[0-9]+\.[0-9]+' "$WEBSITE_INDEX" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "NOT FOUND")
    add_check "website-static/index.html (iOS snippet // Version:)" "$V" "true" "$EOL_VERSION"
fi
# web.html JSON-LD softwareVersion (SEO structured data).
WEBSITE_WEB="$REPO_ROOT/website-static/web.html"
if [ -f "$WEBSITE_WEB" ]; then
    V=$(grep 'softwareVersion' "$WEBSITE_WEB" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "NOT FOUND")
    add_check "website-static/web.html (softwareVersion)" "$V"
fi
# `js/sceneview.js?v=X.Y.Z` cache-busters — a stale ?v= keeps serving the
# previous script from the HTTP cache after a deploy.
STALE_BUSTERS=$(grep -rhoE 'sceneview\.js\?v=[0-9]+\.[0-9]+\.[0-9]+' "$REPO_ROOT/website-static" --include="*.html" 2>/dev/null | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | sort -u | grep -v "^${SOURCE_VERSION}$" || true)
if [ -n "$STALE_BUSTERS" ]; then
    add_check "website-static *.html (sceneview.js?v= cache-busters)" "$(echo "$STALE_BUSTERS" | head -1)"
else
    add_check "website-static *.html (sceneview.js?v= cache-busters)" "$SOURCE_VERSION"
fi

# ─── 9b. Auto-update artefacts (per-sample version polled at runtime) ────
# `website-static/version.json` is fetched by `samples/web-demo` on every
# `visibilitychange` to decide whether to surface the "Reload to update"
# snackbar — see plan `.claude/plans/bubbly-sauteeing-curry.md`. The
# `.version` field MUST match VERSION_NAME, otherwise users get spurious
# update prompts the moment the new build deploys but version.json hasn't
# caught up (or vice versa — they never see the prompt because the file
# claims they're already current).
VERSION_JSON="$REPO_ROOT/website-static/version.json"
if [ -f "$VERSION_JSON" ]; then
    V=$(python3 -c "import json; print(json.load(open('$VERSION_JSON'))['version'])" 2>/dev/null || echo "MISSING")
    add_check "website-static/version.json (.version)" "$V"
fi

# Web demo inline JS — `var BUILD_VERSION = 'X.Y.Z'` in index.html. The
# inline-JS path is the web demo's single runtime (the dead Kotlin/JS
# source set was removed in #1946) and it drives the auto-update snackbar,
# so it has to stay in sync with VERSION_NAME.
WEB_DEMO_INDEX="$REPO_ROOT/samples/web-demo/site/index.html"
if [ -f "$WEB_DEMO_INDEX" ]; then
    V=$(grep -E "var BUILD_VERSION = '" "$WEB_DEMO_INDEX" | grep -oE "'[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?'" | tr -d "'" | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "samples/web-demo index.html BUILD_VERSION" "$V"
    fi
fi

# React Native demo — both package.json and src/App.tsx's `VERSION` literal.
RN_DEMO_PKG="$REPO_ROOT/samples/react-native-demo/package.json"
if [ -f "$RN_DEMO_PKG" ]; then
    V=$(python3 -c "import json; print(json.load(open('$RN_DEMO_PKG'))['version'])" 2>/dev/null || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "samples/react-native-demo/package.json" "$V" "true" "$EOL_VERSION"
    fi
fi
RN_DEMO_APP="$REPO_ROOT/samples/react-native-demo/src/App.tsx"
if [ -f "$RN_DEMO_APP" ]; then
    V=$(grep -E "const VERSION = '" "$RN_DEMO_APP" | grep -oE "'[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?'" | tr -d "'" | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "samples/react-native-demo App.tsx VERSION" "$V" "true" "$EOL_VERSION"
    fi
fi

# ─── 10. Website (deployed — separate repo) ─────────────────────────────
WEBSITE_DIR="$REPO_ROOT/../sceneview.github.io"
if [ -d "$WEBSITE_DIR" ]; then
    WEBSITE_DEPLOYED="$WEBSITE_DIR/index.html"
    if [ -f "$WEBSITE_DEPLOYED" ]; then
        V=$(grep 'softwareVersion' "$WEBSITE_DEPLOYED" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            # Same shape as the consumed-SDK-dep rule (#1494), different carrier
            # (#3234): this is a *deployed artefact*, written by `docs.yml` after
            # the tag is pushed. During a release it is CORRECT for it to hold
            # the previous version — demanding SOURCE_VERSION turns every
            # pre-push gate of every release red on a file no human edits. It is
            # still not free to rot: anything older than the last tag means the
            # clone was never pulled, or the deploy is broken. Both are real.
            LAST_TAG_V=$(git -C "$REPO_ROOT" describe --tags --abbrev=0 --match 'v[0-9]*' 2>/dev/null | sed 's/^v//' || echo "")
            LOCATIONS+=("sceneview.dev/index.html (deployed after tag)")
            VERSIONS+=("$V")
            if [ "$V" = "$SOURCE_VERSION" ] || { [ -n "$LAST_TAG_V" ] && [ "$V" = "$LAST_TAG_V" ]; }; then
                STATUSES+=("OK")
            else
                STATUSES+=("MISMATCH")
                ERRORS=$((ERRORS + 1))
            fi
        fi
    fi
fi

# ─── 10b. SwiftPM install snippets — frozen at the last release ──────────
# DEPRECATION.md: 4.68.0 (November 2026) is the last release; no new releases.
# Keep the existing drift check and --fix coverage, but never use VERSION_NAME.
echo -e "${CYAN}--- SwiftPM Install Snippets ---${NC}"
SPM_FILES=(
    llms.txt
    README.md
    CLAUDE.md
    .cursorrules
    .windsurfrules
    Package.swift
    SceneViewSwift/README.md
    docs/docs/cheatsheet-ios.md
    docs/docs/index.md
    docs/docs/platforms.md
    docs/docs/samples-ios.md
    docs/docs/quickstart-ios.md
    docs/docs/3d-ar-library.md
    docs/docs/faq.md
    docs/docs/migration.md
    # iOS codelabs ship an SPM "version rule … from `X.Y.Z`" instruction in
    # prose-backtick form; #1693 found them 6 minors stale after v4.10.0.
    docs/docs/codelabs/codelab-3d-swiftui.md
    docs/docs/codelabs/codelab-ar-swiftui.md
    # NOTE: `docs/docs/llms.txt` is intentionally NOT listed — it is no longer
    # committed. It is regenerated from root `llms.txt` (already swept above)
    # at docs-build time and `.gitignore`d (issue #899 hardening), so its SPM
    # snippet is fresh by construction. `website-static/.well-known/llms.txt`
    # is likewise absent: it was a stale hand-kept copy of root `llms.txt` that
    # docs.yml has never deployed, and it was deleted rather than swept.
    .github/copilot-instructions.md
    gpt/system-prompt.md
    # MCP setup and sample templates retain the same exact Apple release.
    mcp/src/guides.ts
    mcp/src/platform-setup.ts
    mcp/src/samples.ts
    mcp/src/tools/handler.ts
    # AI-assistant prompt surfaces in .gitignore'd dirs — tracked files
    # that the release sweep kept missing (drift fixed by hand in #1217
    # and again in #1262). Listed explicitly so `--fix` keeps them in sync.
    pro/gpt-store/gpt-instructions.md
    # Agent skills under agents/* — installed into `~/.android/cli/skills/xr/`
    # by `bash .claude/scripts/install-sceneview-*-skill.sh`. The Android skill
    # SPM tag prose is checked explicitly in section 14; the iOS skill ships a
    # canonical `.package(... exact: "X.Y.Z")` snippet that fits cleanly into
    # this sweep (#1848).
    agents/sceneview-ios/SKILL.md
    agents/sceneview-ios/references/migration.md
)
SPM_CONTEXT_RE='sceneview/sceneview(-swift)?|SceneViewSwift SPM|sample\.spmDependency|Set version rule to'
SPM_PIN_RE='(from|exact):? "?([0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?|\$\{LATEST_SCENEVIEW_RELEASE\})"?|Exact Version [0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?'
for spm_file in "${SPM_FILES[@]}"; do
    F="$REPO_ROOT/$spm_file"
    [ -f "$F" ] || continue
    # Check the requirement as well as its version: `from:` admits newer
    # monorepo tags even when its lower bound is the last Apple release.
    while IFS= read -r RULE; do
        [ -n "$RULE" ] && add_check "$spm_file (SPM exact:)" "$RULE" "true" "exact: \"$EOL_VERSION\""
    done < <(grep -E "$SPM_CONTEXT_RE" "$F" 2>/dev/null \
        | grep -v '^- \.package(' \
        | grep -oE "$SPM_PIN_RE" \
        | sed -E 's/^Exact Version (.*)$/exact: "\1"/' \
        | sort -u || true)
done

# ─── 11. Bug report template ────────────────────────────────────────────
BUG_TEMPLATE="$REPO_ROOT/.github/ISSUE_TEMPLATE/bug_report.yml"
if [ -f "$BUG_TEMPLATE" ]; then
    V=$(grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$BUG_TEMPLATE" | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check ".github/ISSUE_TEMPLATE/bug_report.yml" "$V" "false"
    fi
fi

# ─── 12. Off-map version refs surfaced by the v4.4.0 audit (#1356) ──────
# These locations carried stale strings through several releases because
# they sat outside the Version Location Map and no check covered them.
# Each is wired in below so a future release catches the drift via --fix.
echo -e "${CYAN}--- Off-map Version Refs (#1356) ---${NC}"

# website-static/js/package.json — the npm `sceneview-web` manifest shipped
# alongside the CDN-hosted JS. Same package as sceneview-web/package.json,
# so it must track VERSION_NAME (not an independent track).
WEBSITE_JS_PKG="$REPO_ROOT/website-static/js/package.json"
if [ -f "$WEBSITE_JS_PKG" ]; then
    V=$(python3 -c "import json; print(json.load(open('$WEBSITE_JS_PKG'))['version'])" 2>/dev/null || echo "MISSING")
    add_check "website-static/js/package.json" "$V"
fi

# website-static/js/sceneview.js — the shipped script embeds its own version
# twice: the `@version` JSDoc header and the runtime `SceneView.version`
# literal. Both sat at 4.18.0 for twenty-odd releases while the manifest
# above tracked VERSION_NAME (#3192), so `SceneView.version` lied at runtime.
WEBSITE_SCENEVIEW_JS="$REPO_ROOT/website-static/js/sceneview.js"
if [ -f "$WEBSITE_SCENEVIEW_JS" ]; then
    V=$(grep -m1 -E '^ \* @version ' "$WEBSITE_SCENEVIEW_JS" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' || echo "NOT FOUND")
    add_check "website-static/js/sceneview.js (@version header)" "$V"
    V=$(grep -m1 -E "^    version: '[0-9]" "$WEBSITE_SCENEVIEW_JS" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' || echo "NOT FOUND")
    add_check "website-static/js/sceneview.js (SceneView.version)" "$V"
fi

# docs/docs/ai-context.md — the AI quick-context block users paste into
# assistants. Pins `io.github.sceneview:sceneview:X.Y.Z`. Stale here means
# AI assistants actively generate code against the wrong artifact version.
AI_CONTEXT="$REPO_ROOT/docs/docs/ai-context.md"
if [ -f "$AI_CONTEXT" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$AI_CONTEXT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/ai-context.md" "$V"
    fi
fi

# docs/docs/android-xr-emulator.md — Gradle install snippet.
XR_EMULATOR="$REPO_ROOT/docs/docs/android-xr-emulator.md"
if [ -f "$XR_EMULATOR" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$XR_EMULATOR" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/android-xr-emulator.md" "$V"
    fi
fi

# Extra docs-site pages carrying Maven artifact refs that section 5 misses.
for docfile in docs/docs/nodes.md docs/docs/comparison.md docs/docs/quickstart-tv.md \
               docs/docs/codelabs/codelab-3d-compose.md docs/docs/codelabs/codelab-ar-compose.md \
               docs/docs/3d-ar-library.md docs/docs/sceneform-replacement.md; do
    F="$REPO_ROOT/$docfile"
    if [ -f "$F" ]; then
        V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$docfile" "$V"
        fi
    fi
done

# The Compose Multiplatform page carries only the sceneview-compose coordinate.
CMP_DOC="$REPO_ROOT/docs/docs/compose-multiplatform.md"
if [ -f "$CMP_DOC" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview-compose:' "$CMP_DOC" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/compose-multiplatform.md" "$V"
    fi
fi

# Website static pages carrying Maven artifact refs (index.html, web.html,
# geometry-demo.html).
for webfile in website-static/index.html website-static/web.html \
               website-static/geometry-demo.html; do
    F="$REPO_ROOT/$webfile"
    if [ -f "$F" ]; then
        V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$webfile (artifact refs)" "$V"
        fi
    fi
done

# README.md badge URLs — Flutter & React Native shields.io badges encode
# the version in the badge text (`badge/Flutter-vX.Y.Z-...`).
if [ -f "$README" ]; then
    V=$(grep -oE 'badge/(Flutter|React%20Native)-v[0-9]+\.[0-9]+\.[0-9]+' "$README" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "README.md (Flutter/RN badges)" "$V"
    fi
fi

# Web CDN refs — `cdn.jsdelivr.net/gh/sceneview/sceneview@vX.Y.Z` and
# `cdn.jsdelivr.net/npm/sceneview-web@X.Y.Z` pinned in README + docs.
for cdnfile in README.md docs/docs/index.md docs/docs/3d-ar-library.md website-static/index.html website-static/web.html; do
    F="$REPO_ROOT/$cdnfile"
    if [ -f "$F" ]; then
        V=$(grep -oE 'sceneview(-web)?@v?[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$F" | sed -E 's/^.*@v?//' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$cdnfile (CDN @version)" "$V"
        fi
    fi
done

# SceneViewJS.kt — `SCENEVIEW_VERSION` constant stamped into the Kotlin/JS
# bundle. This is a public `@JsExport`-reachable code constant; web consumers
# querying the library version get whatever this literal says, so silent drift
# is a real defect (it lagged 2 majors before #1357). Hard MISMATCH check —
# never demote back to WARN-only.
SCENEVIEWJS_KT=$(find "$REPO_ROOT/sceneview-web" -name 'SceneViewJS.kt' 2>/dev/null | head -1 || true)
if [ -n "$SCENEVIEWJS_KT" ] && [ -f "$SCENEVIEWJS_KT" ]; then
    V=$(grep -E 'SCENEVIEW_VERSION' "$SCENEVIEWJS_KT" | grep -oE '"[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"' | tr -d '"' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "sceneview-web SceneViewJS.kt SCENEVIEW_VERSION" "$V"
    fi
fi

# SceneViewVersionTest.kt — the jsTest regression pin for the constant above.
# `versionIsCurrent()` asserts `assertEquals("X.Y.Z", SCENEVIEW_VERSION)` with
# a HARDCODED literal. Before the CI-drift hardening NEITHER `SceneViewJS.kt`
# nor this test had an auto-`--fix` handler — they were check-only — so after
# a release bump the SDK shipped a stale `SCENEVIEW_VERSION` and the
# `:sceneview-web:jsTest` job went red on an otherwise-clean release PR. The
# `--fix` block below now rewrites BOTH the constant and this pin in lockstep
# with VERSION_NAME, closing the drift trap.
SCENEVIEWJS_VERSION_TEST=$(find "$REPO_ROOT/sceneview-web" -name 'SceneViewVersionTest.kt' 2>/dev/null | head -1 || true)
if [ -n "$SCENEVIEWJS_VERSION_TEST" ] && [ -f "$SCENEVIEWJS_VERSION_TEST" ]; then
    V=$(grep -E 'assertEquals\("[0-9]+\.[0-9]+\.[0-9]+' "$SCENEVIEWJS_VERSION_TEST" | grep -oE '"[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"' | tr -d '"' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "sceneview-web SceneViewVersionTest.kt pin" "$V"
    fi
fi

# Kotlin toolchain version — gradle/libs.versions.toml `kotlin = "X.Y.Z"` is
# the source of truth; llms.txt + llms-full.txt quote it in prose and drift —
# and so did their website-static siblings, which sat outside this list and
# rotted to 2.3.20 while the covered pair was fixed to 2.4.10 (#2886 follow-up).
# Both website-static siblings are GONE now. `website-static/llms-full.txt` was
# a hand-maintained duplicate of `docs/docs/llms-full.txt` whose
# SceneView/Filament/ARCore prose no scan here covered, so it rotted five
# minors behind AND shadowed the canonical file on the deployed site;
# `website-static/.well-known/llms.txt` was the same story one directory down,
# a stale copy of root `llms.txt` that docs.yml has dropped from the deploy
# since #1998 — nothing ever served it, so it was deleted rather than kept in
# sync. `/llms.txt` and `/llms-full.txt` are both copied in by docs.yml, whose
# `rm -f` lines keep a committed copy from shadowing them again.
# Reported under a separate "Kotlin" banner since it's not VERSION_NAME.
# `docs/docs/llms.txt` is omitted — it is build-generated from root `llms.txt`
# (swept here) and `.gitignore`d (issue #899 hardening).
KOTLIN_TOML=$(grep -m1 '^kotlin = ' "$REPO_ROOT/gradle/libs.versions.toml" 2>/dev/null | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' || true)
KOTLIN_PROSE_FILES="llms.txt docs/docs/llms-full.txt"
if [ -n "$KOTLIN_TOML" ]; then
    for kfile in $KOTLIN_PROSE_FILES; do
        F="$REPO_ROOT/$kfile"
        [ -f "$F" ] || continue
        V=$(grep -oE 'Kotlin:\*\* [0-9]+\.[0-9]+\.[0-9]+' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "")
        if [ -n "$V" ]; then
            LOCATIONS+=("$kfile (Kotlin version)")
            VERSIONS+=("$V")
            if [ "$V" = "$KOTLIN_TOML" ]; then
                STATUSES+=("OK")
            else
                STATUSES+=("MISMATCH")
                ERRORS=$((ERRORS + 1))
            fi
        fi
    done
fi

# ─── 13. Extra off-map refs surfaced by the v4.11.0 audit (#1755) ─────────
# More files that sat outside every previous scan and shipped stale through
# v4.11.0. Wired in here so a future release catches them via --fix.
echo -e "${CYAN}--- Off-map Version Refs (#1755 audit) ---${NC}"

# samples/web-demo/package.json — Playwright device-QA suite package.json.
# Distinct from the demo's own `site/index.html` BUILD_VERSION; this is the
# Node test harness manifest and must track VERSION_NAME so the QA suite
# advertises the same version as the demo it tests.
WEB_DEMO_TESTS_PKG="$REPO_ROOT/samples/web-demo/package.json"
if [ -f "$WEB_DEMO_TESTS_PKG" ]; then
    V=$(python3 -c "import json; print(json.load(open('$WEB_DEMO_TESTS_PKG'))['version'])" 2>/dev/null || echo "MISSING")
    add_check "samples/web-demo/package.json" "$V"
fi

# npm stores the package's own version twice in each web test lockfile.
WEB_TEST_LOCKS=(samples/web-demo/package-lock.json sceneview-web/package-lock.json)
for lock in "${WEB_TEST_LOCKS[@]}"; do
    [ -f "$REPO_ROOT/$lock" ] || continue
    while IFS= read -r V; do
        [ -n "$V" ] && add_check "$lock" "$V"
    done < <(python3 -c "
import json
d = json.load(open('$REPO_ROOT/$lock'))
vs = [d['version']] if 'version' in d else []
pkg = d.get('packages', {}).get('', {})
if isinstance(pkg, dict) and 'version' in pkg: vs.append(pkg['version'])
print('\n'.join(sorted(set(vs))))
" 2>/dev/null)
done

# ROADMAP.md — "## Current: vX.Y.Z stable" header + the "GitHub Release"
# table row both encode the latest release version. Was 5 minors stale at
# the v4.11.0 audit despite the doc itself instructing "must be refreshed
# at every release".
ROADMAP_MD="$REPO_ROOT/ROADMAP.md"
if [ -f "$ROADMAP_MD" ]; then
    V=$(grep -m1 -oE '^## Current: v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)? ' "$ROADMAP_MD" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "ROADMAP.md (Current version)" "$V"
    fi
    V=$(grep -m1 -oE 'GitHub Release \| \*\*v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)? stable\*\*' "$ROADMAP_MD" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "ROADMAP.md (GitHub Release row)" "$V"
    fi
fi

# sceneview-web/README.md — the "sceneview.js vX.Y.Z" header + CDN URL
# `sceneview-web@X.Y.Z/sceneview.js`. The Section-12 CDN scan covers
# README.md and docs/docs/index.md but not this package-local README, which
# sat at 3.6.0 for ~6 minor releases until the v4.11.0 audit caught it.
SCENEVIEW_WEB_README="$REPO_ROOT/sceneview-web/README.md"
if [ -f "$SCENEVIEW_WEB_README" ]; then
    V=$(grep -m1 -oE 'sceneview\.js v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$SCENEVIEW_WEB_README" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "sceneview-web/README.md (sceneview.js header)" "$V"
    fi
    V=$(grep -m1 -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$SCENEVIEW_WEB_README" \
        | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "sceneview-web/README.md (CDN @version)" "$V"
    fi
fi

# ─── 14. Derived doc surfaces missed by every previous scan (#1848) ────────
# Tier-2 Wave 4 DOCS review surfaced five doc surfaces sitting outside every
# previous scan and stale on `main` for multiple minors:
#   * docs/docs/manifest.json — PWA manifest `related_applications[].id`
#     Maven coordinate, was 4.4.0.
#   * docs/docs/structured-data.json — JSON-LD softwareVersion + releaseNotes
#     URL + two Maven coordinate prose mentions, was 3.6.2 / 4.4.0.
#   * agents/sceneview/SKILL.md + references/cheatsheet.md + references/migration.md
#     — Android skill artifact coordinates and SPM/npm refs, were 4.3.1.
#   * agents/sceneview-ios/SKILL.md + references/migration.md — SPM `from:`
#     and SPM-tag prose ref, were 4.3.5.
#   * agents/sceneview-web/SKILL.md + references/cheatsheet.md + references/recipes.md
#     — npm prose + jsdelivr CDN @version pin, were 4.3.5.
# AI agents / MCP / skill consumers reading these get broken install snippets
# pointing at a non-current Maven coordinate. ERROR-level checks below; future
# drift fails the gate, --fix sweep rewrites them.
echo -e "${CYAN}--- Derived Doc Surfaces (#1848) ---${NC}"

# docs/docs/manifest.json — PWA manifest's `related_applications[].id`.
DOCS_MANIFEST="$REPO_ROOT/docs/docs/manifest.json"
if [ -f "$DOCS_MANIFEST" ]; then
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$DOCS_MANIFEST" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/manifest.json (related_applications id)" "$V"
    fi
fi

# docs/docs/structured-data.json — JSON-LD softwareVersion + releaseNotes URL
# + Maven coordinate prose. Multiple distinct version slots that all must
# track VERSION_NAME.
DOCS_STRUCTURED="$REPO_ROOT/docs/docs/structured-data.json"
if [ -f "$DOCS_STRUCTURED" ]; then
    V=$(grep -m1 '"softwareVersion"' "$DOCS_STRUCTURED" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/structured-data.json (softwareVersion)" "$V"
    fi
    V=$(grep -m1 '"releaseNotes"' "$DOCS_STRUCTURED" | grep -oE 'tag/v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/structured-data.json (releaseNotes tag)" "$V"
    fi
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$DOCS_STRUCTURED" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "docs/docs/structured-data.json (Maven coordinate)" "$V"
    fi
fi

# agents/sceneview/* — Android skill: Maven artifact coordinates, SPM tag
# prose, npm sceneview-web prose, and @sceneview-sdk/react-native prose.
# Maven/web refs track VERSION_NAME; retired-package refs track EOL_VERSION.
for agentf in agents/sceneview/SKILL.md agents/sceneview/references/cheatsheet.md agents/sceneview/references/migration.md; do
    F="$REPO_ROOT/$agentf"
    if [ -f "$F" ]; then
        V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$agentf (Maven coordinate)" "$V"
        fi
    fi
done

# agents/sceneview/SKILL.md — additional npm + SPM tag prose lines that the
# Maven-coordinate scan doesn't reach.
AGENT_ANDROID_SKILL="$REPO_ROOT/agents/sceneview/SKILL.md"
if [ -f "$AGENT_ANDROID_SKILL" ]; then
    V=$(grep -m1 'sceneview-web@' "$AGENT_ANDROID_SKILL" | grep -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "agents/sceneview/SKILL.md (sceneview-web@)" "$V"
    fi
    V=$(grep -m1 '@sceneview-sdk/react-native@' "$AGENT_ANDROID_SKILL" | grep -oE '@sceneview-sdk/react-native@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "agents/sceneview/SKILL.md (@sceneview-sdk/react-native@)" "$V" "true" "$EOL_VERSION"
    fi
    V=$(grep -m1 -E 'tag `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_ANDROID_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "agents/sceneview/SKILL.md (SPM tag prose)" "$V" "true" "$EOL_VERSION"
    fi
fi

# agents/sceneview-ios/* — Apple skill: SPM `from:` is already covered by the
# section-10b SPM_FILES check against EOL_VERSION. The prose version tag is
# checked against that same last release, independently of Android VERSION_NAME.
AGENT_IOS_SKILL="$REPO_ROOT/agents/sceneview-ios/SKILL.md"
if [ -f "$AGENT_IOS_SKILL" ]; then
    V=$(grep -m1 -E 'version tag \(currently `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_IOS_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "agents/sceneview-ios/SKILL.md (SPM tag prose)" "$V" "true" "$EOL_VERSION"
    fi
fi

# agents/sceneview-web/* — Web skill: jsdelivr CDN @version pin + "currently
# `X.Y.Z`" prose line.
for webskill in agents/sceneview-web/SKILL.md agents/sceneview-web/references/cheatsheet.md agents/sceneview-web/references/recipes.md agents/sceneview-web/references/splats-and-picking.md samples/recipes/multi-model.md; do
    F="$REPO_ROOT/$webskill"
    if [ -f "$F" ]; then
        V=$(grep -m1 'sceneview-web@' "$F" | grep -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
        if [ "$V" != "NOT FOUND" ]; then
            add_check "$webskill (CDN @version)" "$V"
        fi
    fi
done
AGENT_WEB_SKILL="$REPO_ROOT/agents/sceneview-web/SKILL.md"
if [ -f "$AGENT_WEB_SKILL" ]; then
    V=$(grep -m1 -E 'sceneview-web. \(currently `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_WEB_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "agents/sceneview-web/SKILL.md (npm prose)" "$V"
    fi
fi

# gpt/system-prompt.md — hand-maintained current-version prose and Maven
# coordinates used by the custom GPT.
GPT_SYSTEM_PROMPT="$REPO_ROOT/gpt/system-prompt.md"
if [ -f "$GPT_SYSTEM_PROMPT" ]; then
    V=$(grep -m1 'Current version: \*\*' "$GPT_SYSTEM_PROMPT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "gpt/system-prompt.md (Current version)" "$V"
    fi
    V=$(grep -m1 'io\.github\.sceneview:sceneview:' "$GPT_SYSTEM_PROMPT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "NOT FOUND")
    if [ "$V" != "NOT FOUND" ]; then
        add_check "gpt/system-prompt.md (Maven coordinate)" "$V"
    fi
fi

# ─── Report ────────────────────────────────────────────────────────────────
echo ""
echo -e "${CYAN}=== Version Alignment Report ===${NC}"
echo ""
printf "  %-55s %-12s %-10s\n" "Location" "Version" "Status"
printf "  %-55s %-12s %-10s\n" "--------" "-------" "------"

for i in "${!LOCATIONS[@]}"; do
    LOC="${LOCATIONS[$i]}"
    V="${VERSIONS[$i]}"
    S="${STATUSES[$i]}"

    case "$S" in
        OK)       printf "  %-55s %-12s ${GREEN}%-10s${NC}\n" "$LOC" "$V" "OK" ;;
        MISMATCH) printf "  %-55s %-12s ${RED}%-10s${NC}\n" "$LOC" "$V" "MISMATCH" ;;
        WARN)     printf "  %-55s %-12s ${YELLOW}%-10s${NC}\n" "$LOC" "$V" "WARN" ;;
        SKIP)     printf "  %-55s %-12s ${YELLOW}%-10s${NC}\n" "$LOC" "$V" "SKIP" ;;
    esac
done

echo ""

# ─── Fix mode ──────────────────────────────────────────────────────────
if [ "$FIX_MODE" = "--fix" ] && [ "$ERRORS" -gt 0 ]; then
    # Carrier-invariant guard (#3234): snapshot every website-static page the
    # fix block touches; after all fixes, only version strings may differ.
    declare -a GUARDED_FILES=() GUARDED_BAKS=()
    for GF in "$WEBSITE_INDEX" "$WEBSITE_WEB"; do
        [ -f "$GF" ] || continue
        GUARDED_FILES+=("$GF")
        GUARDED_BAKS+=("$(_snapshot_carriers "$GF")")
    done

    echo -e "${YELLOW}Applying fixes...${NC}"

    # Fix every agent-rule Maven coordinate in one pass, so mixed versions
    # and prerelease suffixes cannot be partially replaced by an older pin.
    for agentf in "${AGENT_RULE_FILES[@]}"; do
        F="$REPO_ROOT/$agentf"
        [ -f "$F" ] || continue
        if grep -oE "$AGENT_MAVEN_RE" "$F" | cut -d: -f3 | grep -Fxv "$SOURCE_VERSION" >/dev/null; then
            _sed_inplace -E "s/$AGENT_MAVEN_RE/\\1$SOURCE_VERSION/g" "$F"
            echo -e "  Fixed: $agentf (Maven coordinates -> $SOURCE_VERSION)"
        fi
    done

    # Fix module gradle.properties
    for module in sceneview arsceneview sceneview-core sceneview-compose; do
        PROPS="$REPO_ROOT/$module/gradle.properties"
        if [ -f "$PROPS" ]; then
            CURRENT=$(grep '^VERSION_NAME=' "$PROPS" | cut -d= -f2)
            if [ "$CURRENT" != "$SOURCE_VERSION" ]; then
                _sed_inplace "s/^VERSION_NAME=.*/VERSION_NAME=$SOURCE_VERSION/" "$PROPS"
                echo -e "  Fixed: $module/gradle.properties ($CURRENT -> $SOURCE_VERSION)"
            fi
        fi
    done

    if [ -f "$FLOOR_PROPS" ]; then
        _sed_inplace "s/^sv=.*/sv=$SOURCE_VERSION/" "$FLOOR_PROPS"
    fi

    # Fix npm package.json files (skip mcp — it has its own version cycle)
    for pkg in sceneview-web react-native/react-native-sceneview; do
        EXPECTED="$SOURCE_VERSION"
        [ "$pkg" != "react-native/react-native-sceneview" ] || EXPECTED="$EOL_VERSION"
        PKG_JSON="$REPO_ROOT/$pkg/package.json"
        if [ -f "$PKG_JSON" ]; then
            CURRENT=$(python3 -c "import json; print(json.load(open('$PKG_JSON'))['version'])" 2>/dev/null)
            if [ "$CURRENT" != "$EXPECTED" ]; then
                python3 -c "
import json
with open('$PKG_JSON', 'r') as f:
    data = json.load(f)
data['version'] = '$EXPECTED'
with open('$PKG_JSON', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
                echo -e "  Fixed: $pkg/package.json ($CURRENT -> $EXPECTED)"
            fi
        fi
    done

    # Fix the Claude Code, Codex/ChatGPT, Cursor and Antigravity plugin manifests (track VERSION_NAME).
    for PLUGIN_JSON_REL in .claude-plugin/plugin.json .codex-plugin/plugin.json .cursor-plugin/plugin.json plugins/antigravity/sceneview/.antigravity-plugin/plugin.json; do
        PLUGIN_JSON="$REPO_ROOT/$PLUGIN_JSON_REL"
        if [ -f "$PLUGIN_JSON" ]; then
            CURRENT=$(python3 -c "import json; print(json.load(open('$PLUGIN_JSON'))['version'])" 2>/dev/null)
            if [ "$CURRENT" != "$SOURCE_VERSION" ]; then
                python3 -c "
import json
with open('$PLUGIN_JSON', 'r') as f:
    data = json.load(f)
data['version'] = '$SOURCE_VERSION'
with open('$PLUGIN_JSON', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
                echo -e "  Fixed: $PLUGIN_JSON_REL ($CURRENT -> $SOURCE_VERSION)"
            fi
        fi
    done

    # Fix react-native/react-native-sceneview/package-lock.json — keep the RN
    # library lockfile's two version slots in lockstep with its package.json.
    # Byte-for-byte-npm round-trip (verified), same pattern as the web-demo lock
    # fix; only the version strings change, every other field round-trips.
    if [ -f "$RN_LIB_LOCK" ]; then
        CHANGED=$(python3 -c "
import json
p = '$RN_LIB_LOCK'
src = '$EOL_VERSION'
with open(p) as f:
    data = json.load(f)
old = ''
changed = False
if data.get('version') != src:
    old = data.get('version', ''); data['version'] = src; changed = True
pkg = data.get('packages', {}).get('')
if isinstance(pkg, dict) and pkg.get('version') != src:
    if not old: old = pkg.get('version', '')
    pkg['version'] = src; changed = True
if changed:
    with open(p, 'w') as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(old)
" 2>/dev/null || echo "")
        [ -n "$CHANGED" ] && echo -e "  Fixed: react-native/.../package-lock.json ($CHANGED -> $EOL_VERSION)"
    fi

    # Fix react-native/.../README.md — SwiftPM setup prose. Anchored on the
    # `- Version: \`X.Y.Z\`` list-item so the `v4.3.0` feature-note versions
    # elsewhere in the file are never touched.
    if [ -f "$RN_LIB_README" ]; then
        CURRENT=$(grep -m1 -oE '^- Version: `[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?`' "$RN_LIB_README" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/^- Version: \`$CURRENT\`/- Version: \`$EOL_VERSION\`/" "$RN_LIB_README"
            echo -e "  Fixed: react-native/.../README.md (SwiftPM version $CURRENT -> $EOL_VERSION)"
        fi
    fi

    # NOTE: there is deliberately NO `--fix` handler for the Flutter README's
    # `flutter_sceneview: ^X.Y.Z` snippet. It is a caret range against a
    # version that must already be live on pub.dev; syncing it to the
    # in-flight VERSION_NAME breaks `flutter pub get`. See its check above.

    # Fix Flutter pubspec.yaml
    PUBSPEC="$REPO_ROOT/flutter/sceneview_flutter/pubspec.yaml"
    if [ -f "$PUBSPEC" ]; then
        CURRENT=$(grep '^version:' "$PUBSPEC" | awk '{print $2}')
        if [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/^version: .*/version: $EOL_VERSION/" "$PUBSPEC"
            echo -e "  Fixed: flutter/sceneview_flutter/pubspec.yaml ($CURRENT -> $EOL_VERSION)"
        fi
    fi

    # Fix Flutter Android build.gradle
    if [ -f "$FLUTTER_ANDROID_GRADLE" ]; then
        CURRENT=$(grep "^version " "$FLUTTER_ANDROID_GRADLE" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/^version '$CURRENT'/version '$EOL_VERSION'/" "$FLUTTER_ANDROID_GRADLE"
            echo -e "  Fixed: flutter/.../android/build.gradle ($CURRENT -> $EOL_VERSION)"
        fi
    fi

    # Fix Flutter iOS podspec
    if [ -f "$PODSPEC" ]; then
        CURRENT=$(grep "s\.version" "$PODSPEC" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/s\.version *= *'$CURRENT'/s.version          = '$EOL_VERSION'/" "$PODSPEC"
            echo -e "  Fixed: flutter/.../ios/flutter_sceneview.podspec ($CURRENT -> $EOL_VERSION)"
        fi
        CURRENT=$(grep "s\.dependency 'SceneViewSwift'" "$PODSPEC" | grep -oE '[0-9]+\.[0-9]+' | head -1 || echo "")
        # Same pre-release trap as the check above: `${EOL_VERSION%.*}` on
        # `4.27.0-rc.1` yields `4.27.0-rc`, which this would then WRITE into the
        # podspec as the floor. Strip the pre-release suffix first.
        WANT="${EOL_VERSION%%-*}"; WANT="${WANT%.*}"
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$WANT" ]; then
            _sed_inplace "s/s\.dependency 'SceneViewSwift', '~> $CURRENT'/s.dependency 'SceneViewSwift', '~> $WANT'/" "$PODSPEC"
            echo -e "  Fixed: flutter/.../ios/... SceneViewSwift floor (~> $CURRENT -> ~> $WANT)"
        fi
    fi

    # Fix the React Native module podspec's SceneViewSwift floor.
    #
    # Paired with the check above in the same change, which is the invariant
    # this file states a few handlers down: a blocking `add_check` with no
    # `--fix` twin dead-ends the next one-click release, because the operator
    # gets a MISMATCH that `--fix` cannot clear. The RN line is DOUBLE-quoted
    # and lives at a different path, so the Flutter handler above does not
    # reach it. Same pre-release strip, same reason.
    if [ -f "$PODSPEC_RN" ]; then
        CURRENT=$(grep 's\.dependency "SceneViewSwift"' "$PODSPEC_RN" | grep -oE '[0-9]+\.[0-9]+' | head -1 || echo "")
        WANT="${EOL_VERSION%%-*}"; WANT="${WANT%.*}"
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$WANT" ]; then
            _sed_inplace "s/s\.dependency \"SceneViewSwift\", \"~> $CURRENT\"/s.dependency \"SceneViewSwift\", \"~> $WANT\"/" "$PODSPEC_RN"
            echo -e "  Fixed: react-native/.../react-native-sceneview.podspec SceneViewSwift floor (~> $CURRENT -> ~> $WANT)"
        fi
    fi

    # Fix the root SceneViewSwift podspec.
    #
    # This handler is not optional garnish: the matching check above is
    # `critical`, and `release-fast.yml` runs `--fix` then asserts
    # "Errors (MISMATCH): 0" on the verify pass. A critical check whose version
    # `--fix` cannot move turns the next bump into a dead one-click release —
    # the check would report the mismatch it was asked to fix. Registering a
    # gate and teaching `--fix` to satisfy it are one change, never two.
    if [ -f "$PODSPEC_SWIFT" ]; then
        # `|| echo ""` is mandatory, not defensive style: under `set -euo
        # pipefail` (line 13) an inner grep that matches nothing kills the whole
        # --fix sweep before the `[ -n "$CURRENT" ]` guard below can absorb it,
        # silently skipping every later autofix.
        CURRENT=$(grep "s\.version" "$PODSPEC_SWIFT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/s\.version *= *'$CURRENT'/s.version          = '$EOL_VERSION'/" "$PODSPEC_SWIFT"
            echo -e "  Fixed: SceneViewSwift.podspec ($CURRENT -> $EOL_VERSION)"
        fi
    fi

    # Fix Android demo app versionName (Play Store user-visible version).
    if [ -f "$DEMO_GRADLE" ]; then
        CURRENT=$(grep "versionName" "$DEMO_GRADLE" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1)
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/versionName \"$CURRENT\"/versionName \"$SOURCE_VERSION\"/" "$DEMO_GRADLE"
            echo -e "  Fixed: samples/android-demo/build.gradle versionName ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Fix samples/ios-demo MARKETING_VERSION (iOS + macOS App Store marketing
    # version — issue #2085). Rewrites every shipping (3-component) occurrence,
    # so both the Debug and Release configs of the SceneViewDemo target are
    # swept; the test target's 2-component `MARKETING_VERSION = 1.0` placeholder
    # is left untouched because the regex anchors on three components.
    if [ -f "$IOS_DEMO_PBXPROJ" ]; then
        for CURRENT in $(grep -oE 'MARKETING_VERSION = [0-9]+\.[0-9]+\.[0-9]+' "$IOS_DEMO_PBXPROJ" \
            | awk '{print $NF}' | sort -u); do
            if [ "$CURRENT" != "$IOS_DEMO_LAST_VERSION" ]; then
                _sed_inplace "s/MARKETING_VERSION = $CURRENT;/MARKETING_VERSION = $IOS_DEMO_LAST_VERSION;/g" "$IOS_DEMO_PBXPROJ"
                echo -e "  Fixed: samples/ios-demo MARKETING_VERSION ($CURRENT -> $IOS_DEMO_LAST_VERSION)"
            fi
        done
    fi

    # Fix docs files (replace old version pattern in Maven artifact refs).
    # The trailing `|| true` is load-bearing under `set -euo pipefail`: when
    # the LAST loop iteration's `[ ... ]` test fails (status != MISMATCH), the
    # `&&` short-circuits to non-zero, propagates through the subshell, and
    # would otherwise abort the entire fix block (caught by 5-agent review of
    # PR #1040 — the SPM `--fix` deliverable for #990 silently no-op'd).
    OLD_VERSIONS=$( (for i in "${!LOCATIONS[@]}"; do
        [ "${STATUSES[$i]}" = "MISMATCH" ] && echo "${VERSIONS[$i]}"
    done) | sort -u || true)

    for OLD_V in $OLD_VERSIONS; do
        [ "$OLD_V" = "$SOURCE_VERSION" ] && continue
        # Escape OLD_V's dots before using it as a regex (defense-in-depth):
        # an unescaped `4.3.0` is the BRE `4`+any+`3`+any+`0`, which can
        # wildcard-match unintended substrings. The replacement side stays
        # $SOURCE_VERSION (a plain semver, never used as a pattern).
        OLD_V_RE="${OLD_V//./\\.}"
        for docfile in $ANDROID_GUIDES; do
            F="$REPO_ROOT/$docfile"
            if [ -f "$F" ] && grep -Fq "**SceneView $OLD_V**" "$F"; then
                _sed_inplace "s/\*\*SceneView $OLD_V_RE\*\*/**SceneView $SOURCE_VERSION**/g" "$F"
                echo -e "  Fixed: $docfile (release label $OLD_V -> $SOURCE_VERSION)"
            fi
        done
        # Fix docs that contain Maven artifact version refs
        for docfile in llms.txt README.md CLAUDE.md $MAVEN_DOCS $ANDROID_GUIDES; do
            case "$docfile:$OLD_V" in docs/docs/upgrading-from-2-3.md:[23].*) continue ;; esac
            F="$REPO_ROOT/$docfile"
            if [ -f "$F" ] && grep -q "io\.github\.sceneview:.*$OLD_V_RE" "$F" 2>/dev/null; then
                _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$OLD_V_RE/io.github.sceneview:\1:$SOURCE_VERSION/g" "$F"
                echo -e "  Fixed: $docfile (artifact refs $OLD_V -> $SOURCE_VERSION)"
            fi
        done
    done

    # Fix free-form docs version refs missed by the Maven-coordinate sweep (#1693).
    # Each substitution is scoped to its exact surrounding text so an unrelated
    # version string elsewhere in the file is never touched.
    #   docs/docs/llms-full.txt — the "**SceneView:** X.Y.Z" prose line
    if [ -f "$DOCS_LLMS_FULL" ]; then
        CURRENT=$(grep -m1 -E '^\s*-\s*\*\*SceneView:\*\*' "$DOCS_LLMS_FULL" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/\(\*\*SceneView:\*\* \)$CURRENT/\1$SOURCE_VERSION/" "$DOCS_LLMS_FULL"
            echo -e "  Fixed: docs/docs/llms-full.txt (SceneView prose $CURRENT -> $SOURCE_VERSION)"
        fi
    fi
    #   docs/docs/faq.md — the "SceneViewSwift (vX.Y.Z)" prose ref
    if [ -f "$DOCS_FAQ" ]; then
        CURRENT=$(grep -m1 -oE 'SceneViewSwift \(v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$DOCS_FAQ" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/SceneViewSwift (v$CURRENT/SceneViewSwift (v$EOL_VERSION/g" "$DOCS_FAQ"
            echo -e "  Fixed: docs/docs/faq.md (SceneViewSwift prose $CURRENT -> $EOL_VERSION)"
        fi
    fi
    # Xcode prose rules must remain exact even after an Android version bump.
    for codelab in "${SPM_RULE_FILES[@]}"; do
        F="$REPO_ROOT/$codelab"
        [ -f "$F" ] || continue
        perl -i -pe 'if (/(version rule|Version:)/) { s/\*\*Up to Next Major\*\* from|from(?= `)/\*\*Exact Version\*\*/g; s/`[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?`/`'"$EOL_VERSION"'`/g }' "$F"
    done
    #   README.md — the isolated Flutter usage-snippet comment. Unlike the
    #   Flutter README's own pub-install snippet, this one is illustrative
    #   retained boilerplate pinned to the last release, so
    #   (unlike that carve-out) it IS auto-fixed here.
    if [ -f "$README_FLUTTER_SNIPPET" ]; then
        CURRENT=$(grep -m1 -oE '// pubspec\.yaml.*flutter_sceneview: \^[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$README_FLUTTER_SNIPPET" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/flutter_sceneview: \^$CURRENT/flutter_sceneview: ^$EOL_VERSION/" "$README_FLUTTER_SNIPPET"
            echo -e "  Fixed: README.md (Flutter usage-snippet comment $CURRENT -> $EOL_VERSION)"
        fi
    fi

    # Fix website-static/index.html version refs (#2562, #3234). This used to
    # be the ONLY unanchored blanket sweep in the script — `s/OLD/NEW/g` over
    # the whole file. Escaping OLD's dots stopped `4.5.0` from wildcard-
    # matching `43570` inside `Stream ID: 14357002837` (and `4 390` inside the
    # SVG logo path), but escaping is necessary and not sufficient: once a
    # legitimate digit run had been corrupted into a literal version string,
    # the escaped sweep re-bumped it faithfully for 25 releases
    # (`14.6.002837` -> `14.31.002837`).
    #
    # The sweep is therefore gone. Each version carrier in index.html is
    # rewritten by its own anchored sed, scoped to the exact line shape; the
    # Maven `io.github.sceneview:<artifact>:X` refs are handled by the
    # artifact-refs loop above. A bare digit run that is not one of these
    # shapes is never a sync target, whatever it happens to contain. The
    # carrier-invariant guard around the whole --fix block (see
    # `_assert_carrier_invariant`) is the backstop if a future edit reintroduces
    # a blanket replace.
    if [ -f "$WEBSITE_INDEX" ]; then
        for OLD_V in $OLD_VERSIONS; do
            [ "$OLD_V" = "$SOURCE_VERSION" ] && continue
            OLD_V_RE="${OLD_V//./\\.}"
            if grep -qE "(\"softwareVersion\": \"$OLD_V_RE\"|sceneview-web@$OLD_V_RE|sceneview/sceneview@v$OLD_V_RE)" "$WEBSITE_INDEX" 2>/dev/null; then
                _sed_inplace "s/\"softwareVersion\": \"$OLD_V_RE\"/\"softwareVersion\": \"$SOURCE_VERSION\"/g; s|sceneview-web@$OLD_V_RE|sceneview-web@$SOURCE_VERSION|g; s|sceneview/sceneview@v$OLD_V_RE|sceneview/sceneview@v$SOURCE_VERSION|g" "$WEBSITE_INDEX"
                echo -e "  Fixed: website-static/index.html (softwareVersion / CDN pin $OLD_V -> $SOURCE_VERSION)"
            fi
        done
    fi

    # JSON-LD SoftwareSourceCode `"version"` and the hero eyebrow, each by
    # its own anchored line shape (never a blanket sweep, see above).
    if [ -f "$WEBSITE_INDEX" ]; then
        _sed_inplace "s|^  \"version\": \"[0-9]*\.[0-9]*\.[0-9]*\",|  \"version\": \"$SOURCE_VERSION\",|; s|<p class=\"eyebrow\">SceneView [0-9]*\.[0-9]*\.[0-9]* |<p class=\"eyebrow\">SceneView $SOURCE_VERSION |" "$WEBSITE_INDEX"
    fi

    # The Apple install panel is retained for existing users at its last release.
    if [ -f "$WEBSITE_INDEX" ]; then
        _sed_inplace "s|// Version: [0-9]*\.[0-9]*\.[0-9]*|// Version: $EOL_VERSION|g" "$WEBSITE_INDEX"
    fi

    # Fix website-static/version.json — the file served at
    # sceneview.dev/version.json that all auto-update clients poll.
    # Re-write via python so the JSON stays valid; also stamp a fresh
    # `build` timestamp so the deploy commit isn't a content no-op.
    if [ -f "$VERSION_JSON" ]; then
        CURRENT=$(python3 -c "import json; print(json.load(open('$VERSION_JSON'))['version'])" 2>/dev/null || echo "")
        if [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            python3 -c "
import json, datetime
with open('$VERSION_JSON', 'r') as f:
    data = json.load(f)
data['version'] = '$SOURCE_VERSION'
data['build'] = datetime.datetime.utcnow().strftime('%Y-%m-%dT%H:%M:%SZ')
data['url'] = 'https://github.com/sceneview/sceneview/releases/tag/v$SOURCE_VERSION'
data['notes'] = 'https://github.com/sceneview/sceneview/blob/main/CHANGELOG.md'
with open('$VERSION_JSON', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
            echo -e "  Fixed: website-static/version.json ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Fix samples/web-demo index.html inline JS `var BUILD_VERSION = 'X.Y.Z'`
    # AND the version pill (`v4.3.1`).
    if [ -f "$WEB_DEMO_INDEX" ]; then
        CURRENT=$(grep -E "var BUILD_VERSION = '" "$WEB_DEMO_INDEX" | grep -oE "'[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?'" | tr -d "'" | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/var BUILD_VERSION = '$CURRENT'/var BUILD_VERSION = '$SOURCE_VERSION'/" "$WEB_DEMO_INDEX"
            _sed_inplace "s/v$CURRENT/v$SOURCE_VERSION/g" "$WEB_DEMO_INDEX"
            echo -e "  Fixed: samples/web-demo index.html ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Fix samples/react-native-demo package.json + App.tsx VERSION literal.
    if [ -f "$RN_DEMO_PKG" ]; then
        CURRENT=$(python3 -c "import json; print(json.load(open('$RN_DEMO_PKG'))['version'])" 2>/dev/null || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            python3 -c "
import json
with open('$RN_DEMO_PKG', 'r') as f:
    data = json.load(f)
data['version'] = '$EOL_VERSION'
with open('$RN_DEMO_PKG', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
            echo -e "  Fixed: samples/react-native-demo/package.json ($CURRENT -> $EOL_VERSION)"
        fi
    fi
    if [ -f "$RN_DEMO_APP" ]; then
        CURRENT=$(grep -E "const VERSION = '" "$RN_DEMO_APP" | grep -oE "'[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?'" | tr -d "'" | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/const VERSION = '$CURRENT'/const VERSION = '$EOL_VERSION'/" "$RN_DEMO_APP"
            echo -e "  Fixed: samples/react-native-demo App.tsx VERSION ($CURRENT -> $EOL_VERSION)"
        fi
    fi

    # Pin retained SwiftPM examples exactly; a range can resolve newer Android tags.
    for spm_file in "${SPM_FILES[@]}"; do
        F="$REPO_ROOT/$spm_file"
        [ -f "$F" ] || continue
        BEFORE=$(grep -E "$SPM_CONTEXT_RE" "$F" | grep -E "$SPM_PIN_RE" || true)
        perl -i -pe 'if (/Set version rule to/) { s/((from|exact):\s*([0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?|\$\{LATEST_SCENEVIEW_RELEASE\})|Exact Version [0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?)/Exact Version '"$EOL_VERSION"'/g } elsif (m{sceneview/sceneview(-swift)?|SceneViewSwift SPM|sample\.spmDependency} && !/^- \.package\(/) { s/(from|exact):? "?[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"?/exact: "'"$EOL_VERSION"'"/g }' "$F"
        AFTER=$(grep -E "$SPM_CONTEXT_RE" "$F" | grep -E "$SPM_PIN_RE" || true)
        if [ "$BEFORE" != "$AFTER" ]; then
            echo -e "  Fixed: $spm_file (SPM exact: -> $EOL_VERSION)"
        fi
    done

    # Fix sceneview-web SCENEVIEW_VERSION constant + its jsTest pin
    # (CI-drift hardening). The constant is a public `@JsExport`-reachable
    # value; the test `assertEquals("X.Y.Z", SCENEVIEW_VERSION)` pins it. Both
    # carried a hardcoded literal with no `--fix` handler, so a release bump
    # left the SDK shipping a stale version and reddened `:sceneview-web:jsTest`.
    # Each substitution is scoped to the exact surrounding text so no unrelated
    # version string in the file is touched.
    if [ -n "$SCENEVIEWJS_KT" ] && [ -f "$SCENEVIEWJS_KT" ]; then
        CURRENT=$(grep -E 'SCENEVIEW_VERSION' "$SCENEVIEWJS_KT" | grep -oE '"[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"' | tr -d '"' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/SCENEVIEW_VERSION = \"$CURRENT\"/SCENEVIEW_VERSION = \"$SOURCE_VERSION\"/" "$SCENEVIEWJS_KT"
            echo -e "  Fixed: sceneview-web SceneViewJS.kt SCENEVIEW_VERSION ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi
    if [ -n "$SCENEVIEWJS_VERSION_TEST" ] && [ -f "$SCENEVIEWJS_VERSION_TEST" ]; then
        CURRENT=$(grep -E 'assertEquals\("[0-9]+\.[0-9]+\.[0-9]+' "$SCENEVIEWJS_VERSION_TEST" | grep -oE '"[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?"' | tr -d '"' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/assertEquals(\"$CURRENT\", SCENEVIEW_VERSION)/assertEquals(\"$SOURCE_VERSION\", SCENEVIEW_VERSION)/" "$SCENEVIEWJS_VERSION_TEST"
            echo -e "  Fixed: sceneview-web SceneViewVersionTest.kt pin ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Fix website-static/js/package.json (#1356)
    if [ -f "$WEBSITE_JS_PKG" ]; then
        CURRENT=$(python3 -c "import json; print(json.load(open('$WEBSITE_JS_PKG'))['version'])" 2>/dev/null || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            python3 -c "
import json
with open('$WEBSITE_JS_PKG', 'r') as f:
    data = json.load(f)
data['version'] = '$SOURCE_VERSION'
with open('$WEBSITE_JS_PKG', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
            echo -e "  Fixed: website-static/js/package.json ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Fix website-static/js/sceneview.js embedded version literals (#3192)
    if [ -f "$WEBSITE_SCENEVIEW_JS" ]; then
        _sed_inplace "s/^\\( \\* @version \\)[0-9][0-9]*\\.[0-9][0-9]*\\.[0-9][0-9]*/\\1$SOURCE_VERSION/" "$WEBSITE_SCENEVIEW_JS"
        _sed_inplace "s/^\\(    version: '\\)[0-9][0-9]*\\.[0-9][0-9]*\\.[0-9][0-9]*',/\\1$SOURCE_VERSION',/" "$WEBSITE_SCENEVIEW_JS"
        echo -e "  Synced: website-static/js/sceneview.js version literals -> $SOURCE_VERSION"
    fi

    # Fix off-map docs/website Maven artifact refs (#1356) — same per-old-version
    # sweep as section "Fix docs files", extended to the locations wired in
    # under section 12. The replacement is scoped to `io.github.sceneview:NAME:`
    # so it never touches unrelated version strings on the same line.
    for OLD_V in $OLD_VERSIONS; do
        [ "$OLD_V" = "$SOURCE_VERSION" ] && continue
        # Escape OLD_V's dots before regex use (see note in the docs-files sweep above).
        OLD_V_RE="${OLD_V//./\\.}"
        for f in docs/docs/ai-context.md docs/docs/android-xr-emulator.md \
                 docs/docs/nodes.md docs/docs/comparison.md docs/docs/quickstart-tv.md \
                 docs/docs/codelabs/codelab-3d-compose.md docs/docs/codelabs/codelab-ar-compose.md \
                 docs/docs/3d-ar-library.md docs/docs/sceneform-replacement.md \
                 docs/docs/compose-multiplatform.md \
                 website-static/index.html website-static/web.html \
                 website-static/geometry-demo.html; do
            F="$REPO_ROOT/$f"
            if [ -f "$F" ] && grep -q "io\.github\.sceneview:[^:]*:$OLD_V_RE" "$F" 2>/dev/null; then
                _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$OLD_V_RE/io.github.sceneview:\1:$SOURCE_VERSION/g" "$F"
                echo -e "  Fixed: $f (artifact refs $OLD_V -> $SOURCE_VERSION)"
            fi
        done
        # README + docs badge URLs and CDN @version pins.
        for f in README.md docs/docs/index.md docs/docs/3d-ar-library.md website-static/web.html; do
            F="$REPO_ROOT/$f"
            [ -f "$F" ] || continue
            if grep -qE "(badge/(Flutter|React%20Native)-v$OLD_V_RE|sceneview(-web)?@v?$OLD_V_RE|sceneview\.js\?v=$OLD_V_RE)" "$F" 2>/dev/null; then
                _sed_inplace "s/-v$OLD_V_RE/-v$SOURCE_VERSION/g; s/@v$OLD_V_RE/@v$SOURCE_VERSION/g; s/@$OLD_V_RE/@$SOURCE_VERSION/g; s/?v=$OLD_V_RE/?v=$SOURCE_VERSION/g" "$F"
                echo -e "  Fixed: $f (badge/CDN $OLD_V -> $SOURCE_VERSION)"
            fi
        done
    done

    # ─── Fixes for off-map refs surfaced by the v4.11.0 audit (#1755) ──────

    # samples/web-demo/package.json — Playwright test suite manifest.
    if [ -f "$WEB_DEMO_TESTS_PKG" ]; then
        CURRENT=$(python3 -c "import json; print(json.load(open('$WEB_DEMO_TESTS_PKG'))['version'])" 2>/dev/null || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            python3 -c "
import json
with open('$WEB_DEMO_TESTS_PKG', 'r') as f:
    data = json.load(f)
data['version'] = '$SOURCE_VERSION'
with open('$WEB_DEMO_TESTS_PKG', 'w') as f:
    json.dump(data, f, indent=2)
    f.write('\n')
"
            echo -e "  Fixed: samples/web-demo/package.json ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # Web test lockfiles — keep each lockfile's two version slots
    # (root + packages[""]) in lockstep with package.json. Mutated + re-dumped via
    # python with `ensure_ascii=False` so the output is byte-for-byte what `npm
    # install` writes (verified), leaving the QA tree clean. Only the version
    # strings change; every other field is round-tripped untouched. The guard
    # fires when EITHER slot drifts so a partial drift still converges.
    for lock in "${WEB_TEST_LOCKS[@]}"; do
        [ -f "$REPO_ROOT/$lock" ] || continue
        CHANGED=$(python3 -c "
import json
p = '$REPO_ROOT/$lock'
src = '$SOURCE_VERSION'
with open(p) as f:
    data = json.load(f)
old = ''
changed = False
if data.get('version') != src:
    old = data.get('version', ''); data['version'] = src; changed = True
pkg = data.get('packages', {}).get('')
if isinstance(pkg, dict) and pkg.get('version') != src:
    if not old: old = pkg.get('version', '')
    pkg['version'] = src; changed = True
if changed:
    with open(p, 'w') as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(old)
" 2>/dev/null || echo "")
        [ -n "$CHANGED" ] && echo -e "  Fixed: $lock ($CHANGED -> $SOURCE_VERSION)"
    done

    # ROADMAP.md — Current version header + GitHub Release row.
    if [ -f "$ROADMAP_MD" ]; then
        CURRENT=$(grep -m1 -oE '^## Current: v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)? ' "$ROADMAP_MD" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/^## Current: v$CURRENT /## Current: v$SOURCE_VERSION /" "$ROADMAP_MD"
            echo -e "  Fixed: ROADMAP.md (Current $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 -oE 'GitHub Release \| \*\*v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)? stable\*\*' "$ROADMAP_MD" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/GitHub Release | \*\*v$CURRENT stable\*\*/GitHub Release | **v$SOURCE_VERSION stable**/" "$ROADMAP_MD"
            echo -e "  Fixed: ROADMAP.md (GitHub Release row $CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # sceneview-web/README.md — JS API header + CDN @version pin.
    if [ -f "$SCENEVIEW_WEB_README" ]; then
        CURRENT=$(grep -m1 -oE 'sceneview\.js v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$SCENEVIEW_WEB_README" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/sceneview\.js v$CURRENT/sceneview.js v$SOURCE_VERSION/g" "$SCENEVIEW_WEB_README"
            echo -e "  Fixed: sceneview-web/README.md (JS header $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' "$SCENEVIEW_WEB_README" \
            | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/sceneview-web@$CURRENT/sceneview-web@$SOURCE_VERSION/g" "$SCENEVIEW_WEB_README"
            echo -e "  Fixed: sceneview-web/README.md (CDN @version $CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # ─── Fixes for derived doc surfaces surfaced by #1848 ────────────────────

    # arsceneview/Module.md + sceneview/Module.md — Dokka module landing pages.
    # Already touched by the section "Fix docs files" Maven-coordinate sweep
    # IF the check status was MISMATCH (caught by OLD_VERSIONS). But that
    # sweep only iterates a hard-coded docfile list — Module.md isn't in it.
    # Wire it in here.
    for OLD_V in $OLD_VERSIONS; do
        [ "$OLD_V" = "$SOURCE_VERSION" ] && continue
        # Escape OLD_V's dots before regex use (see note in the docs-files sweep above).
        OLD_V_RE="${OLD_V//./\\.}"
        for modmd in sceneview/Module.md arsceneview/Module.md; do
            F="$REPO_ROOT/$modmd"
            if [ -f "$F" ] && grep -q "io\.github\.sceneview:.*$OLD_V_RE" "$F" 2>/dev/null; then
                _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$OLD_V_RE/io.github.sceneview:\1:$SOURCE_VERSION/g" "$F"
                echo -e "  Fixed: $modmd (artifact ref $OLD_V -> $SOURCE_VERSION)"
            fi
        done
    done

    # docs/docs/manifest.json — PWA `related_applications[].id` Maven coordinate.
    if [ -f "$DOCS_MANIFEST" ]; then
        CURRENT=$(grep -m1 'io\.github\.sceneview:sceneview:' "$DOCS_MANIFEST" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$CURRENT/io.github.sceneview:\1:$SOURCE_VERSION/g" "$DOCS_MANIFEST"
            echo -e "  Fixed: docs/docs/manifest.json ($CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # docs/docs/structured-data.json — JSON-LD softwareVersion + releaseNotes
    # + Maven prose. Three distinct slots, each fixed with its own scoped sub.
    if [ -f "$DOCS_STRUCTURED" ]; then
        CURRENT=$(grep -m1 '"softwareVersion"' "$DOCS_STRUCTURED" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/\"softwareVersion\": \"$CURRENT\"/\"softwareVersion\": \"$SOURCE_VERSION\"/" "$DOCS_STRUCTURED"
            echo -e "  Fixed: docs/docs/structured-data.json (softwareVersion $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 '"releaseNotes"' "$DOCS_STRUCTURED" | grep -oE 'tag/v[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s|releases/tag/v$CURRENT|releases/tag/v$SOURCE_VERSION|" "$DOCS_STRUCTURED"
            echo -e "  Fixed: docs/docs/structured-data.json (releaseNotes tag $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 'io\.github\.sceneview:sceneview:' "$DOCS_STRUCTURED" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$CURRENT/io.github.sceneview:\1:$SOURCE_VERSION/g" "$DOCS_STRUCTURED"
            echo -e "  Fixed: docs/docs/structured-data.json (Maven coordinate $CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # agents/sceneview/* — Android skill files. Maven coordinate + sceneview-web
    # + @sceneview-sdk/react-native + SPM tag prose, each scoped to its line shape.
    for agentf in agents/sceneview/SKILL.md agents/sceneview/references/cheatsheet.md agents/sceneview/references/migration.md; do
        F="$REPO_ROOT/$agentf"
        [ -f "$F" ] || continue
        CURRENT=$(grep -m1 'io\.github\.sceneview:sceneview:' "$F" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/io\.github\.sceneview:\([^:]*\):$CURRENT/io.github.sceneview:\1:$SOURCE_VERSION/g" "$F"
            echo -e "  Fixed: $agentf (Maven coordinate $CURRENT -> $SOURCE_VERSION)"
        fi
    done
    if [ -f "$AGENT_ANDROID_SKILL" ]; then
        CURRENT=$(grep -m1 'sceneview-web@' "$AGENT_ANDROID_SKILL" | grep -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/sceneview-web@$CURRENT/sceneview-web@$SOURCE_VERSION/g" "$AGENT_ANDROID_SKILL"
            echo -e "  Fixed: agents/sceneview/SKILL.md (sceneview-web@ $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 '@sceneview-sdk/react-native@' "$AGENT_ANDROID_SKILL" | grep -oE '@sceneview-sdk/react-native@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/@sceneview-sdk\/react-native@$CURRENT/@sceneview-sdk\/react-native@$EOL_VERSION/g" "$AGENT_ANDROID_SKILL"
            echo -e "  Fixed: agents/sceneview/SKILL.md (@sceneview-sdk/react-native@ $CURRENT -> $EOL_VERSION)"
        fi
        CURRENT=$(grep -m1 -E 'tag `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_ANDROID_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/tag \`$CURRENT\`/tag \`$EOL_VERSION\`/" "$AGENT_ANDROID_SKILL"
            echo -e "  Fixed: agents/sceneview/SKILL.md (SPM tag prose $CURRENT -> $EOL_VERSION)"
        fi
    fi

    # agents/sceneview-ios/SKILL.md — "version tag (currently `X.Y.Z`)" prose.
    if [ -f "$AGENT_IOS_SKILL" ]; then
        CURRENT=$(grep -m1 -E 'version tag \(currently `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_IOS_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$EOL_VERSION" ]; then
            _sed_inplace "s/version tag (currently \`$CURRENT\`)/version tag (currently \`$EOL_VERSION\`)/" "$AGENT_IOS_SKILL"
            echo -e "  Fixed: agents/sceneview-ios/SKILL.md (SPM tag prose $CURRENT -> $EOL_VERSION)"
        fi
    fi

    # agents/sceneview-web/* — CDN @version + "currently `X.Y.Z`" prose.
    for webskill in agents/sceneview-web/SKILL.md agents/sceneview-web/references/cheatsheet.md agents/sceneview-web/references/recipes.md agents/sceneview-web/references/splats-and-picking.md samples/recipes/multi-model.md; do
        F="$REPO_ROOT/$webskill"
        [ -f "$F" ] || continue
        CURRENT=$(grep -m1 'sceneview-web@' "$F" | grep -oE 'sceneview-web@[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/sceneview-web@$CURRENT/sceneview-web@$SOURCE_VERSION/g" "$F"
            echo -e "  Fixed: $webskill (CDN @version $CURRENT -> $SOURCE_VERSION)"
        fi
    done
    if [ -f "$AGENT_WEB_SKILL" ]; then
        CURRENT=$(grep -m1 -E 'sceneview-web. \(currently `[0-9]+\.[0-9]+\.[0-9]+' "$AGENT_WEB_SKILL" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/(currently \`$CURRENT\`)/(currently \`$SOURCE_VERSION\`)/" "$AGENT_WEB_SKILL"
            echo -e "  Fixed: agents/sceneview-web/SKILL.md (npm prose $CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # gpt/system-prompt.md — current-version prose + Android Maven coordinates.
    if [ -f "$GPT_SYSTEM_PROMPT" ]; then
        CURRENT=$(grep -m1 'Current version: \*\*' "$GPT_SYSTEM_PROMPT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "s/^\(- Current version: \*\*\)$CURRENT\(\*\*\)$/\1$SOURCE_VERSION\2/" "$GPT_SYSTEM_PROMPT"
            echo -e "  Fixed: gpt/system-prompt.md (Current version $CURRENT -> $SOURCE_VERSION)"
        fi
        CURRENT=$(grep -m1 'io\.github\.sceneview:sceneview:' "$GPT_SYSTEM_PROMPT" | grep -oE '[0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?' | head -1 || echo "")
        if [ -n "$CURRENT" ] && [ "$CURRENT" != "$SOURCE_VERSION" ]; then
            _sed_inplace "/^- Android: .*io\.github\.sceneview:sceneview:/s/io\.github\.sceneview:sceneview:$CURRENT/io.github.sceneview:sceneview:$SOURCE_VERSION/g" "$GPT_SYSTEM_PROMPT"
            _sed_inplace "/^- Android: .*io\.github\.sceneview:arsceneview:/s/io\.github\.sceneview:arsceneview:$CURRENT/io.github.sceneview:arsceneview:$SOURCE_VERSION/g" "$GPT_SYSTEM_PROMPT"
            echo -e "  Fixed: gpt/system-prompt.md (Maven coordinates $CURRENT -> $SOURCE_VERSION)"
        fi
    fi

    # ── The former "7 manual residuals" (releases 4.19.0/4.20.0) — now automated.
    # Each is context-anchored to ANY stale semver (not just the previous version:
    # the 4.20.0 release found cache-busters still at 4.18.0). No blind global
    # find-replace (#2562 SVG-corruption class): every sed is scoped to its exact
    # line shape.
    SEMVER='[0-9]\{1,\}\.[0-9]\{1,\}\.[0-9]\{1,\}'

    # llms.txt — prose label + npm package prose + CDN snippet + flutter snippet.
    LLMS="$REPO_ROOT/llms.txt"
    # Consume the entire prerelease suffix when promoting an RC to stable.
    LLMS_SEMVER="${SEMVER}\\(-[a-zA-Z0-9.][a-zA-Z0-9.]*\\)\\{0,1\\}"
    if [ -f "$LLMS" ]; then
        if grep -qE "Maven artifacts \(version [0-9]+\.[0-9]+\.[0-9]+(-[a-zA-Z0-9.]+)?\)" "$LLMS" && \
           ! grep -q "Maven artifacts (version $SOURCE_VERSION)" "$LLMS"; then
            _sed_inplace "s/Maven artifacts (version $LLMS_SEMVER)/Maven artifacts (version $SOURCE_VERSION)/" "$LLMS"
            echo -e "  Fixed: llms.txt (prose version label -> $SOURCE_VERSION)"
        fi
        if grep -qE "Package: .sceneview-web. v[0-9]+\.[0-9]+\.[0-9]+" "$LLMS" && \
           ! grep -Fq "Package: \`sceneview-web\` v$SOURCE_VERSION " "$LLMS"; then
            _sed_inplace "s/Package: \(.\)sceneview-web\(.\) v$LLMS_SEMVER/Package: \1sceneview-web\2 v$SOURCE_VERSION/" "$LLMS"
            echo -e "  Fixed: llms.txt (sceneview-web package prose -> $SOURCE_VERSION)"
        fi
        if grep -q "sceneview-web@" "$LLMS" && ! grep -q "sceneview-web@$SOURCE_VERSION" "$LLMS"; then
            _sed_inplace "s|sceneview-web@$LLMS_SEMVER|sceneview-web@$SOURCE_VERSION|g" "$LLMS"
            echo -e "  Fixed: llms.txt (sceneview-web@ CDN snippet -> $SOURCE_VERSION)"
        fi
        # NO `--fix` for llms.txt's `flutter_sceneview: ^X.Y.Z` — same reason
        # the Flutter README has none (see the note next to the RN README fix).
        # This handler used to exist and was the bug: it is the SAME pub.dev
        # caret coordinate as the README's, so every release rewrote a live
        # `^4.24.0` into a `^<VERSION_NAME>` that resolves to nothing and fails
        # `flutter pub get`. Exempting one copy of a coordinate and auto-bumping
        # the other does not make the surface consistent, it makes half of it
        # wrong — llms.txt is the copy an AI reads to generate an install line.
    fi

    # samples/android-demo/build.gradle — versionName ternary default.
    DEMO_GRADLE="$REPO_ROOT/samples/android-demo/build.gradle"
    if [ -f "$DEMO_GRADLE" ] && ! grep -q "property('versionName') : \"$SOURCE_VERSION\"" "$DEMO_GRADLE"; then
        _sed_inplace "s/property('versionName') : \"$SEMVER\"/property('versionName') : \"$SOURCE_VERSION\"/" "$DEMO_GRADLE"
        echo -e "  Fixed: samples/android-demo/build.gradle (versionName ternary -> $SOURCE_VERSION)"
    fi

    # website-static/web.html — JSON-LD softwareVersion.
    if [ -f "$WEBSITE_WEB" ] && ! grep -q "\"softwareVersion\": \"$SOURCE_VERSION\"" "$WEBSITE_WEB"; then
        _sed_inplace "s/\"softwareVersion\": \"$SEMVER\"/\"softwareVersion\": \"$SOURCE_VERSION\"/" "$WEBSITE_WEB"
        echo -e "  Fixed: website-static/web.html (softwareVersion -> $SOURCE_VERSION)"
    fi

    # sceneview.js?v= cache-busters — EVERY html under website-static (incl.
    # embed/ and preview/, which went stale across two releases).
    find "$REPO_ROOT/website-static" -name '*.html' -print0 | while IFS= read -r -d '' HTMLF; do
        if grep -q "sceneview\.js?v=" "$HTMLF" && ! grep -q "sceneview\.js?v=$SOURCE_VERSION" "$HTMLF"; then
            _sed_inplace "s|sceneview\.js?v=$SEMVER|sceneview.js?v=$SOURCE_VERSION|g" "$HTMLF"
            echo -e "  Fixed: ${HTMLF#$REPO_ROOT/} (cache-buster -> $SOURCE_VERSION)"
        fi
    done

    # Fix Kotlin toolchain version prose — gradle/libs.versions.toml
    # `kotlin = "X.Y.Z"` is the source of truth (captured as $KOTLIN_TOML in the
    # check block above, §12); the $KOTLIN_PROSE_FILES surfaces quote it as
    # `**Kotlin:** X.Y.Z` prose and drift on a toolchain bump. This was
    # CHECK-ONLY until now — a Kotlin-only bump (#2790: 2.4.0 -> 2.4.10) reddened
    # pre-push-check leg 7 with no `--fix` handler, forcing a hand-edit of both
    # files + a manual gpt/ regen (relived on #2876, 2026-07-23). The sed is
    # anchored on the `Kotlin:** ` prefix and rewrites ONLY the number that
    # follows, leaving the neighbouring `**Compose BOM compatible**` and
    # `with Compose X.Y.Z` untouched. Same scoped-prefix style as the
    # `**SceneView:**` prose fix above; the gpt/ regen below then picks up the
    # llms.txt edit. The file list is the SAME $KOTLIN_PROSE_FILES variable the
    # check block iterates — one list, so check and fix can never cover
    # different surfaces again (the original gap: the two website-static
    # siblings were in neither, and rotted to 2.3.20). Note the source of truth
    # here is $KOTLIN_TOML, NOT $SOURCE_VERSION — the Kotlin toolchain has its
    # own version track.
    if [ -n "$KOTLIN_TOML" ]; then
        for kfile in $KOTLIN_PROSE_FILES; do
            F="$REPO_ROOT/$kfile"
            [ -f "$F" ] || continue
            CURRENT=$(grep -oE 'Kotlin:\*\* [0-9]+\.[0-9]+\.[0-9]+' "$F" \
                | grep -oE '[0-9]+\.[0-9]+\.[0-9]+' | head -1 || echo "")
            if [ -n "$CURRENT" ] && [ "$CURRENT" != "$KOTLIN_TOML" ]; then
                _sed_inplace "s/\(Kotlin:\*\* \)$CURRENT/\1$KOTLIN_TOML/" "$F"
                echo -e "  Fixed: $kfile (Kotlin toolchain $CURRENT -> $KOTLIN_TOML)"
            fi
        done
    fi

    # gpt/knowledge-*.md are GENERATED from llms.txt (tools/generate-gpt-knowledge.js,
    # #2724) and embed VERSION_NAME in their banners — regenerate them after the
    # llms.txt/version fixes above, otherwise a version bump leaves them stale and
    # red-fails the blocking repo-hygiene drift gate.
    if [ -f "$REPO_ROOT/tools/generate-gpt-knowledge.js" ] && command -v node >/dev/null 2>&1; then
        if node "$REPO_ROOT/tools/generate-gpt-knowledge.js" >/dev/null 2>&1; then
            echo -e "  Fixed: gpt/knowledge-*.md regenerated from llms.txt"
        else
            echo -e "  ${YELLOW}WARN: gpt/ regeneration failed — run 'node tools/generate-gpt-knowledge.js' manually${NC}"
        fi
    fi

    # mcp/src/generated/version.ts embeds LATEST_SCENEVIEW_RELEASE (the SDK
    # version the MCP advertises to AI agents) and is COMMITTED — unlike its
    # gitignored llms-txt.ts / symbols.ts siblings, nothing regenerated it on
    # an SDK bump, so v4.25.0 shipped it stale (checked CRITICAL in section 7).
    # generate-version.js rewrites BOTH the constant and the android-ok test
    # fixture's SDK pin from package.json + gradle.properties. It NEVER changes
    # PACKAGE_VERSION beyond mirroring mcp/package.json, so the independent MCP
    # npm track (#1705) is preserved.
    if [ -f "$REPO_ROOT/mcp/scripts/generate-version.js" ] && command -v node >/dev/null 2>&1; then
        if node "$REPO_ROOT/mcp/scripts/generate-version.js" >/dev/null 2>&1; then
            echo -e "  Fixed: mcp/src/generated/version.ts + android-ok fixture regenerated (LATEST_SCENEVIEW_RELEASE -> $SOURCE_VERSION)"
        else
            echo -e "  ${YELLOW}WARN: mcp version.ts regeneration failed — run 'node mcp/scripts/generate-version.js' manually${NC}"
        fi
    fi

    for i in "${!GUARDED_FILES[@]}"; do
        _assert_carrier_invariant "${GUARDED_FILES[$i]}" "${GUARDED_BAKS[$i]}"
    done

    echo ""
    echo -e "${GREEN}Fixes applied. Re-run without --fix to verify.${NC}"
fi

# Flutter CHANGELOG is frozen at EOL_VERSION; --fix never appends release stubs.

# ─── Regenerate gpt/knowledge-*.md (--fix; also outside the ERRORS gate) ───
# These four files are GENERATED from llms.txt (#3234), which `--fix`
# has just rewritten, so a bump
# leaves them drifted by construction. `check-gpt-knowledge-drift.sh` then fails
# the pre-push gate of every single release — a rouge that is real, expected,
# and pure friction, since the only correct answer is always "run the
# generator". Never hand-edit these: they are gated as generated output.
# `node` is routinely off a non-interactive PATH, so nvm is sourced when present
# rather than assumed; a missing node leaves the drift check to speak for itself.
# The Antigravity plugin copies agents/sceneview*/ — the skills this script just
# bumped. Regenerate it, or every release PR fails ci.yml's "Check the
# Antigravity plugin matches its sources" (#5883; 4.82.0 release).
if [ "$FIX_MODE" = "--fix" ] && [ -f "$REPO_ROOT/tools/sync-antigravity-plugin.sh" ]; then
    if bash "$REPO_ROOT/tools/sync-antigravity-plugin.sh" >/dev/null 2>&1; then
        echo -e "  Fixed: plugins/antigravity/sceneview — regenerated from agents/ (#5883)"
        echo ""
    fi
fi

if [ "$FIX_MODE" = "--fix" ] && [ -f "$REPO_ROOT/tools/generate-gpt-knowledge.js" ]; then
    if ! command -v node >/dev/null 2>&1 && [ -s "$HOME/.nvm/nvm.sh" ]; then
        # shellcheck disable=SC1091
        . "$HOME/.nvm/nvm.sh" >/dev/null 2>&1 || true
    fi
    if command -v node >/dev/null 2>&1; then
        if (cd "$REPO_ROOT" && node tools/generate-gpt-knowledge.js >/dev/null 2>&1); then
            echo -e "  Fixed: gpt/knowledge-*.md — regenerated from llms.txt (generated files, #3234)"
            echo ""
        fi
    else
        echo -e "  ${YELLOW}Skipped: gpt/knowledge-*.md — node not found; run 'node tools/generate-gpt-knowledge.js' by hand${NC}"
        echo ""
    fi
fi

# ─── Summary ───────────────────────────────────────────────────────────
echo -e "${CYAN}=== Summary ===${NC}"
echo "  Checks: ${#LOCATIONS[@]}"
echo "  Errors (MISMATCH): $ERRORS"
echo "  Warnings: $WARNINGS"
echo ""

if [ "$ERRORS" -eq 0 ] && [ "$WARNINGS" -eq 0 ]; then
    echo -e "${GREEN}All versions are aligned to $SOURCE_VERSION${NC}"
    exit 0
elif [ "$ERRORS" -eq 0 ]; then
    echo -e "${YELLOW}All critical versions aligned. $WARNINGS warning(s) — review above.${NC}"
    exit 0
else
    echo -e "${RED}$ERRORS version mismatch(es) found.${NC}"
    if [ "$FIX_MODE" != "--fix" ]; then
        echo -e "Run with ${YELLOW}--fix${NC} to auto-fix where possible."
    fi
    exit 1
fi

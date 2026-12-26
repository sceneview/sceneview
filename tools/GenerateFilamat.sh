#!/usr/bin/env bash
#
# GenerateFilamat.sh — compile every Filament .mat source to its committed .filamat blob.
#
# The single entry point for Filament materials. A runtime refuses a blob built for another
# MATERIAL_VERSION, so each group is compiled with the matc of the runtime that loads it,
# pinned in gradle/libs.versions.toml:
#   filament         the Android AAR (sceneview, arsceneview, samples/android-demo)
#   filamentWebsite  the Filament.js vendored in website-static/js/filament/
#   filamentWeb      the npm `filament` the Kotlin/JS bundle loads (sceneview-web)
# The sceneview-web blob is also written as base64 in SplatMaterialBlob.kt, so the npm
# bundle needs no fetch.
#
# Shared GLSL lives in sceneview/src/main/materials/include/*.fs and is no inventory entry:
# after editing it, regenerate everything.
#
# Usage:
#   bash tools/GenerateFilamat.sh                 # regenerate every blob
#   bash tools/GenerateFilamat.sh --check         # diff against the committed blobs; exit 1 on drift
#   bash tools/GenerateFilamat.sh --mat <name>    # only one material (e.g. --mat opaque_colored)
#   bash tools/GenerateFilamat.sh --ci-tolerant   # treat matc download failure as WARN, not FAIL
#   bash tools/GenerateFilamat.sh --help
#
# matc cache: ~/.cache/sceneview/matc-<version>/  (override with $XDG_CACHE_HOME)

set -u
set -o pipefail

# ─── Locate repo root ───────────────────────────────────────────────────
ROOT=$(git rev-parse --show-toplevel 2>/dev/null || true)
if [ -z "$ROOT" ]; then
    SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
    ROOT=$(cd "$SCRIPT_DIR/.." && pwd)
fi
cd "$ROOT" || exit 2

# ─── Parse args ─────────────────────────────────────────────────────────
MODE="generate"          # generate | check
ONLY_MAT=""              # empty = all
CI_TOLERANT="0"

print_help() { awk 'NR > 1 { if (!/^#/) exit; sub(/^# ?/, ""); print }' "$0"; }

while [ $# -gt 0 ]; do
    case "$1" in
        --check)         MODE="check"; shift ;;
        --mat)           shift; ONLY_MAT="${1:-}"; [ -z "$ONLY_MAT" ] && { echo "ERROR: --mat requires a name" >&2; exit 2; }; shift ;;
        --ci-tolerant)   CI_TOLERANT="1"; shift ;;
        -h|--help)       print_help; exit 0 ;;
        *)               echo "ERROR: unknown flag '$1' (try --help)" >&2; exit 2 ;;
    esac
done

# ─── Colors ─────────────────────────────────────────────────────────────
if [ -t 1 ]; then
    RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; CYAN='\033[0;36m'; NC='\033[0m'
else
    RED=''; GREEN=''; YELLOW=''; CYAN=''; NC=''
fi

log()  { printf '%b\n' "$*"; }
ok()   { printf "${GREEN}[OK]${NC}   %s\n" "$*"; }
warn() { printf "${YELLOW}[WARN]${NC} %s\n" "$*"; }
err()  { printf "${RED}[FAIL]${NC} %s\n" "$*" >&2; }

# ─── Filament pins ──────────────────────────────────────────────────────
TOML="$ROOT/gradle/libs.versions.toml"
pin() {
    local version
    version=$(sed -nE "s/^$1[[:space:]]*=[[:space:]]*\"([^\"]+)\".*/\1/p" "$TOML" | head -1)
    [ -n "$version" ] || { err "Failed to parse '$1 = ...' from $TOML"; exit 2; }
    printf '%s' "$version"
}
FILAMENT_ANDROID_VERSION=$(pin filament) || exit 2
FILAMENT_WEBSITE_VERSION=$(pin filamentWebsite) || exit 2
FILAMENT_WEB_VERSION=$(pin filamentWeb) || exit 2
log "${CYAN}Filament version (pinned, Android):${NC} $FILAMENT_ANDROID_VERSION"
log "${CYAN}Filament version (pinned, web npm):${NC} $FILAMENT_WEB_VERSION"
log "${CYAN}Filament version (pinned, website):${NC} $FILAMENT_WEBSITE_VERSION"

# ─── Resolve matc ───────────────────────────────────────────────────────
CACHE_BASE="${XDG_CACHE_HOME:-$HOME/.cache}/sceneview"

detect_os_tarball() {
    case "$(uname -s)" in
        Darwin) echo "mac" ;;
        Linux)  echo "linux" ;;
        *)      echo "unsupported" ;;
    esac
}

download_matc() {
    local os_tag tarball_url tarball_path
    os_tag=$(detect_os_tarball)
    if [ "$os_tag" = "unsupported" ]; then
        err "Unsupported host OS: $(uname -s) — only macOS and Linux have prebuilt matc tarballs."
        return 1
    fi

    tarball_url="https://github.com/google/filament/releases/download/v${FILAMENT_VERSION}/filament-v${FILAMENT_VERSION}-${os_tag}.tgz"
    tarball_path="$CACHE_BASE/filament-v${FILAMENT_VERSION}-${os_tag}.tgz"

    mkdir -p "$CACHE_BASE"

    if ! command -v curl >/dev/null 2>&1; then
        err "curl not found — required to download matc"
        return 1
    fi
    if ! command -v tar >/dev/null 2>&1; then
        err "tar not found — required to extract matc"
        return 1
    fi

    log "${CYAN}Downloading${NC} $tarball_url"
    # -L follow redirects, -f fail on HTTP errors, -S show errors, -s silent progress
    if ! curl -fLsS -o "$tarball_path.part" "$tarball_url"; then
        err "Failed to download $tarball_url (network sandbox? proxy? release missing?)"
        rm -f "$tarball_path.part"
        return 1
    fi
    mv "$tarball_path.part" "$tarball_path"

    log "${CYAN}Extracting matc${NC} to $MATC_DIR"
    local tmp_extract="$CACHE_BASE/extract-$FILAMENT_VERSION.$$"
    rm -rf "$tmp_extract"
    mkdir -p "$tmp_extract"

    if ! tar -xzf "$tarball_path" -C "$tmp_extract"; then
        err "Failed to extract $tarball_path"
        rm -rf "$tmp_extract"
        return 1
    fi

    # The tarball root is "filament/", so locate matc under it.
    local extracted_matc
    extracted_matc=$(find "$tmp_extract" -type f -name matc -path '*/bin/matc' 2>/dev/null | head -1)
    if [ -z "$extracted_matc" ]; then
        err "matc binary not found in extracted tarball at $tmp_extract"
        rm -rf "$tmp_extract"
        return 1
    fi

    rm -rf "$MATC_DIR"
    mkdir -p "$MATC_DIR/bin"
    cp "$extracted_matc" "$MATC_DIR/bin/matc"
    chmod +x "$MATC_DIR/bin/matc"

    rm -rf "$tmp_extract"
    # Keep the tarball as cache; can be deleted manually.
    return 0
}

ensure_matc() {
    if [ -x "$MATC_BIN" ]; then
        return 0
    fi
    download_matc
}

# `matc --version` prints Filament's MATERIAL_VERSION, which is the minor of the
# release tag (71 for 1.71.0), not the tag itself.
verify_matc_version() {
    local out expected_minor
    if out=$("$MATC_BIN" --version 2>&1); then :; else out=""; fi

    if [ -z "$out" ]; then
        warn "matc did not respond to --version; trusting tarball naming"
        return 0
    fi

    # Extract minor version from FILAMENT_VERSION (e.g. "1.71.0" → "71").
    expected_minor=$(printf '%s' "$FILAMENT_VERSION" | awk -F. '{print $2}')
    if [ -z "$expected_minor" ]; then
        warn "could not parse minor from FILAMENT_VERSION='$FILAMENT_VERSION'; skipping version check"
        return 0
    fi

    if printf '%s' "$out" | grep -qE "^${expected_minor}$"; then
        ok "matc MATERIAL_VERSION=$out matches Filament 1.${expected_minor}.x"
        return 0
    fi

    err "matc reports MATERIAL_VERSION='$out' but expected '$expected_minor' (from $FILAMENT_VERSION)"
    err "Delete $MATC_DIR and re-run to re-download."
    return 1
}

# Switch every helper to the matc of <version>. Exits 0 under --ci-tolerant when it
# cannot be downloaded.
use_toolchain() {
    FILAMENT_VERSION="$1"
    MATC_DIR="$CACHE_BASE/matc-$FILAMENT_VERSION"
    MATC_BIN="$MATC_DIR/bin/matc"
    if ! ensure_matc; then
        if [ "$CI_TOLERANT" = "1" ]; then
            warn "matc $FILAMENT_VERSION unavailable; --ci-tolerant set, skipping filamat check."
            exit 0
        fi
        err "matc $FILAMENT_VERSION unavailable — re-run with network access, or pass --ci-tolerant to skip."
        exit 2
    fi

    if ! verify_matc_version; then
        if [ "$CI_TOLERANT" = "1" ]; then
            warn "matc version verification failed; --ci-tolerant set, skipping."
            exit 0
        fi
        exit 2
    fi
}

# ─── Compile ────────────────────────────────────────────────────────────
TMP_ROOT=$(mktemp -d -t sceneview-filamat-XXXXXX)
trap 'rm -rf "$TMP_ROOT"' EXIT

COMPILED=0
DRIFTED_MATS=()

fail_mat() { err "[$1] $2"; DRIFTED_MATS+=("$1"); }

# publish <label> <fresh file> <committed path>: compare in --check mode, else move into place.
publish() {
    local label="$1" fresh="$2" out="$3"
    if [ -f "$ROOT/$out" ] && cmp -s "$ROOT/$out" "$fresh"; then
        ok "[$label] in sync"
    elif [ "$MODE" = "check" ]; then
        if [ -f "$ROOT/$out" ]; then
            fail_mat "$label" "DRIFTED — committed=$(wc -c < "$ROOT/$out" | tr -d ' ') bytes, fresh=$(wc -c < "$fresh" | tr -d ' ') bytes"
        else
            fail_mat "$label" "committed file missing: $out"
        fi
        return 1
    else
        mkdir -p "$(dirname "$ROOT/$out")"
        cp "$fresh" "$ROOT/$out"
        ok "[$label] regenerated → $out"
    fi
}

# mats <module> <source dir> <output dir> <matc flags> <name>...
mats() {
    local module="$1" src_dir="$2" out_dir="$3" flags="$4" name fresh
    shift 4
    for name in "$@"; do
        if [ -n "$ONLY_MAT" ] && [ "$name" != "$ONLY_MAT" ]; then continue; fi
        if [ ! -f "$ROOT/$src_dir/$name.mat" ]; then
            fail_mat "$module:$name" "source missing: $src_dir/$name.mat"
            continue
        fi
        fresh="$TMP_ROOT/${module}_${name}.filamat"
        # shellcheck disable=SC2086  # flags is a list
        if ! "$MATC_BIN" $flags -o "$fresh" "$ROOT/$src_dir/$name.mat" > "$TMP_ROOT/matc.log" 2>&1; then
            fail_mat "$module:$name" "matc compilation failed for $src_dir/$name.mat"
            cat "$TMP_ROOT/matc.log" >&2
            continue
        fi
        if publish "$module:$name" "$fresh" "$out_dir/$name.filamat"; then COMPILED=$((COMPILED + 1)); fi
    done
}

# Deterministic (no timestamp): base64 of the blob, folded to 96-char literals.
emit_web_blob_kt() {
    local blob="$1" out_kt="$2"
    local bytes minor
    bytes=$(wc -c < "$blob" | tr -d ' ')
    minor=$(printf '%s' "$FILAMENT_WEB_VERSION" | awk -F. '{print $2}')
    {
        printf '@file:Suppress("MaxLineLength")\n\n'
        printf 'package io.github.sceneview.web.splat\n\n'
        printf '// GENERATED FILE — DO NOT EDIT BY HAND (tools/GenerateFilamat.sh).\n'
        printf '// Base64 of sceneview-web/materials/splat_web.filamat (%s bytes), compiled with\n' "$bytes"
        printf '// matc %s (MATERIAL_VERSION %s) — the npm `filament` runtime pin (`filamentWeb`\n' "$FILAMENT_WEB_VERSION" "$minor"
        printf '// in gradle/libs.versions.toml). Regenerate: bash tools/GenerateFilamat.sh\n'
        printf '// (drift is caught by --check in the quality gate). See #2646 P2.\n\n'
        printf '/** The splat_web.filamat material package, embedded so the bundle needs no fetch. */\n'
        printf 'internal const val SPLAT_WEB_MATERIAL_BASE64: String =\n'
        base64 < "$blob" | tr -d '\n' | fold -w 96 | sed -e 's/^/    "/' -e 's/$/" +/' -e '$ s/ +$//'
        printf '\n'
    } > "$out_kt"
}

# ─── MATS: the inventory ────────────────────────────────────────────────
# matc embeds its flags in the blob, order included: `-a opengl -p mobile` and
# `-p mobile -a opengl` give different bytes. Do not reorder them. A new material
# goes in the group of its module; arsceneview's flags are the usual choice.
log ""
log "${CYAN}Mode:${NC} $MODE"
SV=sceneview/src/main
AR=arsceneview/src/main
DEMO=samples/android-demo/src/main

use_toolchain "$FILAMENT_ANDROID_VERSION"
# Lit, textured and video materials keep every backend.
mats sceneview $SV/materials $SV/assets/materials "-p all -a all" \
    image_texture opaque_colored opaque_textured transparent_colored transparent_textured \
    video_texture video_texture_chroma_key view_texture_lit view_texture_unlit
mats sceneview $SV/materials $SV/assets/materials "-a opengl -p mobile" \
    opaque_unlit_colored splat transparent_unlit_colored
mats sceneview $SV/materials $SV/assets/materials "-a vulkan -a opengl -p mobile" \
    occlusion
mats sceneview $SV/materials $SV/assets/materials "--optimize-size -p mobile -a opengl -a vulkan" \
    contact_shadow contact_shadow_map semantics_overlay shadow_receiver
mats arsceneview $AR/materials $AR/assets/materials "--optimize-size -p mobile -a opengl -a vulkan" \
    camera_stream_depth camera_stream_flat camera_stream_person_occlusion \
    face_mesh face_mesh_occluder plane_renderer plane_renderer_shadow
mats android-demo $DEMO/materials $DEMO/assets/materials "--optimize-size -p mobile -a opengl -a vulkan" \
    ar_mesh_tint cosmos_dust cosmos_planet cosmos_plasma cosmos_ribbon cosmos_ring cosmos_spacetime \
    cosmos_sprite matter_floor matter_gel matter_leather matter_marble matter_soft matter_steel \
    matter_velvet pool_coping pool_liner pool_night_veil pool_water replay_grid scan_surfel \
    showroom_floor studio_glass studio_pbr tray_wood viewer_grid

log "\n${CYAN}Website materials (matc $FILAMENT_WEBSITE_VERSION):${NC}"
use_toolchain "$FILAMENT_WEBSITE_VERSION"
mats website-static website-static/materials website-static/materials "-p mobile -a opengl" \
    lit_colored transparent_colored unlit_colored

log "\n${CYAN}Web-runtime materials (matc $FILAMENT_WEB_VERSION):${NC}"
use_toolchain "$FILAMENT_WEB_VERSION"
mats sceneview-web sceneview-web/materials sceneview-web/materials "-p mobile -a opengl" splat_web
if [ -f "$TMP_ROOT/sceneview-web_splat_web.filamat" ]; then
    emit_web_blob_kt "$TMP_ROOT/sceneview-web_splat_web.filamat" "$TMP_ROOT/SplatMaterialBlob.kt"
    publish "sceneview-web:splat_web.kt" "$TMP_ROOT/SplatMaterialBlob.kt" \
        sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/splat/SplatMaterialBlob.kt || true
fi

# ─── Final report ───────────────────────────────────────────────────────
log ""
if [ "${#DRIFTED_MATS[@]}" -gt 0 ]; then
    err "${#DRIFTED_MATS[@]} material(s) failed or no longer match their .mat source: ${DRIFTED_MATS[*]}"
    err "Fix: run 'bash tools/GenerateFilamat.sh' and commit the blobs in the same PR as the .mat edit."
    exit 1
fi
if [ "$COMPILED" -eq 0 ]; then
    err "No material named '$ONLY_MAT' in the inventory."
    exit 2
fi
log "${GREEN}$COMPILED filamat blob(s) in sync (matc android=$FILAMENT_ANDROID_VERSION, website=$FILAMENT_WEBSITE_VERSION, web=$FILAMENT_WEB_VERSION).${NC}"

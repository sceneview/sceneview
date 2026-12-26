#!/usr/bin/env bash
#
# strip-usdz-prims.sh — remove name-prefixed prims from a USDZ, reproducibly (#2948).
# RealityKit's USD import time grows with the number of prims, not with the file size.
#
#   bash tools/strip-usdz-prims.sh <input.usdz> <output.usdz> \
#     [--prefix <name>] [--drop <archive-path> ...]
#
# Options (at least one of --prefix / --drop):
#   --prefix <name>   Remove every prim whose local name starts with <name>, at any depth
#   --drop <path>     Leave this archive entry (e.g. `0/foo.png`) out of the output. Repeatable.
#                     Only once a real render shows that nothing uses it any more.
#   -h, --help        Show this help
#
# How samples/ios-demo/SceneViewDemo/Models/tree_scene.usdz was made:
#
#   bash tools/strip-usdz-prims.sh \
#     assets/models/usdz/tree_scene.usdz /tmp/tree_scene.stripped.usdz \
#     --prefix Grass \
#     --drop 0/Grass_C_baseColor_cutoff128.png \
#     --drop 0/Grass_C_normal.jpg
#
# The layer is edited as text (`usdcat`, part of the Xcode tools) and every other byte is copied
# as is. Not `usdzip`: it rebuilds the texture list in an order that depends on the USD version.
# Entries must stay uncompressed and 64-byte aligned, or mobile readers reject the file.
#
# Exit 0 does not prove the result: check the mesh count (`usdcat <output> | grep -c 'def Mesh'`)
# and load it on an iOS Simulator (BundledAssetPrimBudgetTests covers tree_scene).
#
# Exit codes: 0 done, 1 `usdcat` missing, bad input, no prim matches --prefix or no entry matches
# --drop, 2 invalid arguments.
#
set -euo pipefail

RED='\033[0;31m'
GREEN='\033[0;32m'
NC='\033[0m'

usage() {
    awk 'NR > 1 { if (!/^#/) exit; sub(/^# ?/, ""); print }' "$0"
}

# ---- Args ----
input=""
output=""
prefix=""
drops=()

while [ $# -gt 0 ]; do
    case "$1" in
        --prefix)
            [ $# -ge 2 ] || { echo -e "${RED}--prefix requires a value${NC}" >&2; exit 2; }
            prefix="$2"; shift 2 ;;
        --drop)
            [ $# -ge 2 ] || { echo -e "${RED}--drop requires a value${NC}" >&2; exit 2; }
            drops+=("$2"); shift 2 ;;
        -h|--help)
            usage; exit 0 ;;
        --*)
            echo -e "${RED}Unknown option: $1${NC}" >&2; exit 2 ;;
        *)
            if [ -z "$input" ]; then
                input="$1"
            elif [ -z "$output" ]; then
                output="$1"
            else
                echo -e "${RED}Unexpected argument: $1${NC}" >&2; exit 2
            fi
            shift ;;
    esac
done

if [ -z "$input" ] || [ -z "$output" ] || { [ -z "$prefix" ] && [ ${#drops[@]} -eq 0 ]; }; then
    echo -e "${RED}Usage: tools/strip-usdz-prims.sh <input.usdz> <output.usdz> [--prefix <name>] [--drop <path> ...]${NC}" >&2
    usage
    exit 2
fi

if [ ! -f "$input" ]; then
    echo -e "${RED}Input not found: $input${NC}" >&2
    exit 1
fi

if ! command -v usdcat >/dev/null 2>&1; then
    echo -e "${RED}usdcat not found.${NC} It ships with the USD toolchain — on macOS," >&2
    echo "Xcode Command Line Tools already put it on PATH (this is how the RealityKit" >&2
    echo "USDZ importer's own tools are exposed). Install Xcode CLT, or point PATH at" >&2
    echo "an existing USD install." >&2
    exit 1
fi

work_dir="$(mktemp -d "${TMPDIR:-/tmp}/strip-usdz-prims.XXXXXX")"
trap 'rm -rf "$work_dir"' EXIT

input_abs="$(cd "$(dirname "$input")" && pwd)/$(basename "$input")"
mkdir -p "$(dirname "$output")" 2>/dev/null || true
output_abs="$output"
case "$output_abs" in
    /*) ;;
    *) output_abs="$(pwd)/$output_abs" ;;
esac

echo "Extracting $input ..."
(cd "$work_dir" && unzip -q "$input_abs")

if [ ! -f "$work_dir/scene.usdc" ]; then
    echo -e "${RED}$input does not contain a top-level scene.usdc — not a plain USDZ this script understands.${NC}" >&2
    exit 1
fi

if [ -n "$prefix" ]; then
echo "Decompiling scene.usdc ..."
usdcat -o "$work_dir/scene.usda" "$work_dir/scene.usdc"

echo "Stripping prims named \"${prefix}*\" ..."
python3 - "$work_dir/scene.usda" "$prefix" << 'PYEOF'
import re
import sys

usda_path, prefix = sys.argv[1], sys.argv[2]

with open(usda_path, encoding="utf-8") as f:
    lines = f.readlines()

# Matches `def Xform "Grass_..."` / `def Mesh "Grass_..."` / `def Scope "Grass_..."`
# at ANY indentation — indentation-agnostic on purpose, see the header comment.
pattern = re.compile(r'^(\s*)def (Xform|Mesh|Scope) "' + re.escape(prefix) + r'[^"]*"\s*$')

out = []
i, n = 0, len(lines)
removed = 0
while i < n:
    line = lines[i]
    if pattern.match(line):
        j = i + 1
        if j >= n or lines[j].strip() != "{":
            print(f"error: expected '{{' after {line!r}", file=sys.stderr)
            sys.exit(1)
        depth = 1
        k = j + 1
        while depth > 0:
            if k >= n:
                print(f"error: unbalanced braces starting at {line!r}", file=sys.stderr)
                sys.exit(1)
            # Net brace delta per line, not just bare "{"/"}" lines: inline
            # dict values (e.g. `float3 xformOp:translate.timeSamples = {`,
            # closed by a bare "}") open and close on asymmetric lines, which
            # a bare-line-only check desyncs — found on cyberpunk_hovercar.usdz
            # (#3006), whose animated prims all use timeSamples dicts.
            s = lines[k]
            depth += s.count("{") - s.count("}")
            k += 1
        removed += 1
        i = k
        continue
    out.append(line)
    i += 1

if removed == 0:
    print(f"error: no prim named \"{prefix}*\" found — nothing to strip", file=sys.stderr)
    sys.exit(1)

# Collapse consecutive blank lines a deletion leaves behind, so the result
# reads exactly as if the removed prims had never been declared.
collapsed = []
prev_blank = False
for l in out:
    blank = (l.strip() == "")
    if blank and prev_blank:
        continue
    collapsed.append(l)
    prev_blank = blank

with open(usda_path, "w", encoding="utf-8") as f:
    f.writelines(collapsed)

print(f"Removed {removed} prim(s) named \"{prefix}*\"")
PYEOF

echo "Recompiling scene.usdc ..."
rm -f "$work_dir/scene.usdc"
usdcat -o "$work_dir/scene.usdc" "$work_dir/scene.usda"
rm -f "$work_dir/scene.usda"
fi

if [ ${#drops[@]} -gt 0 ]; then
    for rel in "${drops[@]}"; do
        if [ ! -f "$work_dir/$rel" ]; then
            echo -e "${RED}--drop $rel: not found in the archive${NC}" >&2
            exit 1
        fi
        echo "Dropping $rel ..."
        rm -f "$work_dir/$rel"
    done
fi

echo "Repacking $output (Stored, 64-byte-aligned) ..."
python3 - "$work_dir" "$output_abs" << 'PYEOF'
import os
import struct
import sys
import zipfile

work_dir, out_path = sys.argv[1], sys.argv[2]

# scene.usdc first (the boot layer USD readers look for), then every other
# file in alphabetical path order. Alphabetical rather than "whatever order
# the input archive happened to use": a directory listing after extraction
# is not a reliable proxy for the original zip's central-directory order, so
# alphabetical is the one ordering that is reproducible from the file set
# alone, independent of extraction/filesystem behaviour.
entries = ["scene.usdc"]
for root, _dirs, files in os.walk(work_dir):
    rel_root = os.path.relpath(root, work_dir)
    for name in sorted(files):
        rel = name if rel_root == "." else f"{rel_root}/{name}"
        if rel == "scene.usdc":
            continue
        entries.append(rel)

# Zeroed DOS date/time for every entry — what the already-committed
# tree_scene.usdz uses (`unzip -v` renders a raw 0 as "01-01-1980 00:00",
# the zip epoch, but the stored field is 0x0000, not the properly encoded
# epoch 0x0021). Fixed rather than "now" so two runs over the same input
# produce byte-identical archives.
DOS_TIME, DOS_DATE = 0, 0

def local_header(name: bytes, crc: int, size: int, extra: bytes) -> bytes:
    return struct.pack(
        "<IHHHHHIIIHH",
        0x04034B50, 20, 0, 0, DOS_TIME, DOS_DATE,
        crc, size, size, len(name), len(extra),
    ) + name + extra

with open(out_path, "wb") as out:
    central = []
    for rel in entries:
        path = os.path.join(work_dir, rel)
        with open(path, "rb") as f:
            data = f.read()
        crc = zipfile.crc32(data) & 0xFFFFFFFF
        name = rel.encode("utf-8")

        offset = out.tell()
        data_start = offset + 30 + len(name)
        pad = (-data_start) % 64
        # Zero-filled padding, not a spec TLV extra-field entry: matches what
        # the already-committed tree_scene.usdz uses byte-for-byte, and every
        # USD-aware reader here only cares that `exlen` skips to a 64-byte
        # boundary, not what is inside it.
        extra = b"\x00" * pad

        header = local_header(name, crc, len(data), extra)
        assert (offset + len(header)) % 64 == 0, "data offset misaligned"
        out.write(header)
        out.write(data)

        central.append((name, crc, len(data), offset))

    cd_start = out.tell()
    for name, crc, size, offset in central:
        out.write(struct.pack(
            "<IHHHHHHIIIHHHHHII",
            0x02014B50, 20, 20, 0, 0, DOS_TIME, DOS_DATE, crc, size, size,
            len(name), 0, 0, 0, 0, 0, offset,
        ) + name)
    cd_end = out.tell()

    out.write(struct.pack(
        "<IHHHHIIH",
        0x06054B50, 0, 0, len(central), len(central),
        cd_end - cd_start, cd_start, 0,
    ))

print(f"Wrote {out_path} ({len(entries)} entries)")
PYEOF

echo -e "${GREEN}Done.${NC} $output"
echo "Verify: usdcat \"$output\" | grep -c 'def Mesh'   (and 'unzip -v \"$output\"' for Stored/alignment)"

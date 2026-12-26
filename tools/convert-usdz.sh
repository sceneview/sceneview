#!/usr/bin/env bash
#
# convert-usdz.sh — convert glTF/GLB models to USDZ for the Apple targets, which load only
# `.usdz` and `.reality`. Runs Blender's glTF importer and USD exporter, headless (#2806).
#
#   bash tools/convert-usdz.sh <input.glb> [<input2.glb> ...] [options]
#
# Options:
#   --out-dir <dir>    Where to write the .usdz files (default: a fresh mktemp -d, printed at
#                      the end)
#   --force            Reconvert even if a newer output is already in --out-dir
#   --blender <path>   Blender executable (default: $BLENDER_BIN, then
#                      /Applications/Blender.app, then `blender` in PATH)
#   --transmission-as-alpha
#                      Map KHR_materials_transmission to alpha (UsdPreviewSurface has no
#                      transmission). Off by default, so existing conversions stay identical.
#   -h, --help         Show this help
#
# Look at every result: a black, textureless or badly scaled model still exits 0. Open it with
# `qlmanage -p` (it can hang without a window session) or on an iOS Simulator, or import it back
# into Blender and check that every image is there and none is 0x0.
#
# It never writes to the repo: copy a good file into samples/ios-demo/SceneViewDemo/Models/, add
# it to the Xcode project and declare it in assets/catalog.json by hand.
#
# Exit codes: 0 all converted or up to date, 1 an input failed or Blender was not found,
# 2 invalid arguments.
#
set -euo pipefail

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

usage() {
    awk 'NR > 1 { if (!/^#/) exit; sub(/^# ?/, ""); print }' "$0"
}

# ---- Args ----
inputs=()
out_dir=""
force=false
blender_bin="${BLENDER_BIN:-}"
transmission_as_alpha=0

while [ $# -gt 0 ]; do
    case "$1" in
        --out-dir)
            [ $# -ge 2 ] || { echo -e "${RED}--out-dir requires a value${NC}" >&2; exit 2; }
            out_dir="$2"; shift 2 ;;
        --force)
            force=true; shift ;;
        --transmission-as-alpha)
            transmission_as_alpha=1; shift ;;
        --blender)
            [ $# -ge 2 ] || { echo -e "${RED}--blender requires a value${NC}" >&2; exit 2; }
            blender_bin="$2"; shift 2 ;;
        -h|--help)
            usage; exit 0 ;;
        --*)
            echo -e "${RED}Unknown option: $1${NC}" >&2; exit 2 ;;
        *)
            inputs+=("$1"); shift ;;
    esac
done

if [ ${#inputs[@]} -eq 0 ]; then
    echo -e "${RED}No input .glb/.gltf files given.${NC}" >&2
    usage
    exit 2
fi

# ---- Locate Blender ----
if [ -z "$blender_bin" ]; then
    if [ -x "/Applications/Blender.app/Contents/MacOS/Blender" ]; then
        blender_bin="/Applications/Blender.app/Contents/MacOS/Blender"
    elif command -v blender >/dev/null 2>&1; then
        blender_bin="$(command -v blender)"
    fi
fi

if [ -z "$blender_bin" ] || [ ! -x "$blender_bin" ]; then
    echo -e "${RED}Blender not found.${NC} Install it (https://www.blender.org/download/)," >&2
    echo "or point --blender / \$BLENDER_BIN at an existing install." >&2
    exit 1
fi

# ---- Output dir — always under /tmp unless the caller overrides it ----
# Intermediate conversion state (Blender scene, unpacked textures before the
# usdz zip step) never touches the repo — see the header comment.
if [ -z "$out_dir" ]; then
    out_dir="$(mktemp -d "${TMPDIR:-/tmp}/convert-usdz.XXXXXX")"
else
    mkdir -p "$out_dir"
fi

# ---- The Blender driver — written once per run to a /tmp work dir ----
work_dir="$(mktemp -d "${TMPDIR:-/tmp}/convert-usdz-work.XXXXXX")"
trap 'rm -rf "$work_dir"' EXIT

driver="$work_dir/driver.py"
cat > "$driver" << 'PYEOF'
import sys
import bpy

argv = sys.argv[sys.argv.index("--") + 1:]
src_glb, dst_usdz = argv[0], argv[1]
transmission_as_alpha = len(argv) > 2 and argv[2] == "1"

# Start from a truly empty scene so nothing from Blender's factory startup
# file (default cube/camera/light) leaks into the export.
bpy.ops.wm.read_factory_settings(use_empty=True)

import_result = bpy.ops.import_scene.gltf(filepath=src_glb)
if import_result != {'FINISHED'}:
    print(f"IMPORT FAILED: {import_result}", file=sys.stderr)
    sys.exit(1)

# glTF `KHR_materials_transmission` (clear glass) has no UsdPreviewSurface
# equivalent: exported as is, glass becomes opaque in RealityKit. Use the base colour's own alpha
# when it has one, else a constant from the transmission factor. Opt-in, so other conversions stay
# exactly as before.
for mat in (bpy.data.materials if transmission_as_alpha else []):
    if not mat.use_nodes:
        continue
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    for bsdf in (n for n in nodes if n.type == 'BSDF_PRINCIPLED'):
        tw_socket = bsdf.inputs.get('Transmission Weight') or bsdf.inputs.get('Transmission')
        if tw_socket is None or tw_socket.is_linked or tw_socket.default_value <= 0:
            continue
        alpha = bsdf.inputs['Alpha']
        if alpha.is_linked:
            continue
        base = bsdf.inputs['Base Color']
        tex = base.links[0].from_node if base.is_linked else None
        if tex is not None and tex.type == 'TEX_IMAGE' and tex.image is not None \
                and tex.image.channels == 4:
            links.new(tex.outputs['Alpha'], alpha)
            how = f"base-colour alpha of {tex.image.name}"
        else:
            alpha.default_value = max(0.1, 1.0 - 0.8 * tw_socket.default_value)
            how = f"constant {alpha.default_value:.2f}"
        tw_socket.default_value = 0.0
        if hasattr(mat, 'surface_render_method'):
            mat.surface_render_method = 'BLENDED'
        print(f"TRANSMISSION {mat.name}: opacity from {how}")

export_result = bpy.ops.wm.usd_export(
    filepath=dst_usdz,
    export_textures=True,          # pack textures into the .usdz zip
    generate_preview_surface=True, # UsdPreviewSurface shader RealityKit reads
    export_materials=True,
    export_animation=True,
    export_armatures=True,
    export_shapekeys=True,
    triangulate_meshes=False,
    overwrite_textures=True,
)
if export_result != {'FINISHED'}:
    print(f"EXPORT FAILED: {export_result}", file=sys.stderr)
    sys.exit(1)

# Structural sanity report — cheap, no render, but catches the "black /
# textureless" failure mode: a converted model with zero image textures, or
# an image that decoded to 0x0, did not actually bring its material along.
mesh_objs = [o for o in bpy.data.objects if o.type == 'MESH']
mats = list(bpy.data.materials)
imgs = list(bpy.data.images)

import mathutils
min_co = mathutils.Vector((float("inf"),) * 3)
max_co = mathutils.Vector((float("-inf"),) * 3)
for o in mesh_objs:
    for corner in o.bound_box:
        world_co = o.matrix_world @ mathutils.Vector(corner)
        min_co = mathutils.Vector(min(a, b) for a, b in zip(min_co, world_co))
        max_co = mathutils.Vector(max(a, b) for a, b in zip(max_co, world_co))
size = (max_co - min_co) if mesh_objs else mathutils.Vector((0, 0, 0))

zero_size_images = [i.name for i in imgs if i.size[0] == 0 or i.size[1] == 0]

print(
    "REPORT "
    f"meshes={len(mesh_objs)} materials={len(mats)} textures={len(imgs)} "
    f"zero_size_textures={len(zero_size_images)} "
    f"bbox={size.x:.3f}x{size.y:.3f}x{size.z:.3f}"
)
if not mesh_objs:
    print("WARNING: no mesh objects after import — output usdz has no geometry", file=sys.stderr)
if imgs and zero_size_images:
    print(f"WARNING: {len(zero_size_images)} zero-size texture(s): {zero_size_images}", file=sys.stderr)
PYEOF

# ---- Convert each input ----
fail_count=0
skip_count=0
ok_count=0

for src in "${inputs[@]}"; do
    if [ ! -f "$src" ]; then
        echo -e "  ${RED}MISSING${NC} $src"
        fail_count=$((fail_count + 1))
        continue
    fi
    case "$src" in
        *.glb|*.gltf) ;;
        *)
            echo -e "  ${RED}SKIP${NC} $src (not a .glb/.gltf)"
            fail_count=$((fail_count + 1))
            continue
            ;;
    esac

    base="$(basename "$src")"
    base="${base%.glb}"
    base="${base%.gltf}"
    dst="$out_dir/$base.usdz"

    if [ "$force" != true ] && [ -f "$dst" ] && [ "$dst" -nt "$src" ]; then
        echo -e "  ${YELLOW}SKIP${NC} $base.usdz (up to date — use --force to reconvert)"
        skip_count=$((skip_count + 1))
        continue
    fi

    echo -e "${BLUE}==${NC} $base.glb -> $base.usdz"
    if log="$("$blender_bin" --background --factory-startup --python "$driver" -- \
                "$(cd "$(dirname "$src")" && pwd)/$(basename "$src")" "$dst" "$transmission_as_alpha" 2>&1)"; then
        echo "$log" | grep -E "^REPORT|^WARNING|^TRANSMISSION" || true
        if [ -s "$dst" ]; then
            size_h="$(du -h "$dst" | cut -f1)"
            echo -e "  ${GREEN}OK${NC} $dst ($size_h)"
            ok_count=$((ok_count + 1))
        else
            echo -e "  ${RED}FAIL${NC} $base — Blender exited 0 but produced no/empty output"
            echo "$log" | tail -20
            fail_count=$((fail_count + 1))
        fi
    else
        echo -e "  ${RED}FAIL${NC} $base — Blender conversion failed"
        echo "$log" | tail -20
        fail_count=$((fail_count + 1))
    fi
done

echo
echo -e "${BLUE}== Summary ==${NC}  ok=$ok_count skip=$skip_count fail=$fail_count"
echo "Output directory: $out_dir"
echo "(Nothing was written to the repo — copy the verified .usdz files in by hand.)"

[ "$fail_count" -eq 0 ]

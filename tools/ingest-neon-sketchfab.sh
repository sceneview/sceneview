#!/usr/bin/env bash
# Turnkey ingest of the curated CC-BY Sketchfab hero upgrades queued for SceneView:
#   - Ducati Panigale V4 (47f87e3d70f644289e34cbff91255d0c, animated motorcycle, 2.11 m)
#   - Roland TR-808 (577cb95c8d78491795918d06e0afe05b, rhythm composer, 0.51 m)
#   - Exakta VX 1954 (630db2f26bb94f42a3e20e48baf26987, classic film SLR, 0.15 m)
#   - Biped Robot (801d2a245e4a4405a0c2152b35b5e486, Willy Decarpentrie rigged robot, 1.80 m)
#
# Requires SKETCHFAB_API_KEY in environment (delegates download to tools/download-asset-by-uid.sh)
# and Blender + tools/normalize-glb.py for 1:1 normalization & contract verification.
#
# Usage:
#   bash tools/ingest-neon-sketchfab.sh --check
#   SKETCHFAB_API_KEY=... bash tools/ingest-neon-sketchfab.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd "$ROOT"

DRY_RUN=0
for arg in "$@"; do
  case "$arg" in
    --check|--dry-run) DRY_RUN=1 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done

# Format: name|uid|real_size_m|animated|license
MODELS=(
  "ducati_panigale|47f87e3d70f644289e34cbff91255d0c|2.11|1|CC-BY-4.0"
  "roland_tr_808|577cb95c8d78491795918d06e0afe05b|0.51|0|CC-BY-4.0"
  "exakta_vx_1954|630db2f26bb94f42a3e20e48baf26987|0.15|0|CC-BY-4.0"
  "biped_robot|801d2a245e4a4405a0c2152b35b5e486|1.80|1|CC-BY-4.0"
)

if [ "$DRY_RUN" -eq 1 ]; then
  echo "Queued Sketchfab Neon upgrades (--dry-run):"
  for entry in "${MODELS[@]}"; do
    IFS='|' read -r name uid size anim lic <<<"$entry"
    echo "  - $name (uid=$uid, ${size}m, animated=$anim, license=$lic)"
  done
  exit 0
fi

if [ -z "${SKETCHFAB_API_KEY:-}" ]; then
  echo "SKETCHFAB_API_KEY is not set; export it first or run with --check." >&2
  exit 1
fi

command -v blender >/dev/null || { echo "blender is required" >&2; exit 1; }

RAW_DIR="/tmp/sketchfab-ingest-raw"
PROOF_DIR="/tmp/sketchfab-ingest-proofs"
mkdir -p "$RAW_DIR" "$PROOF_DIR"

REGISTERED_PATHS=()
for entry in "${MODELS[@]}"; do
  IFS='|' read -r name uid size anim lic <<<"$entry"
  out="samples/android-demo/src/main/assets/models/${name}.glb"
  bash tools/download-asset-by-uid.sh "$uid" "$name"
  mv -f "$out" "$RAW_DIR/${name}.glb"

  # Normalize static assets cleanly via tools/normalize-glb.py. Rigged assets are checked cleanly too
  # while ensuring Blender shape-widget collections stay out of scale math in animated exports.
  blender --background --python tools/normalize-glb.py -- \
    --input "$RAW_DIR/${name}.glb" \
    --output "$out" \
    --real-size "$size" \
    --draco \
    --max-tex 1024 \
    --jpeg \
    --proof "$PROOF_DIR/${name}_proof.png"

  python3 tools/normalize-glb.py --check "$out"
  REGISTERED_PATHS+=("$out")
done

echo ""
echo "Ready to register and upload to assets-v1:"
echo "  bash tools/fetch-assets.sh --register ${REGISTERED_PATHS[*]}"
echo "  python3 .claude/scripts/generate-credits.py"

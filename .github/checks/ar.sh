#!/usr/bin/env bash
# Replays recorded ARCore sessions in the demo and grades what it tracked and drew.
# Runs inside ar-emulator-bench.yml: the emulator and ARCore are ready, $APK_DIR and $AR_OUT are set.
#
#   ar.sh <shard, such as 1/5> <demo ids, comma-separated>
source "$(dirname "$0")/lib.sh"
python3 -m pip install --quiet pillow || python3 -m pip install --quiet --break-system-packages pillow
export AR_MATRIX_LABEL="$1" AR_MODEL_CHECKS_ADVISORY=0
case "$1" in 1/*) export AR_CONTROLS=1 ;; esac

# ar-image also pauses under an overlay, on a recording of AR-Auto-Test (MIT).
case ",$2," in
  *,ar-image,*)
    export AR_OVERLAY_PAUSE=1
    repo=AR-Auto-Test/Playback-Testing-Framework/7f000d57825084c2e7070c3b06da9170b0713744
    mkdir -p overlay-fixture
    curl -fsSL --retry 3 "https://raw.githubusercontent.com/$repo/LICENSE" -o overlay-fixture/LICENSE
    curl -fsSL --retry 3 "https://media.githubusercontent.com/media/$repo/real_world_scenes/indoor/big/sau_medium_big_indoor.mp4" -o overlay-fixture/overlay.mp4
    echo 'c06a8a8c1af94fff3b99a5019cfd1f52ebe9dbe362885a054a1299d8d7219d83  overlay-fixture/overlay.mp4' | sha256sum -c -
    ;;
esac
bash .claude/scripts/ar-emulator-ci.sh "$AR_OUT" "$2"

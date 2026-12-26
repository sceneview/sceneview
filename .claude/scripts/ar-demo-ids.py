#!/usr/bin/env python3
"""List the android-demo's AR demo launch ids, as ARReplayHarnessTest replays them.

The same rule as `DemoEntry.isArDemo` (samples/android-demo/.../DemoRegistry.kt): a demo is
AR when its fragment's category is in AR_CATEGORIES, or its id is in
AR_DEMOS_OUTSIDE_AR_SECTIONS. Both sets are read from DemoRegistry.kt, so a demo added to the
registry joins the CI replay without editing this script. `ar-rerun` launches twice, as the
harness does: `ar-rerun` and its Session MP4 mode `ar-record-playback`.

Usage:
  ar-demo-ids.py                 comma-separated ids
  ar-demo-ids.py --not-ar        comma-separated ids of the other demos
  ar-demo-ids.py --shards N      JSON list of N {"shard": "i/N", "demos": "a,b"} for a matrix
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEMO = ROOT / "samples/android-demo/src/main/java/io/github/sceneview/demo"
REPLAY_MODE_LAUNCHES = {"ar-rerun": ["ar-rerun", "ar-record-playback"]}


def kotlin_set(source: str, name: str) -> list[str]:
    m = re.search(rf"val {name}: Set<String> = setOf\((.*?)\)", source, re.S)
    if not m:
        sys.exit(f"ar-demo-ids: {name} not found in DemoRegistry.kt")
    return re.findall(r'"([^"]+)"|DemoCategory\.(\w+)', m.group(1))


def demo_ids(ar: bool = True) -> list[str]:
    registry = (DEMO / "DemoRegistry.kt").read_text()
    categories = {c for _, c in kotlin_set(registry, "AR_CATEGORIES") if c}
    outside = {i for i, _ in kotlin_set(registry, "AR_DEMOS_OUTSIDE_AR_SECTIONS") if i}
    ids = []
    for fragment in sorted((DEMO / "fragments").glob("*.kt")):
        text = fragment.read_text()
        demo_id = re.search(r'\bid\s*=\s*"([^"]+)"', text)
        category = re.search(r"category\s*=\s*DemoCategory\.(\w+)", text)
        if not demo_id:
            continue
        is_ar = bool(category) and category.group(1) in categories or demo_id.group(1) in outside
        if is_ar == ar:
            ids.extend(REPLAY_MODE_LAUNCHES.get(demo_id.group(1), [demo_id.group(1)]))
    if len(ids) < 10:
        sys.exit(f"ar-demo-ids: only {len(ids)} demos found — the registry format changed?")
    return ids


def main() -> None:
    ids = demo_ids(ar="--not-ar" not in sys.argv)
    if len(sys.argv) == 3 and sys.argv[1] == "--shards":
        n = max(1, int(sys.argv[2]))
        groups = [ids[i::n] for i in range(n)]
        print(json.dumps([{"shard": f"{i + 1}/{n}", "demos": ",".join(g)}
                          for i, g in enumerate(groups) if g]))
    else:
        print(",".join(ids))


if __name__ == "__main__":
    main()

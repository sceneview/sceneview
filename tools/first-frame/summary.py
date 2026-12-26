#!/usr/bin/env python3
"""summary.py <trials.jsonl | logcat>… — the trials of FirstFrameBenchmark as a Markdown table.

Reads the JSON lines of tools/first-frame/trials.sh, or a logcat with the test's `FirstFrame` lines.

One row per scenario, model and mode: the median over its trials and, in brackets, the lowest and
the highest. `first` counts the trials that ran first for their model on that emulator boot.
"""
import collections
import json
import statistics
import sys

COLUMNS = ["shownMs", "completeMs", "heldMs", "missedFrames", "mainHeldMs", "mainMissedFrames"]


def cell(values):
    if not values:
        return "-"
    return f"{statistics.median(values):.0f} [{min(values):.0f}–{max(values):.0f}]"


def main(paths):
    trials = []
    for path in paths:
        with open(path) as lines:
            for line in lines:
                start = line.find('{"')
                if start >= 0 and '"scenario"' in line:
                    trials.append(json.loads(line[start:]))
    if not trials:
        print("No trial.")
        return
    gpus = sorted({json.dumps(t.get("gpu", {}), sort_keys=True) for t in trials})
    print("GPU: " + "; ".join(gpus))
    print()
    groups = collections.defaultdict(list)
    for trial in trials:
        groups[(trial["scenario"], trial["model"].split("/")[-1], trial["shaders"])].append(trial)
    print("| scenario | model | shaders | trials (first) | " + " | ".join(COLUMNS) + " |")
    print("|---|---|---|---|" + "---|" * len(COLUMNS))
    for (scenario, model, shaders), group in sorted(groups.items()):
        done = [t for t in group if t.get("complete")]
        first = sum(1 for t in group if t.get("order") == 1)
        cells = [cell([t[column] for t in done]) for column in COLUMNS]
        print(f"| {scenario} | {model} | {shaders} | {len(done)}/{len(group)} ({first}) | " + " | ".join(cells) + " |")


if __name__ == "__main__":
    main(sys.argv[1:])

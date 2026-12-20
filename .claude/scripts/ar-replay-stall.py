#!/usr/bin/env python3
"""Why did an AR replay shard stop answering, and may it be replayed once?

Usage: ar-replay-stall.py <logcat> <instrumentation output of the shard> <shard json> <out json>

Android ends an instrumented process at its first 5 s input timeout. The harness logs where the
main thread was (ReplayMainThreadWatch). Exit 0: replay the shard once. Exit 1: keep the result.
<out json> is written for every input timeout, retried or not.

Only one cause is replayed: the main thread was inside ARCore's own native `Session.pause()`.
On a Pixel 4a it returns within 66 ms, CPU saturated included; the CI guest commonly needs up to
2 s and once needed more than 5 s (run 50609847611). A block anywhere else, a crash, a result
already red, or a stack that was not captured keeps its result.
"""
import json
import re
import sys

ARCORE_PAUSE = "com.google.ar.core.Session.nativePause"


def stuck_at(logcat):
    """Frames of the main thread when the last test process stopped answering, innermost first."""
    pid, frames = None, None
    for line in logcat:
        started = re.match(r"\S+ \S+\s+(\d+)\s+\d+ \w TestRunner\s*: run started", line)
        if started:
            pid, frames = started.group(1), None
            continue
        stall = re.match(r"\S+ \S+\s+(\d+)\s+\d+ \w ARReplayStall\s*: main thread (blocked|back)(?: \d+ ms at (.*))?",
                         line)
        if stall and stall.group(1) == pid:
            frames = stall.group(3).strip().split(" < ") if stall.group(3) else None
    return frames


def main(logcat_path, instrumentation_path, shard_path, out_path):
    with open(instrumentation_path, errors="replace") as f:
        if "shortMsg=keyDispatchingTimedOut" not in f.read():
            return 1
    with open(shard_path) as f:
        shard = json.load(f)
    with open(logcat_path, errors="replace") as f:
        frames = stuck_at(f)
    red = [d.get("key") for d in shard.get("demos", []) if d.get("verdict") in ("crashed", "failed")]
    in_pause = bool(frames) and ARCORE_PAUSE in frames
    retry = in_pause and not red and bool(shard.get("inProgress"))
    with open(out_path, "w") as f:
        json.dump({"key": shard.get("inProgress"), "stuckAt": frames, "arcorePause": in_pause,
                   "retried": retry}, f, indent=2)
    where = " < ".join(frames[:6]) if frames else "stack not captured"
    print(f"[ar-replay-qa] the app stopped answering for 5 s during {shard.get('inProgress')}: {where}")
    return 0 if retry else 1


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))

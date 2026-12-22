#!/usr/bin/env python3
"""Why did an AR replay shard stop answering, and may it be replayed once?

Usage: ar-replay-stall.py <logcat> <logcat offset> <instrumentation output> <shard json> <out json>

Android ends an instrumented process at its first 5 s input timeout. The harness logs where the
main thread was (ReplayMainThreadWatch). Exit 0: the shard may be replayed once. Exit 1: keep the
result. <out json> is written for every input timeout. The offset is the size of the logcat when
this `am instrument` started, so an earlier shard's stack can never be read as this one's.

Only one cause may be replayed: during the whole block, every stack was inside ARCore's own native
`Session.pause()`. On a Pixel 4a it returns within 66 ms, CPU saturated included; the CI guest
commonly needs up to 2 s and once needed more than 5 s (run 50609847611). A block anywhere else, a
crash, a stack that was not captured, or any demo of the shard already graded as something else
than a clean replay keeps its result.
"""
import json
import re
import sys

ARCORE_PAUSE = "com.google.ar.core.Session.nativePause"
LINE = re.compile(r"\S+ \S+\s+(\d+)\s+\d+ \w (TestRunner|ARReplayStall)\s*: (.*)")


def last_block(lines):
    """Distinct stacks of the main thread's last block, oldest first, frames innermost first."""
    pid, stacks = None, []
    for line in lines:
        match = LINE.match(line)
        if not match:
            continue
        line_pid, tag, text = match.groups()
        if tag == "TestRunner":
            if text.startswith("run started"):
                pid, stacks = line_pid, []
        elif line_pid == pid:
            blocked = re.match(r"main thread blocked \d+ ms at (.*)", text)
            if not blocked:
                stacks = []
            elif blocked.group(1).strip().split(" < ") not in stacks:
                stacks.append(blocked.group(1).strip().split(" < "))
    return stacks


def main(logcat_path, offset, instrumentation_path, shard_path, out_path):
    with open(instrumentation_path, errors="replace") as f:
        if "shortMsg=keyDispatchingTimedOut" not in f.read():
            return 1
    with open(shard_path) as f:
        shard = json.load(f)
    with open(logcat_path, "rb") as f:
        f.seek(int(offset))
        stacks = last_block(f.read().decode(errors="replace").splitlines())
    in_pause = bool(stacks) and all(ARCORE_PAUSE in frames for frames in stacks)
    clean = all(d.get("verdict") in ("replayed", "alive") for d in shard.get("demos", []))
    retry = in_pause and clean and bool(shard.get("inProgress"))
    where = ", then ".join(" < ".join(frames[:4]) for frames in stacks) or "stack not captured"
    with open(out_path, "w") as f:
        json.dump({"key": shard.get("inProgress"), "where": where, "stacks": stacks,
                   "arcorePause": in_pause, "retried": retry}, f, indent=2)
    print(f"[ar-replay-qa] the app stopped answering for 5 s during {shard.get('inProgress')}: {where}")
    return 0 if retry else 1


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))

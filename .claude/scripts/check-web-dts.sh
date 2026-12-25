#!/usr/bin/env bash
# Keeps the hand-written typings (sceneview-web/sceneview-web.d.ts, shipped to npm) in step with
# the Kotlin/JS classes: the public members of each class below must be the members of its
# TypeScript interface, both ways, `@JsName` included (#2736).
#
# The top-level exports are checked by sceneview-web/npm/package.test.mjs. Parameters and types
# are not checked. Kotlin cannot generate this file: Main.kt builds the `sceneview` namespace at
# runtime.
#
# Usage: bash .claude/scripts/check-web-dts.sh
# Exit: 0 in step, 1 drift, 2 missing file.
exec python3 - "$(dirname "${BASH_SOURCE[0]}")/../../sceneview-web" <<'PY'
import re
import sys
from pathlib import Path

WEB = Path(sys.argv[1])
KOTLIN = WEB / "src/jsMain/kotlin/io/github/sceneview/web"
PAIRS = [  # Kotlin file, class, TypeScript interface
    ("SceneViewJS.kt", "SceneViewJS", "SceneViewer"),
    ("NodeHandle.kt", "NodeHandle", "NodeHandle"),
    ("haptic/SceneViewHaptic.kt", "SceneViewHaptic", "SceneViewHaptic"),
]
# A public member starts at 4 spaces; `@JsName("x")` right above it gives its JavaScript name.
MEMBER = re.compile(r'(?:^ *@JsName\("(\w+)"\)\n(?:^ *(?://|/\*|\*).*\n|^\s*\n)*)?'
                    r"^    (?:override )?(?:public )?(?:fun|val|var) (\w+)", re.M)


def body(text, start):
    """The block that opens at `start`, up to its closing brace in the first column."""
    opening = re.search(start, text, re.M)
    return text[opening.end():].split("\n}", 1)[0] if opening else ""


def main():
    try:
        typings = (WEB / "sceneview-web.d.ts").read_text(encoding="utf-8")
        sources = {f: (KOTLIN / f).read_text(encoding="utf-8") for f, _, _ in PAIRS}
    except FileNotFoundError as error:
        print(f"check-web-dts: {error}", file=sys.stderr)
        return 2
    drift = []
    for file, cls, interface in PAIRS:
        kotlin = {js or name for js, name in MEMBER.findall(body(sources[file], rf"(^|\s)class {cls}\b.*$"))}
        ts = set(re.findall(r"^  (?:readonly )?(\w+)\??[(:]", body(typings, rf"^export interface {interface} \{{$"), re.M))
        drift += [f"public in {file} but missing from interface {interface}: {m}" for m in sorted(kotlin - ts)]
        drift += [f"in interface {interface} but not public in {file}: {m}" for m in sorted(ts - kotlin)]
        if not kotlin or not ts:
            drift.append(f"no member found for {cls} or {interface}: renamed?")
        print(f"  {interface}: {len(kotlin)} Kotlin members, {len(ts)} TypeScript members")
    print(*(f"[FAIL] {d}" for d in drift), sep="\n", end="\n" if drift else "")
    return int(bool(drift))


sys.exit(main())
PY

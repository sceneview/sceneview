#!/usr/bin/env bash
# Checks the agent skills (agents/sceneview, -ios, -web) against the library source. Run by
# hand before each plugin release (agents/REGISTRY.md): no workflow calls it.
#   1. every SKILL.md has a frontmatter with a sane `last-updated` (warns after 180 days)
#   2. every `XxxNode`, `rememberXxx`, `LightManager.Type.X` and `xLoader.createXxx` of the
#      Android skill's code blocks exists in the source or in llms.txt
#   3. every demo or source file a skill names exists
#   4. every skill has an executable install script
#
# Usage: bash .claude/scripts/check-sceneview-skill.sh [--quiet]    (--quiet: failures only)
# Exit: 0 passed, 1 at least one failure, 2 bad argument or no python3.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
case "${1:-}" in ""|--quiet) ;; *) echo "usage: check-sceneview-skill.sh [--quiet]" >&2; exit 2 ;; esac
command -v python3 > /dev/null || { echo "[check-sceneview-skill] python3 required" >&2; exit 2; }

python3 - "${1:-}" <<'PY'
import datetime
import os
import re
import sys
from pathlib import Path

quiet, failures = sys.argv[1] == "--quiet", 0


def report(ok, text, missing=()):
    global failures
    failures += not ok
    if not ok or not quiet:
        print(f"  {'✓' if ok else '✗'} {text}", *(f"\n    - {m}" for m in missing), sep="")


def texts(skill):
    return {md: md.read_text(encoding="utf-8") for md in Path("agents", skill).rglob("*.md")}


SKILLS = sorted(p.parent.name for p in Path("agents").glob("sceneview*/SKILL.md"))
for skill in SKILLS:
    text = Path("agents", skill, "SKILL.md").read_text(encoding="utf-8")
    front = re.match(r"---\n(.*?)\n---\n", text, re.S)
    front = front[1] if front else ""
    lacking = [k for k in ("name:", "description:", "metadata:") if k not in front]
    date = re.search(r"last-updated:\s*['\"]?(\d{4}-\d{2}-\d{2})", front)
    age = (datetime.date.today() - datetime.date.fromisoformat(date[1])).days if date else -1
    report(not lacking and age >= 0, f"{skill}: frontmatter, last-updated {date[1] if date else 'missing'}"
           + (" (consider a refresh)" if age > 180 else ""), lacking)

identifiers = {}
for md, text in texts("sceneview").items():
    for block in re.findall(r"```[a-zA-Z]*\n(.*?)```", text, re.S):
        for name in re.findall(r"\b([A-Z][A-Za-z0-9]*Node|remember[A-Z][A-Za-z0-9]+)\b"
                               r"|\bLightManager\.Type\.([A-Z][A-Z_]+)\b"
                               r"|\b\w+Loader\.((?:create|load)[A-Z]\w+)\b", block):
            identifiers["".join(name)] = md
roots = ["sceneview/src", "arsceneview/src", "sceneview-core/src", "samples/common/src", "samples/android-demo/src"]
source = Path("llms.txt").read_text(encoding="utf-8") + "".join(
    f.read_text(encoding="utf-8") for root in roots for f in Path(root).rglob("*.kt"))
words = set(re.findall(r"\w+", source))
report(set(identifiers) <= words, f"{len(identifiers)} API identifiers looked up in the source",
       [f"{i}, cited in {md}" for i, md in sorted(identifiers.items()) if i not in words])

for skill, pattern, folder, glob in (
    ("sceneview", r"\b([A-Z]\w*Demo\.kt)\b|/demo/demos/([A-Z]\w+\.kt)",
     "samples/android-demo/src/main/java/io/github/sceneview/demo/demos", "*.kt"),
    ("sceneview-ios", r"\b([A-Z]\w*Demo\.swift)\b", "samples/ios-demo/SceneViewDemo/Views/Demos", "**/*.swift"),
    ("sceneview-web", r"`([A-Za-z]\w*\.kt)`", "sceneview-web/src/jsMain", "**/*.kt"),
):
    named = {m[m.lastindex] for text in texts(skill).values() for m in re.finditer(pattern, text)}
    missing = named - {f.name for f in Path(folder).glob(glob)}
    report(not missing, f"{skill}: {len(named)} files named, looked up in {folder}", sorted(missing))

for skill in SKILLS:
    script = f".claude/scripts/install-{skill}-skill.sh"
    report(os.access(script, os.X_OK), f"{script} is executable")

print(f"Skill check failed: {failures} failure(s)" if failures else "Skill check passed")
sys.exit(failures > 0)
PY

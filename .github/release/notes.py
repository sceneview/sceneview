#!/usr/bin/env python3
"""Prints the CHANGELOG.md section of a version, cut to what a GitHub release accepts.

notes.py <X.Y.Z> [<changelog>]

.github/release/intro/<X.Y.Z>.md, when there is one, comes first: watchers get the notes by mail as the
release goes out, and a changelog alone does not say what is new.
"""
import re
import sys
from pathlib import Path

LIMIT = 125_000


def notes(changelog, version, intro=""):
    match = re.search(rf"^## v{re.escape(version)}(?: [^\n]*)?\n(.*?)(?=^## |\Z)", changelog, re.M | re.S)
    if not match or not match[1].strip():
        sys.exit(f"::error::CHANGELOG.md has no section for {version}")
    text = intro + match[1].strip() + "\n"
    link = f"https://github.com/sceneview/sceneview/blob/v{version}/CHANGELOG.md"
    more = f"\nThe rest of the notes is in [CHANGELOG.md]({link}): a GitHub release holds {LIMIT:,} characters.\n"
    if len(text) > LIMIT:
        text = text[: LIMIT - len(more)].rsplit("\n", 1)[0] + "\n" + more
    return text


if __name__ == "__main__":
    with open(sys.argv[2] if len(sys.argv) > 2 else "CHANGELOG.md", encoding="utf-8") as file:
        intro = Path(__file__).parent / "intro" / f"{sys.argv[1]}.md"
        sys.stdout.write(notes(file.read(), sys.argv[1], intro.read_text("utf-8") if intro.exists() else ""))

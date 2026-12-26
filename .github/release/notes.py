#!/usr/bin/env python3
"""Prints the CHANGELOG.md section of a version, cut to what a GitHub release accepts.

notes.py <X.Y.Z> [<changelog>]
"""
import re
import sys

LIMIT = 125_000


def notes(changelog, version):
    match = re.search(rf"^## v{re.escape(version)}(?: [^\n]*)?\n(.*?)(?=^## |\Z)", changelog, re.M | re.S)
    if not match or not match[1].strip():
        sys.exit(f"::error::CHANGELOG.md has no section for {version}")
    text = match[1].strip() + "\n"
    link = f"https://github.com/sceneview/sceneview/blob/v{version}/CHANGELOG.md"
    more = f"\nThe rest of the notes is in [CHANGELOG.md]({link}): a GitHub release holds {LIMIT:,} characters.\n"
    if len(text) > LIMIT:
        text = text[: LIMIT - len(more)].rsplit("\n", 1)[0] + "\n" + more
    return text


if __name__ == "__main__":
    with open(sys.argv[2] if len(sys.argv) > 2 else "CHANGELOG.md", encoding="utf-8") as file:
        sys.stdout.write(notes(file.read(), sys.argv[1]))

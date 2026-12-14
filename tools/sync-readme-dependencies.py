#!/usr/bin/env python3
"""Check or regenerate the README dependency summary from the version catalog."""
import argparse
import re
from pathlib import Path


def sync(root, fix=False):
    catalog = (root / "gradle/libs.versions.toml").read_text()
    versions = {}
    for key in ("filament", "arCore", "composeBom", "kotlin"):
        match = re.search(rf'^{key} = "([^"]+)"$', catalog, re.M)
        if not match:
            raise ValueError(f"Missing version catalog key: {key}")
        versions[key] = match[1]
    path = root / "README.md"
    source = path.read_text()
    pattern = r"(<!-- BEGIN GENERATED README DEPENDENCIES -->\n).*?(\n<!-- END GENERATED README DEPENDENCIES -->)"
    if len(re.findall(pattern, source, re.S)) != 1:
        raise ValueError("README dependency markers must appear exactly once")
    line = (f"Android builds with Filament {versions['filament']}, ARCore {versions['arCore']}, "
            f"Compose BOM {versions['composeBom']} and Kotlin {versions['kotlin']}.")
    expected = re.sub(pattern, lambda m: m[1] + line + m[2], source, flags=re.S)
    if expected == source:
        print("README dependency summary is up to date")
        return True
    if fix:
        path.write_text(expected)
        print("Updated README dependency summary")
        return True
    print("README dependency summary is stale; run python3 tools/sync-readme-dependencies.py --fix")
    return False


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fix", action="store_true")
    args = parser.parse_args()
    raise SystemExit(0 if sync(Path(__file__).resolve().parents[1], args.fix) else 1)

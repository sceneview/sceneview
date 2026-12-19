"""Update the published Dokka archive in a Pages checkout before a release push."""

import argparse
from pathlib import Path
import re
import shutil


KEEP_MINORS = 3
VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+")


def publish(site, version, sceneview, arsceneview):
    if not VERSION.fullmatch(version):
        raise ValueError(f"Expected a numeric release version, got {version!r}")
    modules = {"sceneview": sceneview, "arsceneview": arsceneview}
    for source in modules.values():
        if not (source / "index.html").is_file():
            raise ValueError(f"Missing Dokka output in {source}")

    archive = site / "api" / "sceneview"
    if archive.parent.is_symlink() or archive.is_symlink():
        raise ValueError(f"Refusing to follow a symlink to {archive}")
    snapshot = archive / version
    if snapshot.exists():
        shutil.rmtree(snapshot)
    for module, source in modules.items():
        shutil.copytree(source, snapshot / module)

    # A patch replaces its predecessor without displacing another minor line.
    versions = []
    for path in archive.iterdir():
        if VERSION.fullmatch(path.name) and not path.is_symlink() and path.is_dir():
            versions.append((tuple(map(int, path.name.split("."))), path))
    versions.sort(reverse=True)
    kept = set()
    for number, path in versions:
        minor = number[:2]
        if minor in kept or len(kept) == KEEP_MINORS:
            print(f"Removing Dokka {path.name}")
            shutil.rmtree(path)
        else:
            kept.add(minor)

    # Replaying an older tag must never roll latest back.
    newest = versions[0][1]
    latest = archive / "latest"
    if latest.exists():
        shutil.rmtree(latest)
    shutil.copytree(newest, latest, symlinks=True)
    print(f"Latest Dokka version: {newest.name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("site", type=Path)
    parser.add_argument("version")
    parser.add_argument("sceneview", type=Path)
    parser.add_argument("arsceneview", type=Path)
    args = parser.parse_args()
    publish(args.site, args.version, args.sceneview, args.arsceneview)

"""Materialise the pinned Explorer GLB under an Android generated assets directory."""

import hashlib
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile


ASSET = "models/meshy-voyage-explorer-animated.glb"
RELEASE = "https://github.com/sceneview/sceneview-meshy-ar/releases/download/guide-media-2026-12"
SIZE = 11_840_980
SHA256 = "608fd51456124c1ae9ab4cc3a5b103ba73dba798391d0eaf1e0e84e9b7fb77ab"


def verified(path: Path) -> bool:
    if not path.is_file() or path.stat().st_size != SIZE:
        return False
    with path.open("rb") as source:
        if source.read(12) != struct.pack("<4sII", b"glTF", 2, SIZE):
            return False
        source.seek(0)
        digest = hashlib.sha256()
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
        return digest.hexdigest() == SHA256


def fetch(output_dir: Path) -> None:
    destination = output_dir / ASSET
    if verified(destination):
        return
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="explorer-", dir=output_dir) as work:
        temporary = Path(work) / destination.name
        subprocess.run(
            ["curl", "-fsSL", "--retry", "4", "--retry-delay", "2", "--retry-all-errors",
             "--max-filesize", str(SIZE), "-o", str(temporary), f"{RELEASE}/{destination.name}"],
            check=True,
        )
        if not verified(temporary):
            raise SystemExit(f"Explorer release asset failed GLB or SHA-256 verification: {destination.name}")
        os.replace(temporary, destination)
    print(f"Bundled {ASSET} ({SIZE:,} bytes, SHA-256 verified)")


if __name__ == "__main__":
    fetch(Path(sys.argv[1]))

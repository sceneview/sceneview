"""Builds a trimmed ABI-specific APK keeping only assets needed by the 4.89 A05s QA runs."""
from __future__ import annotations

import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

KEEP_MODELS = {
    "assets/models/dji_mavic_3_v2.glb",
    "assets/models/khronos_car_concept.glb",
    "assets/models/moto_helmet_v2.glb",
    "assets/models/phoenix_bird.glb",
}
KEEP_SPLATS = {
    "assets/splats/raccoon_family.spz",
}
KEEP_ENV_FILES = {
    "assets/environments/outdoor_cloudy_2k.hdr",
    "assets/environments/sky_on_fire_2k.hdr",
    "assets/environments/studio_showroom_light_2k.hdr",
    "assets/environments/studio_showroom_dark_2k.hdr",
    "assets/environments/studio_2k.hdr",
    "assets/environments/studio_warm_2k.hdr",
}
DROP_ASSET_PREFIXES = (
    "assets/audio/",
    "assets/mediapipe/",
    "assets/rerun/",
    "assets/procedural/",
    "assets/augmented_images/",
    "assets/ar-recordings/",
    "assets/previews/",
    "assets/mlkit",
)
DROP_ASSET_EXACT = {
    "assets/CHANGELOG.md",
}
DROP_LIB_SUBSTRINGS = (
    "libmediapipe",
    "libmlkit",
    "libLiteRt",
)
DROP_SIGN_SUFFIXES = (".SF", ".RSA", ".DSA", ".EC")


def should_drop(name: str, keep_abi: str) -> bool:
    if name == "META-INF/MANIFEST.MF":
        return True
    if name.startswith("META-INF/") and name.endswith(DROP_SIGN_SUFFIXES):
        return True
    if name.startswith("lib/"):
        parts = name.split("/")
        if len(parts) < 3 or parts[1] != keep_abi:
            return True
        if any(s in parts[-1] for s in DROP_LIB_SUBSTRINGS):
            return True
        return False
    if name in DROP_ASSET_EXACT or name.startswith(DROP_ASSET_PREFIXES):
        return True
    if name.startswith("assets/") and name.endswith(".task"):
        return True
    if name.startswith("assets/models/"):
        return name not in KEEP_MODELS
    if name.startswith("assets/splats/"):
        return name not in KEEP_SPLATS
    if name.startswith("assets/environments/"):
        if name.startswith("assets/environments/neutral/"):
            return False
        return name not in KEEP_ENV_FILES
    return False


def main() -> None:
    if len(sys.argv) != 4:
        raise SystemExit("Usage: slim_apk.py <input.apk> <keep_abi> <out_unsigned.zip>")
    src = Path(sys.argv[1])
    keep_abi = sys.argv[2]
    dst = Path(sys.argv[3])
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)

    with zipfile.ZipFile(dst, "r") as zf:
        names = zf.namelist()
    to_drop = [n for n in names if should_drop(n, keep_abi)]
    kept = set(names) - set(to_drop)

    required = KEEP_MODELS | KEEP_SPLATS | KEEP_ENV_FILES
    missing = sorted(r for r in required if r not in kept)
    if missing:
        raise SystemExit(f"Missing required assets before slimming: {missing}")
    if not any(n.startswith("assets/environments/neutral/") for n in kept):
        raise SystemExit("Missing assets/environments/neutral/ entries")
    if not any(n.startswith(f"lib/{keep_abi}/") for n in kept):
        raise SystemExit(f"Missing native libs for ABI {keep_abi}")

    # Batch zip -d calls so existing STORED entries (.so, resources.arsc) keep alignment attributes.
    batch_size = 80
    for i in range(0, len(to_drop), batch_size):
        batch = to_drop[i : i + batch_size]
        subprocess.run(["zip", "-q", "-d", str(dst), *batch], check=True)

    # Recompress classes*.dex at -9 cleanly for minimal APK size without touching .so/.arsc storage.
    dex_names = sorted(n for n in kept if n.startswith("classes") and n.endswith(".dex"))
    if dex_names:
        with tempfile.TemporaryDirectory() as tmp:
            subprocess.run(["unzip", "-q", str(dst), *dex_names, "-d", tmp], check=True)
            subprocess.run(["zip", "-q", "-9", str(dst.resolve()), *dex_names], cwd=tmp, check=True)

    print(
        f"Slimmed {dst.name} ({keep_abi}): kept {len(kept)}/{len(names)} entries, "
        f"size={dst.stat().st_size / (1024 * 1024):.1f} MiB"
    )


if __name__ == "__main__":
    main()

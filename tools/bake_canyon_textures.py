#!/usr/bin/env python3
"""Pack Poly Haven CC0 sandstone photogrammetry into a single sRGB+normal detail map for Canyon Flight.

Source (CC0 1.0, Rob Tuytel):
    https://polyhaven.com/a/sandstone_cracks (`sandstone_cracks_diff_1k.jpg`, `sandstone_cracks_nor_gl_1k.jpg`)

Run via:
    blender --background --python tools/bake_canyon_textures.py -- \
        --diffuse <sandstone_cracks_diff_1k.jpg> \
        --normal <sandstone_cracks_nor_gl_1k.jpg>

Outputs under samples/android-demo/src/main/assets/textures/:
  - canyon_sandstone_detail.png (512x512 opaque RGBA: sRGB-encoded tangent normal XY + high-pass crack detail B)
"""
from __future__ import annotations

import argparse
from pathlib import Path
import sys
import bpy
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "samples/android-demo/src/main/assets/textures"


def load_raw_image(path: Path) -> np.ndarray:
    """Load an image as raw normalized [0..1] pixels without color-space conversion."""
    img = bpy.data.images.load(str(path.resolve()))
    w, h = img.size
    img.colorspace_settings.name = "Non-Color"
    arr = np.asarray(img.pixels[:], dtype=np.float32).reshape(h, w, 4)
    bpy.data.images.remove(img)
    return arr


def linear_to_srgb(x: np.ndarray) -> np.ndarray:
    """IEC 61966-2-1 linear->sRGB curve so GPU SRGB8_A8 decodes directly to linear data."""
    c = np.clip(x, 0.0, 1.0)
    return np.where(c <= 0.0031308, 12.92 * c, 1.055 * np.power(np.maximum(c, 1e-8), 1.0 / 2.4) - 0.055)


def pack_sandstone_detail(diff_path: Path, normal_path: Path) -> None:
    """Pack centered 512x512 normal XY + FFT high-pass luminance detail with opaque A = 1.0."""
    nor = load_raw_image(normal_path).reshape(512, 2, 512, 2, 4).mean(axis=(1, 3))
    nx = nor[..., 0] * 2.0 - 1.0
    ny = nor[..., 1] * 2.0 - 1.0
    nx = np.clip(nx - nx.mean(), -0.95, 0.95)
    ny = np.clip(ny - ny.mean(), -0.95, 0.95)

    diff = load_raw_image(diff_path).reshape(512, 2, 512, 2, 4).mean(axis=(1, 3))[..., :3]
    diff_lin = np.where(diff <= 0.04045, diff / 12.92, ((diff + 0.055) / 1.055) ** 2.4)
    luma = 0.2126 * diff_lin[..., 0] + 0.7152 * diff_lin[..., 1] + 0.0722 * diff_lin[..., 2]

    freq = np.fft.rfft2(luma)
    ky = np.fft.fftfreq(512)[:, None]
    kx = np.fft.rfftfreq(512)[None, :]
    high_pass = 1.0 - np.exp(-(kx * kx + ky * ky) / (2.0 * (6.0 / 512.0) ** 2))
    detail_hp = np.fft.irfft2(freq * high_pass, s=(512, 512))
    detail_norm = np.clip(0.86 + (detail_hp / max(float(luma.mean()), 1e-4)) * 0.72, 0.25, 1.0)

    rgb_srgb = linear_to_srgb(np.stack([nx * 0.5 + 0.5, ny * 0.5 + 0.5, detail_norm], axis=-1))
    rgba = np.concatenate([rgb_srgb, np.ones((512, 512, 1), dtype=np.float32)], axis=-1).astype(np.float32)

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    out_path = OUT_DIR / "canyon_sandstone_detail.png"
    out_img = bpy.data.images.new("canyon_sandstone_detail", width=512, height=512, alpha=True)
    out_img.colorspace_settings.name = "Non-Color"
    out_img.pixels = rgba.ravel().tolist()
    out_img.filepath_raw = str(out_path.resolve())
    out_img.file_format = "PNG"
    out_img.save()
    bpy.data.images.remove(out_img)


def main() -> None:
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    parser = argparse.ArgumentParser()
    parser.add_argument("--diffuse", type=Path, required=True)
    parser.add_argument("--normal", type=Path, required=True)
    args = parser.parse_args(argv)
    pack_sandstone_detail(args.diffuse, args.normal)


if __name__ == "__main__":
    main()

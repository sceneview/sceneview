#!/usr/bin/env python3
"""Bake 1024x1024 Navajo sandstone strata + Poly Haven CC0 `sandstone_cracks` texture for Canyon Flight.

Source (CC0 1.0, Rob Tuytel):
    https://polyhaven.com/a/sandstone_cracks (`sandstone_cracks_diff_1k.jpg`, `sandstone_cracks_nor_gl_1k.jpg`)

Run via:
    blender --background --python tools/bake_canyon_textures.py -- \
        --diffuse <sandstone_cracks_diff_1k.jpg> \
        --normal <sandstone_cracks_nor_gl_1k.jpg>

Outputs under samples/android-demo/src/main/assets/textures/:
  - canyon_rock_strata.png (1024x1024 opaque sRGB: Navajo stratigraphy modulated by photographed rock grain)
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


def tile_bilinear(src: np.ndarray, tx: float, ty: float, w: int = 1024, h: int = 1024) -> np.ndarray:
    """Resample a tileable 2D field at `tx x ty` physical repeats."""
    ux = (np.linspace(0.0, tx, w, endpoint=False) % 1.0) * src.shape[1]
    vy = (np.linspace(0.0, ty, h, endpoint=False) % 1.0) * src.shape[0]
    ix = np.floor(ux).astype(np.int32)
    iy = np.floor(vy).astype(np.int32)
    fx = (ux - ix)[None, :]
    fy = (vy - iy)[:, None]
    nx_i = (ix + 1) % src.shape[1]
    ny_i = (iy + 1) % src.shape[0]
    return (
        (1.0 - fy) * ((1.0 - fx) * src[iy[:, None], ix[None, :]] + fx * src[iy[:, None], nx_i[None, :]])
        + fy * ((1.0 - fx) * src[ny_i[:, None], ix[None, :]] + fx * src[ny_i[:, None], nx_i[None, :]])
    )


def linear_to_srgb(x: np.ndarray) -> np.ndarray:
    """IEC 61966-2-1 linear->sRGB curve for opaque SRGB8_A8 asset loading."""
    c = np.clip(x, 0.0, 1.0)
    return np.where(c <= 0.0031308, 12.92 * c, 1.055 * np.power(np.maximum(c, 1e-8), 1.0 / 2.4) - 0.055)


def bake_strata_with_sandstone_photo(diff_path: Path, normal_path: Path) -> None:
    """Blend sweeping Navajo strata with square-tiled real photographed sandstone detail."""
    diff = load_raw_image(diff_path)[..., :3]
    sh, sw, _ = diff.shape
    diff_lin = np.where(diff <= 0.04045, diff / 12.92, ((diff + 0.055) / 1.055) ** 2.4)
    luma = 0.2126 * diff_lin[..., 0] + 0.7152 * diff_lin[..., 1] + 0.0722 * diff_lin[..., 2]

    freq = np.fft.rfft2(luma)
    ky = np.fft.fftfreq(sh)[:, None]
    kx = np.fft.rfftfreq(sw)[None, :]
    high_pass = 1.0 - np.exp(-(kx * kx + ky * ky) / (2.0 * (8.0 / sw) ** 2))
    detail = np.fft.irfft2(freq * high_pass, s=(sh, sw)) / max(float(luma.mean()), 1e-4)

    nor = load_raw_image(normal_path)
    ny = nor[..., 1] * 2.0 - 1.0
    ny -= ny.mean()

    d_sq = 0.72 * tile_bilinear(detail, 3.0, 14.0) + 0.36 * tile_bilinear(detail, 1.0, 5.0)
    ny_sq = tile_bilinear(ny, 3.0, 14.0)

    w = h = 1024
    v = np.linspace(1.0, 0.0, h, endpoint=False)[:, None]
    u = np.linspace(0.0, 2.0 * np.pi, w, endpoint=False)[None, :]
    bed_v = np.clip(v + 0.004 * np.sin(u * 2.0 + v * 18.0) + 0.002 * np.cos(u * 5.0 - v * 32.0), 0.0, 1.0)

    stops = np.array([
        [0.000, 146, 74, 42],
        [0.055, 206, 114, 64],
        [0.145, 226, 126, 62],
        [0.240, 240, 174, 108],
        [0.320, 202, 92, 46],
        [0.425, 232, 134, 66],
        [0.530, 246, 198, 138],
        [0.625, 210, 98, 48],
        [0.745, 236, 144, 78],
        [0.865, 226, 136, 76],
        [1.000, 246, 194, 134],
    ], dtype=np.float64)
    r = np.interp(bed_v, stops[:, 0], stops[:, 1]) / 255.0
    g = np.interp(bed_v, stops[:, 0], stops[:, 2]) / 255.0
    b = np.interp(bed_v, stops[:, 0], stops[:, 3]) / 255.0
    lam = 0.045 * np.sin(bed_v * 140.0 + np.sin(u * 3.0) * 1.5) + 0.030 * np.sin(bed_v * 310.0 - np.cos(u * 2.0))
    base_srgb = np.clip(np.stack([r, g, b], axis=-1), 0.0, 1.0)
    base_lin = np.where(base_srgb <= 0.04045, base_srgb / 12.92, ((base_srgb + 0.055) / 1.055) ** 2.4)

    shade_mod = np.clip(1.0 + lam + d_sq * 1.10 - ny_sq * 0.25, 0.48, 1.18)
    lit_lin = np.clip(base_lin * shade_mod[..., None], 0.0, 1.0)

    rgba = np.concatenate([linear_to_srgb(lit_lin), np.ones((h, w, 1), dtype=np.float32)], axis=-1).astype(np.float32)
    flipped = np.ascontiguousarray(np.flipud(np.clip(rgba, 0.0, 1.0)))

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    out_path = OUT_DIR / "canyon_rock_strata.png"
    img = bpy.data.images.new(out_path.name, width=w, height=h, alpha=True, float_buffer=False)
    img.colorspace_settings.name = "Non-Color"
    img.pixels.foreach_set(flipped.ravel())
    img.filepath_raw = str(out_path.resolve())
    img.file_format = "PNG"
    scene = bpy.context.scene
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "8"
    scene.render.image_settings.compression = 100
    img.save()
    bpy.data.images.remove(img)


def main() -> None:
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    parser = argparse.ArgumentParser()
    parser.add_argument("--diffuse", type=Path, required=True)
    parser.add_argument("--normal", type=Path, required=True)
    args = parser.parse_args(argv)
    bake_strata_with_sandstone_photo(args.diffuse, args.normal)


if __name__ == "__main__":
    main()

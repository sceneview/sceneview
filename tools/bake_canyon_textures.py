#!/usr/bin/env python3
"""Bake CC0-1.0 seamless sandstone and river-shore PBR textures using Blender.

Run via:
    blender --background --python tools/bake_canyon_textures.py

Outputs under samples/android-demo/src/main/assets/textures/:
  - canyon_rock_strata.png   (256x1024 sRGB+A: Navajo sandstone strata RGB + erosion hardness A)
"""
from __future__ import annotations

import math
from pathlib import Path
import bpy
import numpy as np
from mathutils import Vector, noise

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "samples/android-demo/src/main/assets/textures"


def save_rgba_png(path: Path, rgba_float: np.ndarray, colorspace: str) -> None:
    """Save a (H, W, 4) float32 [0, 1] array as an 8-bit PNG via Blender's image writer.

    Note: Blender's `img.pixels` treats values as scene-linear and applies a linear->sRGB curve on
    save when `colorspace_settings.name == "sRGB"`. Writing with `"Non-Color"` preserves exact
    byte-for-byte authored sRGB values (avoiding double-gamma washout) as well as linear data maps.
    """
    _ = colorspace  # TextureType.COLOR / DATA on Android controls sRGB decode on load.
    h, w, _ = rgba_float.shape
    img = bpy.data.images.new(path.name, width=w, height=h, alpha=True, float_buffer=False)
    img.colorspace_settings.name = "Non-Color"
    flipped = np.ascontiguousarray(np.flipud(np.clip(rgba_float, 0.0, 1.0)))
    img.pixels.foreach_set(flipped.ravel())
    img.filepath_raw = str(path)
    img.file_format = "PNG"
    scene = bpy.context.scene
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "8"
    scene.render.image_settings.compression = 100
    img.save()
    bpy.data.images.remove(img)
    print(f"Wrote {path.relative_to(ROOT)} ({path.stat().st_size // 1024} KB)")


def periodic_fbm_grid(w: int, h: int, freq_u: float, freq_v: float, octaves: int,
                      seed_offset: Vector, tile_v: bool = True,
                      lacunarity: float = 2.05, gain: float = 0.5) -> np.ndarray:
    """Seamless 2D multi-octave noise using 3D cylinder/torus embedding via mathutils.noise."""
    u = np.linspace(0.0, 2.0 * math.pi, w, endpoint=False, dtype=np.float64)
    v = np.linspace(0.0, 2.0 * math.pi if tile_v else 1.0, h, endpoint=False, dtype=np.float64)
    out = np.zeros((h, w), dtype=np.float64)
    amp = 1.0
    norm = 0.0
    r_u = freq_u / (2.0 * math.pi)
    r_v = (freq_v / (2.0 * math.pi)) if tile_v else freq_v
    cu, su = np.cos(u), np.sin(u)
    if tile_v:
        cv, sv = np.cos(v), np.sin(v)
    noise_fn = noise.noise
    for oct_idx in range(octaves):
        scale = lacunarity ** oct_idx
        ox = seed_offset.x + oct_idx * 17.31
        oy = seed_offset.y + oct_idx * 31.17
        oz = seed_offset.z + oct_idx * 11.83
        layer = np.empty((h, w), dtype=np.float64)
        if tile_v:
            maj = 2.2 * scale * r_u
            min_r = 0.85 * scale * r_v
            for j in range(h):
                z_coord = min_r * sv[j] + oz
                rad_mod = maj + min_r * cv[j]
                for i in range(w):
                    layer[j, i] = noise_fn(Vector((rad_mod * cu[i] + ox, rad_mod * su[i] + oy, z_coord)))
        else:
            rad = r_u * scale
            for j in range(h):
                z_coord = v[j] * r_v * scale + oz
                for i in range(w):
                    layer[j, i] = noise_fn(Vector((rad * cu[i] + ox, rad * su[i] + oy, z_coord)))
        out += amp * layer
        norm += amp
        amp *= gain
    return out / max(norm, 1e-8)


def smoothstep(edge0: float, edge1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - edge0) / (edge1 - edge0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def bake_strata() -> None:
    """256x1024 seamless Navajo sandstone stratigraphy + erosion hardness.

    `uv.y = 0` on Android Filament maps to bottom-most rows of the PNG on disk (saved after
    `np.flipud`). Setting `v = 1 -> 0` before `flipud` puts `stops[0..0.35]` (wet waterline and
    fiery copper/crimson lower walls) cleanly at `uv.y = 0..0.35` and mesa caprock at `uv.y = 1`.
    """
    w, h = 256, 1024
    v = np.linspace(1.0, 0.0, h, endpoint=False)[:, None]

    warp_macro = periodic_fbm_grid(w, h, 4.0, 14.0, 4, Vector((1.2, 3.4, 5.6)), tile_v=False)
    warp_fine = periodic_fbm_grid(w, h, 14.0, 44.0, 3, Vector((9.1, 2.7, 4.3)), tile_v=False)
    bed_v = np.clip(v + 0.009 * warp_macro + 0.0022 * warp_fine, 0.0, 1.0)

    # Grand Navajo cliff formations: luminous golden-hour Utah sandstone (rich amber-copper,
    # sunlit apricot ledges, crimson ironstone clefts, ivory-gold rim cornices).
    # Keep alpha = 1.0 in bake_strata because TextureType.COLOR decodes with premultiplied alpha.
    stops = np.array([
        [0.000, 146, 74, 42, 1.0],     # wet shoreline warm ironstone
        [0.055, 206, 114, 64, 1.0],    # sunlit copper shore bench
        [0.145, 226, 126, 62, 1.0],    # Navajo copper-terracotta cliff
        [0.240, 240, 174, 108, 1.0],   # luminous golden-apricot ledge
        [0.320, 202, 92, 46, 1.0],     # burnt sienna cleft bed
        [0.425, 232, 134, 66, 1.0],    # broad Wingate fiery orange wall
        [0.530, 246, 198, 138, 1.0],   # warm sun-bleached cornice
        [0.625, 210, 98, 48, 1.0],     # rich sandstone crimson bench
        [0.745, 236, 144, 78, 1.0],    # warm golden-ochre upper bluff
        [0.865, 226, 136, 76, 1.0],    # weathered desert rimrock
        [1.000, 246, 194, 134, 1.0],   # bright plateau caprock
    ], dtype=np.float64)

    t_stops = stops[:, 0]
    r = np.interp(bed_v, t_stops, stops[:, 1]) / 255.0
    g = np.interp(bed_v, t_stops, stops[:, 2]) / 255.0
    b = np.interp(bed_v, t_stops, stops[:, 3]) / 255.0
    hard = np.interp(bed_v, t_stops, stops[:, 4])

    # Irregular organic rock bedding variation (no high-frequency uniform zebra sine).
    bed_fbm_a = periodic_fbm_grid(w, h, 5.0, 22.0, 3, Vector((3.3, 9.1, 2.2)), tile_v=False)
    bed_fbm_b = periodic_fbm_grid(w, h, 14.0, 64.0, 3, Vector((7.7, 1.4, 8.9)), tile_v=False)
    u_coords = np.linspace(0.0, 1.0, w, endpoint=False)[None, :]
    cross_phase = (u_coords * 8.0 + bed_v * 28.0 + 1.8 * warp_macro) * math.pi
    cross_bed = np.sin(cross_phase * 2.0) * 0.5 + 0.5
    lam_strength = 0.088 * bed_fbm_a + 0.068 * bed_fbm_b + 0.026 * (cross_bed - 0.5)

    # Subtle diagonal patina variation without graying out or painting heavy stripes.
    varnish_u = periodic_fbm_grid(w, h, 12.0, 1.8, 4, Vector((4.4, 8.2, 1.5)), tile_v=False)
    varnish = smoothstep(0.24, 0.64, varnish_u) * smoothstep(0.14, 0.36, bed_v)
    varnish *= (0.45 + 0.55 * smoothstep(-0.3, 0.6, np.sin(bed_v * 14.0 + 1.6 * warp_macro)))

    grain = periodic_fbm_grid(w, h, 72.0, 220.0, 2, Vector((12.3, 6.7, 3.1)), tile_v=False)

    rgb = np.stack([r, g, b], axis=-1)
    rgb *= (1.0 + lam_strength[..., None] + 0.055 * grain[..., None])
    varnish_tint = np.array([0.42, 0.16, 0.09], dtype=np.float64)
    rgb = rgb * (1.0 - 0.22 * varnish[..., None]) + varnish_tint * (0.22 * varnish[..., None])

    # Keep alpha opaque (1.0) so Android BitmapFactory TextureType.COLOR premultiplied alpha
    # never attenuates RGB strata colors on disk/decode.
    alpha = np.ones_like(hard)
    rgba = np.concatenate([rgb, alpha[..., None]], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_rock_strata.png", rgba, colorspace="sRGB")


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    bake_strata()


if __name__ == "__main__":
    main()

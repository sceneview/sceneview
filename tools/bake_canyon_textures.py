#!/usr/bin/env python3
"""Bake CC0-1.0 seamless sandstone and river-shore PBR textures using Blender.

Run via:
    blender --background --python tools/bake_canyon_textures.py

Outputs under samples/android-demo/src/main/assets/textures/:
  - canyon_rock_strata.png   (256x1024 sRGB+A: Navajo sandstone strata RGB + erosion hardness A)
  - canyon_rock_detail.png   (512x512 linear RGBA: sedimentary strata/fracture normal XY, cavity AO B, roughness A)
  - canyon_shore_pebbles.png (512x512 linear RGBA: river cobble/gravel/sand normal XY, AO B, mineral tint A)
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


def periodic_voronoi(w: int, h: int, cells_u: int, cells_v: int,
                     seed: int, jitter: float = 0.85,
                     warp_x: np.ndarray | None = None,
                     warp_y: np.ndarray | None = None) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Tileable 2D Voronoi returning (F1, F2-F1, cell_hash)."""
    rng = np.random.default_rng(seed)
    px_off = rng.uniform(0.5 - 0.5 * jitter, 0.5 + 0.5 * jitter, (cells_v, cells_u))
    py_off = rng.uniform(0.5 - 0.5 * jitter, 0.5 + 0.5 * jitter, (cells_v, cells_u))
    cell_val = rng.uniform(0.0, 1.0, (cells_v, cells_u))

    gx = np.linspace(0.0, cells_u, w, endpoint=False)[None, :]
    gy = np.linspace(0.0, cells_v, h, endpoint=False)[:, None]
    if warp_x is not None:
        gx = (gx + warp_x) % cells_u
    if warp_y is not None:
        gy = (gy + warp_y) % cells_v

    ix = np.floor(gx).astype(np.int32)
    iy = np.floor(gy).astype(np.int32)

    f1 = np.full((h, w), 1e9, dtype=np.float64)
    f2 = np.full((h, w), 1e9, dtype=np.float64)
    best_val = np.zeros((h, w), dtype=np.float64)

    for dj in (-2, -1, 0, 1, 2):
        ny = (iy + dj) % cells_v
        for di in (-2, -1, 0, 1, 2):
            nx = (ix + di) % cells_u
            sx = ix + di + px_off[ny, nx]
            sy = iy + dj + py_off[ny, nx]
            d = np.sqrt((sx - gx) ** 2 + (sy - gy) ** 2)
            mask1 = d < f1
            mask2 = (~mask1) & (d < f2)
            f2 = np.where(mask1, f1, np.where(mask2, d, f2))
            f1 = np.where(mask1, d, f1)
            best_val = np.where(mask1, cell_val[ny, nx], best_val)

    return f1, (f2 - f1), best_val


def height_to_normal(height: np.ndarray, strength: float) -> tuple[np.ndarray, np.ndarray]:
    """Compute seamless central-difference XY normal components in [-1, 1]."""
    dx = (np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)) * 0.5 * strength
    dy = (np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)) * 0.5 * strength
    nz = np.ones_like(height)
    inv_len = 1.0 / np.sqrt(dx * dx + dy * dy + nz * nz)
    return -dx * inv_len, -dy * inv_len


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

    # Luminous golden-hour Navajo sandstone stops matching the iconic copper/crimson/cream palette.
    stops = np.array([
        [0.000, 114, 62, 42, 0.32],    # warm wet shoreline ironstone
        [0.030, 178, 108, 68, 0.56],   # damp sunlit shore sand
        [0.060, 206, 134, 88, 0.74],   # warm ochre lower bank
        [0.088, 172, 72, 42, 0.42],    # Navajo crimson shale undercut
        [0.125, 206, 94, 52, 0.80],    # rich burnt sienna wall
        [0.156, 238, 186, 132, 0.94],  # bright cream marker ledge
        [0.184, 176, 74, 42, 0.40],    # deep terracotta recess
        [0.222, 218, 116, 62, 0.84],   # vibrant copper Navajo cliff
        [0.258, 241, 201, 155, 0.93],  # luminous ivory cornice
        [0.288, 190, 82, 46, 0.48],    # crimson-rust seam
        [0.335, 226, 136, 78, 0.84],   # golden-apricot sandstone
        [0.388, 186, 78, 46, 0.50],    # warm red cliff band
        [0.448, 232, 156, 100, 0.88],  # sunlit Wingate sandstone
        [0.525, 206, 104, 58, 0.62],   # upper red canyon bed
        [0.615, 226, 146, 92, 0.84],   # upper copper-ochre ledge
        [0.720, 238, 192, 140, 0.93],  # high mesa ivory caprock
        [0.830, 220, 142, 88, 0.78],   # weathered apricot cap
        [0.920, 236, 184, 128, 0.88],  # plateau rim
        [1.000, 241, 202, 152, 0.92],  # plateau top
    ], dtype=np.float64)

    t_stops = stops[:, 0]
    r = np.interp(bed_v, t_stops, stops[:, 1]) / 255.0
    g = np.interp(bed_v, t_stops, stops[:, 2]) / 255.0
    b = np.interp(bed_v, t_stops, stops[:, 3]) / 255.0
    hard = np.interp(bed_v, t_stops, stops[:, 4])

    lam_fine = np.sin(bed_v * 260.0 + 2.4 * warp_macro + 1.1 * warp_fine)
    lam_micro = np.sin(bed_v * 680.0 + 5.0 * warp_fine)
    u_coords = np.linspace(0.0, 1.0, w, endpoint=False)[None, :]
    cross_phase = (u_coords * 10.0 + bed_v * 38.0 + 1.8 * warp_macro) * math.pi
    cross_bed = np.sin(cross_phase * 2.0) * 0.5 + 0.5
    lam_strength = 0.048 * lam_fine + 0.024 * lam_micro + 0.024 * (cross_bed - 0.5)

    # Subtle diagonal patina variation without graying out or painting heavy stripes.
    varnish_u = periodic_fbm_grid(w, h, 12.0, 1.8, 4, Vector((4.4, 8.2, 1.5)), tile_v=False)
    varnish = smoothstep(0.18, 0.58, varnish_u) * smoothstep(0.14, 0.36, bed_v)
    varnish *= (0.45 + 0.55 * smoothstep(-0.3, 0.6, np.sin(bed_v * 20.0 + 1.6 * warp_macro)))

    grain = periodic_fbm_grid(w, h, 72.0, 220.0, 2, Vector((12.3, 6.7, 3.1)), tile_v=False)

    rgb = np.stack([r, g, b], axis=-1)
    rgb *= (1.0 + lam_strength[..., None] + 0.035 * grain[..., None])
    varnish_tint = np.array([0.44, 0.22, 0.14], dtype=np.float64)
    rgb = rgb * (1.0 - 0.24 * varnish[..., None]) + varnish_tint * (0.24 * varnish[..., None])

    alpha = np.clip(hard + 0.16 * lam_fine + 0.08 * grain - 0.14 * varnish, 0.0, 1.0)
    rgba = np.concatenate([rgb, alpha[..., None]], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_rock_strata.png", rgba, colorspace="sRGB")


def bake_rock_detail() -> None:
    """512x512 seamless fractured Navajo sandstone normal XY + cavity AO + roughness.

    Multifractal rock cleavage, broad chipped sandstone blocks, wind-eroded pitting, and
    fine quartz grain — natural rock photography feel with zero polygonal mud-crack web
    and zero directional bark striping.
    """
    w = h = 512

    # Broad domain warp keeps every ridge and fracture completely organic.
    warp_a = periodic_fbm_grid(w, h, 4.0, 4.0, 3, Vector((4.1, 2.3, 8.7)), tile_v=True) * 0.25
    warp_b = periodic_fbm_grid(w, h, 7.0, 7.0, 3, Vector((9.2, 6.4, 1.8)), tile_v=True) * 0.14

    # Broad chiseled sandstone plates (F1 crystal/stone planes, NOT crack web outlines).
    f1_rock, edge_rock, val_rock = periodic_voronoi(
        w, h, cells_u=6, cells_v=6, seed=711, jitter=0.92,
        warp_x=warp_a * 2.2, warp_y=warp_b * 2.2,
    )
    slab_planes = np.clip(0.24 * val_rock * smoothstep(0.0, 0.08, edge_rock) + 0.56 * (1.0 - f1_rock * 1.1), 0.0, 1.0)

    # Multifractal crags and broken angular ridges across 4 octaves (isotropic in UV).
    crag_macro = 1.0 - np.abs(periodic_fbm_grid(w, h, 5.0, 5.0, 4, Vector((2.1, 7.3, 4.9)), tile_v=True) + warp_a)
    crag_mid = 1.0 - np.abs(periodic_fbm_grid(w, h, 11.0, 11.0, 4, Vector((11.1, 4.4, 2.8)), tile_v=True) + warp_b)
    rock_chips = periodic_fbm_grid(w, h, 19.0, 19.0, 3, Vector((15.2, 11.4, 5.5)), tile_v=True)
    # Natural wind-carved tafoni pits & quartz sand grain.
    pitting = smoothstep(-0.32, 0.18, periodic_fbm_grid(w, h, 27.0, 27.0, 3, Vector((7.8, 19.4, 3.2)), tile_v=True))
    fine_grain = periodic_fbm_grid(w, h, 56.0, 56.0, 3, Vector((21.7, 3.8, 19.1)), tile_v=True)
    micro_grit = periodic_fbm_grid(w, h, 112.0, 112.0, 2, Vector((31.2, 14.7, 6.9)), tile_v=True)

    # Combine broad chiseled faces with sharp crags and stone grain.
    height = (
        0.26 * slab_planes
        + 0.28 * (crag_macro ** 1.35)
        + 0.20 * (crag_mid ** 1.25)
        + 0.12 * rock_chips
        + 0.07 * pitting
        + 0.05 * fine_grain
        + 0.02 * micro_grit
    )

    nx, ny = height_to_normal(height, strength=7.4)
    cavity = np.clip(
        0.38 + 0.62 * smoothstep(0.18, 0.78, 0.45 * slab_planes + 0.35 * crag_macro + 0.20 * crag_mid) * (0.82 + 0.18 * pitting),
        0.0,
        1.0,
    )
    roughness = np.clip(
        0.86 - 0.08 * crag_macro + 0.07 * micro_grit + 0.05 * (1.0 - pitting),
        0.62,
        0.99,
    )

    rgba = np.stack([
        nx * 0.5 + 0.5,
        ny * 0.5 + 0.5,
        cavity,
        roughness,
    ], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_rock_detail.png", rgba, colorspace="Non-Color")


def bake_shore_pebbles() -> None:
    """512x512 seamless river cobbles, gravel, and wind-rippled desert sand without cell-clipping."""
    w = h = 512

    wx = periodic_fbm_grid(w, h, 7.0, 7.0, 2, Vector((4.1, 2.3, 8.7)), tile_v=True) * 0.28
    wy = periodic_fbm_grid(w, h, 7.0, 7.0, 2, Vector((9.2, 6.4, 1.8)), tile_v=True) * 0.28

    f1_big, edge_big, val_big = periodic_voronoi(
        w, h, cells_u=10, cells_v=10, seed=303, jitter=0.84, warp_x=wx, warp_y=wy,
    )
    dome_big = np.sqrt(np.clip(1.0 - (f1_big / 0.56) ** 2, 0.0, 1.0)) * smoothstep(0.0, 0.14, edge_big)

    f1_med, edge_med, val_med = periodic_voronoi(
        w, h, cells_u=22, cells_v=22, seed=404, jitter=0.88, warp_x=wx * 1.3, warp_y=wy * 1.3,
    )
    dome_med = np.sqrt(np.clip(1.0 - (f1_med / 0.55) ** 2, 0.0, 1.0)) * smoothstep(0.0, 0.12, edge_med)

    f1_small, edge_small, val_small = periodic_voronoi(
        w, h, cells_u=44, cells_v=44, seed=505, jitter=0.90, warp_x=wx * 1.6, warp_y=wy * 1.6,
    )
    dome_small = np.sqrt(np.clip(1.0 - (f1_small / 0.54) ** 2, 0.0, 1.0)) * smoothstep(0.0, 0.10, edge_small)

    u = np.linspace(0.0, 2.0 * math.pi, w, endpoint=False)[None, :]
    v = np.linspace(0.0, 2.0 * math.pi, h, endpoint=False)[:, None]
    ripple_warp = periodic_fbm_grid(w, h, 4.0, 4.0, 3, Vector((1.7, 5.5, 9.1)), tile_v=True)
    sand_ripple = 0.5 + 0.5 * np.sin(v * 16.0 + u * 2.0 + ripple_warp * 3.5)
    sand_grit = periodic_fbm_grid(w, h, 68.0, 68.0, 2, Vector((13.1, 17.2, 4.4)), tile_v=True)

    cobble_mix = np.maximum(dome_big * 0.95, np.maximum(dome_med * 0.65, dome_small * 0.40))
    height = cobble_mix * 0.72 + sand_ripple * 0.14 + sand_grit * 0.06
    nx, ny = height_to_normal(height, strength=12.0)

    ao = np.clip(0.32 + 0.68 * np.maximum(smoothstep(0.0, 0.25, cobble_mix), 0.52), 0.0, 1.0)
    stone_mask = smoothstep(0.08, 0.35, cobble_mix)
    mineral_var = np.clip(
        0.5 + stone_mask * (0.38 * (val_big - 0.5) + 0.22 * (val_med - 0.5) + 0.12 * (val_small - 0.5))
        + 0.14 * sand_grit,
        0.0,
        1.0,
    )

    rgba = np.stack([
        nx * 0.5 + 0.5,
        ny * 0.5 + 0.5,
        ao,
        mineral_var,
    ], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_shore_pebbles.png", rgba, colorspace="Non-Color")


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    bake_strata()
    bake_rock_detail()
    bake_shore_pebbles()


if __name__ == "__main__":
    main()

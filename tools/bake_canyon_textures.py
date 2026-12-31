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


def linear_to_srgb(x: np.ndarray) -> np.ndarray:
    """Exact IEC 61966-2-1 linear->sRGB transfer so GPU SRGB8_A8 decodes straight back to linear data."""
    c = np.clip(x, 0.0, 1.0)
    return np.where(c <= 0.0031308, 12.92 * c, 1.055 * np.power(np.maximum(c, 1e-8), 1.0 / 2.4) - 0.055)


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


def bake_rock_detail() -> None:
    """512x512 seamless fractured Navajo sandstone normal XY + cavity AO (opaque A = 1.0).

    Domain-warped multifractal fault crevices, chipped sandstone block facets, and eroded pits
    keep rock relief organic (no polygonal web) and crisp across GPU mip levels from 1.5m to 40m.
    """
    w = h = 512

    # Multi-scale domain warp breaks symmetry and twists fractures organically like real wind-carved stone.
    warp_a = periodic_fbm_grid(w, h, 2.5, 2.5, 3, Vector((4.1, 2.3, 8.7)), tile_v=True) * 0.36
    warp_b = periodic_fbm_grid(w, h, 5.5, 5.5, 3, Vector((9.2, 6.4, 1.8)), tile_v=True) * 0.20

    # Angular F1 sandstone facets (no edge spiderweb lines; domain-warped F1 + per-block elevation shifts).
    f1_a, _, val_a = periodic_voronoi(
        w, h, cells_u=5, cells_v=5, seed=711, jitter=0.92,
        warp_x=warp_a * 2.4, warp_y=warp_b * 2.4,
    )
    f1_b, _, val_b = periodic_voronoi(
        w, h, cells_u=9, cells_v=9, seed=823, jitter=0.94,
        warp_x=warp_b * 3.0, warp_y=warp_a * 3.0,
    )
    slabs_macro = np.clip(1.0 - f1_a * 1.15, 0.0, 1.0)
    slabs_mid = np.clip(1.0 - f1_b * 1.15, 0.0, 1.0)

    # Natural meandering tectonic fault crevices & cliff ridges (`abs(fbm)` never forms Voronoi polygons).
    fault_raw_a = periodic_fbm_grid(w, h, 3.5, 3.5, 3, Vector((2.1, 7.3, 4.9)), tile_v=True) + warp_a * 0.9
    fault_raw_b = periodic_fbm_grid(w, h, 8.5, 8.5, 3, Vector((11.1, 4.4, 2.8)), tile_v=True) + warp_b * 0.8
    ridge_broad = 1.0 - np.abs(fault_raw_a)
    ridge_mid = 1.0 - np.abs(fault_raw_b)
    crevice_a = smoothstep(0.015, 0.20, np.abs(fault_raw_a))
    crevice_b = smoothstep(0.010, 0.16, np.abs(fault_raw_b))

    rock_chips = periodic_fbm_grid(w, h, 15.0, 15.0, 2, Vector((15.2, 11.4, 5.5)), tile_v=True)
    pitting = smoothstep(-0.34, 0.24, periodic_fbm_grid(w, h, 22.0, 22.0, 2, Vector((7.8, 19.4, 3.2)), tile_v=True))

    # Mip-resilient heightfield mixing warped sandstone blocks, sharp ridges, and subtle pitted grain.
    height = (
        0.24 * slabs_macro
        + 0.18 * slabs_mid
        + 0.24 * (ridge_broad ** 1.35)
        + 0.18 * (ridge_mid ** 1.25)
        + 0.09 * rock_chips
        + 0.07 * pitting
    )

    nx, ny = height_to_normal(height, strength=28.0)
    cavity = np.clip(
        (0.18 + 0.82 * smoothstep(0.16, 0.78, 0.32 * slabs_macro + 0.24 * slabs_mid + 0.26 * ridge_broad + 0.18 * ridge_mid))
        * (0.55 + 0.45 * crevice_a)
        * (0.72 + 0.28 * crevice_b)
        * (0.78 + 0.22 * pitting),
        0.08,
        1.0,
    )
    # Keep alpha = 1.0 everywhere so Android BitmapFactory / GL RGBA8 uploads never premultiply or alter data.
    alpha = np.ones_like(cavity)

    # Encode RGB via IEC sRGB curve so loading via TextureType.COLOR (SRGB8_A8, 100% alpha)
    # decodes on GPU directly to exact linear normal XY & cavity without premultiplied-alpha bugs.
    rgb_srgb = linear_to_srgb(np.stack([
        nx * 0.5 + 0.5,
        ny * 0.5 + 0.5,
        cavity,
    ], axis=-1))
    rgba = np.concatenate([rgb_srgb, alpha[..., None]], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_rock_detail.png", rgba, colorspace="sRGB")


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
    # Keep alpha = 1.0 everywhere so Android BitmapFactory / GL RGBA8 uploads stay identical to RGB bytes.
    cobble_tone_ao = np.clip(ao * (0.78 + 0.44 * (mineral_var - 0.5)), 0.05, 1.0)
    alpha = np.ones_like(ao)

    rgb_srgb = linear_to_srgb(np.stack([
        nx * 0.5 + 0.5,
        ny * 0.5 + 0.5,
        cobble_tone_ao,
    ], axis=-1))
    rgba = np.concatenate([rgb_srgb, alpha[..., None]], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_shore_pebbles.png", rgba, colorspace="sRGB")


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    bake_strata()
    bake_rock_detail()
    bake_shore_pebbles()


if __name__ == "__main__":
    main()

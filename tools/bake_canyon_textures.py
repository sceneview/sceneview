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
    """Save a (H, W, 4) float32 [0, 1] array as an 8-bit PNG via Blender's image writer."""
    h, w, _ = rgba_float.shape
    img = bpy.data.images.new(path.name, width=w, height=h, alpha=True, float_buffer=False)
    img.colorspace_settings.name = colorspace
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
    """256x1024 seamless Navajo sandstone stratigraphy + desert varnish + erosion hardness."""
    w, h = 256, 1024
    v = np.linspace(0.0, 1.0, h, endpoint=False)[:, None]

    warp_macro = periodic_fbm_grid(w, h, 4.0, 14.0, 4, Vector((1.2, 3.4, 5.6)), tile_v=False)
    warp_fine = periodic_fbm_grid(w, h, 14.0, 44.0, 3, Vector((9.1, 2.7, 4.3)), tile_v=False)
    bed_v = np.clip(v + 0.009 * warp_macro + 0.0022 * warp_fine, 0.0, 1.0)

    stops = np.array([
        [0.000, 104, 74, 58, 0.35],   # dark wet/mineral river base
        [0.045, 166, 118, 82, 0.55],  # warm damp shore sand
        [0.075, 196, 146, 104, 0.65], # pale buff lower bench
        [0.105, 152, 78, 52, 0.42],   # recessed red shale
        [0.145, 184, 102, 66, 0.74],  # salmon cliff band
        [0.178, 224, 190, 152, 0.92], # crisp buff marker bed
        [0.205, 148, 72, 48, 0.40],   # deep ironstone undercut
        [0.255, 194, 114, 72, 0.78],  # warm Navajo cliff
        [0.295, 228, 198, 162, 0.90], # cream cross-bedded ledge
        [0.335, 164, 80, 52, 0.48],   # terracotta bed
        [0.395, 204, 134, 88, 0.80],  # sunlit sandstone apron
        [0.455, 152, 76, 52, 0.44],   # iron-rich middle band
        [0.520, 212, 154, 108, 0.84], # golden ochre formation
        [0.600, 174, 94, 62, 0.56],   # upper red canyon bed
        [0.680, 214, 168, 124, 0.84], # upper buff sandstone
        [0.770, 226, 192, 150, 0.92], # high mesa cream caprock
        [0.860, 200, 140, 96, 0.76],  # weathered apricot cap
        [0.940, 218, 174, 132, 0.88], # plateau rim
        [1.000, 224, 188, 148, 0.90], # plateau top
    ], dtype=np.float64)

    t_stops = stops[:, 0]
    r = np.interp(bed_v, t_stops, stops[:, 1]) / 255.0
    g = np.interp(bed_v, t_stops, stops[:, 2]) / 255.0
    b = np.interp(bed_v, t_stops, stops[:, 3]) / 255.0
    hard = np.interp(bed_v, t_stops, stops[:, 4])

    lam_fine = np.sin(bed_v * 280.0 + 2.4 * warp_macro + 1.1 * warp_fine)
    lam_micro = np.sin(bed_v * 720.0 + 5.0 * warp_fine)
    u_coords = np.linspace(0.0, 1.0, w, endpoint=False)[None, :]
    cross_phase = (u_coords * 12.0 + bed_v * 44.0 + 1.8 * warp_macro) * math.pi
    cross_bed = np.sin(cross_phase * 2.0) * 0.5 + 0.5
    lam_strength = 0.055 * lam_fine + 0.028 * lam_micro + 0.030 * (cross_bed - 0.5)

    # Vertical manganese desert varnish cascades down steeper cliff sections.
    varnish_u = periodic_fbm_grid(w, h, 18.0, 1.8, 4, Vector((4.4, 8.2, 1.5)), tile_v=False)
    varnish = smoothstep(0.08, 0.45, varnish_u) * smoothstep(0.12, 0.34, bed_v)
    varnish *= (0.45 + 0.55 * smoothstep(-0.3, 0.6, np.sin(bed_v * 24.0 + 1.6 * warp_macro)))

    grain = periodic_fbm_grid(w, h, 80.0, 240.0, 2, Vector((12.3, 6.7, 3.1)), tile_v=False)

    rgb = np.stack([r, g, b], axis=-1)
    rgb *= (1.0 + lam_strength[..., None] + 0.04 * grain[..., None])
    varnish_tint = np.array([0.22, 0.17, 0.16], dtype=np.float64)
    rgb = rgb * (1.0 - 0.40 * varnish[..., None]) + varnish_tint * (0.40 * varnish[..., None])

    alpha = np.clip(hard + 0.16 * lam_fine + 0.08 * grain - 0.14 * varnish, 0.0, 1.0)
    rgba = np.concatenate([rgb, alpha[..., None]], axis=-1).astype(np.float32)
    save_rgba_png(OUT_DIR / "canyon_rock_strata.png", rgba, colorspace="sRGB")


def bake_rock_detail() -> None:
    """512x512 seamless fractured Navajo sandstone normal XY + cavity AO + roughness.

    Avoids hexagonal mud-crack webs: uses anisotropic stepped sedimentary bedding planes,
    near-vertical dihedral joint fissures, cross-bedding ridges, and granular sandstone erosion.
    """
    w = h = 512
    v = np.linspace(0.0, 2.0 * math.pi, h, endpoint=False)[:, None]

    # Broad geological warp (vertical displacement is subtle, horizontal joints sway organically).
    warp_bed = periodic_fbm_grid(w, h, 4.0, 4.0, 4, Vector((2.1, 7.3, 4.9)), tile_v=True)
    warp_joint = periodic_fbm_grid(w, h, 3.0, 2.0, 3, Vector((8.4, 1.7, 6.2)), tile_v=True)

    # 1. Stepped horizontal sedimentary ledges and crisp bedding-plane grooves.
    phase1 = v * 6.0 + warp_bed * 1.4
    phase2 = v * 15.0 + warp_bed * 2.2
    bed1 = np.abs(np.sin(phase1)) ** 0.45
    bed2 = np.sin(phase2) * 0.5 + 0.5
    # Undercut grooves at specific shale seams.
    bed_seam = smoothstep(0.0, 0.18, np.abs(np.sin(phase1 * 0.5 + 0.4)))
    sediment_height = 0.42 * bed1 + 0.20 * bed2 + 0.18 * bed_seam

    # 2. Vertical / sub-vertical dihedral joint fissures (ridged fbm compressed in U, stretched in V).
    joint_field_a = periodic_fbm_grid(w, h, 7.0, 1.5, 3, Vector((11.1, 4.4, 2.8)), tile_v=True)
    joint_field_b = periodic_fbm_grid(w, h, 15.0, 3.0, 3, Vector((19.7, 6.1, 13.3)), tile_v=True)
    fissure_a = smoothstep(0.0, 0.14, np.abs(joint_field_a + 0.16 * warp_joint))
    fissure_b = smoothstep(0.0, 0.12, np.abs(joint_field_b + 0.10 * warp_bed))

    # 3. Angular block facets via broad anisotropic noise (breaks flat panels into chiseled stone).
    chisel = periodic_fbm_grid(w, h, 6.0, 10.0, 4, Vector((3.9, 12.2, 7.7)), tile_v=True)
    chisel_ridged = 1.0 - np.abs(chisel)

    # 4. Tafoni wind-pitting & coarse quartz sand grain.
    pitting = periodic_fbm_grid(w, h, 22.0, 22.0, 4, Vector((15.2, 11.4, 5.5)), tile_v=True)
    pit_holes = smoothstep(-0.28, 0.15, pitting)
    micro_grain = periodic_fbm_grid(w, h, 64.0, 64.0, 2, Vector((21.7, 3.8, 19.1)), tile_v=True)

    height = (
        0.40 * sediment_height
        + 0.24 * fissure_a
        + 0.12 * fissure_b
        + 0.16 * chisel_ridged
        + 0.10 * pit_holes
        + 0.06 * micro_grain
    )

    nx, ny = height_to_normal(height, strength=13.5)
    cavity = np.clip(
        0.24 + 0.76 * (fissure_a ** 0.7) * (0.65 + 0.35 * fissure_b) * (0.55 + 0.45 * bed_seam) * (0.80 + 0.20 * pit_holes),
        0.0,
        1.0,
    )
    roughness = np.clip(
        0.84 + 0.10 * (1.0 - fissure_a) - 0.10 * bed1 + 0.07 * micro_grain - 0.05 * chisel,
        0.55,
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

#!/usr/bin/env python3
"""Procedural CC0-1.0 'Kinetic Chime' sculpture for SceneView's Picking & Collision demo.

Rebuilt with Python 3 standard library only — zero external assets, zero trademarks.
Produces an uncompressed glTF 2.0 GLB whose five hanging chimes each pivot at their
upper brass attachment eyelet, so rotating any chime node swings it like a real pendulum
and SceneView's exact triangle picking (`ModelNode.onPartTap`) tracks its live pose.
"""
from __future__ import annotations

import json
import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "samples/android-demo/src/main/assets/procedural/kinetic-chime.glb"


# ── Procedural PNG PBR base-color textures (256x256, tiny lossless PNGs) ──────

def _png(width: int, height: int, rgba_rows: bytearray) -> bytes:
    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(bytes(rgba_rows), 9))
        + chunk(b"IEND", b"")
    )


def _hash2(x: int, y: int) -> float:
    n = (x * 374761393 + y * 668265263) ^ (x * 1274126177)
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def _clamp8(v: float) -> int:
    return max(0, min(255, int(round(v))))


def make_brushed_brass_png(size: int = 128) -> bytes:
    rows = bytearray()
    for y in range(size):
        rows.append(0)
        v = y / (size - 1)
        band = math.sin(v * math.pi * 6.0) * 7.0
        row_grain = (_hash2(3, y) - 0.5) * 10.0
        for x in range(size):
            streak = row_grain + math.sin((x / size) * math.tau * 2.0) * 3.0
            r = _clamp8(234 + band + streak)
            g = _clamp8(192 + band * 0.85 + streak * 0.85)
            b = _clamp8(104 + band * 0.55 + streak * 0.55)
            rows.extend((r, g, b, 255))
    return _png(size, size, rows)


def make_glazed_ceramic_png(
    top_rgb: tuple[int, int, int],
    bot_rgb: tuple[int, int, int],
    speckle: float = 7.0,
    size: int = 128,
) -> bytes:
    rows = bytearray()
    for y in range(size):
        rows.append(0)
        t = y / (size - 1)
        t_smooth = t * t * (3.0 - 2.0 * t)
        for x in range(size):
            u = x / (size - 1)
            wave = math.sin(u * math.tau * 3.0 + t * 4.0) * 4.5
            grain = round((_hash2(x // 2, y // 2) - 0.5) * speckle * 0.6)
            r = _clamp8(top_rgb[0] * (1.0 - t_smooth) + bot_rgb[0] * t_smooth + wave + grain)
            g = _clamp8(top_rgb[1] * (1.0 - t_smooth) + bot_rgb[1] * t_smooth + wave * 0.9 + grain)
            b = _clamp8(top_rgb[2] * (1.0 - t_smooth) + bot_rgb[2] * t_smooth + wave * 0.85 + grain)
            rows.extend((r, g, b, 255))
    return _png(size, size, rows)


# ── Pure-Python smooth 3D mesh builders ───────────────────────────────────────

class MeshBuilder:
    def __init__(self) -> None:
        self.pos: list[tuple[float, float, float]] = []
        self.nrm: list[tuple[float, float, float]] = []
        self.uv: list[tuple[float, float]] = []
        self.idx: list[int] = []

    def add_lathe(
        self,
        profile: list[tuple[float, float]],
        radial_segs: int = 40,
        flute_amp: float = 0.0,
        flute_count: int = 0,
        x_scale: float = 1.0,
        z_scale: float = 1.0,
        y_offset: float = 0.0,
    ) -> None:
        """Revolves a (radius, y) profile around the Y axis with smooth analytic normals."""
        m = len(profile)
        ys = [p[1] for p in profile]
        y_min, y_max = min(ys), max(ys)
        y_span = max(1e-5, y_max - y_min)

        # Compute 2D profile outward normals.
        p_normals: list[tuple[float, float]] = []
        for i in range(m):
            i0 = max(0, i - 1)
            i1 = min(m - 1, i + 1)
            dr = profile[i1][0] - profile[i0][0]
            dy = profile[i1][1] - profile[i0][1]
            # Profile goes bottom-to-top (dy >= 0) -> outward normal is (dy, -dr).
            nx, ny = dy, -dr
            ln = math.hypot(nx, ny)
            if ln < 1e-8:
                nx, ny = 0.0, 1.0 if i == m - 1 else -1.0
            else:
                nx, ny = nx / ln, ny / ln
            p_normals.append((nx, ny))

        base = len(self.pos)
        cols = radial_segs + 1
        for i, (r_base, y) in enumerate(profile):
            pnr, pny = p_normals[i]
            v = (y - y_min) / y_span
            for j in range(cols):
                u = j / radial_segs
                ang = u * math.tau
                ca, sa = math.cos(ang), math.sin(ang)
                flute = 1.0 + flute_amp * math.cos(ang * flute_count) if flute_count > 0 else 1.0
                r = max(0.0, r_base * flute)
                self.pos.append((r * ca * x_scale, y + y_offset, r * sa * z_scale))
                # Adjust normal for elliptical scaling & fluting.
                nx = pnr * ca / max(1e-4, x_scale)
                ny = pny
                nz = pnr * sa / max(1e-4, z_scale)
                ln = math.sqrt(nx * nx + ny * ny + nz * nz)
                if ln < 1e-8:
                    nx, ny, nz = 0.0, 1.0, 0.0
                else:
                    nx, ny, nz = nx / ln, ny / ln, nz / ln
                self.nrm.append((nx, ny, nz))
                self.uv.append((u, 1.0 - v))

        for i in range(m - 1):
            for j in range(radial_segs):
                a = base + i * cols + j
                b = a + 1
                c = a + cols
                d = c + 1
                # Outward winding (counter-clockwise looking from outside).
                self.idx.extend((a, c, b, b, c, d))

    def add_tube(
        self,
        points: list[tuple[float, float, float]],
        radius: float | list[float],
        radial_segs: int = 24,
        closed_caps: bool = False,
    ) -> None:
        """Sweeps a smooth circular tube along a 3D spine using parallel-transport frames."""
        n = len(points)
        radii = [radius] * n if isinstance(radius, (int, float)) else list(radius)

        def sub(a, b):
            return (a[0] - b[0], a[1] - b[1], a[2] - b[2])

        def norm(v):
            ln = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            return (v[0] / ln, v[1] / ln, v[2] / ln) if ln > 1e-8 else (0.0, 1.0, 0.0)

        def cross(a, b):
            return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

        def dot(a, b):
            return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

        tangents = []
        for i in range(n):
            p0 = points[max(0, i - 1)]
            p1 = points[min(n - 1, i + 1)]
            tangents.append(norm(sub(p1, p0)))

        # Initial frame.
        t0 = tangents[0]
        ref = (0.0, 0.0, 1.0) if abs(t0[2]) < 0.9 else (1.0, 0.0, 0.0)
        b_vec = norm(cross(t0, ref))
        n_vec = norm(cross(b_vec, t0))

        frames: list[tuple[tuple[float, float, float], tuple[float, float, float]]] = [(n_vec, b_vec)]
        for i in range(1, n):
            ti = tangents[i]
            # Project previous n_vec perpendicular to ti.
            proj = dot(n_vec, ti)
            n_next = (n_vec[0] - proj * ti[0], n_vec[1] - proj * ti[1], n_vec[2] - proj * ti[2])
            n_vec = norm(n_next)
            b_vec = norm(cross(ti, n_vec))
            frames.append((n_vec, b_vec))

        base = len(self.pos)
        cols = radial_segs + 1
        for i in range(n):
            p = points[i]
            r = radii[i]
            nv, bv = frames[i]
            v = i / max(1, n - 1)
            for j in range(cols):
                u = j / radial_segs
                ang = u * math.tau
                ca, sa = math.cos(ang), math.sin(ang)
                nx = nv[0] * ca + bv[0] * sa
                ny = nv[1] * ca + bv[1] * sa
                nz = nv[2] * ca + bv[2] * sa
                self.pos.append((p[0] + r * nx, p[1] + r * ny, p[2] + r * nz))
                self.nrm.append((nx, ny, nz))
                self.uv.append((u, v))

        for i in range(n - 1):
            for j in range(radial_segs):
                a = base + i * cols + j
                b = a + 1
                c = a + cols
                d = c + 1
                self.idx.extend((a, b, c, b, d, c))

        if closed_caps:
            for end_idx, flip in ((0, True), (n - 1, False)):
                p = points[end_idx]
                t = tangents[end_idx]
                cap_n = (-t[0], -t[1], -t[2]) if flip else t
                center_idx = len(self.pos)
                self.pos.append(p)
                self.nrm.append(cap_n)
                self.uv.append((0.5, 0.5))
                ring_start = len(self.pos)
                nv, bv = frames[end_idx]
                r = radii[end_idx]
                for j in range(cols):
                    ang = (j / radial_segs) * math.tau
                    ca, sa = math.cos(ang), math.sin(ang)
                    self.pos.append((
                        p[0] + r * (nv[0] * ca + bv[0] * sa),
                        p[1] + r * (nv[1] * ca + bv[1] * sa),
                        p[2] + r * (nv[2] * ca + bv[2] * sa),
                    ))
                    self.nrm.append(cap_n)
                    self.uv.append((0.5 + 0.5 * ca, 0.5 + 0.5 * sa))
                for j in range(radial_segs):
                    if flip:
                        self.idx.extend((center_idx, ring_start + j + 1, ring_start + j))
                    else:
                        self.idx.extend((center_idx, ring_start + j, ring_start + j + 1))

    def add_bevelled_stadium(
        self,
        half_len_x: float,
        half_depth_z: float,
        height: float,
        bevel: float = 0.012,
        arc_segs: int = 20,
        y_base: float = 0.0,
    ) -> None:
        """Builds a smooth rounded-capsule plinth (stadium) with bevelled top and bottom edges."""
        # Build closed 2D outline of a stadium in XZ.
        outline: list[tuple[float, float]] = []
        r = half_depth_z
        cx = max(0.0, half_len_x - r)
        for i in range(arc_segs + 1):
            ang = -math.pi * 0.5 + math.pi * (i / arc_segs)
            outline.append((cx + r * math.cos(ang), r * math.sin(ang)))
        for i in range(arc_segs + 1):
            ang = math.pi * 0.5 + math.pi * (i / arc_segs)
            outline.append((-cx + r * math.cos(ang), r * math.sin(ang)))

        # Compute 2D outward normals along the stadium perimeter.
        m = len(outline)
        out_n: list[tuple[float, float]] = []
        for i in range(m):
            p0 = outline[(i - 1) % m]
            p1 = outline[(i + 1) % m]
            tx, tz = p1[0] - p0[0], p1[1] - p0[1]
            # Outline goes counter-clockwise in XZ -> outward normal is (tz, -tx) if checked; let's check at (cx+r, 0):
            # At ang=0, p0 has negative z, p1 has positive z -> tx=0, tz>0 -> outward is (+1, 0) = (tz, -tx)!
            ln = math.hypot(tx, tz)
            out_n.append((tz / ln, -tx / ln))

        # Vertical profile rings: (inset, y, ny_weight, nr_weight).
        b = min(bevel, height * 0.35, r * 0.4)
        rings = [
            (b, y_base, -1.0, 0.0),
            (b * 0.29, y_base + b * 0.29, -0.707, 0.707),
            (0.0, y_base + b, 0.0, 1.0),
            (0.0, y_base + height - b, 0.0, 1.0),
            (b * 0.29, y_base + height - b * 0.29, 0.707, 0.707),
            (b, y_base + height, 1.0, 0.0),
        ]

        base = len(self.pos)
        cols = m + 1
        for ri, (inset, y, nyw, nrw) in enumerate(rings):
            v = ri / (len(rings) - 1)
            for j in range(cols):
                idx_o = j % m
                ox, oz = outline[idx_o]
                nx2, nz2 = out_n[idx_o]
                self.pos.append((ox - inset * nx2, y, oz - inset * nz2))
                self.nrm.append((nx2 * nrw, nyw, nz2 * nrw))
                self.uv.append((j / m, v))

        for ri in range(len(rings) - 1):
            for j in range(m):
                a = base + ri * cols + j
                b_i = a + 1
                c = a + cols
                d = c + 1
                self.idx.extend((a, c, b_i, b_i, c, d))

        # Top & bottom flat caps.
        for y_cap, ny_cap, flip in ((y_base, -1.0, True), (y_base + height, 1.0, False)):
            c_idx = len(self.pos)
            self.pos.append((0.0, y_cap, 0.0))
            self.nrm.append((0.0, ny_cap, 0.0))
            self.uv.append((0.5, 0.5))
            r_start = len(self.pos)
            for ox, oz in outline:
                nx2, nz2 = 0.0, 0.0
                # Re-use inset ring coordinates.
                pass
            for j in range(m):
                ox, oz = outline[j]
                nx2, nz2 = out_n[j]
                px, pz = ox - b * nx2, oz - b * nz2
                self.pos.append((px, y_cap, pz))
                self.nrm.append((0.0, ny_cap, 0.0))
                self.uv.append((0.5 + px / max(1e-4, 2.0 * half_len_x), 0.5 + pz / max(1e-4, 2.0 * half_depth_z)))
            for j in range(m):
                j_next = (j + 1) % m
                if flip:
                    self.idx.extend((c_idx, r_start + j, r_start + j_next))
                else:
                    self.idx.extend((c_idx, r_start + j_next, r_start + j))


# ── Sculpted component constructors ──────────────────────────────────────────

def build_plinth() -> MeshBuilder:
    m = MeshBuilder()
    # Two-tier architectural obsidian plinth matching the 0.78 m gallery arch.
    m.add_bevelled_stadium(half_len_x=0.43, half_depth_z=0.155, height=0.056, bevel=0.011, y_base=0.0)
    m.add_bevelled_stadium(half_len_x=0.395, half_depth_z=0.125, height=0.022, bevel=0.006, y_base=0.052)
    return m


def build_brass_arch() -> MeshBuilder:
    m = MeshBuilder()
    # Sweeping architectural inverted-U arch: rises from plinth ends (±0.375, 0.062) to crown y=1.08.
    arch_pts: list[tuple[float, float, float]] = []
    steps = 64
    for i in range(steps + 1):
        t = i / steps
        if t < 0.28:
            u = t / 0.28
            x = -0.375 - 0.012 * math.sin(u * math.pi * 0.5)
            y = 0.062 + u * 0.65
        elif t <= 0.72:
            u = (t - 0.28) / 0.44
            ang = math.pi * (1.0 - u)
            x = 0.387 * math.cos(ang)
            y = 0.712 + 0.358 * math.sin(ang)
        else:
            u = (t - 0.72) / 0.28
            x = 0.387 - 0.012 * u
            y = 0.712 - u * 0.65
        arch_pts.append((x, y, 0.0))
    m.add_tube(arch_pts, radius=0.014, radial_segs=24, closed_caps=True)

    # Gently arched horizontal hanger bar at y ≈ 0.89 where the 5 chimes pivot.
    bar_pts = []
    for i in range(29):
        u = i / 28.0
        x = -0.378 + u * 0.756
        y = 0.880 + 0.034 * math.sin(u * math.pi)
        bar_pts.append((x, y, 0.0))
    m.add_tube(bar_pts, radius=0.0085, radial_segs=18, closed_caps=True)

    # Turned brass collar sleeves where the arch meets the plinth.
    collar = [(0.0, 0.0), (0.026, 0.0), (0.026, 0.016), (0.020, 0.028), (0.0145, 0.035), (0.0, 0.035)]
    for sx in (-0.375, 0.375):
        cm = MeshBuilder()
        cm.add_lathe(collar, radial_segs=28, y_offset=0.070)
        base = len(m.pos)
        m.pos.extend((p[0] + sx, p[1], p[2]) for p in cm.pos)
        m.nrm.extend(cm.nrm)
        m.uv.extend(cm.uv)
        m.idx.extend(i + base for i in cm.idx)

    return m


def add_suspension_rod(m: MeshBuilder, rod_len: float) -> None:
    """Adds a delicate brass hanging rod + top pivot bead from y=0 down to y=-rod_len."""
    bead = []
    for i in range(13):
        a = -math.pi * 0.5 + math.pi * (i / 12.0)
        bead.append((0.0125 * math.cos(a), 0.0125 * math.sin(a)))
    m.add_lathe(bead, radial_segs=20)
    m.add_tube([(0.0, 0.0, 0.0), (0.0, -rod_len, 0.0)], radius=0.0032, radial_segs=12, closed_caps=True)


def build_cobalt_tear(rod_len: float) -> MeshBuilder:
    """Sculpted glossy cobalt ceramic teardrop pendant — generous, organic, light-catching."""
    m = MeshBuilder()
    add_suspension_rod(m, rod_len)
    h = 0.30
    prof = []
    steps = 34
    for i in range(steps + 1):
        t = i / steps
        y = -rod_len - h * (1.0 - t)
        r = 0.0 if (t <= 0.001 or t >= 0.999) else 0.056 * math.sin(t * math.pi) * (0.45 + 0.85 * (1.0 - t) ** 0.72)
        prof.append((r, y))
    m.add_lathe(prof, radial_segs=40, x_scale=1.0, z_scale=0.72)
    return m


def build_coral_crescent(rod_len: float) -> MeshBuilder:
    """Sculpted terracotta-coral crescent moon — centered cleanly on its pivot with crisp air around it."""
    m = MeshBuilder()
    add_suspension_rod(m, rod_len)
    cy = -rod_len - 0.145
    arc_rx = 0.052
    arc_ry = 0.130
    pts = []
    radii = []
    steps = 32
    for i in range(steps + 1):
        t = i / steps
        ang = math.radians(58.0 + t * 244.0)
        x = arc_rx * math.cos(ang) + 0.012
        y = cy + arc_ry * math.sin(ang)
        pts.append((x, y, 0.0))
        taper = math.sin(t * math.pi) ** 0.65
        radii.append(0.007 + 0.025 * taper)
    m.add_tube(pts, radius=radii, radial_segs=24, closed_caps=True)
    return m


def build_brass_bell(rod_len: float) -> MeshBuilder:
    """Centerpiece fluted champagne-brass acoustic bell — gleaming metallic hero."""
    m = MeshBuilder()
    add_suspension_rod(m, rod_len)
    h = 0.31
    raw = [
        (0.000, 0.00),
        (0.044, 0.01),
        (0.056, 0.05),
        (0.059, 0.09),
        (0.048, 0.18),
        (0.038, 0.38),
        (0.036, 0.58),
        (0.041, 0.76),
        (0.034, 0.90),
        (0.020, 0.97),
        (0.000, 1.00),
    ]
    prof = []
    for k in range(len(raw) - 1):
        r0, t0 = raw[k]
        r1, t1 = raw[k + 1]
        for s in range(3):
            u = s / 3.0
            u_s = u * u * (3.0 - 2.0 * u)
            prof.append((r0 + (r1 - r0) * u_s, -rod_len - h * (1.0 - (t0 + (t1 - t0) * u))))
    prof.append((raw[-1][0], -rod_len))
    m.add_lathe(prof, radial_segs=44, flute_amp=0.036, flute_count=12)
    return m


def build_emerald_prism(rod_len: float) -> MeshBuilder:
    """Sculpted bevelled celadon-emerald tall diamond lozenge."""
    m = MeshBuilder()
    add_suspension_rod(m, rod_len)
    h = 0.295
    raw = [
        (0.000, 0.00),
        (0.012, 0.05),
        (0.038, 0.26),
        (0.054, 0.44),
        (0.057, 0.50),
        (0.054, 0.56),
        (0.038, 0.74),
        (0.012, 0.95),
        (0.000, 1.00),
    ]
    prof = []
    for k in range(len(raw) - 1):
        r0, t0 = raw[k]
        r1, t1 = raw[k + 1]
        for s in range(3):
            u = s / 3.0
            prof.append((r0 + (r1 - r0) * u, -rod_len - h * (1.0 - (t0 + (t1 - t0) * u))))
    prof.append((0.0, -rod_len))
    m.add_lathe(prof, radial_segs=44, flute_amp=0.055, flute_count=8, x_scale=0.95, z_scale=0.68)
    return m


def build_ivory_disc(rod_len: float) -> MeshBuilder:
    """Sculpted porcelain sun medallion — smooth lenticular disc with gentle concentric relief."""
    m = MeshBuilder()
    add_suspension_rod(m, rod_len)
    disc_r = 0.058
    center_y = -rod_len - disc_r - 0.010
    tmp = MeshBuilder()
    steps = 26
    prof = []
    for i in range(steps + 1):
        t = i / steps
        ang = -math.pi * 0.5 + math.pi * t
        r = disc_r * math.cos(ang)
        z = 0.025 * math.sin(ang)
        ripple = 0.0028 * math.sin((r / disc_r) * math.pi * 3.0) * (1.0 if z >= 0 else -1.0)
        prof.append((max(0.0, r), z + ripple))
    tmp.add_lathe(prof, radial_segs=40)
    base = len(m.pos)
    for px, py, pz in tmp.pos:
        m.pos.append((px, center_y - pz, py))
    for nx, ny, nz in tmp.nrm:
        m.nrm.append((nx, -nz, ny))
    m.uv.extend(tmp.uv)
    m.idx.extend(i + base for i in tmp.idx)
    return m


# ── GLB packager ──────────────────────────────────────────────────────────────

def build_glb() -> None:
    binary = bytearray()
    views: list[dict] = []
    accessors: list[dict] = []

    def add_view(data: bytes, target: int | None = None) -> int:
        while len(binary) % 4:
            binary.append(0)
        v = {"buffer": 0, "byteOffset": len(binary), "byteLength": len(data)}
        if target is not None:
            v["target"] = target
        binary.extend(data)
        views.append(v)
        return len(views) - 1

    def add_accessor(values, comps: int, fmt: str = "f", bounds: bool = False, target: int | None = None) -> int:
        flat = [c for item in values for c in item] if comps > 1 else values
        packed = struct.pack("<" + fmt * len(flat), *flat)
        comp_type = {"f": 5126, "H": 5123, "I": 5125}[fmt]
        acc = {
            "bufferView": add_view(packed, target=target),
            "componentType": comp_type,
            "count": len(values),
            "type": {1: "SCALAR", 2: "VEC2", 3: "VEC3"}[comps],
        }
        if bounds:
            acc["min"] = [min(v[i] for v in values) for i in range(comps)]
            acc["max"] = [max(v[i] for v in values) for i in range(comps)]
        accessors.append(acc)
        return len(accessors) - 1

    # Chime hanger bar height y(x) = 0.880 + 0.034 * sin((x + 0.378)/0.756 * pi)
    def bar_y(x: float) -> float:
        u = (x + 0.378) / 0.756
        return 0.880 + 0.034 * math.sin(u * math.pi)

    # Staggered vertical rhythm with generous breathing air between every hanging sculpture!
    parts_spec = [
        ("obsidian_plinth", build_plinth(), 0, [0.0, 0.0, 0.0]),
        ("brass_arch", build_brass_arch(), 1, [0.0, 0.0, 0.0]),
        ("cobalt_tear", build_cobalt_tear(rod_len=0.33), 2, [-0.268, bar_y(-0.268), 0.0]),
        ("coral_crescent", build_coral_crescent(rod_len=0.22), 3, [-0.134, bar_y(-0.134), 0.0]),
        ("brass_bell", build_brass_bell(rod_len=0.38), 1, [0.0, bar_y(0.0), 0.0]),
        ("emerald_prism", build_emerald_prism(rod_len=0.23), 4, [0.134, bar_y(0.134), 0.0]),
        ("ivory_disc", build_ivory_disc(rod_len=0.36), 5, [0.268, bar_y(0.268), 0.0]),
    ]

    # Embedded procedural textures.
    textures_png = [
        make_glazed_ceramic_png((42, 46, 56), (26, 29, 36), speckle=8.0),    # 0: obsidian
        make_brushed_brass_png(),                                             # 1: brushed brass
        make_glazed_ceramic_png((46, 108, 252), (16, 48, 178), speckle=5.0),  # 2: cobalt glaze
        make_glazed_ceramic_png((238, 104, 68), (196, 66, 38), speckle=14.0), # 3: terracotta coral
        make_glazed_ceramic_png((30, 176, 144), (12, 108, 92), speckle=6.0),  # 4: celadon emerald
        make_glazed_ceramic_png((248, 244, 235), (226, 218, 204), speckle=9.0), # 5: satin porcelain
    ]
    images = [{"bufferView": add_view(png), "mimeType": "image/png"} for png in textures_png]
    textures = [{"source": i, "sampler": 0} for i in range(len(images))]

    materials = [
        {"name": "Satin Obsidian", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.14, "roughnessFactor": 0.36}},
        {"name": "Brushed Champagne Brass", "pbrMetallicRoughness": {"baseColorTexture": {"index": 1}, "metallicFactor": 0.92, "roughnessFactor": 0.22}},
        {"name": "Cobalt Ceramic Glaze", "pbrMetallicRoughness": {"baseColorTexture": {"index": 2}, "metallicFactor": 0.06, "roughnessFactor": 0.14}},
        {"name": "Terracotta Stoneware", "pbrMetallicRoughness": {"baseColorTexture": {"index": 3}, "metallicFactor": 0.02, "roughnessFactor": 0.46}},
        {"name": "Emerald Celadon Glaze", "pbrMetallicRoughness": {"baseColorTexture": {"index": 4}, "metallicFactor": 0.08, "roughnessFactor": 0.16}},
        {"name": "Porcelain Bisque", "pbrMetallicRoughness": {"baseColorTexture": {"index": 5}, "metallicFactor": 0.02, "roughnessFactor": 0.28}},
    ]

    meshes = []
    nodes = [{"name": "Kinetic Chime · CC0", "children": list(range(1, len(parts_spec) + 1))}]
    total_tris = 0

    for name, mb, mat_idx, translation in parts_spec:
        idx_fmt = "I" if len(mb.pos) > 65535 else "H"
        prim = {
            "attributes": {
                "POSITION": add_accessor(mb.pos, 3, "f", bounds=True, target=34962),
                "NORMAL": add_accessor(mb.nrm, 3, "f", bounds=False, target=34962),
                "TEXCOORD_0": add_accessor(mb.uv, 2, "f", bounds=False, target=34962),
            },
            "indices": add_accessor(mb.idx, 1, idx_fmt, bounds=False, target=34963),
            "material": mat_idx,
        }
        meshes.append({"name": name, "primitives": [prim]})
        node = {"name": name, "mesh": len(meshes) - 1}
        if any(abs(v) > 1e-6 for v in translation):
            node["translation"] = translation
        nodes.append(node)
        total_tris += len(mb.idx) // 3

    doc = {
        "asset": {
            "version": "2.0",
            "generator": "SceneView procedural kinetic chime",
            "copyright": "SceneView contributors — CC0-1.0",
        },
        "scene": 0,
        "scenes": [{"nodes": [0]}],
        "nodes": nodes,
        "meshes": meshes,
        "materials": materials,
        "images": images,
        "textures": textures,
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "bufferViews": views,
        "accessors": accessors,
        "buffers": [{"byteLength": len(binary)}],
    }

    encoded = json.dumps(doc, separators=(",", ":"), ensure_ascii=True).encode("utf-8")
    encoded += b" " * (-len(encoded) % 4)
    binary.extend(b"\0" * (-len(binary) % 4))

    glb = (
        struct.pack("<III", 0x46546C67, 2, 28 + len(encoded) + len(binary))
        + struct.pack("<II", len(encoded), 0x4E4F534A)
        + encoded
        + struct.pack("<II", len(binary), 0x004E4942)
        + binary
    )
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(glb)
    print(f"{OUTPUT.relative_to(ROOT)}: {len(glb):,} bytes ({total_tris:,} tris, {len(parts_spec)} parts)")


if __name__ == "__main__":
    build_glb()

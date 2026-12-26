#!/usr/bin/env python3
"""Procedural CC0-1.0 'Atelier Totem' sculpture for SceneView's Picking & Collision comparison.

Rebuilt with Python 3 standard library only — zero external assets, zero trademarks.
Produces an uncompressed glTF 2.0 GLB of six modernist stacked ceramic and brushed-brass
sculptural pieces arranged vertically along a central brass spine.
"""
from __future__ import annotations

import json
import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "samples/android-demo/src/main/assets/procedural/atelier-totem.glb"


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
        band = math.sin((y / (size - 1)) * math.pi * 6.0) * 7.0
        row_grain = (_hash2(3, y) - 0.5) * 10.0
        for x in range(size):
            streak = row_grain + math.sin((x / size) * math.tau * 2.0) * 3.0
            rows.extend((
                _clamp8(234 + band + streak),
                _clamp8(192 + band * 0.85 + streak * 0.85),
                _clamp8(104 + band * 0.55 + streak * 0.55),
                255,
            ))
    return _png(size, size, rows)


def make_ceramic_png(
    top_rgb: tuple[int, int, int],
    bot_rgb: tuple[int, int, int],
    speckle: float = 8.0,
    size: int = 128,
) -> bytes:
    rows = bytearray()
    for y in range(size):
        rows.append(0)
        t = y / (size - 1)
        ts = t * t * (3.0 - 2.0 * t)
        for x in range(size):
            wave = math.sin((x / (size - 1)) * math.tau * 3.0 + t * 4.0) * 4.0
            grain = round((_hash2(x // 2, y // 2) - 0.5) * speckle * 0.6)
            rows.extend((
                _clamp8(top_rgb[0] * (1.0 - ts) + bot_rgb[0] * ts + wave + grain),
                _clamp8(top_rgb[1] * (1.0 - ts) + bot_rgb[1] * ts + wave * 0.9 + grain),
                _clamp8(top_rgb[2] * (1.0 - ts) + bot_rgb[2] * ts + wave * 0.85 + grain),
                255,
            ))
    return _png(size, size, rows)


class MeshBuilder:
    def __init__(self) -> None:
        self.pos: list[tuple[float, float, float]] = []
        self.nrm: list[tuple[float, float, float]] = []
        self.uv: list[tuple[float, float]] = []
        self.idx: list[int] = []

    def add_lathe(
        self,
        profile: list[tuple[float, float]],
        radial_segs: int = 48,
        flute_amp: float = 0.0,
        flute_count: int = 0,
        x_scale: float = 1.0,
        z_scale: float = 1.0,
    ) -> None:
        m = len(profile)
        ys = [p[1] for p in profile]
        y_min, y_span = min(ys), max(1e-5, max(ys) - min(ys))
        p_normals = []
        for i in range(m):
            i0, i1 = max(0, i - 1), min(m - 1, i + 1)
            dr = profile[i1][0] - profile[i0][0]
            dy = profile[i1][1] - profile[i0][1]
            nx, ny = dy, -dr
            ln = math.hypot(nx, ny)
            p_normals.append((nx / ln, ny / ln) if ln > 1e-8 else (0.0, 1.0 if i == m - 1 else -1.0))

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
                self.pos.append((r * ca * x_scale, y, r * sa * z_scale))
                nx = pnr * ca / max(1e-4, x_scale)
                ny = pny
                nz = pnr * sa / max(1e-4, z_scale)
                ln = math.sqrt(nx * nx + ny * ny + nz * nz)
                self.nrm.append((nx / ln, ny / ln, nz / ln) if ln > 1e-8 else (0.0, 1.0, 0.0))
                self.uv.append((u, 1.0 - v))

        for i in range(m - 1):
            for j in range(radial_segs):
                a = base + i * cols + j
                b, c, d = a + 1, a + cols, a + cols + 1
                self.idx.extend((a, c, b, b, c, d))

    def add_arch_tube(self, rx: float, ry: float, tube_rx: float, tube_rz: float, steps: int = 36, segs: int = 28) -> None:
        """Sweeps an elliptical-cross-section sculpted horseshoe vault arch in XY."""
        base = len(self.pos)
        cols = segs + 1
        # Sweep inverted U from left foot (-rx, 0) up over crown (0, ry) to right foot (+rx, 0).
        pts = []
        tangents = []
        for i in range(steps + 1):
            t = i / steps
            ang = math.pi * (1.0 - t)
            px = rx * math.cos(ang)
            py = ry * math.sin(ang)
            tx = rx * math.sin(ang)
            ty = -ry * math.cos(ang)
            ln = math.hypot(tx, ty)
            pts.append((px, py, 0.0))
            tangents.append((tx / ln, ty / ln, 0.0))

        for i in range(steps + 1):
            px, py, _ = pts[i]
            tx, ty, _ = tangents[i]
            # Radial outward in XY plane: (-ty, tx) — check at ang=pi/2 (crown): tx=1, ty=0 -> (0, 1) upward!
            nx0, ny0 = -ty, tx
            v = i / steps
            for j in range(cols):
                u = j / segs
                a = u * math.tau
                ca, sa = math.cos(a), math.sin(a)
                dx = nx0 * (tube_rx * ca)
                dy = ny0 * (tube_rx * ca)
                dz = tube_rz * sa
                self.pos.append((px + dx, py + dy, dz))
                nnx = nx0 * ca / tube_rx
                nny = ny0 * ca / tube_rx
                nnz = sa / tube_rz
                ln = math.sqrt(nnx * nnx + nny * nny + nnz * nnz)
                self.nrm.append((nnx / ln, nny / ln, nnz / ln))
                self.uv.append((u, v))

        for i in range(steps):
            for j in range(segs):
                a = base + i * cols + j
                b, c, d = a + 1, a + cols, a + cols + 1
                self.idx.extend((a, b, c, b, d, c))

        # End caps at left & right feet (both face downward -Y).
        for end_i in (0, steps):
            px, py, _ = pts[end_i]
            tx, ty, _ = tangents[end_i]
            nx0, ny0 = -ty, tx
            c_idx = len(self.pos)
            self.pos.append((px, py, 0.0))
            self.nrm.append((0.0, -1.0, 0.0))
            self.uv.append((0.5, 0.5))
            r_start = len(self.pos)
            for j in range(segs):
                a = (j / segs) * math.tau
                ca, sa = math.cos(a), math.sin(a)
                self.pos.append((px + nx0 * tube_rx * ca, py + ny0 * tube_rx * ca, tube_rz * sa))
                self.nrm.append((0.0, -1.0, 0.0))
                self.uv.append((0.5 + 0.5 * ca, 0.5 + 0.5 * sa))
            for j in range(segs):
                jn = (j + 1) % segs
                if end_i == 0:
                    self.idx.extend((c_idx, r_start + jn, r_start + j))
                else:
                    self.idx.extend((c_idx, r_start + j, r_start + jn))


def smooth_profile(raw: list[tuple[float, float]], subdiv: int = 3) -> list[tuple[float, float]]:
    out = []
    for k in range(len(raw) - 1):
        r0, y0 = raw[k]
        r1, y1 = raw[k + 1]
        for s in range(subdiv):
            u = s / subdiv
            us = u * u * (3.0 - 2.0 * u)
            out.append((r0 + (r1 - r0) * us, y0 + (y1 - y0) * u))
    out.append(raw[-1])
    return out


def build_obsidian_base() -> MeshBuilder:
    m = MeshBuilder()
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.215, 0.0), (0.228, 0.015), (0.224, 0.075),
        (0.205, 0.095), (0.175, 0.105), (0.0, 0.105),
    ], 2), radial_segs=56, flute_amp=0.018, flute_count=24)
    return m


def build_terracotta_vessel() -> MeshBuilder:
    m = MeshBuilder()
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.125, 0.0), (0.178, 0.055), (0.195, 0.135),
        (0.176, 0.215), (0.128, 0.265), (0.118, 0.285), (0.0, 0.285),
    ], 4), radial_segs=56, flute_amp=0.042, flute_count=18)
    return m


def build_brass_collar() -> MeshBuilder:
    m = MeshBuilder()
    # Sculpted flaring champagne-brass gallery bowl + central slender spine rod.
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.105, 0.0), (0.145, 0.018), (0.225, 0.068),
        (0.242, 0.092), (0.222, 0.105), (0.145, 0.088), (0.095, 0.082), (0.0, 0.082),
    ], 4), radial_segs=56)
    return m


def build_cobalt_arch() -> MeshBuilder:
    m = MeshBuilder()
    m.add_arch_tube(rx=0.148, ry=0.185, tube_rx=0.048, tube_rz=0.064, steps=40, segs=30)
    return m


def build_emerald_lens() -> MeshBuilder:
    m = MeshBuilder()
    # Generous rounded asymmetric jade cushion disc.
    prof = []
    steps = 28
    for i in range(steps + 1):
        t = i / steps
        ang = -math.pi * 0.5 + math.pi * t
        r = 0.158 * math.cos(ang)
        y = 0.058 + 0.058 * math.sin(ang)
        prof.append((max(0.0, r), y))
    m.add_lathe(prof, radial_segs=48, x_scale=1.08, z_scale=0.86)
    return m


def build_ivory_finial() -> MeshBuilder:
    m = MeshBuilder()
    # Tall sculpted porcelain flame/teardrop spire crowning the totem.
    h = 0.265
    prof = []
    steps = 36
    for i in range(steps + 1):
        t = i / steps
        y = t * h
        if t <= 0.001 or t >= 0.999:
            r = 0.0
        else:
            r = 0.082 * math.sin(t * math.pi) * (0.38 + 0.92 * (1.0 - t) ** 0.78)
        prof.append((r, y))
    m.add_lathe(prof, radial_segs=44, flute_amp=0.025, flute_count=10)
    return m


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

    parts_spec = [
        ("obsidian_base", build_obsidian_base(), 0, [0.0, 0.0, 0.0]),
        ("terracotta_vessel", build_terracotta_vessel(), 3, [0.0, 0.102, 0.0]),
        ("brass_collar", build_brass_collar(), 1, [0.0, 0.382, 0.0]),
        ("cobalt_arch", build_cobalt_arch(), 2, [0.0, 0.478, 0.0]),
        ("emerald_lens", build_emerald_lens(), 4, [0.0, 0.708, 0.0]),
        ("ivory_finial", build_ivory_finial(), 5, [0.0, 0.820, 0.0]),
    ]

    textures_png = [
        make_ceramic_png((42, 46, 56), (26, 29, 36), speckle=8.0),
        make_brushed_brass_png(),
        make_ceramic_png((46, 108, 252), (16, 48, 178), speckle=5.0),
        make_ceramic_png((232, 98, 62), (186, 62, 34), speckle=15.0),
        make_ceramic_png((30, 176, 144), (12, 108, 92), speckle=6.0),
        make_ceramic_png((248, 244, 235), (226, 218, 204), speckle=9.0),
    ]
    images = [{"bufferView": add_view(png), "mimeType": "image/png"} for png in textures_png]
    textures = [{"source": i, "sampler": 0} for i in range(len(images))]

    materials = [
        {"name": "Satin Obsidian", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.14, "roughnessFactor": 0.36}},
        {"name": "Brushed Champagne Brass", "pbrMetallicRoughness": {"baseColorTexture": {"index": 1}, "metallicFactor": 0.92, "roughnessFactor": 0.22}},
        {"name": "Cobalt Ceramic Glaze", "pbrMetallicRoughness": {"baseColorTexture": {"index": 2}, "metallicFactor": 0.06, "roughnessFactor": 0.14}},
        {"name": "Terracotta Stoneware", "pbrMetallicRoughness": {"baseColorTexture": {"index": 3}, "metallicFactor": 0.02, "roughnessFactor": 0.56}},
        {"name": "Emerald Celadon Glaze", "pbrMetallicRoughness": {"baseColorTexture": {"index": 4}, "metallicFactor": 0.08, "roughnessFactor": 0.16}},
        {"name": "Porcelain Bisque", "pbrMetallicRoughness": {"baseColorTexture": {"index": 5}, "metallicFactor": 0.02, "roughnessFactor": 0.28}},
    ]

    meshes = []
    nodes = [{"name": "Atelier Totem · CC0", "children": list(range(1, len(parts_spec) + 1))}]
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
            "generator": "SceneView procedural atelier totem",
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

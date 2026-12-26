#!/usr/bin/env python3
"""Procedural CC0-1.0 'Atelier Totem' sculpture for SceneView's Picking & Collision demo.

Rebuilt with Python 3 standard library only — zero external assets, zero trademarks.
Produces an uncompressed glTF 2.0 GLB of six modernist stacked ceramic, stone, and
brushed-brass pieces arranged vertically along a machined central brass spindle so each
part can be picked (`ModelNode.onPartTap`), popped out, and slid independently.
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
        row_grain = (_hash2(3, y) - 0.5) * 9.0
        for x in range(size):
            streak = row_grain + math.sin((x / size) * math.tau * 2.0) * 3.0
            rows.extend((
                _clamp8(236 + band + streak),
                _clamp8(194 + band * 0.85 + streak * 0.85),
                _clamp8(106 + band * 0.55 + streak * 0.55),
                255,
            ))
    return _png(size, size, rows)


def make_ceramic_png(
    top_rgb: tuple[int, int, int],
    bot_rgb: tuple[int, int, int],
    speckle: float = 7.0,
    size: int = 128,
) -> bytes:
    rows = bytearray()
    for y in range(size):
        rows.append(0)
        t = y / (size - 1)
        ts = t * t * (3.0 - 2.0 * t)
        for x in range(size):
            wave = math.sin((x / (size - 1)) * math.tau * 3.0 + t * 4.0) * 3.5
            grain = round((_hash2(x // 2, y // 2) - 0.5) * speckle * 0.55)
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
        y_offset: float = 0.0,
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
                self.pos.append((r * ca * x_scale, y + y_offset, r * sa * z_scale))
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

    def add_arch_tube(
        self,
        rx: float,
        ry: float,
        tube_rx: float,
        tube_rz: float,
        steps: int = 40,
        segs: int = 30,
    ) -> None:
        """Sweeps a smooth, outward-wound sculpted ceramic vault arch in the XY plane."""
        base = len(self.pos)
        cols = segs + 1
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
            nx0, ny0 = -ty, tx
            v = i / steps
            # Subtle foot bevel on the first/last step so the feet feel crafted even when lifted.
            foot_taper = 0.92 if (i == 0 or i == steps) else 1.0
            for j in range(cols):
                u = j / segs
                a = u * math.tau
                ca, sa = math.cos(a), math.sin(a)
                dx = nx0 * (tube_rx * foot_taper * ca)
                dy = ny0 * (tube_rx * foot_taper * ca)
                dz = tube_rz * foot_taper * sa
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
                self.pos.append((px + nx0 * tube_rx * 0.92 * ca, py + ny0 * tube_rx * 0.92 * ca, tube_rz * 0.92 * sa))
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
    """Precision-turned stepped satin-obsidian architectural plinth (zero wobbly ripples)."""
    m = MeshBuilder()
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.212, 0.0), (0.228, 0.012), (0.228, 0.064),
        (0.216, 0.078), (0.194, 0.082), (0.188, 0.098), (0.174, 0.106), (0.0, 0.106),
    ], 2), radial_segs=56)
    return m


def build_terracotta_vessel() -> MeshBuilder:
    """Hand-fluted matte stoneware terracotta amphora drum."""
    m = MeshBuilder()
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.125, 0.0), (0.180, 0.056), (0.198, 0.138),
        (0.178, 0.218), (0.130, 0.268), (0.118, 0.286), (0.0, 0.286),
    ], 4), radial_segs=56, flute_amp=0.044, flute_count=18)
    return m


def build_brass_collar() -> MeshBuilder:
    """Flaring brushed champagne-brass gallery bowl with a central machined brass spindle pin."""
    m = MeshBuilder()
    m.add_lathe(smooth_profile([
        (0.0, 0.0), (0.105, 0.0), (0.148, 0.018), (0.228, 0.068),
        (0.244, 0.092), (0.224, 0.105), (0.142, 0.088), (0.090, 0.082),
        (0.024, 0.082), (0.016, 0.092), (0.015, 0.210), (0.010, 0.225), (0.0, 0.228),
    ], 3), radial_segs=56)
    return m


def build_cobalt_arch() -> MeshBuilder:
    """Glossy SceneView cobalt glazed ceramic vault arch."""
    m = MeshBuilder()
    m.add_arch_tube(rx=0.146, ry=0.186, tube_rx=0.049, tube_rz=0.064, steps=40, segs=30)
    return m


def build_emerald_lens() -> MeshBuilder:
    """Sculpted celadon-emerald bevelled stone cushion with subtle sculptural crown."""
    m = MeshBuilder()
    prof = []
    steps = 32
    for i in range(steps + 1):
        t = i / steps
        ang = -math.pi * 0.5 + math.pi * t
        # Superellipse-like shoulder gives a crisp gallery jewel reflection along the upper rim.
        ca, sa = math.cos(ang), math.sin(ang)
        r = 0.162 * (abs(ca) ** 0.82)
        y = 0.064 + 0.064 * (math.copysign(abs(sa) ** 0.88, sa))
        prof.append((max(0.0, r), y))
    m.add_lathe(prof, radial_segs=48, x_scale=1.06, z_scale=0.88)
    return m


def build_ivory_finial() -> MeshBuilder:
    """Tall satin porcelain sculptural flame finial seated cleanly atop the emerald stone."""
    m = MeshBuilder()
    h = 0.275
    prof = []
    steps = 36
    for i in range(steps + 1):
        t = i / steps
        y = t * h
        if t <= 0.001 or t >= 0.999:
            r = 0.0
        else:
            r = 0.084 * math.sin(t * math.pi) * (0.36 + 0.94 * (1.0 - t) ** 0.76)
        prof.append((r, y))
    m.add_lathe(prof, radial_segs=44, flute_amp=0.022, flute_count=10)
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
        ("terracotta_vessel", build_terracotta_vessel(), 3, [0.0, 0.104, 0.0]),
        ("brass_collar", build_brass_collar(), 1, [0.0, 0.386, 0.0]),
        ("cobalt_arch", build_cobalt_arch(), 2, [0.0, 0.478, 0.0]),
        ("emerald_lens", build_emerald_lens(), 4, [0.0, 0.710, 0.0]),
        ("ivory_finial", build_ivory_finial(), 5, [0.0, 0.834, 0.0]),
    ]

    textures_png = [
        make_ceramic_png((38, 42, 52), (22, 25, 32), speckle=5.0),
        make_brushed_brass_png(),
        make_ceramic_png((48, 112, 255), (16, 48, 182), speckle=4.0),
        make_ceramic_png((234, 100, 64), (186, 62, 34), speckle=14.0),
        make_ceramic_png((28, 178, 146), (12, 108, 92), speckle=5.0),
        make_ceramic_png((250, 246, 238), (228, 220, 206), speckle=7.0),
    ]
    images = [{"bufferView": add_view(png), "mimeType": "image/png"} for png in textures_png]
    textures = [{"source": i, "sampler": 0} for i in range(len(images))]

    materials = [
        {"name": "Satin Obsidian", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.16, "roughnessFactor": 0.30}},
        {"name": "Brushed Champagne Brass", "pbrMetallicRoughness": {"baseColorTexture": {"index": 1}, "metallicFactor": 0.93, "roughnessFactor": 0.21}},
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

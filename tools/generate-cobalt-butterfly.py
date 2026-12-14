#!/usr/bin/env python3
"""Original SceneView butterfly, dedicated to CC0-1.0. No downloaded assets.

Rebuild with Python 3 (standard library only). The GLB embeds its painted scale/vein
texture, physically based double-sided wings and a seamless hinged wing animation.
"""
import json
import math
from pathlib import Path
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "samples/android-demo/src/main/assets/procedural/cobalt-butterfly.glb"


def png_texture():
    width = 512
    rows = bytearray()
    for py in range(width):
        rows.append(0)
        y = 0.23 - py / (width - 1) * 0.46
        for px in range(width):
            x = px / (width - 1) * 0.26
            angle = math.atan2(y, x + 0.006)
            radius = math.hypot(x, y)
            vein = abs(math.sin(angle * 16 + radius * 9)) < 0.065
            edge = radius > (0.208 if y > 0 else 0.155)
            scales = (math.sin(px * 1.8) * math.sin(py * 2.2) + 1) * 0.5
            glow = max(0, 1 - abs(radius - 0.12) * 6)
            color = (int(20 + 38 * glow + scales * 9), int(55 + 75 * glow), int(130 + 115 * glow))
            if vein or edge:
                color = (10, 19, 38)
            # Ivory marginal pearls and copper eyespots catch real room lighting.
            for cx, cy, r in [(0.165, 0.115, 0.023), (0.112, -0.10, 0.017)]:
                d = math.hypot(x - cx, y - cy) / r
                if d < 1:
                    color = (222, 165, 74) if d > 0.72 else (11, 22, 44) if d > 0.30 else (197, 226, 255)
            if edge and abs(math.sin(angle * 43)) > 0.96:
                color = (225, 233, 249)
            rows.extend((*color, 255))
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, width, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")


def build():
    binary = bytearray()
    views, accessors = [], []
    def view(data, target=None):
        while len(binary) % 4:
            binary.append(0)
        result = {"buffer": 0, "byteOffset": len(binary), "byteLength": len(data)}
        if target:
            result["target"] = target
        binary.extend(data)
        views.append(result)
        return len(views) - 1
    def accessor(values, size, kind="f", bounds=False):
        flat = [x for item in values for x in item] if size > 1 else values
        item = {"bufferView": view(struct.pack("<" + kind * len(flat), *flat)), "componentType": 5126 if kind == "f" else 5123,
                "count": len(values), "type": {1: "SCALAR", 2: "VEC2", 3: "VEC3", 4: "VEC4"}[size]}
        if bounds:
            item["min"] = [min(v[i] for v in values) for i in range(size)] if size > 1 else [min(values)]
            item["max"] = [max(v[i] for v in values) for i in range(size)] if size > 1 else [max(values)]
        accessors.append(item)
        return len(accessors) - 1

    # Smooth closed Catmull-Rom outlines; each lobe is triangulated about its centroid.
    upper = [(0.008, 0.008), (0.045, 0.11), (0.15, 0.20), (0.228, 0.16), (0.215, 0.075), (0.12, 0.018)]
    lower = [(0.01, -0.005), (0.135, -0.015), (0.165, -0.09), (0.115, -0.169), (0.052, -0.14)]
    positions, indices = [], []
    for outline in (upper, lower):
        ring = []
        for i in range(len(outline)):
            p0, p1, p2, p3 = [outline[j % len(outline)] for j in (i - 1, i, i + 1, i + 2)]
            for step in range(8):
                t = step / 8
                ring.append(tuple(0.5 * ((2*p1[k]) + (-p0[k]+p2[k])*t + (2*p0[k]-5*p1[k]+4*p2[k]-p3[k])*t*t + (-p0[k]+3*p1[k]-3*p2[k]+p3[k])*t*t*t) for k in range(2)))
        base = len(positions)
        positions.append((sum(p[0] for p in ring)/len(ring), sum(p[1] for p in ring)/len(ring), 0))
        positions.extend((x, y, 0.003 * math.sin(x * 14)) for x, y in ring)
        for j in range(len(ring)):
            indices.extend([base, base + 1 + (j + 1) % len(ring), base + 1 + j])
    wing = {"attributes": {"POSITION": accessor(positions, 3, bounds=True), "NORMAL": accessor([(0, 0, 1)] * len(positions), 3),
                           "TEXCOORD_0": accessor([(p[0]/0.26, (0.23-p[1])/0.46) for p in positions], 2)},
            "indices": accessor(indices, 1, "H"), "material": 0}
    # A smooth, tapered abdomen and head, one mesh, low enough cost for four flyers.
    body_positions, normals, body_indices = [], [], []
    for cy, ry, rx in [(0, 0.085, 0.009), (0.086, 0.014, 0.013)]:
        base = len(body_positions)
        for j in range(13):
            a = math.pi*j/12
            for i in range(17):
                b = 2*math.pi*i/16
                n = (math.sin(a)*math.cos(b), math.cos(a), math.sin(a)*math.sin(b))
                body_positions.append((rx*n[0], cy+ry*n[1], rx*n[2]))
                normal = (n[0]/rx, n[1]/ry, n[2]/rx)
                length = math.sqrt(sum(v*v for v in normal))
                normals.append(tuple(v/length for v in normal))
        for j in range(12):
            for i in range(16):
                a = base+j*17+i
                body_indices.extend([a, a+1, a+17, a+1, a+18, a+17])
    body = {"attributes": {"POSITION": accessor(body_positions, 3, bounds=True), "NORMAL": accessor(normals, 3)},
            "indices": accessor(body_indices, 1, "H"), "material": 1}
    times = [i * 0.04 for i in range(9)]
    time_accessor = accessor(times, 1, bounds=True)
    channels, samplers = [], []
    for node, sign in [(1, 1), (2, -1)]:
        rotations = []
        for t in times:
            angle = sign * (0.25 + 0.85*(0.5-0.5*math.cos(t/0.32*2*math.pi)))
            rotations.append((0, math.sin(angle/2), 0, math.cos(angle/2)))
        samplers.append({"input": time_accessor, "output": accessor(rotations, 4), "interpolation": "LINEAR"})
        channels.append({"sampler": len(samplers)-1, "target": {"node": node, "path": "rotation"}})
    image_view = view(png_texture())
    for primitive in (wing, body):
        for attribute in primitive["attributes"].values():
            views[accessors[attribute]["bufferView"]]["target"] = 34962
        views[accessors[primitive["indices"]]["bufferView"]]["target"] = 34963
    document = {
        "asset": {"version": "2.0", "generator": "SceneView procedural butterfly", "copyright": "SceneView contributors — CC0-1.0"},
        "scene": 0, "scenes": [{"nodes": [0]}],
        "nodes": [{"name": "Cobalt butterfly · CC0", "children": [1, 2, 3]}, {"name": "Right wing", "mesh": 0},
                  {"name": "Left wing", "mesh": 0, "scale": [-1, 1, 1]}, {"name": "Body", "mesh": 1}],
        "meshes": [{"primitives": [wing]}, {"primitives": [body]}],
        "materials": [{"name": "Cobalt scales", "doubleSided": True, "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.32, "roughnessFactor": 0.38}},
                      {"name": "Graphite chitin", "pbrMetallicRoughness": {"baseColorFactor": [0.018, 0.024, 0.04, 1], "metallicFactor": 0.25, "roughnessFactor": 0.32}}],
        "images": [{"bufferView": image_view, "mimeType": "image/png"}], "textures": [{"source": 0, "sampler": 0}],
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 33071, "wrapT": 33071}],
        "animations": [{"name": "Flutter", "channels": channels, "samplers": samplers}],
        "bufferViews": views, "accessors": accessors, "buffers": [{"byteLength": len(binary)}],
    }
    encoded = json.dumps(document, separators=(",", ":"), ensure_ascii=True).encode()
    encoded += b" " * (-len(encoded) % 4)
    binary.extend(b"\0" * (-len(binary) % 4))
    result = struct.pack("<III", 0x46546C67, 2, 28+len(encoded)+len(binary)) + struct.pack("<II", len(encoded), 0x4E4F534A) + encoded + struct.pack("<II", len(binary), 0x004E4942) + binary
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(result)
    print(f"{OUTPUT.relative_to(ROOT)}: {len(result):,} bytes")


if __name__ == "__main__":
    build()

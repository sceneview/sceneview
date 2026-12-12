#!/usr/bin/env python3
"""Rebuild the Android demo's original SceneView Prism Core with Python 3."""

import argparse
from itertools import combinations, product
import json
import math
from pathlib import Path
import struct


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "samples/android-demo/src/main/assets/procedural/sceneview_hero_core.glb"
HALF_SIDE = 0.125
CHAMFER = 0.015
RING_INNER, RING_OUTER = 0.191, 0.195
UP = (0, 1, 0)


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def mul(a, scalar):
    return tuple(x * scalar for x in a)


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def cross(a, b):
    x, y, z = a
    u, v, w = b
    return y * w - z * v, z * u - x * w, x * v - y * u


def unit(a):
    return mul(a, 1 / math.sqrt(dot(a, a)))


def mix(a, b, weight):
    return add(mul(a, 1 - weight), mul(b, weight))


def axis_rotation(axis, degrees):
    half_angle = math.radians(degrees) / 2
    return (*mul(axis, math.sin(half_angle)), math.cos(half_angle))


class Primitive:
    """Indexed, flat-shaded polygons with a UV0 channel for the studio filamats."""

    def __init__(self, material):
        self.material = material
        self.positions, self.normals, self.uvs, self.indices = [], [], [], []

    def face(self, points, outward):
        normal = unit(cross(sub(points[1], points[0]), sub(points[2], points[0])))
        if dot(normal, outward) < 0:
            points = points[::-1]
            normal = mul(normal, -1)
        first = len(self.positions)
        u = unit(sub(points[1], points[0]))
        v = cross(normal, u)
        for point in points:
            self.positions.append(point)
            self.normals.append(normal)
            self.uvs.append((0.5 + dot(point, u), 0.5 + dot(point, v)))
        for i in range(1, len(points) - 1):
            self.indices.extend((first, first + i, first + i + 1))


def bridge(primitive, a, b, outward):
    for i, j in zip(range(len(a)), (*range(1, len(a)), 0)):
        quad = (a[i], a[j], b[j], b[i])
        primitive.face(quad, outward(quad))


def square(half, cut, height):
    return [(x, height, z) for x, z in (
        (-half + cut, -half), (half - cut, -half), (half, -half + cut), (half, half - cut),
        (half - cut, half), (-half + cut, half), (-half, half - cut), (-half, -half + cut),
    )]


def shell():
    glass, frost, bevel = map(Primitive, range(3))
    h, inset = HALF_SIDE, HALF_SIDE - CHAMFER
    # Six face planes, twelve edge chamfers and eight triangular corners.
    for axis in range(3):
        for sign in (-1, 1):
            if (axis, sign) == (1, 1):
                continue
            plane, outward = [], [0, 0, 0]
            outward[axis] = sign
            for a, b in ((-inset, -inset), (inset, -inset), (inset, inset), (-inset, inset)):
                point = [a, b]
                point.insert(axis, sign * h)
                plane.append(point)
            glass.face(plane, outward)
    for a, b in combinations(range(3), 2):
        edge = 3 - a - b
        for sa, sb in product((-1, 1), repeat=2):
            quad, outward = [], [0, 0, 0]
            outward[a], outward[b] = sa, sb
            for ha, hb, end in ((h, inset, -inset), (h, inset, inset),
                                (inset, h, inset), (inset, h, -inset)):
                point = [0, 0, 0]
                point[a], point[b], point[edge] = ha * sa, hb * sb, end
                quad.append(point)
            bevel.face(quad, outward)
    for signs in product((-1, 1), repeat=3):
        bevel.face([tuple(s * (h if i == axis else inset) for i, s in enumerate(signs))
                    for axis in range(3)], signs)

    # Finish the top plane around a shallow, bevelled recess with a frosted bottom.
    rim = square(inset, 0.003, h)
    lip = square(0.083, 0.009, h)
    bed = square(0.077, 0.008, h - 0.006)
    bridge(glass, rim, lip, lambda _: UP)
    bridge(bevel, lip, bed, lambda _: UP)
    for index, (sx, sz) in zip((1, 3, 5, 7), ((1, -1), (1, 1), (-1, 1), (-1, -1))):
        glass.face((rim[index], (sx * inset, h, sz * inset), rim[(index + 1) % 8]), UP)
    frost.face(bed, UP)
    return glass, frost, bevel


def core():
    titanium, veins = Primitive(3), Primitive(4)
    phi = (1 + math.sqrt(5)) / 2
    vertices = [(0, a, b * phi) for a, b in product((-1, 1), repeat=2)]
    vertices += [(z, x, y) for x, y, z in vertices] + [(y, z, x) for x, y, z in vertices]
    edges = {(a, b) for a, b in combinations(range(12), 2)
             if math.isclose(math.dist(vertices[a], vertices[b]), 2)}
    points = {}
    for a, b in sorted(edges):
        for start, end in ((a, b), (b, a)):
            points[start, end] = mul(unit(mix(vertices[start], vertices[end], 1 / 3)), 0.081)
    # Truncate each icosahedron vertex into a pentagon and each face into a hexagon.
    faces = [[edge for edge in points if edge[0] == v] for v in range(12)]
    faces += [[(a, b) for a, b in points if a in face and b in face]
              for face in combinations(range(12), 3) if all(e in edges for e in combinations(face, 2))]
    seams = set()
    for face in faces:
        center = tuple(sum(points[i][axis] for i in face) / len(face) for axis in range(3))
        normal = unit(center)
        u = unit(sub(points[face[0]], center))
        v = cross(normal, u)
        face.sort(key=lambda i: math.atan2(dot(points[i], v), dot(points[i], u)))
        outline = [points[i] for i in face]
        plate = [add(mix(point, center, 0.13), mul(normal, 0.005)) for point in outline]
        bridge(titanium, outline, plate, lambda _: normal)
        titanium.face(plate, normal)
        seams.update(tuple(sorted((a, b))) for a, b in zip(face, face[1:] + face[:1]))

    # A thin raised light pipe on each shared edge, with breaks where three plates meet.
    for a, b in sorted(seams):
        p, q = points[a], points[b]
        normal = unit(add(p, q))
        offset = mul(normal, 0.0007)
        start, end = add(mix(p, q, 0.075), offset), add(mix(p, q, 0.925), offset)
        across = unit(cross(normal, sub(end, start)))
        section = [mul(add(mul(across, math.cos(t)), mul(normal, math.sin(t))), 0.0009)
                   for t in (0, math.tau / 3, 2 * math.tau / 3)]
        bridge(veins, [add(start, d) for d in section], [add(end, d) for d in section],
               lambda face: sub(add(face[0], face[1]), mul(start, 2)))
    return titanium, veins


def brackets():
    metal, trim = Primitive(5), Primitive(6)
    pitch = math.atan(1 / math.sqrt(2))
    up = (0, math.cos(pitch), -math.sin(pitch))
    front = (0, -up[2], up[1])
    # Four corner brackets on a plane facing the opening camera, with inset front and back caps.
    length, width, chamfer, depth = 0.047, 0.013125, 0.0016, 0.008
    for sx, sy in product((-1, 1), repeat=2):
        corner = add((sx * 0.181, HALF_SIDE, 0), add(mul(up, sy * 0.129), mul(front, 0.070)))

        def outline(inset, z):
            points = [(inset, inset), (length - inset, inset), (length - inset, width - inset),
                      (width - inset, width - inset), (width - inset, length - inset),
                      (inset, length - inset)]
            return [add(add(corner, (-sx * x, 0, 0)), add(mul(up, -sy * y), mul(front, z)))
                    for x, y in points]

        front_cap = outline(chamfer, depth / 2)
        front_rim = outline(0, depth / 2 - chamfer)
        back_rim = outline(0, -depth / 2 + chamfer)
        back_cap = outline(chamfer, -depth / 2)
        # Two convex quads fill each L cap. Side panels point away from the adjacent arm.
        directions = [mul(up, sy), (-sx, 0, 0), mul(up, -sy), (-sx, 0, 0), mul(up, -sy), (sx, 0, 0)]
        for cap, outward in ((front_cap, front), (back_cap, mul(front, -1))):
            for corners in ((0, 1, 2, 3), (0, 3, 4, 5)):
                metal.face([cap[i] for i in corners], outward)
        for i, direction in enumerate(directions):
            j = (i + 1) % len(front_rim)
            for part, a, b, outward in (
                (trim, front_cap, front_rim, add(front, direction)),
                (metal, front_rim, back_rim, direction),
                (trim, back_rim, back_cap, sub(direction, front)),
            ):
                part.face((a[i], a[j], b[j], b[i]), outward)
    return metal, trim


def ring():
    ring_mesh = Primitive(7)
    # A shallow crown keeps the XZ annulus from vanishing edge-on.
    segments = 72
    for r, y, slope in ((RING_INNER, 0, -0.25), (0.193, 0.0005, 0), (RING_OUTER, 0, 0.25)):
        for i in range(segments):
            angle = math.tau * i / segments
            x, z = math.cos(angle), math.sin(angle)
            ring_mesh.positions.append((r * x, y, r * z))
            ring_mesh.normals.append(unit((slope * x, 1, slope * z)))
            ring_mesh.uvs.append((0.5 + r * x, 0.5 + r * z))
    for row in (0, segments):
        for i in range(segments):
            a, b = row + i, row + (i + 1) % segments
            ring_mesh.indices.extend((a, b, b + segments, a, b + segments, a + segments))
    return ring_mesh


def linear_rgb(hex_color):
    srgb = [int(hex_color[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    return [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in srgb]


def material(name, color, metallic, roughness, *, alpha=1, coat=0, emission=None, two_sided=False):
    result = {
        "name": name,
        "pbrMetallicRoughness": {
            "baseColorFactor": [*linear_rgb(color), alpha],
            "metallicFactor": metallic,
            "roughnessFactor": roughness,
        },
    }
    extensions = {}
    if alpha < 1:
        result["alphaMode"] = "BLEND"
    if two_sided:
        result["doubleSided"] = True
    if coat:
        extensions["KHR_materials_clearcoat"] = {"clearcoatFactor": coat, "clearcoatRoughnessFactor": 0.03}
    if emission:
        tint, strength = emission
        result["emissiveFactor"] = linear_rgb(tint)
        extensions["KHR_materials_emissive_strength"] = {"emissiveStrength": strength}
    if extensions:
        result["extensions"] = extensions
    return result


def build():
    binary = bytearray()
    views, accessors, meshes = [], [], []

    def accessor(values, size, kind="f", bounds=False):
        flat = [x for item in values for x in item] if size > 1 else values
        data = struct.pack("<" + kind * len(flat), *flat)
        binary.extend(bytes(-len(binary) % 4))
        views.append({"buffer": 0, "byteOffset": len(binary), "byteLength": len(data),
                      "target": 34963 if kind == "H" else 34962})
        binary.extend(data)
        acc = {"bufferView": len(views) - 1, "componentType": 5123 if kind == "H" else 5126,
               "count": len(values), "type": {1: "SCALAR", 2: "VEC2", 3: "VEC3"}[size]}
        if bounds:
            acc["min"] = [min(column) for column in zip(*values)]
            acc["max"] = [max(column) for column in zip(*values)]
        accessors.append(acc)
        return len(accessors) - 1

    def mesh(name, *primitives):
        meshes.append({"name": name, "primitives": [{
            "attributes": {"POSITION": accessor(p.positions, 3, bounds=True),
                           "NORMAL": accessor(p.normals, 3),
                           "TEXCOORD_0": accessor(p.uvs, 2)},
            "indices": accessor(p.indices, 1, "H"),
            "material": p.material,
        } for p in primitives]})
        return {"name": name, "mesh": len(meshes) - 1}

    titanium, veins = core()
    gltf = {
        "asset": {"version": "2.0", "generator": "SceneView Prism Core", "copyright": "SceneView contributors"},
        "scene": 0,
        "scenes": [{"nodes": [0, 4, 5]}],
        "nodes": [
            {"name": "Levitation", "children": [1, 2]},
            dict(mesh("OuterGlassCube", *shell()), translation=[0, HALF_SIDE, 0],
                 rotation=axis_rotation(UP, 45)),
            dict(mesh("InnerCore", titanium), translation=[0, HALF_SIDE, 0], children=[3]),
            mesh("InnerCoreVeins", veins),
            mesh("ArBrackets", *brackets()),
            dict(mesh("OrbitalRing", ring()), translation=[0, 0.103, 0], rotation=axis_rotation((0, 0, 1), 13)),
        ],
        "extensionsUsed": ["KHR_materials_clearcoat", "KHR_materials_emissive_strength"],
        # Embedded materials also render in AR and in generic glTF viewers.
        "materials": [
            material("Sapphire glass", "2B7FFF", 0, 0.04, alpha=0.28, coat=1),
            material("Frosted recess", "88B6F9", 0, 0.32, alpha=0.53, coat=0.35),
            material("Sapphire chamfer", "4699FF", 0, 0.11, alpha=0.67, coat=1),
            material("Titanium", "111827", 0.92, 0.22),
            material("Core seams", "38BDF8", 0, 0.30, emission=("38BDF8", 2.2)),
            material("Chrome", "B7C7DA", 0.94, 0.16),
            material("Cobalt trim", "2666D6", 0.89, 0.20),
            material("Orbital halo", "42A9FF", 0, 0.25, alpha=0.35,
                     emission=("38BDF8", 1.4), two_sided=True),
        ],
        "meshes": meshes,
        "accessors": accessors,
        "bufferViews": views,
        "buffers": [{"byteLength": len(binary)}],
    }
    json_chunk = json.dumps(gltf, separators=(",", ":"), allow_nan=False).encode()
    json_chunk += b" " * (-len(json_chunk) % 4)
    binary.extend(bytes(-len(binary) % 4))
    return (struct.pack("<4sII", b"glTF", 2, 28 + len(json_chunk) + len(binary))
            + struct.pack("<I4s", len(json_chunk), b"JSON") + json_chunk
            + struct.pack("<I4s", len(binary), b"BIN\0") + binary)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    args = parser.parse_args()
    glb = build()
    args.output.write_bytes(glb)
    print(f"{args.output.name}: {len(glb):,} bytes")

#!/usr/bin/env python3
"""Exercise split-blend-glb.py on small models built here."""

import copy
import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest
import zlib


SCRIPT = Path(__file__).with_name("split-blend-glb.py")
SPEC = importlib.util.spec_from_file_location("split_blend_glb", SCRIPT)
TOOL = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(TOOL)


def png(alpha, filters=None):
    """An RGBA PNG with the given rows of alpha values, one filter type per row."""
    width, height = len(alpha[0]), len(alpha)
    pixels = [b"".join(bytes((9, 9, 9, a)) for a in row) for row in alpha]
    raw, above = b"", bytes(width * 4)
    for y, row in enumerate(pixels):
        kind = filters[y] if filters else 0
        raw += bytes((kind,))
        for i, value in enumerate(row):
            left, up = row[i - 4] if i >= 4 else 0, above[i]
            corner = above[i - 4] if i >= 4 else 0
            near = left + up - corner
            paeth = min((abs(near - left), 0, left), (abs(near - up), 1, up), (abs(near - corner), 2, corner))[2]
            raw += bytes(((value - (0, left, up, (left + up) >> 1, paeth)[kind]) & 255,))
        above = row

    def chunk(name, data):
        return struct.pack(">I", len(data)) + name + data + struct.pack(">I", zlib.crc32(name + data))
    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def model(alpha, triangles, **material):
    """One mesh whose triangles are given by the U of their center, on a one-row strip of texels."""
    uvs, indices = [], []
    for u in triangles:
        indices += [len(uvs), len(uvs) + 1, len(uvs) + 2]
        uvs += [(u - .01, .4), (u + .01, .4), (u, .6)]
    parts = [struct.pack(f"<{len(uvs) * 2}f", *(v for uv in uvs for v in uv)),
             struct.pack(f"<{len(indices)}H", *indices), png(alpha)]
    binary, views = b"", []
    for part in parts:
        views.append({"buffer": 0, "byteOffset": len(binary), "byteLength": len(part)})
        binary += part + bytes(-len(part) % 4)
    texture = {"baseColorTexture": {"index": 0}}
    return {
        "asset": {"version": "2.0"}, "buffers": [{"byteLength": len(binary)}], "bufferViews": views,
        "accessors": [
            {"bufferView": 0, "componentType": 5126, "type": "VEC2", "count": len(uvs)},
            {"bufferView": 1, "componentType": 5123, "type": "SCALAR", "count": len(indices)}],
        "images": [{"bufferView": 2, "mimeType": "image/png"}], "textures": [{"source": 0}],
        "materials": [{"name": "Body", "alphaMode": "BLEND", "pbrMetallicRoughness": texture, **material}],
        "meshes": [{"primitives": [{"attributes": {"TEXCOORD_0": 0}, "indices": 1, "material": 0}]}],
        "nodes": [{"name": "Car", "mesh": 0}],
    }, bytearray(binary)


STRIP = [[255] * 8 + [40] * 8] * 4  # the left half of the texture is solid, the right half is glass


class SplitBlendTest(unittest.TestCase):
    def triangles(self, gltf, binary, primitive):
        indices = TOOL.read_accessor(gltf, binary, primitive["indices"])
        return [indices[i] // 3 for i in range(0, len(indices), 3)]

    def test_solid_triangles_become_opaque_and_the_glass_stays_blended(self):
        gltf, binary = model(STRIP, [.1, .9, .2, .3])
        before = copy.deepcopy(gltf)
        self.assertEqual(TOOL.split(gltf, binary), ["Body: 3 solid triangles, 1 transparent"])
        body, glass = gltf["materials"]
        self.assertNotIn("alphaMode", body)
        self.assertEqual((body["name"], glass["name"], glass["alphaMode"]), ("Body", "Body_transparent", "BLEND"))
        first, second = gltf["meshes"][0]["primitives"]
        self.assertEqual((first["material"], self.triangles(gltf, binary, first)), (0, [0, 2, 3]))
        self.assertEqual((second["material"], self.triangles(gltf, binary, second)), (1, [1]))
        self.assertEqual(first["attributes"], second["attributes"])
        for key in ("nodes", "images", "textures", "bufferViews", "buffers"):
            self.assertEqual(gltf[key], before[key])

    def test_a_triangle_that_touches_the_glass_stays_with_it(self):
        gltf, binary = model(STRIP, [.1, .2, .5])
        TOOL.split(gltf, binary)
        self.assertEqual(self.triangles(gltf, binary, gltf["meshes"][0]["primitives"][1]), [2])

    def test_a_mostly_transparent_primitive_stays_whole(self):
        gltf, binary = model(STRIP, [.1, .8, .9])
        before = copy.deepcopy(gltf), bytes(binary)
        self.assertEqual(TOOL.split(gltf, binary), ["Body: left alone, no solid part"])
        self.assertEqual((gltf, bytes(binary)), before)

    def test_a_fully_solid_material_only_loses_its_alpha_mode(self):
        gltf, binary = model([[255] * 16] * 4, [.1, .9])
        self.assertEqual(TOOL.split(gltf, binary), ["Body: 2 solid triangles, 0 transparent"])
        self.assertEqual(len(gltf["materials"]), 1)
        self.assertNotIn("alphaMode", gltf["materials"][0])

    def test_intended_transparency_is_left_alone(self):
        tinted = {"pbrMetallicRoughness": {"baseColorFactor": [1, 1, 1, .5]}}
        for material in (tinted, {"extensions": {"KHR_materials_transmission": {}}}, {"alphaMode": "MASK"}):
            gltf, binary = model(STRIP, [.1, .2], **material)
            before = copy.deepcopy(gltf)
            TOOL.split(gltf, binary)
            self.assertEqual(gltf, before)

    def test_indices_that_something_else_reads_are_refused(self):
        paint = {"attributes": {"TEXCOORD_0": 0}, "indices": 1, "material": 1}
        for layout in ("same accessor", "same bytes", "some of the bytes"):
            with self.subTest(layout):
                gltf, binary = model(STRIP, [.1, .9, .2, .3])
                gltf["materials"].append({"name": "Paint"})
                gltf["meshes"].append({"primitives": [dict(paint)]})
                if layout != "same accessor":
                    gltf["accessors"].append(dict(gltf["accessors"][1]))
                    gltf["meshes"][1]["primitives"][0]["indices"] = 2
                if layout == "some of the bytes":
                    gltf["accessors"][2].update(byteOffset=6, count=3)
                before = bytes(binary)
                with self.assertRaisesRegex(ValueError, "Body: its indices are shared with another primitive"):
                    TOOL.split(gltf, binary)
                self.assertEqual(bytes(binary), before)

    def test_primitives_of_one_material_may_share_their_indices(self):
        gltf, binary = model(STRIP, [.1, .9, .2, .3])
        gltf["meshes"].append(copy.deepcopy(gltf["meshes"][0]))
        TOOL.split(gltf, binary)
        for mesh in gltf["meshes"]:
            self.assertEqual([(p["material"], self.triangles(gltf, binary, p)) for p in mesh["primitives"]],
                             [(0, [0, 2, 3]), (1, [1])])

    def test_what_the_tool_cannot_read_is_refused(self):
        def no_uv(gltf, primitive):
            primitive["attributes"] = {"POSITION": 0}

        def signed_uv(gltf, primitive):
            gltf["accessors"][0].update(componentType=5122, normalized=True)

        def draco(gltf, primitive):
            del gltf["accessors"][0]["bufferView"], gltf["accessors"][1]["bufferView"]
            primitive["extensions"] = {"KHR_draco_mesh_compression": {}}

        def variants(gltf, primitive):
            primitive["extensions"] = {"KHR_materials_variants": {"mappings": [{"material": 0, "variants": [0]}]}}

        for change, message in ((no_uv, "a texture but no TEXCOORD_0"), (signed_uv, "signed integers"),
                                (draco, "Draco compressed geometry"), (variants, "KHR_materials_variants")):
            with self.subTest(message):
                gltf, binary = model(STRIP, [.1, .9, .2])
                change(gltf, gltf["meshes"][0]["primitives"][0])
                with self.assertRaisesRegex(ValueError, message):
                    TOOL.split(gltf, binary)

    def test_a_mesh_drawn_with_one_material_can_be_dropped(self):
        gltf, _ = model(STRIP, [.1])
        gltf["materials"].append({"name": "Floor"})
        gltf["meshes"].append({"primitives": [{"attributes": {"TEXCOORD_0": 0}, "indices": 1, "material": 1}]})
        gltf["nodes"].append({"name": "Disk", "mesh": 1})
        self.assertEqual(TOOL.drop(gltf, "Floor"), "Floor: dropped from 1 node")
        self.assertEqual(gltf["nodes"], [{"name": "Car", "mesh": 0}, {"name": "Disk"}])
        with self.assertRaisesRegex(ValueError, "no mesh is drawn only with the material Flor"):
            TOOL.drop(gltf, "Flor")

    def test_alpha_survives_every_png_filter(self):
        rows = [[(x * 37 + y * 91) % 256 for x in range(7)] for y in range(5)]
        self.assertEqual([list(row) for row in TOOL.png_alpha(png(rows, [0, 1, 2, 3, 4]))], rows)

    def test_a_written_file_reads_back(self):
        gltf, binary = model(STRIP, [.1, .9, .2])
        TOOL.split(gltf, binary)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "fixed.glb"
            TOOL.write_glb(path, gltf, binary)
            self.assertEqual(TOOL.read_glb(path), (gltf, binary))
            self.assertEqual(path.stat().st_size, struct.unpack_from("<I", path.read_bytes(), 8)[0])


if __name__ == "__main__":
    unittest.main()

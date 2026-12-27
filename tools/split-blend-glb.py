#!/usr/bin/env python3
"""Give the solid part of a BLEND material a material of its own.

Many exporters give a whole object `alphaMode: BLEND` for the sake of one window. Blended
triangles do not write depth, so the inside and the far side of the object show through its
front (#6243). This tool reads the base color texture under every triangle of such a material:

  - solid triangles keep the material, which becomes OPAQUE;
  - the others (glass, hair, a fade) move to a new BLEND material, `<name>_transparent`.

Only the index buffer is reordered. Vertices, textures, skins, animations, node names and
material numbers do not change, and a primitive that is cut keeps its number: its transparent
part is added at the end of the mesh. A primitive that is mostly transparent stays whole.

    python3 tools/split-blend-glb.py model.glb                 # report, change nothing
    python3 tools/split-blend-glb.py model.glb -o fixed.glb    # write the repaired file

A material is left alone when it is transparent on purpose: a color factor below 1, or
transmission. Python 3 only, no dependency. Textures must be embedded PNG or JPEG files, and the
geometry must not be compressed. What the tool cannot repair safely, it refuses, and writes nothing.

`assets/catalog.json` keeps the exact command of each demo model repaired this way (#6243).
"""
import argparse
import copy
import json
import math
import struct
import sys
import zlib
from pathlib import Path

SOLID_ALPHA = 250  # of 255: what an 8-bit export writes for "opaque", give or take
FORMATS = {5121: "B", 5123: "H", 5125: "I", 5126: "f"}
WIDTHS = {"SCALAR": 1, "VEC2": 2}
SPECULAR_GLOSSINESS = "KHR_materials_pbrSpecularGlossiness"


def read_glb(path):
    data = Path(path).read_bytes()
    if data[:4] != b"glTF":
        raise ValueError("not a GLB file")
    json_length = struct.unpack_from("<I", data, 12)[0]
    gltf = json.loads(data[20:20 + json_length])
    bin_length = struct.unpack_from("<I", data, 20 + json_length)[0]
    start = 28 + json_length
    return gltf, bytearray(data[start:start + bin_length])


def write_glb(path, gltf, binary):
    text = json.dumps(gltf, ensure_ascii=False, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    chunks = struct.pack("<II", len(text), 0x4E4F534A) + text
    chunks += struct.pack("<II", len(binary), 0x004E4942) + binary
    Path(path).write_bytes(struct.pack("<4sII", b"glTF", 2, 12 + len(chunks)) + chunks)


def view_bytes(gltf, binary, index):
    view = gltf["bufferViews"][index]
    start = view.get("byteOffset", 0)
    return bytes(binary[start:start + view["byteLength"]])


def read_accessor(gltf, binary, index):
    accessor = gltf["accessors"][index]
    if "sparse" in accessor or "bufferView" not in accessor:
        raise ValueError("sparse accessors are not supported")
    view = gltf["bufferViews"][accessor["bufferView"]]
    if any("meshopt" in extension for extension in view.get("extensions", {})):
        raise ValueError("compressed geometry: decode the file first")
    if accessor["componentType"] not in FORMATS:
        raise ValueError("texture coordinates stored as signed integers are not supported")
    width = WIDTHS[accessor["type"]]
    layout = "<%d%s" % (width, FORMATS[accessor["componentType"]])
    size = struct.calcsize(layout)
    start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
    stride = view.get("byteStride") or size
    scale = {5121: 255.0, 5123: 65535.0}[accessor["componentType"]] if accessor.get("normalized") else 1
    rows = [struct.unpack_from(layout, binary, start + i * stride) for i in range(accessor["count"])]
    if width == 1:
        return [row[0] for row in rows]
    return [tuple(value / scale for value in row) for row in rows]


def index_bytes(gltf, index):
    """Where an index accessor starts and ends in the binary, or None if it is stored elsewhere."""
    accessor = gltf["accessors"][index]
    if "bufferView" not in accessor:
        return None
    start = gltf["bufferViews"][accessor["bufferView"]].get("byteOffset", 0) + accessor.get("byteOffset", 0)
    return start, start + accessor["count"] * struct.calcsize(FORMATS[accessor["componentType"]])


def png_alpha(png):
    """The alpha channel of an 8-bit PNG, one `bytes` per row, or None if it has none.

    PNG filters work on the same channel of neighboring pixels, so alpha decodes on its own.
    """
    width, height, depth, color, _, _, interlace = struct.unpack(">IIBBBBB", png[16:29])
    chunks, position = {}, 8
    while position < len(png):
        length = struct.unpack_from(">I", png, position)[0]
        chunks.setdefault(png[position + 4:position + 8], []).append(png[position + 8:position + 8 + length])
        position += 12 + length
    if color not in (4, 6):
        if b"tRNS" in chunks:
            raise ValueError("PNG palettes with transparency are not supported")
        return None
    if depth != 8 or interlace:
        raise ValueError("only 8-bit PNG textures without interlacing are supported")
    step = 4 if color == 6 else 2
    raw = zlib.decompress(b"".join(chunks[b"IDAT"]))
    line = width * step + 1
    above, rows = bytearray(width), []
    for y in range(height):
        kind = raw[y * line]
        row = bytearray(raw[y * line + step:(y + 1) * line:step])
        left = corner = 0
        for x in range(width):
            up = above[x]
            if kind == 0:
                break
            if kind == 1:
                guess = left
            elif kind == 2:
                guess = up
            elif kind == 3:
                guess = (left + up) >> 1
            else:
                near = left + up - corner
                a, b, c = abs(near - left), abs(near - up), abs(near - corner)
                guess = left if a <= b and a <= c else up if b <= c else corner
            left = row[x] = (row[x] + guess) & 255
            corner = up
        rows.append(bytes(row))
        above = row
    return rows


def wrap(value, size, mode):
    if mode == 33071:  # CLAMP_TO_EDGE
        return min(max(value, 0), size - 1)
    if mode == 33648:  # MIRRORED_REPEAT
        value %= 2 * size
        return value if value < size else 2 * size - 1 - value
    return value % size


def texels_under(uvs, rows, modes):
    """Alpha of every texel that bilinear filtering can read inside the UV triangle."""
    width, height = len(rows[0]), len(rows)
    points = [(u * width, v * height) for u, v in uvs]
    out = bytearray()
    ys = [y for _, y in points]
    for y in range(math.floor(min(ys) - .5), math.floor(max(ys) + .5) + 1):
        low, high = y - .5, y + 1.5
        xs = [px for px, py in points if low <= py <= high]
        for (ax, ay), (bx, by) in zip(points, points[1:] + points[:1]):
            for edge in (low, high):
                if ay != by and 0 <= (edge - ay) / (by - ay) <= 1:
                    xs.append(ax + (edge - ay) / (by - ay) * (bx - ax))
        if not xs:
            continue
        row = rows[wrap(y, height, modes[1])]
        first, last = math.floor(min(xs) - .5), math.floor(max(xs) + .5)
        if 0 <= first and last < width:
            out += row[first:last + 1]
        else:
            out += bytes(row[wrap(x, width, modes[0])] for x in range(first, last + 1))
    return bytes(out)


def base_color(material):
    """The alpha factor and the texture of the material's base (or diffuse) color."""
    legacy = material.get("extensions", {}).get(SPECULAR_GLOSSINESS)
    if legacy is not None:
        return legacy.get("diffuseFactor", [1, 1, 1, 1])[3], legacy.get("diffuseTexture")
    pbr = material.get("pbrMetallicRoughness", {})
    return pbr.get("baseColorFactor", [1, 1, 1, 1])[3], pbr.get("baseColorTexture")


def alpha_rows(gltf, binary, info):
    texture = gltf["textures"][info["index"]]
    if "source" not in texture:
        raise ValueError("only PNG and JPEG textures are supported")
    image = gltf["images"][texture["source"]]
    if "bufferView" not in image:
        raise ValueError("textures must be embedded in the GLB")
    if "KHR_texture_transform" in info.get("extensions", {}):
        raise ValueError("KHR_texture_transform is not supported")
    data = view_bytes(gltf, binary, image["bufferView"])
    sampler = gltf["samplers"][texture["sampler"]] if "sampler" in texture else {}
    modes = sampler.get("wrapS", 10497), sampler.get("wrapT", 10497)
    if data[:3] == b"\xff\xd8\xff":
        return None, modes  # JPEG has no alpha
    if data[:4] != b"\x89PNG":
        raise ValueError("only PNG and JPEG textures are supported")
    return png_alpha(data), modes


def is_solid(alphas, stray):
    clear = sum(1 for alpha in alphas if alpha < SOLID_ALPHA) if min(alphas) < SOLID_ALPHA else 0
    return clear <= stray * len(alphas)


def split(gltf, binary, stray=0.1):
    """Repair `gltf` and `binary` in place. Returns one report line per BLEND material."""
    lines = []
    for number, material in enumerate(list(gltf.get("materials", []))):
        if material.get("alphaMode") != "BLEND":
            continue
        name = material.get("name", f"material {number}")
        factor, info = base_color(material)
        if factor < 1 or "KHR_materials_transmission" in material.get("extensions", {}):
            lines.append(f"{name}: left alone, transparent on purpose")
            continue
        if any("KHR_materials_variants" in primitive.get("extensions", {})
               for mesh in gltf["meshes"] for primitive in mesh["primitives"]):
            raise ValueError("KHR_materials_variants is not supported")
        uses = [(mesh, primitive) for mesh in gltf["meshes"] for primitive in list(mesh["primitives"])
                if primitive.get("material") == number]
        rows, modes = alpha_rows(gltf, binary, info) if info else (None, None)
        parts = {}  # index accessor -> (solid accessor or None, transparent accessor or None)
        solid_total = clear_total = 0
        for mesh, primitive in uses:
            if "indices" not in primitive or primitive.get("mode", 4) != 4:
                raise ValueError(f"{name}: only indexed triangles are supported")
            if "KHR_draco_mesh_compression" in primitive.get("extensions", {}):
                raise ValueError(f"{name}: Draco compressed geometry: decode the file first")
            color = primitive["attributes"].get("COLOR_0")
            if color is not None and gltf["accessors"][color]["type"] == "VEC4":
                raise ValueError(f"{name}: vertex alpha is not supported")
            source = primitive["indices"]
            layer = f"TEXCOORD_{info.get('texCoord', 0)}" if info else None
            key = source, primitive["attributes"].get(layer)
            if rows is not None and key[1] is None:
                raise ValueError(f"{name}: a primitive has a texture but no {layer}")
            if key not in parts:
                if any(source == other for other, _ in parts):
                    raise ValueError(f"{name}: primitives share indices but not texture coordinates")
                parts[key] = split_indices(gltf, binary, number, source, key[1], rows, modes, stray)
            solid, clear = parts[key]
            solid_total += gltf["accessors"][solid]["count"] // 3 if solid is not None else 0
            clear_total += gltf["accessors"][clear]["count"] // 3 if clear is not None else 0
        if solid_total == 0:
            lines.append(f"{name}: left alone, no solid part")
            continue
        transparent = len(gltf["materials"])
        for mesh, primitive in uses:
            layer = f"TEXCOORD_{info.get('texCoord', 0)}" if info else None
            solid, clear = parts[primitive["indices"], primitive["attributes"].get(layer)]
            if solid is None:
                primitive["material"] = transparent
                continue
            if clear is not None:
                mesh["primitives"].append({**copy.deepcopy(primitive), "indices": clear, "material": transparent})
            primitive["indices"] = solid
        if clear_total:
            gltf["materials"].append({**copy.deepcopy(material), "name": f"{name}_transparent"})
        del material["alphaMode"]  # OPAQUE is the default
        lines.append(f"{name}: {solid_total} solid triangles, {clear_total} transparent")
    return lines


def refuse_shared_indices(gltf, number, source):
    """Cutting reorders the indices: whatever else reads them would lose triangles without a word."""
    start, end = index_bytes(gltf, source)
    for primitive in (primitive for mesh in gltf["meshes"] for primitive in mesh["primitives"]):
        other = primitive.get("indices")
        if other is None or (other == source and primitive.get("material") == number):
            continue
        place = index_bytes(gltf, other)
        if place and place[0] < end and start < place[1]:
            name = gltf["materials"][number].get("name", f"material {number}")
            raise ValueError(f"{name}: its indices are shared with another primitive, which would lose triangles: "
                             "give each primitive its own indices first")


def drop(gltf, name):
    """Take the meshes drawn only with this material out of the scene."""
    nodes = [node for node in gltf.get("nodes", []) if "mesh" in node and all(
        "material" in primitive and gltf["materials"][primitive["material"]].get("name") == name
        for primitive in gltf["meshes"][node["mesh"]]["primitives"])]
    if not nodes:
        raise ValueError(f"no mesh is drawn only with the material {name}")
    for node in nodes:
        del node["mesh"]
    return f"{name}: dropped from {len(nodes)} node{'s' if len(nodes) > 1 else ''}"


def split_indices(gltf, binary, number, source, uv_accessor, rows, modes, stray):
    """Put the solid triangles first in the index buffer; returns the two accessors."""
    if rows is None:
        return source, None
    uvs = read_accessor(gltf, binary, uv_accessor)
    indices = read_accessor(gltf, binary, source)
    solid, clear = [], []
    for start in range(0, len(indices) - 2, 3):
        triangle = indices[start:start + 3]
        alphas = texels_under([uvs[i] for i in triangle], rows, modes)
        (solid if is_solid(alphas, stray) else clear).extend(triangle)
    if not clear:
        return source, None
    if len(clear) > len(solid):
        return None, source  # a bottle, a window: cutting its label out of the glass looks worse
    refuse_shared_indices(gltf, number, source)
    accessor = gltf["accessors"][source]
    view = gltf["bufferViews"][accessor["bufferView"]]
    offset = accessor.get("byteOffset", 0)
    layout = FORMATS[accessor["componentType"]]
    struct.pack_into("<%d%s" % (len(indices), layout), binary, view.get("byteOffset", 0) + offset, *solid, *clear)
    rest = {**accessor, "byteOffset": offset + len(solid) * struct.calcsize(layout)}
    for part, values in ((accessor, solid), (rest, clear)):
        part["count"] = len(values)
        if "min" in part:
            part["min"], part["max"] = [min(values)], [max(values)]
    gltf["accessors"].append(rest)
    return source, len(gltf["accessors"]) - 1


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("input", type=Path)
    parser.add_argument("-o", "--output", type=Path, help="write the repaired GLB here; without it, only report")
    parser.add_argument("--stray", type=float, default=0.1, metavar="SHARE",
                        help="share of non-opaque texels a solid triangle may have (default 0.1); raise it when "
                             "triangles along a window look lighter than their neighbors")
    parser.add_argument("--drop", metavar="MATERIAL",
                        help="also take out the meshes drawn only with this material, such as an invisible floor")
    options = parser.parse_args()
    try:
        gltf, binary = read_glb(options.input)
        lines = split(gltf, binary, options.stray)
        if options.drop:
            lines.append(drop(gltf, options.drop))
    except ValueError as error:
        sys.exit(f"{options.input}: {error}")
    print("\n".join(f"{options.input.name}: {line}" for line in lines) or f"{options.input.name}: no BLEND material")
    if options.output:
        write_glb(options.output, gltf, binary)


if __name__ == "__main__":
    main()

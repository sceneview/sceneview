#!/usr/bin/env python3
"""
normalize-glb.py — Canonical 3D geometry normalization & contract verification for SceneView.

Every hero GLB in SceneView's unified catalogue follows one geometric contract:
  1. Up axis:   +Y (glTF 2.0 standard)
  2. Front:     +Z (facing the viewer at +Z)
  3. Origin:    XZ bounding-box centre at (0, 0), base at minY = 0.000 (floor-anchored)
                or back at minZ = 0.000 (wall-anchored)
  4. Scale:     1:1 real-world metres (longest axis matches physical dimensions)

Two modes:
  Check mode (pure Python 3, fast, CI-ready):
      python3 tools/normalize-glb.py --check path/to/model.glb ...

  Normalize mode (runs inside Blender 4+/5+):
      blender --background --python tools/normalize-glb.py -- \\
          --input src.glb --output dst.glb \\
          [--real-size 4.53] [--yaw 180] [--pitch 0] [--roll 0] \\
          [--anchor floor|wall|center] [--draco] [--max-tex 1024] \\
          [--proof proof.png]
"""
from __future__ import annotations

import argparse
import json
import math
import os
import struct
import subprocess
import sys
from pathlib import Path


# ── Pure-Python GLB bounds checker (no Blender dependency) ────────────────────

def _mat_mul(a: list[float], b: list[float]) -> list[float]:
    out = [0.0] * 16
    for c in range(4):
        for r in range(4):
            out[c * 4 + r] = sum(a[k * 4 + r] * b[c * 4 + k] for k in range(4))
    return out


def _node_mat(node: dict) -> list[float]:
    if "matrix" in node:
        return [float(v) for v in node["matrix"]]
    t = node.get("translation", [0.0, 0.0, 0.0])
    r = node.get("rotation", [0.0, 0.0, 0.0, 1.0])
    s = node.get("scale", [1.0, 1.0, 1.0])
    x, y, z, w = r
    xx, yy, zz = x * x, y * y, z * z
    xy, xz, yz = x * y, x * z, y * z
    wx, wy, wz = w * x, w * y, w * z
    return [
        (1.0 - 2.0 * (yy + zz)) * s[0], (2.0 * (xy + wz)) * s[0], (2.0 * (xz - wy)) * s[0], 0.0,
        (2.0 * (xy - wz)) * s[1], (1.0 - 2.0 * (xx + zz)) * s[1], (2.0 * (yz + wx)) * s[1], 0.0,
        (2.0 * (xz + wy)) * s[2], (2.0 * (yz - wx)) * s[2], (1.0 - 2.0 * (xx + yy)) * s[2], 0.0,
        float(t[0]), float(t[1]), float(t[2]), 1.0,
    ]


def _xform(m: list[float], p: list[float]) -> list[float]:
    return [
        m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12],
        m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13],
        m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14],
    ]


def inspect_glb(path: Path) -> dict:
    data = path.read_bytes()
    if data[:4] != b"glTF":
        raise ValueError(f"{path}: not a GLB file")
    json_len = struct.unpack_from("<I", data, 12)[0]
    gltf = json.loads(data[20:20 + json_len].decode("utf-8"))
    accessors = gltf.get("accessors", [])
    meshes = gltf.get("meshes", [])
    nodes = gltf.get("nodes", [])
    scenes = gltf.get("scenes", [])
    scene_idx = gltf.get("scene", 0)
    roots = scenes[scene_idx].get("nodes", []) if scenes else list(range(len(nodes)))

    mn = [1e30, 1e30, 1e30]
    mx = [-1e30, -1e30, -1e30]
    tris = 0
    ident = [1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0]

    def walk(idx: int, parent_m: list[float]) -> None:
        nonlocal tris
        n = nodes[idx]
        m = _mat_mul(parent_m, _node_mat(n))
        if "mesh" in n:
            for prim in meshes[n["mesh"]].get("primitives", []):
                if "indices" in prim:
                    tris += accessors[prim["indices"]].get("count", 0) // 3
                pos_idx = prim.get("attributes", {}).get("POSITION")
                if pos_idx is not None:
                    acc = accessors[pos_idx]
                    lo, hi = acc.get("min"), acc.get("max")
                    if lo and hi:
                        for dx in (lo[0], hi[0]):
                            for dy in (lo[1], hi[1]):
                                for dz in (lo[2], hi[2]):
                                    p = _xform(m, [dx, dy, dz])
                                    for i in range(3):
                                        if p[i] < mn[i]:
                                            mn[i] = p[i]
                                        if p[i] > mx[i]:
                                            mx[i] = p[i]
        for ch in n.get("children", []):
            walk(ch, m)

    for r in roots:
        walk(r, ident)

    if mn[0] > 1e20:
        raise ValueError(f"{path}: no mesh bounds found")

    sz = [mx[i] - mn[i] for i in range(3)]
    return {
        "path": str(path),
        "bytes": path.stat().st_size,
        "tris": tris,
        "width": sz[0],
        "height": sz[1],
        "depth": sz[2],
        "longest": max(sz),
        "minY": mn[1],
        "maxY": mx[1],
        "centerX": (mn[0] + mx[0]) * 0.5,
        "centerZ": (mn[2] + mx[2]) * 0.5,
        "minZ": mn[2],
        "maxZ": mx[2],
        "animations": len(gltf.get("animations", [])),
    }


def check_contract(paths: list[Path], wall_names: set[str]) -> int:
    failures = 0
    print(f"{'FILE':<38} {'MB':>5} {'W x H x D (m)':<22} {'minY':>8} {'cX,cZ':<15} STATUS")
    for p in paths:
        info = inspect_glb(p)
        errs = []
        is_wall = p.name in wall_names
        longest = info["longest"]
        if not (0.02 <= longest <= 15.0):
            errs.append(f"scale({longest:.2f}m)")
        if is_wall:
            if abs(info["minZ"]) > 0.03 and abs(info["centerZ"]) > 0.05:
                errs.append(f"wallZ({info['minZ']:+.3f})")
        else:
            tol_y = max(0.015, longest * 0.015)
            if abs(info["minY"]) > tol_y:
                errs.append(f"minY({info['minY']:+.3f})")
        tol_xz = max(0.03, longest * 0.08)
        if abs(info["centerX"]) > tol_xz or abs(info["centerZ"]) > tol_xz:
            errs.append(f"center({info['centerX']:+.2f},{info['centerZ']:+.2f})")
        status = "PASS" if not errs else "FAIL: " + ", ".join(errs)
        if errs:
            failures += 1
        dims = f"{info['width']:.2f}x{info['height']:.2f}x{info['depth']:.2f}"
        cxz = f"{info['centerX']:+.2f},{info['centerZ']:+.2f}"
        print(f"{p.name:<38} {info['bytes']/1048576:5.1f} {dims:<22} {info['minY']:+8.3f} {cxz:<15} {status}")
    return 1 if failures else 0


# ── Blender normalization & 3-angle proof strip ───────────────────────────────

def run_blender_normalize(args: argparse.Namespace) -> int:
    import bpy
    from mathutils import Euler, Vector

    inp = Path(args.input).absolute()
    out = Path(args.output).resolve()
    out.parent.mkdir(parents=True, exist_ok=True)

    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene

    if inp.suffix.lower() in (".usdz", ".usd", ".usda", ".usdc"):
        bpy.ops.wm.usd_import(filepath=str(inp))
    else:
        bpy.ops.import_scene.gltf(filepath=str(inp))

    # Drop cameras / lights imported from source scenes
    for obj in list(bpy.data.objects):
        if obj.type in ("CAMERA", "LIGHT"):
            bpy.data.objects.remove(obj, do_unlink=True)

    bpy.context.view_layer.update()
    meshes = [o for o in bpy.data.objects if o.type == "MESH"]
    if not meshes:
        raise RuntimeError(f"{inp}: no mesh objects found after import")

    has_armature = any(o.type == "ARMATURE" for o in bpy.data.objects)
    has_actions = bool(bpy.data.actions)

    # Parent all top-level objects under a single normalization root
    roots = [o for o in bpy.data.objects if o.parent is None]
    norm = bpy.data.objects.new("SceneViewNormRoot", None)
    scene.collection.objects.link(norm)
    for r in roots:
        mat = r.matrix_world.copy()
        r.parent = norm
        r.matrix_world = mat

    # 1. Apply requested orientation fix in glTF coords (glTF +Y == Blender +Z, glTF +X == Blender +X, glTF +Z == Blender -Y)
    # Rotating +yaw around glTF +Y == rotating +yaw around Blender +Z.
    # Rotating +pitch around glTF +X == rotating +pitch around Blender +X.
    # Rotating +roll around glTF +Z == rotating -roll around Blender +Y.
    norm.rotation_euler = Euler(
        (math.radians(args.pitch), math.radians(-args.roll), math.radians(args.yaw)),
        "XYZ",
    )
    bpy.context.view_layer.update()

    def world_bounds() -> tuple[Vector, Vector]:
        mn = Vector((1e30, 1e30, 1e30))
        mx = Vector((-1e30, -1e30, -1e30))
        deps = bpy.context.evaluated_depsgraph_get()
        for obj in meshes:
            ev = obj.evaluated_get(deps)
            mesh = ev.to_mesh()
            if mesh is not None and len(mesh.vertices) > 0:
                mat = ev.matrix_world
                for v in mesh.vertices:
                    wc = mat @ v.co
                    if wc.x < mn.x: mn.x = wc.x
                    if wc.y < mn.y: mn.y = wc.y
                    if wc.z < mn.z: mn.z = wc.z
                    if wc.x > mx.x: mx.x = wc.x
                    if wc.y > mx.y: mx.y = wc.y
                    if wc.z > mx.z: mx.z = wc.z
                ev.to_mesh_clear()
        return mn, mx

    mn, mx = world_bounds()
    sz = mx - mn
    cur_longest = max(sz.x, sz.y, sz.z, 1e-6)

    # 2. Scale uniformly to target real-world size (metres)
    if args.real_size and args.real_size > 0:
        s = args.real_size / cur_longest
        norm.scale = (s, s, s)
        bpy.context.view_layer.update()
        mn, mx = world_bounds()

    # 3. Anchor origin cleanly:
    # Blender (X, Y, Z) <-> glTF (X, -Z, Y)
    # floor: center X=0, center Y=0 (glTF Z=0), min Z=0 (glTF minY=0)
    # wall:  center X=0, center Z=0 (glTF Y=0), max Y=0 (glTF minZ=0)
    # center: center XYZ=(0,0,0)
    c = (mn + mx) * 0.5
    if args.anchor == "floor":
        shift = Vector((-c.x, -c.y, -mn.z))
    elif args.anchor == "wall":
        shift = Vector((-c.x, -mx.y, -c.z))
    else:
        shift = Vector((-c.x, -c.y, -c.z))
    norm.location += shift
    bpy.context.view_layer.update()

    # 4. Downscale oversized packed textures if requested
    if args.max_tex and args.max_tex > 0:
        for img in bpy.data.images:
            w, h = img.size[0], img.size[1]
            if w > args.max_tex or h > args.max_tex:
                scale_t = args.max_tex / max(w, h)
                nw = max(16, int(round(w * scale_t)))
                nh = max(16, int(round(h * scale_t)))
                img.scale(nw, nh)
                img.pack()

    # 5. For static meshes, unparent & bake transforms cleanly so the exported GLB has clean identity transforms
    if not has_armature and not has_actions:
        for obj in list(bpy.data.objects):
            if obj == norm:
                continue
            mat = obj.matrix_world.copy()
            obj.parent = None
            obj.matrix_world = mat
        bpy.data.objects.remove(norm, do_unlink=True)
        bpy.ops.object.select_all(action="DESELECT")
        for obj in meshes:
            obj.select_set(True)
        bpy.context.view_layer.objects.active = meshes[0]
        bpy.ops.object.make_single_user(object=True, obdata=True, material=False)
        bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
        bpy.context.view_layer.update()

    mn_f, mx_f = world_bounds()
    sz_f = mx_f - mn_f
    print(
        f"NORMALIZED {out.name}: glTF dims=({sz_f.x:.3f} x {sz_f.z:.3f} x {sz_f.y:.3f} m) "
        f"minY={mn_f.z:+.4f} cXZ=({(mn_f.x+mx_f.x)*0.5:+.4f}, {-(mn_f.y+mx_f.y)*0.5:+.4f})"
    )

    export_kwargs = dict(
        filepath=str(out),
        export_format="GLB",
        export_texcoords=True,
        export_normals=True,
        export_materials="EXPORT",
        export_yup=True,
        export_apply=False,
        export_image_format="WEBP" if args.webp else "JPEG" if args.jpeg else "AUTO",
    )
    if args.draco:
        export_kwargs["export_draco_mesh_compression_enable"] = True
        export_kwargs["export_draco_mesh_compression_level"] = 6
        export_kwargs["export_draco_position_quantization"] = 14
        export_kwargs["export_draco_normal_quantization"] = 10
        export_kwargs["export_draco_texcoord_quantization"] = 12

    bpy.ops.export_scene.gltf(**export_kwargs)
    print(f"EXPORTED {out} ({out.stat().st_size / 1048576:.2f} MB)")

    if args.proof:
        _render_proof(out, Path(args.proof).resolve())
    return 0


def _render_proof(glb_path: Path, proof_png: Path) -> None:
    import bpy
    from mathutils import Vector

    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.eevee.taa_render_samples = 16
    scene.render.resolution_x = 400
    scene.render.resolution_y = 300
    scene.view_settings.view_transform = "AgX"

    world = bpy.data.worlds.new("Studio")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes.get("Background")
    if bg:
        bg.inputs[0].default_value = (0.14, 0.16, 0.20, 1.0)
        bg.inputs[1].default_value = 0.9

    def add_light(name, loc, rot, energy, size=2.0, color=(1, 1, 1)):
        ld = bpy.data.lights.new(name, type="AREA")
        ld.energy = energy
        ld.color = color
        ld.size = size
        lo = bpy.data.objects.new(name, ld)
        scene.collection.objects.link(lo)
        lo.location = loc
        lo.rotation_euler = rot

    add_light("Key", (3.0, -3.5, 4.0), (math.radians(52), 0, math.radians(40)), 600, 3.0, (1.0, 0.97, 0.93))
    add_light("Fill", (-3.5, -2.5, 2.5), (math.radians(65), 0, math.radians(-55)), 240, 4.0, (0.85, 0.92, 1.0))
    add_light("Rim", (0.0, 4.0, 3.0), (math.radians(-55), 0, math.radians(180)), 320, 3.0, (0.9, 0.95, 1.0))

    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=str(glb_path))
    imported = [o for o in bpy.data.objects if o not in before]
    meshes = [o for o in imported if o.type == "MESH"]
    bpy.context.view_layer.update()

    mn = Vector((1e30, 1e30, 1e30))
    mx = Vector((-1e30, -1e30, -1e30))
    for obj in meshes:
        for corner in obj.bound_box:
            wc = obj.matrix_world @ Vector(corner)
            mn.x = min(mn.x, wc.x); mn.y = min(mn.y, wc.y); mn.z = min(mn.z, wc.z)
            mx.x = max(mx.x, wc.x); mx.y = max(mx.y, wc.y); mx.z = max(mx.z, wc.z)
    sz = mx - mn
    longest = max(sz.x, sz.y, sz.z, 1e-6)
    c = (mn + mx) * 0.5

    # Floor at Blender Z = 0
    bpy.ops.mesh.primitive_plane_add(size=longest * 18.0, location=(0, 0, -0.0005 * longest))
    floor = bpy.context.active_object
    fmat = bpy.data.materials.new("Floor")
    fmat.use_nodes = True
    bsdf = fmat.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = (0.18, 0.20, 0.24, 1.0)
    bsdf.inputs["Roughness"].default_value = 0.55
    floor.data.materials.append(fmat)

    # Cyan +Z front bar on floor at Blender y = -0.65 * longest
    bpy.ops.mesh.primitive_cube_add(size=1.0, location=(0, -0.65 * longest, 0.004 * longest))
    bar = bpy.context.active_object
    bar.scale = (0.28 * longest, 0.03 * longest, 0.006 * longest)
    bmat = bpy.data.materials.new("FrontZ")
    bmat.use_nodes = True
    bmat.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.0, 0.85, 1.0, 1.0)
    bmat.node_tree.nodes["Principled BSDF"].inputs["Emission Color"].default_value = (0.0, 0.85, 1.0, 1.0)
    bmat.node_tree.nodes["Principled BSDF"].inputs["Emission Strength"].default_value = 2.0
    bar.data.materials.append(bmat)

    cam_data = bpy.data.cameras.new("Cam")
    cam_data.lens = 45
    cam_data.clip_start = max(0.001, longest * 0.01)
    cam_data.clip_end = longest * 100.0
    cam = bpy.data.objects.new("Cam", cam_data)
    scene.collection.objects.link(cam)
    scene.camera = cam

    d = longest * 1.85
    tmp_imgs = []
    for vname, eye in [
        ("front", (c.x, c.y - d, c.z + 0.20 * longest)),
        ("threeq", (c.x + d * 0.68, c.y - d * 0.78, c.z + 0.36 * longest)),
        ("side", (c.x + d, c.y, c.z + 0.20 * longest)),
    ]:
        cam.location = Vector(eye)
        cam.rotation_euler = (c - Vector(eye)).to_track_quat("-Z", "Y").to_euler()
        tmp = proof_png.with_name(f".{proof_png.stem}_{vname}.png")
        scene.render.filepath = str(tmp)
        bpy.ops.render.render(write_still=True)
        tmp_imgs.append(tmp)

    proof_png.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [
            "ffmpeg", "-loglevel", "error", "-y",
            "-i", str(tmp_imgs[0]), "-i", str(tmp_imgs[1]), "-i", str(tmp_imgs[2]),
            "-filter_complex", "[0:v][1:v][2:v]hstack=inputs=3",
            str(proof_png),
        ],
        check=True,
    )
    for t in tmp_imgs:
        if t.exists():
            t.unlink()
    print(f"PROOF {proof_png}")


def main() -> int:
    argv = sys.argv[1:]
    if "--" in argv:
        argv = argv[argv.index("--") + 1:]
    ap = argparse.ArgumentParser(description="SceneView canonical GLB normalizer & contract checker")
    ap.add_argument("--check", nargs="+", metavar="GLB", help="Verify geometric contract on GLB files")
    ap.add_argument("--wall", action="append", default=["polyhaven_wall_clock.glb"], help="Wall-anchored filenames")
    ap.add_argument("--input", help="Source GLB/USDZ (Blender mode)")
    ap.add_argument("--output", help="Destination GLB (Blender mode)")
    ap.add_argument("--real-size", type=float, default=0.0, help="Target longest axis in metres")
    ap.add_argument("--yaw", type=float, default=0.0, help="Y rotation degrees (+Y up)")
    ap.add_argument("--pitch", type=float, default=0.0, help="X rotation degrees")
    ap.add_argument("--roll", type=float, default=0.0, help="Z rotation degrees")
    ap.add_argument("--anchor", choices=("floor", "wall", "center"), default="floor")
    ap.add_argument("--draco", action="store_true", help="Enable Draco mesh compression")
    ap.add_argument("--max-tex", type=int, default=0, help="Max texture dimension in pixels")
    ap.add_argument("--jpeg", action="store_true", help="Re-encode non-alpha textures as JPEG")
    ap.add_argument("--webp", action="store_true", help="Re-encode textures as WebP")
    ap.add_argument("--proof", help="Output path for 3-angle proof strip PNG")
    args = ap.parse_args(argv)

    if args.check:
        return check_contract([Path(p) for p in args.check], set(args.wall))
    if args.input and args.output:
        return run_blender_normalize(args)
    ap.print_help()
    return 2


if __name__ == "__main__":
    raise SystemExit(main())

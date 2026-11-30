#!/usr/bin/env python3
"""
render-demo-previews.py — Reproducible Blender 5+ studio renderer for SceneView demo preview cards.

Generates 800x640 (5:4) dark and light WebP preview drawables for the Android demo home grid
from normalized GLB hero assets, replacing legacy Khronos/primitive placeholder stills.

Usage:
    blender --background --python tools/render-demo-previews.py -- \\
        --models-dir samples/android-demo/src/main/assets/models \\
        --out-dir samples/android-demo/src/main/res/drawable-nodpi
"""
from __future__ import annotations

import argparse
import math
import os
import sys
from pathlib import Path

import bpy
from mathutils import Vector


def _parse_args() -> argparse.Namespace:
    argv = sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else []
    p = argparse.ArgumentParser(description="Render SceneView demo preview drawables.")
    p.add_argument("--models-dir", type=Path, required=True)
    p.add_argument("--out-dir", type=Path, required=True)
    p.add_argument("--samples", type=int, default=32)
    p.add_argument("--quality", type=int, default=88)
    return p.parse_args(argv)


def _setup_render(width: int, height: int, samples: int, quality: int) -> None:
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = width
    scene.render.resolution_y = height
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "WEBP"
    scene.render.image_settings.quality = quality
    if hasattr(scene, "eevee"):
        scene.eevee.taa_render_samples = samples
        if hasattr(scene.eevee, "use_raytracing"):
            scene.eevee.use_raytracing = True
    scene.view_settings.view_transform = "AgX"
    try:
        scene.view_settings.look = "AgX - Medium High Contrast"
    except Exception:
        pass


def _evaluated_world_bounds() -> tuple[Vector, Vector]:
    deps = bpy.context.evaluated_depsgraph_get()
    mn = Vector((1e9, 1e9, 1e9))
    mx = Vector((-1e9, -1e9, -1e9))
    found = False
    for obj in bpy.context.scene.objects:
        if obj.type != "MESH":
            continue
        eo = obj.evaluated_get(deps)
        mesh = eo.to_mesh()
        try:
            mat = eo.matrix_world
            for v in mesh.vertices:
                w = mat @ v.co
                mn.x = min(mn.x, w.x); mn.y = min(mn.y, w.y); mn.z = min(mn.z, w.z)
                mx.x = max(mx.x, w.x); mx.y = max(mx.y, w.y); mx.z = max(mx.z, w.z)
                found = True
        finally:
            eo.to_mesh_clear()
    if not found:
        return Vector((-0.5, -0.5, 0.0)), Vector((0.5, 0.5, 1.0))
    return mn, mx


def _add_disk_light(name: str, loc: Vector, target: Vector, energy: float, size: float, color: tuple[float, float, float]) -> None:
    ld = bpy.data.lights.new(name, "AREA")
    ld.energy = energy
    ld.shape = "DISK"
    ld.size = size
    ld.color = color
    lo = bpy.data.objects.new(name, ld)
    bpy.context.collection.objects.link(lo)
    lo.location = loc
    lo.rotation_euler = (target - loc).to_track_quat("-Z", "Y").to_euler()


def _setup_studio(theme: str, span: float, target: Vector, min_z: float) -> None:
    world = bpy.data.worlds.new("StudioWorld")
    bpy.context.scene.world = world
    world.use_nodes = True
    nt = world.node_tree
    nt.nodes.clear()
    bg = nt.nodes.new("ShaderNodeBackground")
    if theme == "dark":
        bg.inputs[0].default_value = (0.018, 0.020, 0.026, 1.0)
        bg.inputs[1].default_value = 0.75
        floor_col = (0.024, 0.027, 0.034, 1.0)
        floor_rough = 0.58
        bpy.context.scene.view_settings.exposure = 0.22
    else:
        bg.inputs[0].default_value = (0.91, 0.89, 0.86, 1.0)
        bg.inputs[1].default_value = 0.85
        floor_col = (0.89, 0.87, 0.83, 1.0)
        floor_rough = 0.68
        bpy.context.scene.view_settings.exposure = -0.25
    out = nt.nodes.new("ShaderNodeOutputWorld")
    nt.links.new(bg.outputs[0], out.inputs[0])

    bpy.ops.mesh.primitive_plane_add(size=span * 30.0, location=(target.x, target.y, min_z))
    floor = bpy.context.active_object
    mat = bpy.data.materials.new("StudioFloor")
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes["Principled BSDF"]
    bsdf.inputs["Base Color"].default_value = floor_col
    bsdf.inputs["Roughness"].default_value = floor_rough
    if "Specular IOR Level" in bsdf.inputs:
        bsdf.inputs["Specular IOR Level"].default_value = 0.18 if theme == "dark" else 0.08
    floor.data.materials.append(mat)

    pwr = (span ** 2) * (105.0 if theme == "dark" else 75.0)
    _add_disk_light("Key", target + Vector((1.9 * span, -2.0 * span, 2.2 * span)), target, pwr * 1.45, span * 2.2, (1.0, 0.96, 0.91))
    _add_disk_light("Rim", target + Vector((-2.0 * span, 1.9 * span, 1.6 * span)), target, pwr * (1.85 if theme == "dark" else 0.85), span * 2.4, (0.80, 0.89, 1.0))
    _add_disk_light("Top", target + Vector((0.0, -0.3 * span, 2.8 * span)), target, pwr * 0.85, span * 2.6, (1.0, 0.99, 0.97))
    _add_disk_light("Fill", target + Vector((-2.1 * span, -1.5 * span, 1.1 * span)), target, pwr * 0.42, span * 2.2, (0.92, 0.95, 1.0))


def render_preview(glb_path: Path, out_path: Path, theme: str, az_deg: float, el_deg: float, zoom: float, samples: int, quality: int) -> None:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    _setup_render(800, 640, samples, quality)
    bpy.ops.import_scene.gltf(filepath=str(glb_path))
    mn, mx = _evaluated_world_bounds()
    size = mx - mn
    center = (mn + mx) * 0.5
    span = max(size.x, size.y, size.z, 0.05)
    target = Vector((center.x, center.y, mn.z + size.z * 0.48))
    _setup_studio(theme, span, target, mn.z)

    az, el = math.radians(az_deg), math.radians(el_deg)
    dist = span * zoom
    cam_pos = target + Vector((dist * math.cos(el) * math.sin(az), -dist * math.cos(el) * math.cos(az), dist * math.sin(el)))
    cd = bpy.data.cameras.new("Cam")
    cd.lens = 54
    cd.clip_start = max(0.005, span * 0.02)
    cd.clip_end = max(100.0, span * 100.0)
    co = bpy.data.objects.new("Cam", cd)
    bpy.context.collection.objects.link(co)
    co.location = cam_pos
    co.rotation_euler = (target - cam_pos).to_track_quat("-Z", "Y").to_euler()
    bpy.context.scene.camera = co
    bpy.context.scene.render.filepath = str(out_path)
    bpy.ops.render.render(write_still=True)


DEMO_SHOTS = [
    ("model_viewer", "porsche_911.glb", 38.0, 14.0, 1.44),
    ("lighting", "ferrari_f40.glb", -32.0, 13.0, 1.42),
    ("animation_physics", "dji_mavic_3_v2.glb", 34.0, 16.0, 1.48),
    ("camera_gestures", "xbox_wireless_controller.glb", 32.0, 22.0, 1.56),
    ("ar_depth_of_field", "leica_m3.glb", 32.0, 16.0, 1.48),
    ("ar_cloud_anchor", "architect_lamp.glb", 36.0, 14.0, 1.62),
    ("ar_depth_occlusion", "marble_bust.glb", 26.0, 12.0, 1.56),
    ("ar_geospatial_anchors", "nasa_apollo_lm.glb", 34.0, 15.0, 1.56),
    ("ar_image_stabilization", "nasa_ingenuity.glb", 36.0, 18.0, 1.52),
    ("ar_orbital", "nasa_jwst.glb", 32.0, 18.0, 1.52),
    ("ar_people_occlusion", "nintendo_switch_oled.glb", 26.0, 15.0, 1.44),
    ("picking_collision", "desktop_3d_printer.glb", 36.0, 15.0, 1.60),
    ("point_and_ask", "fangyi_bronze.glb", 30.0, 14.0, 1.62),
]


def main() -> None:
    args = _parse_args()
    args.out_dir.mkdir(parents=True, exist_ok=True)
    for demo_id, glb_name, az, el, zoom in DEMO_SHOTS:
        glb = args.models_dir / glb_name
        if not glb.exists():
            print(f"SKIP {demo_id}: {glb} not found")
            continue
        for theme in ("dark", "light"):
            out = args.out_dir / f"preview_{demo_id}_{theme}.webp"
            render_preview(glb, out, theme, az, el, zoom, args.samples, args.quality)
            print(f"OK {out.name} ({out.stat().st_size} B)")


if __name__ == "__main__":
    main()

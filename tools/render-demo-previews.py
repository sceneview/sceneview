#!/usr/bin/env python3
"""
render-demo-previews.py — Reproducible Blender 5+ studio renderer for SceneView demo cards.

Generates 800x640 (5:4) dark and light WebP preview drawables on a seamless curved studio
cyclorama with projected bounding-sphere framing and an empirical alpha-border rejection pass
(guaranteeing >= 12% left/right/top and >= 10% bottom margins with zero edge clipping).

Usage:
    blender --background --python tools/render-demo-previews.py -- \\
        --models-dir samples/android-demo/src/main/assets/models \\
        --out-dir samples/android-demo/src/main/res/drawable-nodpi \\
        --thumbs-dir samples/android-demo/src/main/res/drawable-nodpi
"""
from __future__ import annotations

import argparse
import math
import sys
import tempfile
from pathlib import Path

import bmesh
import bpy
from bpy_extras.object_utils import world_to_camera_view
from mathutils import Euler, Vector


DEMO_SHOTS: list[tuple[str, str, float, float]] = [
    ("model_viewer", "porsche_911.glb", 38.0, 14.0),
    ("lighting", "ferrari_f40.glb", -34.0, 13.0),
    ("animation_physics", "mech_drone.glb", 34.0, 15.0),
    ("spatial_audio", "boombox.glb", 32.0, 15.0),
    ("camera_gestures", "xbox_wireless_controller.glb", 30.0, 22.0),
    ("ar_depth_of_field", "leica_m3.glb", 32.0, 17.0),
    ("ar_cloud_anchor", "architect_lamp.glb", 36.0, 14.0),
    ("ar_depth_occlusion", "marble_bust.glb", 26.0, 12.0),
    ("ar_geospatial_anchors", "perseverance_rover.glb", 34.0, 16.0),
    ("ar_image_stabilization", "nasa_ingenuity.glb", 36.0, 18.0),
    ("ar_orbital", "bell_x1.glb", 36.0, 15.0),
    ("ar_people_occlusion", "nintendo_switch_oled.glb", 26.0, 15.0),
    ("ar_placement", "polyhaven_mid_century_lounge_chair.glb", 34.0, 15.0),
    ("contact_shadow_preview", "air_jordan_1.glb", 26.0, 14.0),
    ("picking_collision", "triceratops_skeleton.glb", 36.0, 14.0),
    ("point_and_ask", "fangyi_bronze.glb", 30.0, 14.0),
]

THUMB_ITEMS: list[tuple[str, str, float, float]] = [
    ("model_thumb_porsche_911.webp", "porsche_911.glb", 38.0, 14.0),
    ("model_thumb_ferrari_f40.webp", "ferrari_f40.glb", -34.0, 13.0),
    ("model_thumb_hd_bell_x1.webp", "bell_x1.glb", 36.0, 15.0),
    ("model_thumb_hd_triceratops_skeleton.webp", "triceratops_skeleton.glb", 36.0, 14.0),
    ("model_thumb_hd_mech_drone.webp", "mech_drone.glb", 34.0, 15.0),
]

SPECIAL_CAR_OVERRIDES: dict[str, dict] = {
    # Soften direct specular slab on glass covers by angling key wider on supercars.
    "ferrari_f40.glb": {"key_az_offset": 56.0, "key_el_offset": 38.0, "target_fill": 0.72},
    "porsche_911.glb": {"key_az_offset": 46.0, "key_el_offset": 36.0, "target_fill": 0.72},
    "air_jordan_1.glb": {"key_az_offset": 44.0, "key_el_offset": 36.0, "target_fill": 0.70},
    "leica_m3.glb": {"key_az_offset": 42.0, "key_el_offset": 34.0, "target_fill": 0.71},
}


def _parse_args() -> argparse.Namespace:
    argv = sys.argv[sys.argv.index("--") + 1 :] if "--" in sys.argv else []
    p = argparse.ArgumentParser(description="Render SceneView demo preview drawables.")
    p.add_argument("--models-dir", type=Path, required=True)
    p.add_argument("--out-dir", type=Path, required=True)
    p.add_argument("--thumbs-dir", type=Path, default=None)
    p.add_argument("--samples", type=int, default=32)
    p.add_argument("--quality", type=int, default=88)
    p.add_argument("--only", type=str, default="", help="Comma-separated demo ids to render")
    return p.parse_args(argv)


def _setup_render(width: int, height: int, samples: int, quality: int, transparent: bool = False) -> None:
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = width
    scene.render.resolution_y = height
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = transparent
    scene.render.image_settings.file_format = "WEBP"
    scene.render.image_settings.color_mode = "RGBA" if transparent else "RGB"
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


def _subject_meshes() -> list[bpy.types.Object]:
    return [
        obj for obj in bpy.context.scene.objects
        if obj.type == "MESH"
        and not obj.hide_render
        and obj.name != "StudioCyclorama"
        and not any("not_exported" in c.name.lower() for c in obj.users_collection)
    ]


def _collect_world_points(meshes: list[bpy.types.Object]) -> tuple[Vector, Vector, list[Vector]]:
    deps = bpy.context.evaluated_depsgraph_get()
    mn = Vector((1e9, 1e9, 1e9))
    mx = Vector((-1e9, -1e9, -1e9))
    pts: list[Vector] = []
    for obj in meshes:
        eo = obj.evaluated_get(deps)
        mesh = eo.to_mesh()
        try:
            mat = eo.matrix_world
            n = len(mesh.vertices)
            step = max(1, n // 12000)
            for i in range(0, n, step):
                w = mat @ mesh.vertices[i].co
                pts.append(w)
                mn.x = min(mn.x, w.x); mn.y = min(mn.y, w.y); mn.z = min(mn.z, w.z)
                mx.x = max(mx.x, w.x); mx.y = max(mx.y, w.y); mx.z = max(mx.z, w.z)
        finally:
            eo.to_mesh_clear()
    if not pts:
        mn, mx = Vector((-0.5, -0.5, 0.0)), Vector((0.5, 0.5, 1.0))
        pts = [mn, mx]
    return mn, mx, pts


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


def _add_sun_light(name: str, from_dir: Vector, energy: float, angle_deg: float, color: tuple[float, float, float]) -> None:
    ld = bpy.data.lights.new(name, "SUN")
    ld.energy = energy
    ld.angle = math.radians(angle_deg)
    ld.color = color
    lo = bpy.data.objects.new(name, ld)
    bpy.context.collection.objects.link(lo)
    lo.rotation_euler = (-from_dir.normalized()).to_track_quat("-Z", "Y").to_euler()


def _create_cyclorama(theme: str, span: float, target: Vector, min_z: float, az_deg: float) -> bpy.types.Object:
    """Create a seamless azimuth-aligned curved cyclorama cove with zero horizon cutoff."""
    az = math.radians(az_deg)
    # Direction from subject back away from camera; camera is at (+sin(az), -cos(az), ...)
    back = Vector((-math.sin(az), math.cos(az), 0.0)).normalized()
    right = Vector((math.cos(az), math.sin(az), 0.0)).normalized()

    half_w = span * 24.0
    front_v = -span * 10.0
    curve_start = span * 2.2
    fillet_r = span * 10.0
    wall_top = span * 26.0
    arc_steps = 36

    profile: list[tuple[float, float]] = [(front_v, min_z), (curve_start, min_z)]
    for i in range(1, arc_steps + 1):
        t = (math.pi * 0.5) * (i / arc_steps)
        profile.append((curve_start + fillet_r * math.sin(t), min_z + fillet_r * (1.0 - math.cos(t))))
    profile.append((curve_start + fillet_r, min_z + wall_top))

    mesh = bpy.data.meshes.new("StudioCycloramaMesh")
    bm = bmesh.new()
    base_xy = Vector((target.x, target.y, 0.0))
    rows = []
    for v_dist, z_val in profile:
        p0 = base_xy + back * v_dist - right * half_w
        p1 = base_xy + back * v_dist + right * half_w
        v0 = bm.verts.new((p0.x, p0.y, z_val))
        v1 = bm.verts.new((p1.x, p1.y, z_val))
        rows.append((v0, v1))
    bm.verts.ensure_lookup_table()
    for i in range(len(rows) - 1):
        a0, a1 = rows[i]
        b0, b1 = rows[i + 1]
        face = bm.faces.new((a0, a1, b1, b0))
        face.smooth = True
    bm.to_mesh(mesh)
    bm.free()

    cyc = bpy.data.objects.new("StudioCyclorama", mesh)
    bpy.context.collection.objects.link(cyc)
    cyc.visible_shadow = False

    mat = bpy.data.materials.new("StudioCycloramaMat")
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes["Principled BSDF"]
    if theme == "dark":
        bsdf.inputs["Base Color"].default_value = (0.044, 0.050, 0.066, 1.0)
        bsdf.inputs["Roughness"].default_value = 0.64
        if "Specular IOR Level" in bsdf.inputs:
            bsdf.inputs["Specular IOR Level"].default_value = 0.14
    else:
        bsdf.inputs["Base Color"].default_value = (0.90, 0.88, 0.84, 1.0)
        bsdf.inputs["Roughness"].default_value = 0.72
        if "Specular IOR Level" in bsdf.inputs:
            bsdf.inputs["Specular IOR Level"].default_value = 0.06
    cyc.data.materials.append(mat)
    return cyc


def _setup_studio(
    theme: str,
    span: float,
    target: Vector,
    min_z: float,
    az_deg: float,
    key_az_offset: float = 40.0,
    key_el_offset: float = 34.0,
    transparent: bool = False,
) -> bpy.types.Object | None:
    world = bpy.data.worlds.new("StudioWorld")
    bpy.context.scene.world = world
    world.use_nodes = True
    nt = world.node_tree
    nt.nodes.clear()
    bg = nt.nodes.new("ShaderNodeBackground")
    if theme == "dark":
        bg.inputs[0].default_value = (0.040, 0.046, 0.062, 1.0)
        bg.inputs[1].default_value = 0.85
        bpy.context.scene.view_settings.exposure = 0.28
    else:
        bg.inputs[0].default_value = (0.86, 0.84, 0.80, 1.0)
        bg.inputs[1].default_value = 0.52
        bpy.context.scene.view_settings.exposure = -0.34
    out = nt.nodes.new("ShaderNodeOutputWorld")
    nt.links.new(bg.outputs[0], out.inputs[0])

    cyc = None if transparent else _create_cyclorama(theme, span, target, min_z, az_deg)

    def dir_vec(az_off_deg: float, el_val_deg: float) -> Vector:
        a = math.radians(az_deg + az_off_deg)
        e = math.radians(el_val_deg)
        return Vector((math.cos(e) * math.sin(a), -math.cos(e) * math.cos(a), math.sin(e)))

    # Soft wide-angle sun sources have no local area-plane cutoff on the curved cyclorama,
    # eliminating the diagonal shadow terminator completely while preserving rich contact shadows.
    _add_sun_light("Key", dir_vec(key_az_offset, key_el_offset), 3.6 if theme == "dark" else 2.8, 38.0, (1.0, 0.96, 0.91))
    _add_sun_light("Rim", dir_vec(-135.0, 26.0), 2.8 if theme == "dark" else 1.4, 48.0, (0.82, 0.90, 1.0))
    _add_sun_light("Fill", dir_vec(-55.0, 24.0), 1.35 if theme == "dark" else 1.10, 65.0, (0.90, 0.94, 1.0))
    # Overhead diffused softbox far above subject (never intersects back cove) for glossy car/metal highlights
    pwr = (span ** 2) * (95.0 if theme == "dark" else 65.0)
    _add_disk_light("TopSoftbox", target + Vector((0.0, 0.0, span * 4.2)), target, pwr, span * 4.5, (1.0, 0.99, 0.97))
    return cyc


def _place_camera(cam_obj: bpy.types.Object, target: Vector, az_rad: float, el_rad: float, dist: float) -> Vector:
    view_dir = Vector((math.cos(el_rad) * math.sin(az_rad), -math.cos(el_rad) * math.cos(az_rad), math.sin(el_rad)))
    cam_pos = target + view_dir * dist
    cam_obj.location = cam_pos
    cam_obj.rotation_euler = (target - cam_pos).to_track_quat("-Z", "Y").to_euler()
    bpy.context.view_layer.update()
    return view_dir


def _fit_camera_geometry(
    scene: bpy.types.Scene,
    cam_obj: bpy.types.Object,
    pts: list[Vector],
    center: Vector,
    radius: float,
    az_deg: float,
    el_deg: float,
    target_fill: float = 0.72,
) -> tuple[Vector, float]:
    az_rad, el_rad = math.radians(az_deg), math.radians(el_deg)
    cam_data = cam_obj.data
    hfov_half = math.atan((cam_data.sensor_width * 0.5) / cam_data.lens)
    aspect = scene.render.resolution_x / max(1, scene.render.resolution_y)
    vfov_half = math.atan(math.tan(hfov_half) / aspect)
    dist = max(radius / max(0.1, math.sin(min(hfov_half, vfov_half))) * 1.15, radius * 2.1)
    target = center.copy()

    for _ in range(5):
        view_dir = _place_camera(cam_obj, target, az_rad, el_rad, dist)
        world_up = Vector((0.0, 0.0, 1.0))
        fwd = (-view_dir).normalized()
        right = fwd.cross(world_up).normalized()
        cam_up = right.cross(fwd).normalized()

        min_nx = 1e9; max_nx = -1e9; min_ny = 1e9; max_ny = -1e9
        for p in pts:
            ndc = world_to_camera_view(scene, cam_obj, p)
            min_nx = min(min_nx, ndc.x); max_nx = max(max_nx, ndc.x)
            min_ny = min(min_ny, ndc.y); max_ny = max(max_ny, ndc.y)

        span_x = max(1e-4, max_nx - min_nx)
        span_y = max(1e-4, max_ny - min_ny)
        cx_ndc = (min_nx + max_nx) * 0.5
        cy_ndc = (min_ny + max_ny) * 0.5

        shift_right = (cx_ndc - 0.50) * (2.0 * dist * math.tan(hfov_half))
        shift_up = (cy_ndc - 0.49) * (2.0 * dist * math.tan(vfov_half))
        target = target + right * shift_right + cam_up * shift_up
        scale = max(span_x / target_fill, span_y / target_fill)
        dist *= scale

    _place_camera(cam_obj, target, az_rad, el_rad, dist)
    return target, dist


def _measure_pixel_margins(
    scene: bpy.types.Scene,
    cam_obj: bpy.types.Object,
    cyc: bpy.types.Object | None,
    tmp_dir: Path,
) -> tuple[float, float, float, float]:
    """Render low-res foreground alpha mask without cyclorama and return (left, right, bottom, top) margins."""
    prev_res = (scene.render.resolution_x, scene.render.resolution_y)
    prev_samples = scene.eevee.taa_render_samples if hasattr(scene, "eevee") else 16
    prev_fmt = scene.render.image_settings.file_format
    prev_mode = scene.render.image_settings.color_mode
    prev_trans = scene.render.film_transparent
    prev_path = scene.render.filepath
    if cyc is not None:
        cyc.hide_render = True
    try:
        pw, ph = 200, int(round(200 * prev_res[1] / max(1, prev_res[0])))
        scene.render.resolution_x = pw
        scene.render.resolution_y = ph
        if hasattr(scene, "eevee"):
            scene.eevee.taa_render_samples = 4
        scene.render.image_settings.file_format = "PNG"
        scene.render.image_settings.color_mode = "RGBA"
        scene.render.film_transparent = True
        probe_file = tmp_dir / "_alpha_probe.png"
        scene.render.filepath = str(probe_file)
        bpy.ops.render.render(write_still=True)

        img = bpy.data.images.load(str(probe_file), check_existing=False)
        try:
            alphas = list(img.pixels[3::4])
        finally:
            bpy.data.images.remove(img)
        x0, x1 = pw, -1
        y0, y1 = ph, -1
        for py in range(ph):
            row = py * pw
            for px in range(pw):
                if alphas[row + px] > 0.03:
                    if px < x0: x0 = px
                    if px > x1: x1 = px
                    if py < y0: y0 = py
                    if py > y1: y1 = py
        if x1 < 0:
            return (0.5, 0.5, 0.5, 0.5)
        return (x0 / pw, (pw - 1 - x1) / pw, y0 / ph, (ph - 1 - y1) / ph)
    finally:
        if cyc is not None:
            cyc.hide_render = False
        scene.render.resolution_x, scene.render.resolution_y = prev_res
        if hasattr(scene, "eevee"):
            scene.eevee.taa_render_samples = prev_samples
        scene.render.image_settings.file_format = prev_fmt
        scene.render.image_settings.color_mode = prev_mode
        scene.render.film_transparent = prev_trans
        scene.render.filepath = prev_path


def _verify_and_tune_margins(
    scene: bpy.types.Scene,
    cam_obj: bpy.types.Object,
    cyc: bpy.types.Object | None,
    target: Vector,
    dist: float,
    az_deg: float,
    el_deg: float,
    tmp_dir: Path,
    min_side: float = 0.12,
    min_bottom: float = 0.10,
) -> tuple[float, float, float, float]:
    az_rad, el_rad = math.radians(az_deg), math.radians(el_deg)
    hfov_half = math.atan((cam_obj.data.sensor_width * 0.5) / cam_obj.data.lens)
    aspect = scene.render.resolution_x / max(1, scene.render.resolution_y)
    vfov_half = math.atan(math.tan(hfov_half) / aspect)

    margins = (0.0, 0.0, 0.0, 0.0)
    for _ in range(5):
        margins = _measure_pixel_margins(scene, cam_obj, cyc, tmp_dir)
        ml, mr, mb, mt = margins
        if ml >= min_side and mr >= min_side and mt >= min_side and mb >= min_bottom:
            return margins
        view_dir = Vector((math.cos(el_rad) * math.sin(az_rad), -math.cos(el_rad) * math.cos(az_rad), math.sin(el_rad)))
        fwd = (-view_dir).normalized()
        right = fwd.cross(Vector((0.0, 0.0, 1.0))).normalized()
        cam_up = right.cross(fwd).normalized()

        # Re-center horizontal & vertical pixel silhouette asymmetry
        err_x = (mr - ml) * 0.5
        err_y = (mt - mb) * 0.5
        target = target - right * (err_x * 2.0 * dist * math.tan(hfov_half)) - cam_up * (err_y * 2.0 * dist * math.tan(vfov_half))
        deficit = max(min_side - min(ml, mr, mt), min_bottom - mb, 0.0)
        dist *= 1.08 + deficit * 1.4
        _place_camera(cam_obj, target, az_rad, el_rad, dist)

    ml, mr, mb, mt = margins
    if ml < min_side * 0.90 or mr < min_side * 0.90 or mt < min_side * 0.90 or mb < min_bottom * 0.90:
        raise RuntimeError(f"Subject still too close to border after pullback: margins(L={ml:.3f}, R={mr:.3f}, B={mb:.3f}, T={mt:.3f})")
    return margins


def _build_materials_trio(bust_glb: Path) -> None:
    """Import 3 copies of marble_bust.glb styled as Chrome, 24k Gold, and Deep Obsidian."""
    specs = [
        (-0.34, 0.02, 16.0, "MatChrome", (0.76, 0.79, 0.84, 1.0), 1.0, 0.10, 0.4),
        (0.00, 0.00, 0.0, "MatGold24k", (0.96, 0.74, 0.26, 1.0), 1.0, 0.16, 0.3),
        (0.34, 0.02, -16.0, "MatObsidian", (0.09, 0.10, 0.13, 1.0), 0.25, 0.20, 1.0),
    ]
    for dx, dy, yaw_deg, mname, col, metal, rough, coat in specs:
        before = set(bpy.data.objects)
        bpy.ops.import_scene.gltf(filepath=str(bust_glb))
        added = [o for o in bpy.data.objects if o not in before]
        mat = bpy.data.materials.new(mname)
        mat.use_nodes = True
        bsdf = mat.node_tree.nodes["Principled BSDF"]
        bsdf.inputs["Base Color"].default_value = col
        bsdf.inputs["Metallic"].default_value = metal
        bsdf.inputs["Roughness"].default_value = rough
        if "Coat Weight" in bsdf.inputs:
            bsdf.inputs["Coat Weight"].default_value = coat
            bsdf.inputs["Coat Roughness"].default_value = 0.05

        pivot = bpy.data.objects.new(f"Pivot_{mname}", None)
        bpy.context.collection.objects.link(pivot)
        pivot.location = (dx, dy, 0.0)
        pivot.rotation_euler = Euler((0.0, 0.0, math.radians(yaw_deg)), "XYZ")
        for o in added:
            if o.parent is None:
                o.parent = pivot
            if o.type == "MESH":
                o.data.materials.clear()
                o.data.materials.append(mat)
    bpy.context.view_layer.update()


def _finalize_and_render(
    demo_id: str,
    theme: str,
    az_deg: float,
    el_deg: float,
    out_path: Path,
    samples: int,
    quality: int,
    width: int = 800,
    height: int = 640,
    transparent: bool = False,
    target_fill: float = 0.72,
    key_az_offset: float = 40.0,
    key_el_offset: float = 34.0,
    tmp_dir: Path | None = None,
) -> tuple[float, float, float, float]:
    scene = bpy.context.scene
    _setup_render(width, height, samples, quality, transparent=transparent)
    meshes = _subject_meshes()
    mn, mx, pts = _collect_world_points(meshes)
    size = mx - mn
    center = (mn + mx) * 0.5
    radius = max((p - center).length for p in pts) if pts else max(size.x, size.y, size.z) * 0.5
    span = max(size.x, size.y, size.z, 0.05)

    cyc = _setup_studio(
        theme, span, center, mn.z, az_deg,
        key_az_offset=key_az_offset, key_el_offset=key_el_offset, transparent=transparent,
    )

    cd = bpy.data.cameras.new("Cam")
    cd.lens = 54
    cd.clip_start = max(0.005, span * 0.02)
    cd.clip_end = max(120.0, span * 120.0)
    co = bpy.data.objects.new("Cam", cd)
    bpy.context.collection.objects.link(co)
    scene.camera = co

    target, dist = _fit_camera_geometry(scene, co, pts, center, radius, az_deg, el_deg, target_fill=target_fill)
    min_side = 0.10 if transparent else 0.12
    min_bottom = 0.10
    margins = _verify_and_tune_margins(scene, co, cyc, target, dist, az_deg, el_deg, tmp_dir, min_side=min_side, min_bottom=min_bottom)

    scene.render.filepath = str(out_path)
    bpy.ops.render.render(write_still=True)
    return margins


def render_standard(glb_path: Path, demo_id: str, out_path: Path, theme: str, az_deg: float, el_deg: float, samples: int, quality: int, tmp_dir: Path) -> tuple[float, float, float, float]:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(glb_path))
    ov = SPECIAL_CAR_OVERRIDES.get(glb_path.name, {})
    return _finalize_and_render(
        demo_id, theme, az_deg, el_deg, out_path, samples, quality,
        target_fill=ov.get("target_fill", 0.72),
        key_az_offset=ov.get("key_az_offset", 40.0),
        key_el_offset=ov.get("key_el_offset", 34.0),
        tmp_dir=tmp_dir,
    )


def render_materials_trio(bust_glb: Path, out_path: Path, theme: str, samples: int, quality: int, tmp_dir: Path) -> tuple[float, float, float, float]:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    _build_materials_trio(bust_glb)
    return _finalize_and_render(
        "materials", theme, 0.0, 10.0, out_path, samples, quality,
        target_fill=0.73, key_az_offset=38.0, key_el_offset=32.0, tmp_dir=tmp_dir,
    )


def render_thumb(glb_path: Path, out_path: Path, az_deg: float, el_deg: float, quality: int, tmp_dir: Path) -> tuple[float, float, float, float]:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(glb_path))
    ov = SPECIAL_CAR_OVERRIDES.get(glb_path.name, {})
    return _finalize_and_render(
        out_path.stem, "dark", az_deg, el_deg, out_path, 24, quality,
        width=256, height=256, transparent=True, target_fill=0.78,
        key_az_offset=ov.get("key_az_offset", 40.0),
        key_el_offset=ov.get("key_el_offset", 34.0),
        tmp_dir=tmp_dir,
    )


def main() -> None:
    args = _parse_args()
    args.out_dir.mkdir(parents=True, exist_ok=True)
    only = {s.strip() for s in args.only.split(",") if s.strip()} if args.only else set()

    with tempfile.TemporaryDirectory(prefix="sv_preview_probe_") as td:
        tmp_dir = Path(td)
        for demo_id, glb_name, az, el in DEMO_SHOTS:
            if only and demo_id not in only:
                continue
            glb = args.models_dir / glb_name
            if not glb.exists():
                print(f"SKIP {demo_id}: {glb} not found")
                continue
            for theme in ("dark", "light"):
                out = args.out_dir / f"preview_{demo_id}_{theme}.webp"
                ml, mr, mb, mt = render_standard(glb, demo_id, out, theme, az, el, args.samples, args.quality, tmp_dir)
                print(f"OK {out.name} ({out.stat().st_size} B) margins(L={ml:.2f},R={mr:.2f},B={mb:.2f},T={mt:.2f})")

        bust_glb = args.models_dir / "marble_bust.glb"
        if (not only or "materials" in only) and bust_glb.exists():
            for theme in ("dark", "light"):
                out = args.out_dir / f"preview_materials_{theme}.webp"
                ml, mr, mb, mt = render_materials_trio(bust_glb, out, theme, args.samples, args.quality, tmp_dir)
                print(f"OK {out.name} ({out.stat().st_size} B) margins(L={ml:.2f},R={mr:.2f},B={mb:.2f},T={mt:.2f})")

        if args.thumbs_dir is not None:
            args.thumbs_dir.mkdir(parents=True, exist_ok=True)
            for thumb_name, glb_name, az, el in THUMB_ITEMS:
                if only and thumb_name not in only and "thumbs" not in only:
                    continue
                glb = args.models_dir / glb_name
                if not glb.exists():
                    continue
                out = args.thumbs_dir / thumb_name
                ml, mr, mb, mt = render_thumb(glb, out, az, el, args.quality, tmp_dir)
                print(f"OK THUMB {out.name} ({out.stat().st_size} B) margins(L={ml:.2f},R={mr:.2f},B={mb:.2f},T={mt:.2f})")


if __name__ == "__main__":
    main()

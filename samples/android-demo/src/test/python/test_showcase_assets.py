"""Asset and preview contracts runnable without Gradle: python3 -m unittest discover -s samples/android-demo/src/test/python -v."""
import hashlib
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[5]
APP = ROOT / "samples/android-demo"
ASSETS = APP / "src/main/assets"
MODELS = ["polyhaven_gothic_statue", "khronos_car_concept", "khronos_sunglasses", "khronos_materials_variants_shoe",
          "khronos_diffuse_transmission_plant", "khronos_chronograph_watch", "phoenix_bird", "khronos_lantern", "khronos_iridescent_dish",
          "dji_mavic_3_v2", "moto_helmet_v2", "vespa_et3", "canon_at1", "shiba",
          "kitchenaid_stand_mixer", "air_jordan_1", "smeg_toaster", "polyhaven_antique_ceramic_vase"]
RETIRED = re.compile(r"chair|sofa|stool|bench|rivet_arc|barn_?lamp|night_circuit", re.I)


def gltf(stem):
    from test_demo_subjects import glb_header
    return glb_header(stem + ".glb")


class ShowcaseAssetsTest(unittest.TestCase):
    def test_android_manifest_has_no_retired_furniture(self):
        files = json.loads((ROOT / "assets/manifest.json").read_text())["files"]
        self.assertEqual([], [f["path"] for f in files if f["scope"] == "android" and RETIRED.search(f["path"])])

    def test_showcase_bytes_match_registered_release_hashes(self):
        files = json.loads((ROOT / "assets/manifest.json").read_text())["files"]
        for stem in MODELS:
            with self.subTest(model=stem):
                entry = next(f for f in files if f["scope"] == "android" and f["path"].endswith(f"/{stem}.glb"))
                path = ROOT / entry["path"]
                if not path.is_file():
                    path = Path.home() / ".cache/sceneview-assets" / entry["sha256"]
                if not path.is_file():
                    raise unittest.SkipTest(f"Asset not materialised or cached: {stem}")
                with path.open("rb") as asset:
                    self.assertEqual(entry["sha256"], hashlib.file_digest(asset, "sha256").hexdigest())
                self.assertTrue(entry["license"])
                self.assertTrue(entry["source"])

    def test_meshopt_assets_use_float_positions_without_quantization(self):
        for stem in ("khronos_car_concept", "khronos_diffuse_transmission_plant"):
            with self.subTest(model=stem):
                model = gltf(stem)
                self.assertEqual({"EXT_meshopt_compression"}, set(model["extensionsRequired"]))
                self.assertNotIn("KHR_mesh_quantization", model.get("extensionsUsed", []))
                for mesh in model["meshes"]:
                    for primitive in mesh["primitives"]:
                        position = model["accessors"][primitive["attributes"]["POSITION"]]
                        self.assertEqual(5126, position["componentType"])  # glTF FLOAT (32-bit)
                        self.assertEqual("VEC3", position["type"])
                        self.assertFalse(position.get("normalized", False))
                self.assertTrue(any("EXT_meshopt_compression" in view.get("extensions", {}) for view in model["bufferViews"]))
                self.assertTrue(all(i.get("mimeType") in ("image/png", "image/jpeg") for i in model.get("images", [])))

    def test_shoe_still_has_three_material_variants(self):
        shoe = gltf("khronos_materials_variants_shoe")
        self.assertEqual(3, len(shoe["extensions"]["KHR_materials_variants"]["variants"]))

    def test_plant_keeps_animation_diffuse_transmission_and_firefly_lights(self):
        plant = gltf("khronos_diffuse_transmission_plant")
        self.assertTrue(plant["animations"])
        # These two active lights remain in the registered GLB; the app mutes them.
        lights = plant["extensions"]["KHR_lights_punctual"]["lights"]
        self.assertEqual({"pointlight_firefly1", "pointlight_firefly2"}, {light["name"] for light in lights})
        self.assertIn("KHR_materials_diffuse_transmission", plant["extensionsUsed"])

    def test_lighting_has_no_spheres_or_seat_markers(self):
        source = (APP / "src/main/java/io/github/sceneview/demo/demos/LightingDemo.kt").read_text()
        self.assertNotIn("SphereNode(", source)

    def test_gothic_statue_is_android_compatible_and_within_budget(self):
        files = json.loads((ROOT / "assets/manifest.json").read_text())["files"]
        entry = next(f for f in files if f["scope"] == "android" and f["path"].endswith("/polyhaven_gothic_statue.glb"))
        self.assertEqual("CC0-1.0", entry["license"])
        self.assertEqual("Benny Weimer", entry["author"])
        self.assertEqual("https://polyhaven.com/a/gothic_statue", entry["source"])
        self.assertGreaterEqual(entry["size"], 4_000_000)
        self.assertLessEqual(entry["size"], 6_500_000)
        statue = gltf("polyhaven_gothic_statue")
        self.assertNotIn("EXT_texture_webp", statue.get("extensionsUsed", []))
        self.assertTrue(statue.get("images"))
        self.assertTrue(all(i.get("mimeType") in ("image/png", "image/jpeg") for i in statue["images"]))
        tris = sum(
            statue["accessors"][prim["indices"]]["count"] // 3
            for mesh in statue["meshes"]
            for prim in mesh["primitives"]
            if "indices" in prim
        )
        self.assertGreaterEqual(tris, 27_000)
        self.assertLessEqual(tris, 29_000)

    def test_no_android_preview_reference_can_display_a_seat(self):
        bad = []
        for path in (APP / "src/main/java").rglob("*.kt"):
            for name in re.findall(r"R\.drawable\.(\w+)", path.read_text()):
                if RETIRED.search(name):
                    bad.append((path.name, name))
        self.assertEqual([], bad)


if __name__ == "__main__":
    unittest.main()

"""Casting contracts and GLB capabilities, runnable without Gradle or a device."""
import json
from pathlib import Path
import re
import struct
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[5]
APP = ROOT / "samples/android-demo"
SOURCES = APP / "src/main/java/io/github/sceneview/demo"
REGISTRY = SOURCES / "demos/internal/DemoSubjects.kt"
MANIFEST = json.loads((ROOT / "assets/manifest.json").read_text())
ENTRIES = {Path(row["path"]).name: row for row in MANIFEST["files"] if row["scope"] == "android"}


def glb_header(filename):
    row = ENTRIES[filename]
    candidates = [ROOT / row["path"], Path.home() / ".cache/sceneview-assets" / row["sha256"]]
    path = next((p for p in candidates if p.is_file()), None)
    if path is None:
        raise unittest.SkipTest(f"Asset not materialised or cached: {filename}")
    with path.open("rb") as asset:
        header = asset.read(20)
        assert header[:4] == b"glTF"
        assert header[16:20] == b"JSON"
        return json.loads(asset.read(struct.unpack_from("<I", header, 12)[0]))


def subjects():
    return {
        name: (path, label, float(size))
        for name, path, label, size in re.findall(
            r'val (\w+) = DemoSubject\("([^"]+)", "([^"]+)", ([\d.]+)f(?:,|\))', REGISTRY.read_text()
        )
    }


class DemoSubjectsTest(unittest.TestCase):
    def test_resource_copy_does_not_name_the_retired_car(self):
        for path in (APP / "src/main/res").glob("values*/*.xml"):
            for entry in ET.parse(path).getroot().findall("string"):
                name = entry.get("name")
                if name == "demo_model_desc_car_concept":
                    continue
                with self.subTest(resource=str(path.relative_to(APP)), name=name):
                    text = "".join(entry.itertext()).lower()
                    self.assertNotIn("concept car", text)
                    self.assertNotRegex(text, r"\bthe car\b")

    def test_car_is_only_read_by_viewer_selector(self):
        allowed = {"demos/ModelViewerDemo.kt", "ui/viewer/ModelThumbnails.kt"}
        readers = {
            str(p.relative_to(SOURCES)) for p in SOURCES.rglob("*.kt")
            if "khronos_car_concept" in p.read_text()
        }
        self.assertEqual(allowed, readers)
        viewer = (SOURCES / "demos/ModelViewerDemo.kt").read_text()
        picker = viewer[viewer.index("internal val BUNDLED_VIEWER_MODELS"):]
        self.assertLess(picker.index("DemoSubjects.modelViewer"), picker.index("khronos_car_concept"))
        self.assertNotIn("car_concept", REGISTRY.read_text())

    def test_every_registered_environment_is_already_bundled(self):
        paths = set(re.findall(r'"(environments/[^"\n]+)"', REGISTRY.read_text()))
        self.assertEqual(6, len(paths))
        manifest_paths = {
            row["path"].removeprefix("samples/android-demo/src/main/assets/")
            for row in MANIFEST["files"] if row["scope"] == "android"
        }
        for path in paths:
            with self.subTest(environment=path):
                self.assertTrue(path in manifest_paths or (APP / "src/main/assets" / path).is_file(), path)

    def test_3d_screens_read_their_casting_environment(self):
        for filename, subject in [
            ("ModelViewerDemo.kt", "modelViewer"), ("CameraPathDemo.kt", "cameraPath"),
            ("CameraAndGesturesDemo.kt", "cameraGestures"),
            ("SecondaryCameraDemo.kt", "secondaryCamera"),
            ("ContactShadowPreviewDemo.kt", "contactShadows"),
        ]:
            with self.subTest(screen=filename):
                source = (SOURCES / "demos" / filename).read_text()
                self.assertIn(f"DemoSubjects.{subject}.environmentPath(", source)
        lighting = (SOURCES / "demos/internal/LightingStage.kt").read_text()
        self.assertIn("DemoSubjects.lighting.environmentPath()", lighting)
        self.assertIn("DemoSubjects.lighting.environment?.alternate", lighting)

    def test_camera_path_flies_by_day_and_at_dusk(self):
        registry = REGISTRY.read_text()
        self.assertRegex(registry, r'val canyonSky = DemoEnvironment\(\s+light = "environments/outdoor_cloudy_2k.hdr",'
                                   r'\s+dark = "environments/sky_on_fire_2k.hdr"')
        self.assertRegex(registry, r'val cameraPath = DemoSubject\([^\n]+environment = canyonSky\)')
        source = (SOURCES / "demos/CameraPathDemo.kt").read_text()
        self.assertIn("rememberCanyonSkyStage", source)
        self.assertIn("DemoSubjects.cameraPath.environmentPath(isDark = false)", source)
        self.assertIn("DemoSubjects.cameraPath.environmentPath(isDark = true)", source)
        self.assertIn("environmentLoader.loadHDREnvironment", source)

    def test_default_poster_follows_the_selected_model(self):
        source = (SOURCES / "demos/HomeModelViewerState.kt").read_text()
        self.assertIn("selectedModel: BundledViewerModel = HOME_DEFAULT_MODEL", source)
        self.assertIn('"models/phoenix_bird.glb"', source)
        self.assertIn("selectedModel, streamedFileUrl, environment", source)
        self.assertIn("it.key == posterKey(dark)", source)

    def test_screen_casting_and_physical_dimensions(self):
        expected = {
            "modelViewer": ("polyhaven_gothic_statue", 1.7),
            "lighting": ("khronos_chronograph_watch", .05),
            "cameraPath": ("dji_mavic_3_v2", .35),
            "cameraGestures": ("canon_at1", .15),
            "contactShadows": ("polyhaven_antique_ceramic_vase", 0.44),
            "secondaryCamera": ("moto_helmet_v2", .35),
            "pointAndAsk": ("canon_at1", .15),
            "arPlacement": ("air_jordan_1", .3),
            "arPlaneNode": ("khronos_lantern", .45),
            "arCloudAnchor": ("khronos_lantern", .5),
            "arCollaborative": ("khronos_lantern", .5),
            "arGeospatial": ("vespa_et3", 1.8),
            "arRecordPlayback": ("air_jordan_1", .3),
            "rerun": ("canon_at1", .15),
            "arDebug": ("smeg_toaster", .3),
            "spatialAnswer": ("polyhaven_antique_ceramic_vase", .4),
        }
        casting = subjects()
        for screen, (stem, size) in expected.items():
            with self.subTest(screen=screen):
                path, label, metres = casting[screen]
                self.assertEqual(f"models/{stem}.glb", path)
                self.assertTrue(label)
                self.assertEqual(size, metres)

    def test_every_subject_is_already_bundled_and_credited(self):
        credits = (APP / "src/main/assets/CREDITS.md").read_text()
        for path, label, size in subjects().values():
            with self.subTest(subject=label):
                row = ENTRIES[Path(path).name]
                self.assertTrue(row["source"])
                self.assertTrue(row["license"])
                self.assertGreater(size, 0)
                self.assertIn(f"`{path}`", credits)

    def test_variants_subjects_have_real_variant_mappings(self):
        self.assertIn("val productPage = shoe.copy(environment = showroom)", REGISTRY.read_text())
        for stem, count in [("khronos_materials_variants_shoe", 3), ("khronos_chronograph_watch", 4)]:
            with self.subTest(model=stem):
                header = glb_header(stem + ".glb")
                variants = header["extensions"]["KHR_materials_variants"]["variants"]
                self.assertEqual(count, len(variants))
                mapped = {variant for mesh in header["meshes"] for primitive in mesh["primitives"]
                          for mapping in primitive.get("extensions", {}).get("KHR_materials_variants", {}).get("mappings", [])
                          for variant in mapping["variants"]}
                self.assertEqual(set(range(count)), mapped)
        source = (SOURCES / "demos/ProductPageDemo.kt").read_text()
        self.assertNotIn("Torched Graphite", source)
        self.assertIn("DemoSubjects.productPage", source)
        self.assertIn("materialVariantNames", source)

    def test_surprise_has_the_requested_twelve_subjects(self):
        source = REGISTRY.read_text()
        section = source[source.index("val surprise = listOf("):source.index("val arPicker")]
        names = re.findall(r'val (\w+) = DemoSubject', source)
        selected = {name for name in names if re.search(rf'\b{name}\b', section)}
        selected_paths = {subjects()[name][0] for name in selected}
        selected_paths.update(re.findall(r'DemoSubject\("([^"]+)"', section))
        self.assertEqual({f"models/{stem}.glb" for stem in (
            "khronos_chronograph_watch", "khronos_lantern", "khronos_iridescent_dish",
            "dji_mavic_3_v2", "moto_helmet_v2", "vespa_et3", "canon_at1", "phoenix_bird",
            "khronos_materials_variants_shoe", "khronos_diffuse_transmission_plant", "khronos_sunglasses",
            "air_jordan_1",
        )}, selected_paths)

    def test_grounding_uses_loaded_bounds_and_names_are_no_billboards(self):
        source = (SOURCES / "demos/ContactShadowPreviewDemo.kt").read_text()
        grounding_source = (SOURCES / "demos/ContactShadowGrounding.kt").read_text()
        self.assertIn("groundedSubject?.model?.restPoseBoundingBox?.toAabb()", source)
        self.assertIn("clockGrounded?.model?.restPoseBoundingBox?.toAabb()", source)
        self.assertIn("contactShadowGrounding(", source)
        self.assertIn("contactWallGrounding(", source)
        self.assertNotIn("CONTACT_CAR_BOUNDS", source)
        # The names are painted on the surface. Billboards turned with the camera over the shadows.
        self.assertNotIn("cameraPositionProvider", source)
        self.assertNotIn("BillboardNode(", source)
        # Secondary wall-mode prop stays tied to the Android manifest and bundled credits.
        match = re.search(r'CONTACT_CLOCK_ASSET\s*:\s*String\s*=\s*"([^"]+)"', grounding_source)
        self.assertIsNotNone(match, "CONTACT_CLOCK_ASSET constant missing")
        clock_path = match.group(1)
        self.assertIn(Path(clock_path).name, ENTRIES)
        self.assertIn(f"`{clock_path}`", (APP / "src/main/assets/CREDITS.md").read_text())

    def test_ar_sizes_reach_the_renderers(self):
        for screen, filename in [("arPlaneNode", "ARPlaneNodeDemo.kt"),
                                 ("arGeospatial", "ARGeospatialAnchorsDemo.kt"),
                                 ("arRecordPlayback", "ARRecordPlaybackDemo.kt"),
                                 ("arDebug", "ArDebugView.kt")]:
            source = (SOURCES / "demos" / filename).read_text()
            self.assertIn(f"DemoSubjects.{screen}.realSizeMetres", source)
        self.assertIn("DemoSubjects.rerun.realSizeMetres",
                      (SOURCES / "demos/internal/RerunGlbWriter.kt").read_text())

    def test_model_viewer_opens_gothic_statue_three_quarter_and_keeps_watch_selectable(self):
        registry = REGISTRY.read_text()
        self.assertIn(
            'val modelViewer = DemoSubject("models/polyhaven_gothic_statue.glb", "Gothic Statue", '
            '1.7f, environment = showroom, presentationYawDegrees = -15f)',
            registry,
        )
        viewer = (SOURCES / "demos/ModelViewerDemo.kt").read_text()
        picker = viewer[viewer.index("internal val BUNDLED_VIEWER_MODELS"):viewer.index("internal val CATALOGUE_MODELS_WITHOUT_CAR")]
        self.assertIn("frontYaw = DemoSubjects.modelViewer.presentationYawDegrees", picker)
        self.assertIn('"models/khronos_chronograph_watch.glb"', picker)
        self.assertIn("R.string.demo_model_desc_gothic_statue", picker)
        self.assertIn("R.string.demo_model_desc_watch", picker)


if __name__ == "__main__":
    unittest.main()

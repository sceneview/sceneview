#!/usr/bin/env python3
"""Exercise dependency bumps and missing generation markers without touching the checkout."""
import importlib.util
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location("readme_sync", Path(__file__).with_name("sync-readme-dependencies.py"))
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class ReadmeDependenciesTest(unittest.TestCase):
    def test_dependency_bumps_are_detected_and_fixed_without_changing_prose(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "gradle").mkdir()
            catalog = root / "gradle/libs.versions.toml"
            catalog.write_text('filament = "1.0.0"\narCore = "2.0.0"\ncomposeBom = "2026.01.00"\nkotlin = "3.0.0"\n')
            readme = root / "README.md"
            readme.write_text('Before\n<!-- BEGIN GENERATED README DEPENDENCIES -->\nstale\n<!-- END GENERATED README DEPENDENCIES -->\nAfter\n')
            self.assertFalse(MODULE.sync(root))
            self.assertTrue(MODULE.sync(root, fix=True))
            for version in ("1.0.0", "2.0.0", "2026.01.00", "3.0.0"):
                self.assertIn(version, readme.read_text())
            self.assertTrue(readme.read_text().startswith("Before\n"))
            self.assertTrue(readme.read_text().endswith("\nAfter\n"))
            self.assertTrue(MODULE.sync(root))
            catalog.write_text(catalog.read_text().replace("2026.01.00", "2027.02.00"))
            self.assertFalse(MODULE.sync(root))
            self.assertTrue(MODULE.sync(root, fix=True))
            self.assertIn("2027.02.00", readme.read_text())
            readme.write_text("Missing markers")
            with self.assertRaisesRegex(ValueError, "markers"):
                MODULE.sync(root, fix=True)
            self.assertEqual(readme.read_text(), "Missing markers")


if __name__ == "__main__":
    unittest.main()

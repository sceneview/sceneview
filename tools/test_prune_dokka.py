"""Exercise release-time Dokka retention on a temporary Pages tree."""

import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest

from prune_dokka import publish


class DokkaArchiveTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.site = root / "pages"
        self.archive = self.site / "api/sceneview"
        self.modules = [root / "sceneview", root / "arsceneview"]
        for module in self.modules:
            module.mkdir()

    def release(self, version):
        for module in self.modules:
            (module / "index.html").write_text(f"{module.name} {version}")
        publish(self.site, version, *self.modules)

    def assert_archive(self, newest, *older):
        self.assertEqual({p.name for p in self.archive.iterdir()}, {"latest", newest, *older})
        for slot in ("latest", newest, *older):
            for module in self.modules:
                index = self.archive / slot / module.name / "index.html"
                version = newest if slot == "latest" else slot
                self.assertEqual(index.read_text(), f"{module.name} {version}")

    def test_numeric_minor_and_patch_order(self):
        for version in ("4.8.0", "4.9.0", "4.10.2", "4.10.10", "4.11.0"):
            self.release(version)
        self.assert_archive("4.11.0", "4.10.10", "4.9.0")

    def test_old_tags_cannot_roll_back_latest_or_restore_expired_versions(self):
        for version in ("4.79.0", "4.80.10", "5.0.0", "4.80.2", "4.78.0", "4.79.1"):
            self.release(version)
        self.assert_archive("5.0.0", "4.80.10", "4.79.1")

    def test_rerun_replaces_stale_pages_in_both_copies(self):
        self.release("4.80.1")
        for slot in ("latest", "4.80.1"):
            (self.archive / slot / "sceneview/gone.html").touch()
        self.release("4.80.1")
        self.assert_archive("4.80.1")
        self.assertEqual(list(self.archive.rglob("gone.html")), [])

    def test_only_direct_numeric_snapshot_directories_are_pruned(self):
        for version in ("4.1.0", "4.2.0", "4.3.0"):
            self.release(version)
        siblings = [
            self.site / "index.html",
            self.site / "api/other/4.1.0/index.html",
            self.archive / "4.0.0",
            self.archive / "index.html",
            self.archive / "preview/4.1.0/index.html",
            self.archive / "4.4.0-rc1/index.html",
        ]
        for path in siblings:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("unchanged")
        self.release("4.4.0")
        self.assertFalse((self.archive / "4.1.0").exists())
        for path in siblings:
            self.assertEqual(path.read_text(), "unchanged")

    def test_invalid_input_leaves_published_snapshot_intact(self):
        self.release("4.80.0")
        with self.assertRaises(ValueError):
            self.release("../other")
        (self.modules[1] / "index.html").unlink()
        with self.assertRaises(ValueError):
            publish(self.site, "4.80.0", *self.modules)
        self.assert_archive("4.80.0")

    def test_release_checks_full_commit_before_push(self):
        # Exercise the actual staging and size check without pushing.
        workflow = Path(__file__).resolve().parents[1] / ".github/workflows/release.yml"
        step = workflow.read_text().split("Deploy Dokka to sceneview.dev", 1)[1]
        script, _ = step.split("cd pages", 1)[1].split("git push origin HEAD:main", 1)
        script = textwrap.dedent(script).replace("1000000000", "100")
        env = dict(os.environ, GIT_CONFIG_GLOBAL=os.devnull, GITHUB_REF_NAME="v4.80.0")

        def git(*args):
            subprocess.run(["git", *args], cwd=self.site, env=env, check=True)

        asset = self.site / "assets/model.glb"
        asset.parent.mkdir(parents=True)
        asset.write_bytes(b"x" * 33)
        git("init", "-q")
        git("add", "assets")
        git("-c", "user.name=Test", "-c", "user.email=test@example.com", "commit", "-qm", "site")
        git("sparse-checkout", "set", "api/sceneview")
        self.assertFalse(asset.exists())

        # 33 bytes outside the checkout + 34 bytes each for the tag and latest.
        self.release("4.80.0")
        result = subprocess.run(
            ["bash", "-eo", "pipefail", "-c", script], cwd=self.site, env=env,
            capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 1, result.stderr)
        self.assertIn("101 bytes", result.stdout)
        self.assertIn("::error::", result.stdout)


if __name__ == "__main__":
    unittest.main()

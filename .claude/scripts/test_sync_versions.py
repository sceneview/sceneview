"""Offline tests of sync-versions: the real agent rule files, then throwaway copies of every pinned file."""
import json
import os
import re
import shutil
import subprocess
import tempfile
import unittest
import unittest.mock
from pathlib import Path

import sync_versions as sync

SCRIPTS = Path(__file__).resolve().parent
STALE = {  # text to plant instead of the right one; "1.2.3-rc.4" for every other pin
    f'exact: "{sync.EOL}"': f'from: "{sync.EOL}"',  # right number, but a range
    f"Exact Version {sync.EOL}": "from: ${LATEST_SCENEVIEW_RELEASE}",
    "4.68": "1.2",
}


class RealFilesTest(unittest.TestCase):
    def test_agent_rules_name_the_release(self):
        rows = sync.scan(fix=False)
        for name in (".cursorrules", ".windsurfrules", ".github/copilot-instructions.md", "context7.json",
                     "pro/gpt-store/gpt-instructions.md", "agents/OPENAI-PLUGIN.md",
                     "agents/cursor/sceneview.mdc", "agents/AGENTS-snippet.md"):
            with self.subTest(file=name):
                found = [value for location, value, _ in rows if location == f"{name} (Maven coordinate)"]
                self.assertEqual(found, [sync.RELEASE])

    def test_context7_rules_fit(self):
        # Context7 drops or truncates a rule over 255 characters. Leave room for a longer version.
        for rule in json.loads((sync.ROOT / "context7.json").read_text())["rules"]:
            with self.subTest(rule=rule[:40]):
                self.assertLessEqual(len(rule) + 20, 255)


class CopyTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory(prefix="sceneview-versions-")
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        names = {str(path.relative_to(sync.ROOT)) for *_, files in sync.PINS for name in files.split()
                 for path in sync.ROOT.glob(name)}
        for name in names | {"gradle.properties", "gradle/libs.versions.toml",
                             ".claude/scripts/sync-versions.sh", ".claude/scripts/sync_versions.py"}:
            (self.root / name).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(sync.ROOT / name, self.root / name)
        self.run_sync("--fix")  # Start aligned, even on a branch that is not.
        self.aligned = self.files()

    def files(self):
        return {str(path.relative_to(self.root)): re.sub(r'"build": ".*?"', "", sync.read(path))
                for path in self.root.rglob("*") if path.is_file()}

    def edit(self, name, change):
        path = self.root / name
        before = sync.read(path)
        path.write_bytes(change(before).encode())
        self.assertNotEqual(sync.read(path), before, name)

    def run_sync(self, *arguments):
        return subprocess.run(["bash", self.root / ".claude/scripts/sync-versions.sh", *arguments],
                              capture_output=True, text=True, timeout=60)

    def check(self, code):
        """Run in check mode, which must not write, and return the report."""
        before = self.files()
        result = self.run_sync()
        self.assertEqual(result.returncode, code, result.stdout + result.stderr)
        self.assertTrue(self.files() == before, "check mode wrote to a file")
        self.assertEqual("Errors (MISMATCH): 0" in result.stdout, code == 0)  # release-fast.yml greps this
        return result.stdout

    def fix(self, release=sync.RELEASE):
        """Run with --fix: the files must be the aligned ones again, but for the release number."""
        self.assertEqual(self.run_sync("--fix").returncode, 1)  # It reports what it found stale.
        self.check(0)
        self.assertEqual(self.run_sync("--fix").returncode, 0)
        wrong = [name for name, text in self.files().items()
                 if text.replace(release, sync.RELEASE) != self.aligned[name]]
        self.assertEqual(wrong, [])

    def test_every_pin_is_reported_then_repaired(self):
        planted = []
        for kind, wanted, pattern, files in sync.PINS:
            for name in files.split():
                for path in self.root.glob(name):
                    if re.search(pattern, sync.read(path), re.M):
                        location = str(path.relative_to(self.root))
                        self.edit(location, lambda text: sync.put(pattern, STALE.get(wanted, "1.2.3-rc.4"), text))
                        planted.append(f"{location} ({kind})")
        report = self.check(1)
        for location in planted:
            with self.subTest(pin=location):
                self.assertRegex(report, re.escape(location) + r" .*MISMATCH")
        self.fix()

    def test_a_bump_changes_the_release_and_nothing_else(self):
        for release in ("99.12.3-rc.1", "99.12.3"):
            with self.subTest(release=release):
                self.edit("gradle.properties",
                          lambda text: re.sub(r"(?m)^VERSION_NAME=.*", f"VERSION_NAME={release}", text))
                self.check(1)
                self.fix(release)

    def test_a_right_coordinate_does_not_hide_a_stale_one(self):
        good = f"io.github.sceneview:sceneview:{sync.RELEASE} io.github.other:sceneview:4.51.0\n"
        stale = ("9.8.7-rc.2", "1.2.3", "2.3.4-alpha-1", "3.4.5+build.7")
        self.edit(".cursorrules", lambda text: text + good * 5)
        self.aligned = self.files()
        self.edit(".cursorrules", lambda text: text.replace(
            good * 5, good + "".join(good.replace(sync.RELEASE, v) for v in stale)))
        report = self.check(1)
        for version in stale:
            self.assertRegex(report, rf"\.cursorrules .*{re.escape(version)} +MISMATCH")
        self.fix()

    def test_a_pin_that_no_longer_matches_is_an_error(self):
        self.edit("sceneview-web/package.json", lambda text: json.dumps(json.loads(text), indent=4))
        self.assertRegex(self.check(1), r"sceneview-web/package\.json \(version\) +NOT FOUND +MISMATCH")

    def test_a_missing_node_does_not_stop_the_fix(self):
        for name in ("mcp/scripts/generate-version.js", "tools/sync-antigravity-plugin.sh"):
            (self.root / name).parent.mkdir(parents=True, exist_ok=True)
            (self.root / name).write_text("touch regenerated\n")
        (self.root / "bin").mkdir()
        for tool in ("bash", "dirname", "python3", "touch"):
            (self.root / "bin" / tool).symlink_to(shutil.which(tool))
        with unittest.mock.patch.dict(os.environ, PATH=str(self.root / "bin")):
            result = self.run_sync("--fix")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("node mcp/scripts/generate-version.js failed, run it by hand", result.stderr)
        self.assertTrue((self.root / "regenerated").exists())  # The next generator still ran.

    def test_what_it_cannot_run_exits_2(self):
        self.assertEqual(self.run_sync("--fxi").returncode, 2)
        (self.root / "gradle.properties").write_text("GROUP=io.github.sceneview\n")
        self.assertEqual(self.run_sync().returncode, 2)


if __name__ == "__main__":
    unittest.main(verbosity=2)

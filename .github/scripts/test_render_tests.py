"""Offline regression tests for the Playwright and iOS render verdicts.

Run: python3 -m unittest discover -s .github/scripts -p 'test_render_tests.py' -v
Requires PyYAML (pinned in .github/workflows/requirements/ci.txt).
"""

import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile

import yaml


ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github/workflows/render-tests.yml"


class IOSVerdictTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.job = yaml.safe_load(WORKFLOW.read_text())["jobs"]["ios-render"]
        cls.steps = {s["name"]: s for s in cls.job["steps"] if "name" in s}

    def test_early_failure_and_xcode_exit_code_reach_the_job(self):
        step = self.steps["Run UI screenshot tests"]
        self.assertFalse(self.job.get("continue-on-error", False))
        self.assertFalse(step.get("continue-on-error", False))
        with tempfile.TemporaryDirectory() as directory:
            xcode = Path(directory) / "xcodebuild"
            xcode.write_text(
                '#!/bin/sh\n'
                '[ "$1" = test ] || exit 99\n'
                'if [ "$STATUS" != 0 ]; then echo "error: early failure" >&2; fi\n'
                'seq 301\n'
                'exit "$STATUS"\n'
            )
            xcode.chmod(0o755)
            for status in (0, 65):
                with self.subTest(status=status):
                    result = subprocess.run(
                        ["bash", "-e", "-c", step["run"]], cwd=directory,
                        env={**os.environ, "PATH": directory + os.pathsep + os.environ["PATH"],
                             "STATUS": str(status), "IOS_DEST": "simulator"},
                        capture_output=True, text=True, timeout=10,
                    )
                    self.assertEqual(result.returncode, status, result.stderr)
                    if status:
                        self.assertIn("error: early failure", result.stdout + result.stderr)

    def test_failure_diagnostics_and_intact_bundle_survive(self):
        for name in ("List failing UI tests", "Extract screenshot PNGs from xcresult",
                     "Upload iOS screenshots", "Upload xcresult bundle", "Zip xcresult bundle"):
            self.assertEqual(self.steps[name]["if"], "always()", name)
        archive = self.steps["Zip xcresult bundle"]
        upload = self.steps["Upload xcresult bundle"]
        self.assertTrue(upload["uses"].startswith("actions/upload-artifact@"))
        with tempfile.TemporaryDirectory() as directory:
            demo = Path(directory) / archive["working-directory"]
            bundle = demo / "TestResults.xcresult"
            (bundle / "Data").mkdir(parents=True)
            (bundle / "Data" / "test").write_bytes(b"result")
            subprocess.run(["bash", "-e", "-c", archive["run"]], cwd=demo, check=True)
            with zipfile.ZipFile(Path(directory) / upload["with"]["path"]) as zipped:
                self.assertEqual(zipped.read("TestResults.xcresult/Data/test"), b"result")


class PlaywrightVerdictTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.workflow = yaml.safe_load(WORKFLOW.read_text())
        cls.job = cls.workflow["jobs"]["web-render"]
        cls.step = next(
            step for step in cls.job["steps"]
            if step.get("name") == "Run Playwright tests"
        )

    def test_playwright_exit_code_reaches_the_job(self):
        # Execute the actual workflow command with a stand-in for npx. A
        # failing assertion, browser crash or missing executable must stay red.
        with tempfile.TemporaryDirectory() as directory:
            npx = Path(directory) / "npx"
            npx.write_text(
                '#!/bin/sh\n'
                '[ "$1" = playwright ] && [ "$2" = test ] || exit 99\n'
                'exit "$PLAYWRIGHT_EXIT_CODE"\n'
            )
            npx.chmod(0o755)
            for exit_code in (0, 1, 127):
                with self.subTest(exit_code=exit_code):
                    result = subprocess.run(
                        ["bash", "--noprofile", "--norc", "-eo", "pipefail",
                         "-c", self.step["run"]],
                        cwd=ROOT / self.step["working-directory"],
                        env={
                            **os.environ,
                            "PATH": directory + os.pathsep + os.environ["PATH"],
                            "PLAYWRIGHT_EXIT_CODE": str(exit_code),
                        },
                        capture_output=True,
                        text=True,
                        timeout=10,
                    )
                    self.assertEqual(result.returncode, exit_code, result.stderr)

    def test_failures_are_not_allowed_at_job_or_step_level(self):
        self.assertFalse(self.job.get("continue-on-error", False))
        self.assertFalse(self.step.get("continue-on-error", False))

    def test_failure_artifacts_are_always_uploaded(self):
        for name, path in (
            ("Upload Playwright report", "samples/web-demo/playwright-report/"),
            ("Upload test screenshots", "samples/web-demo/test-results/"),
        ):
            with self.subTest(step=name):
                step = next(s for s in self.job["steps"] if s.get("name") == name)
                self.assertEqual(step["if"], "always()")
                self.assertTrue(step["uses"].startswith("actions/upload-artifact@"))
                self.assertEqual(step["with"]["path"], path)


if __name__ == "__main__":
    unittest.main()

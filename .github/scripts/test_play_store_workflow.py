"""Exercise workflow shell locally with fake git/bundletool; no builds or uploads."""

import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class PlayStoreWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        parsed = subprocess.run(
            ["ruby", "-ryaml", "-rjson", "-e", "puts JSON.generate(YAML.load_file(ARGV[0]))",
             str(ROOT / ".github/workflows/play-store.yml")],
            capture_output=True, text=True, check=True,
        )
        cls.jobs = json.loads(parsed.stdout)["jobs"]
        cls.version = next(step for step in cls.jobs["build"]["steps"] if step.get("id") == "version")

    def version_result(self, override, tag="v4.79.0", exact=True):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            git = root / "git"
            git.write_text('#!/bin/bash\nif [[ "$*" == *--exact-match* ]]; then\n'
                           '  if [[ "$FAKE_EXACT" == true ]]; then echo "$FAKE_TAG"; else exit 1; fi\n'
                           'elif [[ "$*" == *--abbrev=0* ]]; then echo "$FAKE_TAG"\n'
                           'else echo abc1234; fi\n')
            git.chmod(0o755)
            output = root / "outputs"
            result = subprocess.run(["bash", "-eo", "pipefail", "-c", self.version["run"]],
                                    env={**os.environ, "PATH": f"{root}:{os.environ['PATH']}",
                                         "INPUT_VERSION_NAME": override, "GITHUB_OUTPUT": str(output),
                                         "FAKE_TAG": tag, "FAKE_EXACT": str(exact).lower()},
                                    capture_output=True, text=True)
            return result, output.read_text() if output.exists() else ""

    def test_numeric_overrides_never_count_as_minor_bumps(self):
        for name in ("4.79.0", "4.79.0.1", "0.0.0.0"):
            with self.subTest(name=name):
                result, output = self.version_result(name)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn(f"name={name}\n", output)
                self.assertIn("is_minor_bump=false\n", output)

    def test_invalid_overrides_fail(self):
        for name in ("4", "4.79", "4.79.0.1.2", "4.79.0-abc", " 4.79.0", "4.79.0\n", "$(id)", "4..0", "４.79.0"):
            with self.subTest(name=name):
                result, output = self.version_result(name)
                self.assertNotEqual(result.returncode, 0)
                self.assertNotIn("name=", output)

    def test_existing_tag_and_snapshot_versions_are_preserved(self):
        for tag, exact, name, minor in (
            ("v4.79.0", True, "4.79.0", "true"),
            ("v4.79.1", True, "4.79.1", "false"),
            ("v4.79.0", False, "4.79.0-abc1234", "false"),
        ):
            with self.subTest(name=name):
                result, output = self.version_result("", tag, exact)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn(f"name={name}\n", output)
                self.assertIn(f"is_minor_bump={minor}\n", output)

    def test_promotion_job_has_no_build_upload_or_artifact_dependency(self):
        job = self.jobs["promote"]
        self.assertNotIn("needs", job)
        self.assertIn("workflow_dispatch", job["if"])
        for step in job["steps"]:
            self.assertNotIn("gradlew", step.get("run", ""))
            self.assertNotIn("artifact", step.get("uses", ""))
            self.assertNotIn("upload-google-play", step.get("uses", ""))
        self.assertEqual(job["steps"][-1]["env"]["ALLOW_AAB_FALLBACK"], "false")
        for name in ("build", "publish"):
            self.assertIn("!inputs.promote_version_code", self.jobs[name]["if"])
        self.assertIn("!inputs.version_name", self.jobs["sync-listing"]["if"])

    def test_manual_promotion_inputs_fail_before_credentials_or_network(self):
        step = self.jobs["promote"]["steps"][1]
        for code, name, listing, success in (
            ("123", "4.79.0.1", "false", True),
            ("0", "4.79.0.1", "false", False),
            ("$(id)", "4.79.0.1", "false", False),
            ("123", "", "false", False),
            ("123", "$(id)", "false", False),
            ("123", "4.79.0.1", "true", False),
        ):
            with self.subTest(code=code, name=name, listing=listing):
                result = subprocess.run(["bash", "-eo", "pipefail", "-c", step["run"]], cwd=ROOT,
                                        env={**os.environ, "VERSION_CODE": code, "VERSION_NAME": name,
                                             "LISTING_ONLY": listing}, capture_output=True, text=True)
                self.assertEqual(result.returncode == 0, success, result.stderr)

    def test_artifact_names_and_crashlytics_preserve_the_full_version(self):
        upload = next(step for step in self.jobs["build"]["steps"] if step.get("name") == "Upload AAB artifact")
        download = next(step for step in self.jobs["publish"]["steps"] if step.get("name") == "Download AAB artifact")
        self.assertEqual(upload["with"]["name"], "sceneview-demo-${{ steps.version.outputs.name }}")
        self.assertEqual(download["with"]["name"], "sceneview-demo-${{ needs.build.outputs.version_name }}")
        symbols = next(step for step in self.jobs["build"]["steps"] if step.get("id") == "symbols")
        self.assertEqual(symbols["env"]["VERSION_NAME"], "${{ steps.version.outputs.name }}")
        self.assertIn('-PversionName="$VERSION_NAME"', symbols["run"])

    def test_all_shell_blocks_parse_and_inputs_are_passed_through_env(self):
        for job in self.jobs.values():
            for step in job["steps"]:
                if "run" in step:
                    script = step["run"]
                    self.assertNotRegex(script, r"\$\{\{[^}]*(?:inputs\.|outputs\.name)")
                    subprocess.run(["bash", "-n"], input=script, text=True, check=True)

    def test_artifact_validator_accepts_four_part_manifest_name(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            tool = root / "bundletool"
            tool.write_text('#!/bin/bash\ncat <<\'XML\'\n'
                            '<manifest package="io.github.sceneview.demo" android:versionCode="123" android:versionName="4.79.0.1"/>\nXML\n')
            tool.chmod(0o755)
            artifact = root / "demo.aab"
            artifact.touch()
            result = subprocess.run([
                "bash", str(ROOT / ".claude/scripts/validate-release-artifact.sh"),
                str(artifact), "io.github.sceneview.demo", "4.79.0.1", "123",
            ], env={**os.environ, "PATH": f"{root}:{os.environ['PATH']}"}, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("[validate-artifact] OK", result.stdout)


if __name__ == "__main__":
    unittest.main()

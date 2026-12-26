"""Offline checks for the path filters and job conditions in ci.yml."""

import json
from pathlib import Path
import subprocess
import unittest


WORKFLOW = Path(__file__).resolve().parents[1] / "workflows/ci.yml"


class CIWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        # Parse both the workflow and the embedded paths-filter YAML, including anchors.
        cls.workflow = json.loads(subprocess.check_output([
            "ruby", "-ryaml", "-rjson", "-e", """
            workflow = YAML.load_file(ARGV[0])
            step = workflow["jobs"]["changes"]["steps"].find { |s| s["id"] == "filter" }
            filters = YAML.safe_load(step["with"]["filters"], aliases: true)
            step["with"]["filters"] = filters.transform_values(&:flatten)
            puts JSON.generate(workflow)
            """, WORKFLOW,
        ]))
        cls.jobs = cls.workflow["jobs"]
        cls.changes = cls.jobs["changes"]
        cls.options = next(s["with"] for s in cls.changes["steps"] if s.get("id") == "filter")
        cls.filters = cls.options["filters"]

    def test_changelog_inputs_reach_demo_tests_without_enabling_android(self):
        paths = {"CHANGELOG.md", "changelog.d/**"}
        self.assertEqual(set(self.filters["demo-changelog"]), paths)
        self.assertTrue(paths.isdisjoint(self.filters["android"]))
        self.assertEqual(self.changes["outputs"]["demo-changelog"],
                         "${{ steps.filter.outputs.demo-changelog }}")
        unit = self.jobs["unit-test"]
        self.assertIn("|| needs.changes.outputs.demo-changelog == 'true'", unit["if"])
        self.assertTrue(any(":samples:android-demo:testDebugUnitTest" in s.get("run", "")
                            for s in unit["steps"]))

    def test_main_release_push_can_run_unit_tests_regardless_of_paths(self):
        # Ruby's YAML 1.1 parser reads the unquoted key 'on' as true.
        events = self.workflow.get("on") or self.workflow["true"]
        self.assertEqual(events["push"], {"branches": ["main"]})
        condition = " ".join(self.jobs["unit-test"]["if"].split())
        self.assertIn("inputs.force-all || needs.changes.outputs.android == 'true'", condition)
        self.assertIn("|| (github.event_name == 'push' && github.ref == 'refs/heads/main' && "
                      "startsWith(github.event.head_commit.message, 'release: '))", condition)

    def test_docs_and_changelog_pushes_skip_cache_writer(self):
        self.assertEqual(self.options["predicate-quantifier"], "some-with-excludes")
        self.assertTrue({"**", "!*.md", "!docs/**", "!changelog.d/**"}.issubset(
            self.filters["push-build"]))
        self.assertEqual(self.changes["outputs"]["push-build"], "${{ steps.filter.outputs.push-build }}")
        self.assertIn("github.event_name == 'push' && needs.changes.outputs.push-build == 'true'",
                      self.jobs["build"]["if"])

    def test_demo_tools_and_their_callers_trigger_the_offline_tests(self):
        paths = {".claude/scripts/lib/maestro.sh", ".github/workflows/device-qa.yml",
                 "tools/measure-demo-cold-start.sh", "tools/test_demo_tools.py"}
        self.assertTrue(paths.issubset(self.filters["ci-retry-scripts"]))
        steps = self.jobs["ci-retry-scripts"]["steps"]
        checkout = steps[0]["with"]["sparse-checkout"].splitlines()
        for path in paths:
            self.assertTrue(any(path.startswith(directory + "/") for directory in checkout), path)
        self.assertTrue(any("python3 -m unittest tools.test_demo_tools" in s.get("run", "")
                            for s in steps))


if __name__ == "__main__":
    unittest.main(verbosity=2)

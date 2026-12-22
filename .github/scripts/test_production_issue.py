"""Run the production issue workflow against local events and a fake GitHub CLI."""

import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

GITHUB = Path(__file__).resolve().parents[1]


def load_yaml(path):
    return json.loads(subprocess.check_output([
        "ruby", "-ryaml", "-rjson", "-e", "puts JSON.generate(YAML.load_file(ARGV[0]))", path
    ]))


class ProductionIssueTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        workflow = load_yaml(GITHUB / "workflows/production-issue.yml")
        cls.script = workflow["jobs"]["triage"]["steps"][0]["run"]
        form = load_yaml(GITHUB / "ISSUE_TEMPLATE/bug_report.yml")
        cls.field = next(item for item in form["body"] if item.get("id") == "production")
        cls.heading = "### " + cls.field["attributes"]["label"]

    def run_issue(self, body, label_exists=True, comments=()):
        fake_gh = """
        gh() {
          echo "$*" >> calls
          case "$2" in
            */labels/production) [[ "$LABEL_EXISTS" == true ]] ;;
            */comments) if [[ "$3" == --paginate ]]; then echo "$COMMENTS"; fi ;;
          esac
        }
        """
        with tempfile.TemporaryDirectory() as directory:
            event = Path(directory) / "event.json"
            event.write_text(json.dumps({"issue": {"body": body, "number": 42}}))
            result = subprocess.run(
                ["bash", "-eo", "pipefail", "-c", fake_gh + self.script],
                cwd=directory, text=True, capture_output=True,
                env={"PATH": os.environ["PATH"], "GITHUB_EVENT_PATH": str(event),
                     "GITHUB_REPOSITORY": "sceneview/sceneview",
                     "LABEL_EXISTS": json.dumps(label_exists), "COMMENTS": json.dumps(comments)},
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            calls = Path(directory) / "calls"
            return calls.read_text() if calls.exists() else ""

    def test_only_explicit_yes_opts_in(self):
        self.assertEqual(self.field["attributes"]["options"], ["No", "Yes"])
        self.assertFalse(self.field["validations"]["required"])
        for body in (None, "", "### What happened?\n\nYes",
                     f"{self.heading}\n\n_No response_",
                     f"{self.heading}\n\nNo\n\n### Logs\n\nYes",
                     f"{self.heading}\n\nYes, sometimes",
                     f"{self.heading}\n\nNo\n\n{self.heading}\n\nYes"):
            with self.subTest(body=body):
                self.assertEqual(self.run_issue(body), "")

    def test_yes_creates_missing_label_and_comments_once(self):
        body = f"### Module\n\nOther\n\n{self.heading}\n\nYes\n\n### SceneView version\n\n4.x"
        calls = self.run_issue(body.replace("\n", "\r\n"), label_exists=False)
        self.assertIn("repos/sceneview/sceneview/labels -f name=production", calls)
        self.assertIn("issues/42/labels -f labels[]=production", calls)
        self.assertEqual(calls.count("issues/42/comments --silent -f body="), 1)
        self.assertIn("https://sceneview.dev/teams.html?utm_source=github&utm_medium=issue", calls)

    def test_rerun_recognizes_only_the_bot_comment(self):
        body = f"{self.heading}\n\nYes"
        comment = {"user": {"login": "reporter"}, "body": "<!-- sceneview-production-issue -->"}
        first = self.run_issue(body, comments=[comment])
        self.assertNotIn("name=production", first)
        self.assertIn("body=", first)
        bot = {"user": {"login": "github-actions[bot]"}, "body": first.split("body=")[1]}
        self.assertNotIn("body=", self.run_issue(body, comments=[comment, bot]))


if __name__ == "__main__":
    unittest.main()

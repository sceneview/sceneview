#!/usr/bin/env python3
"""Self-test for check_test_suites_reachable.py, on throwaway git repositories."""
import contextlib
import io
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import check_test_suites_reachable as gate

PR = {"pull_request": {"paths": ["app/**"]}}
NOT_RUN = "✗ app no workflow step runs its tests"
NOT_FIRED = "✗ app ci.yml runs its tests but never triggers on it"
CASES = [  # what the case proves, trigger, step, expected line
    ("a blocking run", PR, {"run": "npm test"}, "✓ app ci.yml"),
    ("no path filter", {"pull_request": None}, {"run": "npx vitest run"}, "✓ app ci.yml"),
    ("list trigger", ["push", "pull_request"], {"run": "npm test"}, "✓ app ci.yml"),
    ("scalar trigger", "pull_request", {"run": "npm test"}, "✓ app ci.yml"),
    ("suffixed npm script", PR, {"run": "npm run test:ci"}, "✓ app ci.yml"),
    ("wildcard filter that reaches a test file", {"pull_request": {"paths": ["app/src/**/*.ts"]}},
     {"run": "npm test"}, "✓ app ci.yml"),
    ("paths-ignore elsewhere", {"pull_request": {"paths-ignore": ["docs/**"]}}, {"run": "npm test"}, "✓ app ci.yml"),
    ("cannot report red", PR, {"run": "npm test || true"}, "⚠ app ci.yml — cannot fail the build"),
    ("continue-on-error", PR, {"run": "npm test", "continue-on-error": True}, "⚠ app ci.yml — cannot fail the build"),
    ("tag only", {"push": {"tags": ["v*"]}}, {"run": "npm test"}, "⚠ app ci.yml — does not run on pull requests"),
    ("filter elsewhere", {"pull_request": {"paths": ["docs/**"]}}, {"run": "npm test"}, NOT_FIRED),
    ("only the push filter names it", {"push": PR["pull_request"], "pull_request": {"paths": ["docs/**"]}},
     {"run": "npm test"}, NOT_FIRED),
    ("wildcard filter that reaches no test file", {"pull_request": {"paths": ["**/*.md", "*.ts"]}},
     {"run": "npm test"}, NOT_FIRED),
    ("paths-ignore on the package", {"pull_request": {"paths-ignore": ["app/**"]}}, {"run": "npm test"}, NOT_FIRED),
    ("commented out in a run block", PR, {"run": "echo lint\n# npm test"}, NOT_RUN),
    ("runner inside a file name", PR, {"run": "cat vitest.config.ts"}, NOT_RUN),
    ("script that starts with test", PR, {"run": "npm run testimonials"}, NOT_RUN),
    ("another directory", PR, {"run": "npm test", "working-directory": "."}, NOT_RUN),
]


class Gate(unittest.TestCase):
    def report(self, workflow, *files, untracked=()):
        with tempfile.TemporaryDirectory() as root:
            for name, text in [(".github/workflows/ci.yml", workflow), *((f, "{}") for f in files)]:
                Path(root, name).parent.mkdir(parents=True, exist_ok=True)
                Path(root, name).write_text(text)
            subprocess.run(["git", "init", "-q", root], check=True)
            subprocess.run(["git", "-C", root, "add", "-A"], check=True)
            for name in untracked:
                Path(root, name).write_text("{}")
            with contextlib.redirect_stdout(io.StringIO()) as out:
                code = gate.main(root)
        return code, [" ".join(line.split()) for line in out.getvalue().splitlines()]

    def test_verdicts(self):
        for title, on, step, expected in CASES:
            job = {"t": {"steps": [{"working-directory": "app", **step}]}}
            with self.subTest(title):
                code, lines = self.report(f"on: {json.dumps(on)}\njobs: {json.dumps(job)}\n",
                                          "app/package.json", "app/src/a.test.ts")
                self.assertIn(expected, lines)
                self.assertEqual(code, int(expected.startswith("✗")))

    def test_quoted_on_key(self):
        _, lines = self.report("'on': {pull_request: {paths: ['docs/**']}}\n"
                               "jobs: {t: {steps: [{working-directory: app, run: npm test}]}}\n",
                               "app/package.json", "app/a.test.ts")
        self.assertIn(NOT_FIRED, lines)

    def test_which_files_are_suites(self):
        code, lines = self.report("on: pull_request\njobs: {t: {steps: [{working-directory: app, "
                                  "run: npx vitest run --root packages/lib}]}}\n",
                                  "app/package.json", "app/dist/a.test.js", "legacy/package.json",
                                  "legacy/__tests__/a.js", "app/packages/lib/package.json",
                                  "app/packages/lib/a.test.ts", "loose.test.ts", untracked=["scratch.test.ts"])
        self.assertEqual((code, lines[2:5]), (1, ["✓ app/packages/lib ci.yml",
                                                  "✗ legacy no workflow step runs its tests",
                                                  "✗ loose.test.ts test file owned by no package.json"]))
        self.assertIn("2 suite(s): 1 blocking, 0 advisory, 2 unreachable", lines)


if __name__ == "__main__":
    unittest.main()

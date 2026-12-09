"""Tests for xcresult_failures.py (#5510)."""
import contextlib
import io
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import xcresult_failures  # noqa: E402


def case(name, result, *messages):
    return {"nodeType": "Test Case", "name": name, "result": result,
            "children": [{"nodeType": "Failure Message", "name": m} for m in messages]}


TREE = {"testNodes": [{"nodeType": "Test Plan", "name": "plan", "children": [
    {"nodeType": "Unit test bundle", "name": "SceneViewDemoTests", "children": [
        {"nodeType": "Test Suite", "name": "RerunTraceTests", "children": [
            case("testA()", "Failed", "RerunTraceTests.swift:12: XCTAssertEqual failed", "second"),
            case("testB()", "Passed"),
            case("testC()", "Skipped"),
            case("testD()", "Failed"),
        ]},
    ]},
]}]}


class XcresultFailuresTest(unittest.TestCase):
    def test_only_failed_cases_with_their_messages(self):
        self.assertEqual(
            xcresult_failures.failed_tests(TREE),
            [("testA()", ["RerunTraceTests.swift:12: XCTAssertEqual failed", "second"]),
             ("testD()", [])])

    def test_empty_tree_has_no_failure(self):
        self.assertEqual(xcresult_failures.failed_tests({}), [])

    def test_report_counts_and_names_each_failure(self):
        # Swallow the `::warning` lines: printed in CI they would become real
        # annotations on the run.
        with contextlib.redirect_stdout(io.StringIO()) as printed:
            lines = xcresult_failures.report(xcresult_failures.failed_tests(TREE), "iOS demo unit tests")
        self.assertIn("::warning title=iOS demo unit tests failed::testD(): no failure message",
                      printed.getvalue())
        self.assertEqual(lines[0], "Failing iOS demo unit tests: 2")
        self.assertIn("- `testD()`: no failure message", lines)

    def test_missing_bundle_never_fails_the_step(self):
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(xcresult_failures.main(["x", "/nonexistent.xcresult"]), 0)


if __name__ == "__main__":
    unittest.main()

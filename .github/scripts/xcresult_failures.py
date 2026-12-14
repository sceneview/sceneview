#!/usr/bin/env python3
"""Name the failing tests of an Xcode result bundle (#5510).

`xcodebuild test` output is long and CI logs are cut (`tail -300` in
render-tests.yml), so the failing test names can be missing from the log.
This reads them from the bundle itself with `xcresulttool get test-results
tests` and prints one GitHub warning annotation per failed test case, plus a
job-summary block. It never fails the step: the test command's own exit code
is the verdict.

Usage: xcresult_failures.py <path/to/Result.xcresult> [label]
"""
import json
import os
import subprocess
import sys


def failed_tests(tree):
    """(name, [failure messages]) for every failed Test Case in the tree."""
    failed = []

    def walk(node):
        if node.get("nodeType") == "Test Case" and node.get("result") == "Failed":
            messages = [child.get("name", "") for child in node.get("children", [])
                        if child.get("nodeType") == "Failure Message"]
            failed.append((node.get("name", "?"), messages))
        for child in node.get("children", []):
            walk(child)

    for root in tree.get("testNodes", []):
        walk(root)
    return failed


def report(failed, label):
    lines = [f"Failing {label}: {len(failed)}"]
    for name, messages in failed:
        detail = " | ".join(messages) or "no failure message"
        print(f"::warning title={label} failed::{name}: {detail}")
        lines.append(f"- `{name}`: {detail}")
    return lines


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 0
    bundle = argv[1]
    label = argv[2] if len(argv) > 2 else "tests"
    if not os.path.isdir(bundle):
        print(f"::warning::no result bundle at {bundle}")
        return 0
    try:
        raw = subprocess.run(
            ["xcrun", "xcresulttool", "get", "test-results", "tests", "--path", bundle],
            check=True, capture_output=True, text=True).stdout
        tree = json.loads(raw)
    except (subprocess.CalledProcessError, json.JSONDecodeError, OSError) as error:
        print(f"::warning::xcresulttool get test-results failed: {error}")
        return 0
    lines = report(failed_tests(tree), label)
    print("\n".join(lines))
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write("\n".join(lines) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))

#!/usr/bin/env python3
"""Every JS/TS package that carries tests must be run by a workflow.

The packages come from `git ls-files`, never from a list kept here, so a new one
cannot be forgotten. Each gets one verdict:
  OK        a step runs its tests on the pull requests that touch them, and can fail.
  ADVISORY  its tests run but cannot block a merge: `|| true`, `continue-on-error: true`
            on the step, or no pull_request trigger. Reported, not a failure.
  MISSING   no step runs them, or the workflow never fires on them. Fails.

Not seen: Kotlin and Swift suites (Gradle and Xcode run them), a runner started by a
wrapper script (name the runner in a `run:` line), a job-level `continue-on-error`.

Usage: check_test_suites_reachable.py [repo-root]
"""
import os
import re
import subprocess
import sys
from pathlib import Path, PurePosixPath

import yaml

EXT = r"\.(ts|tsx|js|jsx|mjs|cjs)$"
TEST_FILE = re.compile(rf"\.(test|spec){EXT}|(^|/)__tests__/.+{EXT}")
COPIES = re.compile(r"(^|/)(node_modules|dist|build|out)/")
# The runner as a command word: `npm run test:ci` is one, `cat vitest.config.ts` is not.
RUNNER = re.compile(r"(^|[^\w./-])(vitest|jest|npm\s+(run\s+)?test(:[\w:-]+)?|playwright\s+test)(\s|$)")
RANK = ["MISSING", "ADVISORY", "OK"]


def suites(files):
    """Test files grouped by the nearest package.json above them (None when there is none)."""
    packages = {str(PurePosixPath(f).parent) for f in files if PurePosixPath(f).name == "package.json"}
    found = {}
    for f in files:
        if TEST_FILE.search(f) and not COPIES.search(f):
            owner = next((str(p) for p in PurePosixPath(f).parents if str(p) in packages), None)
            found.setdefault(owner, []).append(f)
    return found


def matches(pattern, path):
    """GitHub path filter: `*` stays inside a directory, `**` does not, `**/` may be empty."""
    wild = {"**/": "(.*/)?", "**": ".*", "*": "[^/]*"}
    parts = re.split(r"(\*\*/|\*\*|\*)", pattern)
    return re.fullmatch("".join(wild.get(p) or re.escape(p) for p in parts), path)


def fires(workflow, tests):
    """(runs on pull requests, starts when one of these test files changes)."""
    on = workflow.get("on", workflow.get(True))  # YAML 1.1 reads a bare `on:` as True
    on = {on: None} if isinstance(on, str) else dict.fromkeys(on) if isinstance(on, list) else on or {}
    triggers = [on[t] or {} for t in ("pull_request", "pull_request_target") if t in on]
    for t in triggers:
        only, never = t.get("paths"), t.get("paths-ignore") or []
        if any((only is None or any(matches(p, f) for p in only))
               and not any(matches(p, f) for p in never) for f in tests):
            return True, True
    return bool(triggers), not triggers


def invocations(workflow):
    """(directories named, advisory) for every `run:` line that starts a test runner."""
    for job in (workflow.get("jobs") or {}).values():
        for step in job.get("steps") or []:
            cwd = step.get("working-directory") or ""
            for line in str(step.get("run") or "").splitlines():
                if RUNNER.search(line) and not line.lstrip().startswith("#"):
                    named = [""] + [t.strip("\"'") for t in line.split()]
                    yield ({os.path.normpath(os.path.join(cwd, t)) for t in named},
                           step.get("continue-on-error") is True or re.search(r"\|\|\s*true", line))


def verdict(suite, tests, workflows):
    found = [("MISSING", "no workflow step runs its tests")]
    for name, workflow in workflows.items():
        on_pr, triggered = fires(workflow, tests)
        for directories, advisory in invocations(workflow):
            if suite not in directories:
                continue
            why = ["cannot fail the build"] * bool(advisory) + ["does not run on pull requests"] * (not on_pr)
            if not triggered:
                found.append(("MISSING", f"{name} runs its tests but never triggers on it"))
            else:
                found.append(("ADVISORY", f"{name} — {'; '.join(why)}") if why else ("OK", name))
    return sorted(found, key=lambda v: RANK.index(v[0]))[-1]


def main(root):
    listed = subprocess.run(["git", "-C", root, "ls-files"], capture_output=True, text=True)
    if listed.returncode:
        print(f"check-test-suites-reachable: not a git repository ({root})", file=sys.stderr)
        return 2
    folder = Path(root, ".github/workflows")
    workflows = {p.name: yaml.safe_load(p.read_text(encoding="utf-8")) or {}
                 for p in [*sorted(folder.glob("*.yml")), *sorted(folder.glob("*.yaml"))]}
    found = suites(listed.stdout.splitlines())
    orphans = found.pop(None, [])
    rows = [(suite, *verdict(suite, tests, workflows)) for suite, tests in sorted(found.items())]
    rows += [(f, "MISSING", "test file owned by no package.json") for f in orphans]

    print("Test-suite reachability — JS/TS packages carrying *.test.* / *.spec.*\n")
    for name, state, detail in rows:
        print(f"  {dict(OK='✓', ADVISORY='⚠', MISSING='✗')[state]} {name:<42} {detail}")
    count = [sum(r[1] == state for r in rows) for state in RANK]
    print(f"\n  {len(found)} suite(s): {count[2]} blocking, {count[1]} advisory, {count[0]} unreachable")
    if count[0]:
        print("\ncheck-test-suites-reachable: FAILED — a suite above runs nowhere in CI.\n"
              "Add it to a workflow, or delete the tests.")
        return 1
    print("\ncheck-test-suites-reachable: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "."))

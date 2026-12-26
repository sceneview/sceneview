#!/usr/bin/env python3
"""Apply docs/docs/quickstart.md to a new Android project, as a reader would.

Usage: follow-quickstart.py <project> <sceneview|arsceneview>

Takes the dependency line and the MainActivity from the page itself: a step that stops
working for the reader fails the build here.
"""
import re
import sys
from pathlib import Path

project, module = Path(sys.argv[1]), sys.argv[2]
page = (Path(__file__).resolve().parents[2] / "docs/docs/quickstart.md").read_text(encoding="utf-8")
blocks = re.findall(r"^```kotlin\n(.*?)^```", page, re.MULTILINE | re.DOTALL)

line = re.compile(rf'^ *implementation\("io\.github\.sceneview:{module}:[^"]+"\)$', re.MULTILINE)
dependency = next(match[0] for block in blocks if (match := line.search(block)))
gradle = project / "app/build.gradle.kts"
source = gradle.read_text(encoding="utf-8")
assert source.count("\ndependencies {\n") == 1, "the template has no dependencies block"
gradle.write_text(source.replace("\ndependencies {\n", f"\ndependencies {{\n{dependency}\n"), encoding="utf-8")

[activity] = [block for block in blocks if "class MainActivity" in block]
[main] = (project / "app/src/main").rglob("MainActivity.kt")
package = main.read_text(encoding="utf-8").splitlines()[0]
assert package.startswith("package "), package
main.write_text(f"{package}\n\n{activity}", encoding="utf-8")
print(dependency.strip(), main, main.read_text(encoding="utf-8"), sep="\n")

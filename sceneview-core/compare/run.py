#!/usr/bin/env python3
"""Proves that the collision, physics, animation, scene graph and node transform code of
sceneview-core gives the same results as an older version, down to the last bit.

    sceneview-core/compare/run.py [OLD_REF] [--mutants]

Compares the checked-out sceneview-core with OLD_REF (default: main with the
4.83.1 fixes). Scenarios.kt is
compiled twice by the module's own test build, against the old and the new code, and played with the
same inputs on the JVM and in headless Chrome. It fails on the first answer that differs. NullsTest.kt
does the same for the nulls that Java code can pass.

--mutants compares the old code with copies of the new one that each hold one deliberate error of
mutants.txt, and fails if one goes unseen (JVM only).

To try the clean-up on another branch, merge it there, run this script from that checkout and give the
branch's commit before the merge as OLD_REF.

It writes its generated tests next to the module's own and removes them when it ends.
"""
import re
import shutil
import signal
import subprocess
import sys
from pathlib import Path

DEFAULT_REF = "5b9f4f8e29cb983bed083fae7e370e3a837b7176"  # main right after #6105, the 4.83.1 fixes
PACKAGES = ("collision", "physics", "animation", "rendering", "scene")
HERE = Path(__file__).resolve().parent
ROOT = Path(subprocess.check_output(["git", "rev-parse", "--show-toplevel"], text=True).strip())
SOURCES = "sceneview-core/src/commonMain/kotlin/io/github/sceneview"
COMMON = ROOT / "sceneview-core/src/commonTest/kotlin/comparison"
MIRROR = ".github/actions/setup-gradle/ci-maven-mirror.gradle"
KARMA = ROOT / "sceneview-core/karma.config.d/comparison.js"
JVM = ROOT / "sceneview-core/src/androidTest/kotlin/comparison"


def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args], text=True)


def old_sources(ref):
    names = git("ls-tree", "-r", "--name-only", ref, "--", *(f"{SOURCES}/{p}" for p in PACKAGES)).split()
    return {name[len(SOURCES) + 1:]: git("show", f"{ref}:{name}") for name in names}


def new_sources():
    base = ROOT / SOURCES
    return {str(f.relative_to(base)): f.read_text() for p in PACKAGES for f in (base / p).rglob("*.kt")}


def code_only(text):
    return re.sub(r"\s+", " ", re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S))


def check_scope(ref):
    """Whatever else differs in the published code must be comments: the scenarios do not play it."""
    changed = git("diff", "--name-only", ref, "--", "sceneview-core/src").split()
    for name in changed:
        if re.search(r"src/\w+Test/", name) or re.match(rf"{SOURCES}/({'|'.join(PACKAGES)})/", name):
            continue
        new = ROOT / name
        if not new.exists() or code_only(git("show", f"{ref}:{name}")) != code_only(new.read_text()):
            sys.exit(f"{name} differs in more than comments, and no scenario covers it")


def write(target, package, sources):
    """Writes [sources] and the scenarios that play them under their own package.

    What [sources] leaves out is played from the old code.
    """
    own = {name.split("/")[0] for name in sources}

    def renamed(text):
        return re.sub(rf"\bio\.github\.sceneview\.({'|'.join(PACKAGES)})\b",
                      lambda m: f"{package if m[1] in own else 'comparison.old'}.{m[1]}", text)
    for name, text in sources.items():
        file = target / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(renamed(text))
    scenarios = (HERE / "Scenarios.kt").read_text().replace("package comparison.new", f"package {package}")
    (target / "Scenarios.kt").write_text(renamed(scenarios))


def mutants(sources):
    for block in (HERE / "mutants.txt").read_text().strip().split("\n\n"):
        name, before, after = block.split("\n")
        before, after = before.removeprefix("- "), after.removeprefix("+ ")
        if sources[name].count(before) != 1:
            sys.exit(f"mutants.txt: \"{before}\" is {sources[name].count(before)} times in {name}, not once")
        # Only the scene graph is built on another of these packages, the collision one.
        package = name.split("/")[0]
        used = (package, "scene") if package == "collision" else (package,)
        mutant = {n: text for n, text in sources.items() if n.split("/")[0] in used}
        yield f"{name}: {after}", {**mutant, name: sources[name].replace(before, after)}


def main():
    args = [a for a in sys.argv[1:] if a != "--mutants"]
    with_mutants = "--mutants" in sys.argv
    ref = git("rev-parse", (args or [DEFAULT_REF])[0]).strip()
    check_scope(ref)
    signal.signal(signal.SIGTERM, lambda *_: sys.exit("stopped"))
    for folder in (COMMON, JVM):
        if folder.exists():
            sys.exit(f"{folder} exists already")
    try:
        write(COMMON / "old", "comparison.old", old_sources(ref))
        COMMON.joinpath("new").mkdir()
        COMMON.joinpath("new/Scenarios.kt").write_text((HERE / "Scenarios.kt").read_text())
        shutil.copy(HERE / "CompareTest.kt", COMMON)
        JVM.mkdir(parents=True)
        shutil.copy(HERE / "NullsTest.kt", JVM)
        # Mocha stops a test after two seconds unless told otherwise.
        KARMA.write_text("config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 300000 });\n")
        tasks = [":sceneview-core:androidTest", "--rerun", "--tests", "comparison.*",
                 ":sceneview-core:jsBrowserTest", "--rerun", "--tests", "comparison.CompareTest"]
        if with_mutants:
            entries = []
            for k, (label, sources) in enumerate(mutants(new_sources())):
                write(JVM / f"mutant{k}", f"comparison.mutant{k}", sources)
                entries.append(f"    {json_string(label)} to comparison.mutant{k}.scenarios")
            shutil.copy(HERE / "MutantTest.kt", JVM)
            (JVM / "Mutants.kt").write_text(
                "package comparison\n\ninternal val mutants = mapOf(\n" + ",\n".join(entries) + "\n)\n")
            tasks = [":sceneview-core:androidTest", "--rerun", "--tests", "comparison.MutantTest"]
        print(f"Comparing sceneview-core with {ref[:9]}: {git('log', '-1', '--format=%s', ref).strip()}", flush=True)
        run = subprocess.Popen([str(ROOT / "gradlew"), "-p", str(ROOT), "--console=plain", "-i", "-I", str(ROOT / MIRROR), *tasks],
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        explain = 0
        for line in run.stdout:
            explain = 6 if re.search(r"What went wrong| FAILED$", line) else explain - 1
            if explain > 0 or re.search(r"COMPARE |^e: |FAILED|BUILD |AssertionError", line):
                print(line.rstrip()[:400], flush=True)
        sys.exit(run.wait())
    finally:
        KARMA.unlink(missing_ok=True)
        for folder in (COMMON, JVM):
            shutil.rmtree(folder, ignore_errors=True)
        for folder in (JVM.parent, JVM.parent.parent):
            if folder.exists() and not any(folder.iterdir()):
                folder.rmdir()


def json_string(text):
    return '"' + text.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


if __name__ == "__main__":
    main()

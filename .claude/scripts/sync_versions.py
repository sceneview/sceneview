#!/usr/bin/env python3
"""Check every version string the repository carries; with --fix, rewrite the stale ones.

Each row of PINS says which version some files must show and where: a pattern whose one group is
the text to compare. --fix replaces that group and nothing else. So a pin cannot be checked
without being fixable, and a bump cannot change any other digit of a file.

Left out on purpose:
- mcp/package.json: the MCP server has its own release track.
- the Android dependency of the Flutter and React Native plugins: it names a published release.
- docs/docs/*.md: tools/check-docs-coherence.mjs refuses a handwritten version there. Only the two
  guides that GitHub readers copy from keep one.

Exit status: 0 aligned, 1 stale versions found (with --fix too: run again to verify), 2 could not run.
"""
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(path):
    return path.read_bytes().decode()  # bytes, so that line endings survive a rewrite


def lookup(name, pattern):
    path = ROOT / name
    found = re.search(pattern, read(path), re.M) if path.is_file() else None
    return found and found[1]


RELEASE = lookup("gradle.properties", r"^VERSION_NAME=(.+)")
KOTLIN = lookup("gradle/libs.versions.toml", r'^kotlin = "(.+)"')
# Last release of SceneViewSwift, Flutter and React Native (DEPRECATION.md). Never VERSION_NAME.
EOL = "4.68.0"

V = r"(\d+\.\d+\.\d+(?:-[\w.-]+)?(?:\+[\w.-]+)?)"
JSON_VERSION = r'^(?:\{|  )"version": "(.*?)"'
LOCK_PACKAGE = r'^    "": \{\n(?:      "name": .*\n)?      "version": "(.*?)"'
SWIFTPM = r"^(?!- \.package\().*?(?:sceneview/sceneview(?:-swift)?|SceneViewSwift SPM|sample\.spmDependency)"
SWIFTPM_VERSION = r"(?:\d+\.\d+\.\d+[\w.-]*|\$\{LATEST_SCENEVIEW_RELEASE\})"
SWIFTPM_RULE = rf'(?:from|exact):? (?:"{SWIFTPM_VERSION}"|{SWIFTPM_VERSION})'

PINS = [  # what it is, the text it must show, where the text is, in which files
    # The current Android and web release.
    ("module", RELEASE, r"^VERSION_NAME=(.*)", """
        sceneview/gradle.properties arsceneview/gradle.properties
        sceneview-core/gradle.properties sceneview-compose/gradle.properties"""),
    ("consumer floor", RELEASE, r"^sv=(.*)", "tools/consumer-floor/gradle.properties"),
    ("Maven coordinate", RELEASE, rf"io\.github\.sceneview:[\w.-]+:{V}", """
        README.md CLAUDE.md llms.txt docs/docs/llms-full.txt docs/prompts/cinematic-hero.md
        sceneview/Module.md arsceneview/Module.md gpt/system-prompt.md pro/gpt-store/gpt-instructions.md
        .cursorrules .windsurfrules .github/copilot-instructions.md context7.json
        agents/OPENAI-PLUGIN.md agents/AGENTS-snippet.md agents/cursor/sceneview.mdc
        agents/sceneview/SKILL.md agents/sceneview/references/cheatsheet.md
        agents/sceneview/references/migration.md
        website-static/index.html website-static/web.html website-static/geometry-demo.html"""),
    # A 2.x or 3.x coordinate in these guides is a "before" example.
    ("Maven coordinate", RELEASE, rf"io\.github\.sceneview:[\w.-]+:(?![23]\.){V}",
     "docs/docs/quickstart.md docs/docs/upgrading-from-2-3.md"),
    ("release label", RELEASE, rf"\*\*SceneView {V}\*\*",
     "docs/docs/quickstart.md docs/docs/upgrading-from-2-3.md"),
    ("npm or CDN pin", RELEASE, rf"sceneview-web@{V}", """
        README.md llms.txt sceneview-web/README.md samples/recipes/multi-model.md
        agents/sceneview/SKILL.md agents/sceneview-web/SKILL.md
        agents/sceneview-web/references/cheatsheet.md agents/sceneview-web/references/recipes.md
        website-static/index.html website-static/web.html"""),
    ("cache-buster", RELEASE, rf"sceneview\.js\?v={V}", "website-static/**/*.html"),
    ("version", RELEASE, JSON_VERSION, """
        sceneview-web/package.json sceneview-web/package-lock.json
        samples/web-demo/package.json samples/web-demo/package-lock.json
        website-static/js/package.json website-static/version.json
        .claude-plugin/plugin.json .codex-plugin/plugin.json .cursor-plugin/plugin.json
        plugins/antigravity/sceneview/.antigravity-plugin/plugin.json"""),
    ("locked package", RELEASE, LOCK_PACKAGE,
     "sceneview-web/package-lock.json samples/web-demo/package-lock.json"),
    ("release page", RELEASE, r'/releases/tag/v(.*?)"', "website-static/version.json"),
    ("softwareVersion", RELEASE, r'"softwareVersion": "(.*?)"', "website-static/web.html"),
    ("@version", RELEASE, r"^ \* @version (.*)", "website-static/js/sceneview.js"),
    ("SceneView.version", RELEASE, r"^    version: '(\d.*?)',", "website-static/js/sceneview.js"),
    ("SCENEVIEW_VERSION", RELEASE, r'SCENEVIEW_VERSION = "(.*?)"',
     "sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/SceneViewJS.kt"),
    ("SCENEVIEW_VERSION", RELEASE, r'assertEquals\("(.*?)", SCENEVIEW_VERSION\)',
     "sceneview-web/src/jsTest/kotlin/io/github/sceneview/web/SceneViewVersionTest.kt"),
    ("LATEST_SCENEVIEW_RELEASE", RELEASE, r'LATEST_SCENEVIEW_RELEASE = "(.*?)"',
     "mcp/src/generated/version.ts"),
    ("versionName", RELEASE, r"property\('versionName'\) : \"(.*?)\"", "samples/android-demo/build.gradle"),
    ("BUILD_VERSION", RELEASE, r"var BUILD_VERSION = '(.*?)'", "samples/web-demo/site/index.html"),
    ("title", RELEASE, r'class="logo-version">v(.*?)<', "samples/web-demo/site/index.html"),
    ("Maven label", RELEASE, rf"Maven artifacts \(version {V}\)", "llms.txt"),
    ("npm label", RELEASE, rf"Package: `sceneview-web` v{V}", "llms.txt"),
    ("npm label", RELEASE, rf"`sceneview-web` \(currently `{V}`\)", "agents/sceneview-web/SKILL.md"),
    ("SceneView label", RELEASE, rf"^- \*\*SceneView:\*\* {V}", "docs/docs/llms-full.txt"),
    ("current version", RELEASE, rf"^- Current version: \*\*{V}\*\*", "gpt/system-prompt.md"),
    ("current version", RELEASE, rf"^## Current: v{V} ", "ROADMAP.md"),
    ("GitHub release", RELEASE, rf"GitHub Release \| \*\*v{V} stable\*\*", "ROADMAP.md"),

    # The Kotlin toolchain.
    ("Kotlin", KOTLIN, rf"\*\*Kotlin:\*\* {V}", "llms.txt docs/docs/llms-full.txt"),

    # The retired packages.
    ("version", EOL, JSON_VERSION, """
        react-native/react-native-sceneview/package.json
        react-native/react-native-sceneview/package-lock.json
        samples/react-native-demo/package.json"""),
    ("locked package", EOL, LOCK_PACKAGE, "react-native/react-native-sceneview/package-lock.json"),
    ("VERSION", EOL, r"^const VERSION = '(.*?)'", "samples/react-native-demo/src/App.tsx"),
    ("version", EOL, r"^version: (.*)", "flutter/sceneview_flutter/pubspec.yaml"),
    ("version", EOL, r"^version '(.*?)'", "flutter/sceneview_flutter/android/build.gradle"),
    ("s.version", EOL, r"^\s*s\.version\s*=\s*'(.*?)'",
     "SceneViewSwift.podspec flutter/sceneview_flutter/ios/flutter_sceneview.podspec"),
    ("SceneViewSwift floor", EOL.rpartition(".")[0],
     r"""s\.dependency ['"]SceneViewSwift['"], ['"]~> (.*?)['"]""", """
        flutter/sceneview_flutter/ios/flutter_sceneview.podspec
        react-native/react-native-sceneview/react-native-sceneview.podspec"""),
    ("React Native pin", EOL, rf"@sceneview-sdk/react-native@{V}", "agents/sceneview/SKILL.md"),
    ("SwiftPM tag", EOL, rf"\btag (?:\(currently )?`{V}`",
     "agents/sceneview/SKILL.md agents/sceneview-ios/SKILL.md"),
    # A range would resolve to a later Android tag of this same repository.
    ("SwiftPM pin", f'exact: "{EOL}"', rf"{SWIFTPM}.*?({SWIFTPM_RULE})", """
        README.md CLAUDE.md llms.txt Package.swift SceneViewSwift/README.md gpt/system-prompt.md
        .cursorrules .windsurfrules .github/copilot-instructions.md pro/gpt-store/gpt-instructions.md
        mcp/src/guides.ts mcp/src/platform-setup.ts mcp/src/samples.ts mcp/src/tools/handler.ts
        agents/sceneview-ios/SKILL.md agents/sceneview-ios/references/migration.md"""),
    ("Xcode version rule", f"Exact Version {EOL}",
     rf"Set version rule to.*?({SWIFTPM_RULE}|Exact Version \d+\.\d+\.\d+[\w.-]*)",
     "mcp/src/platform-setup.ts mcp/src/tools/handler.ts"),
]

# Committed files built from the ones above.
GENERATORS = [
    ["node", "mcp/scripts/generate-version.js"],
    ["bash", "tools/sync-antigravity-plugin.sh"],
    ["node", "tools/generate-gpt-knowledge.js"],
]


def put(pattern, wanted, text):
    """The text, with the group of every match of the pattern replaced."""
    def replaced(match):
        start, end = (position - match.start() for position in match.span(1))
        return match[0][:start] + wanted + match[0][end:]
    return re.sub(pattern, replaced, text, flags=re.M)


def scan(fix):
    """Return (location, text found, status) rows; with fix, also rewrite what is stale."""
    rows = []
    for kind, wanted, pattern, names in PINS:
        found = False
        for name in names.split():
            paths = sorted(ROOT.glob(name))
            if not paths:
                rows.append((f"{name} ({kind})", "NO SUCH FILE", "SKIP"))
            for path in paths:
                text = read(path)
                for value in sorted({match[1] for match in re.finditer(pattern, text, re.M)}):
                    found = True
                    rows.append((f"{path.relative_to(ROOT)} ({kind})", value,
                                 "OK" if value == wanted else "MISMATCH"))
                fixed = put(pattern, wanted, text)
                if fix and fixed != text:
                    path.write_bytes(fixed.encode())
        if not found:
            rows.append((f"{kind}: {pattern}", "NOT FOUND", "SKIP"))
    return rows


def main(arguments):
    if arguments not in ([], ["--fix"]):
        print(__doc__, file=sys.stderr)
        return 2
    fix = bool(arguments)
    if not RELEASE:
        print("FATAL: cannot read VERSION_NAME from gradle.properties", file=sys.stderr)
        return 2
    print(f"Release version (gradle.properties): {RELEASE}\n")

    errors = 0
    # The README summary follows gradle/libs.versions.toml, not VERSION_NAME.
    readme = ROOT / "tools/sync-readme-dependencies.py"
    if readme.exists() and subprocess.run([sys.executable, readme, *arguments]).returncode:
        errors += 1

    rows = scan(fix)
    for row in rows:
        print("  {:<70} {:<16} {}".format(*row))
    errors += sum(status == "MISMATCH" for *_, status in rows)
    skipped = sum(status == "SKIP" for *_, status in rows)

    if fix:
        version_json = ROOT / "website-static/version.json"
        if any(location.startswith("website-static/version.json") and status == "MISMATCH"
               for location, _, status in rows):
            now = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
            version_json.write_bytes(put(r'"build": "(.*?)"', now, read(version_json)).encode())
        for command in GENERATORS:
            if (ROOT / command[1]).exists() and (not shutil.which(command[0]) or subprocess.run(
                    command, cwd=ROOT, stdout=subprocess.DEVNULL).returncode):
                print(f"WARNING: {' '.join(command)} failed, run it by hand", file=sys.stderr)

    # release-fast.yml reads the "Errors (MISMATCH)" line.
    print(f"\n  Checks: {len(rows)}\n  Errors (MISMATCH): {errors}\n  Warnings: {skipped}\n")
    if errors:
        print("Stale versions rewritten: run again without --fix to verify." if fix
              else "Run again with --fix to rewrite them.")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

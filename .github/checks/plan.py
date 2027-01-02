#!/usr/bin/env python3
"""Which checks does a change need?

Every check is one row of CHECKS and one script, .github/checks/<name>.sh, that also runs on
a developer's machine. A row runs when a changed file matches one of its patterns (`*` crosses
folders). `night` rows are too slow for a pull request and run in nightly-ci.yml. `shards` splits a
row over that many jobs, each with its SHARD. `minutes` stops a check that hangs; it is no target.

  plan.py --files <file>       one changed path per line; `-` reads stdin
  plan.py --names "api web"    these rows; `all` for every row, `pr` for the pull request rows, `-api` leaves one out

Prints the matrix of ci.yml's `check` job.
"""
import argparse
import json
import sys
from fnmatch import fnmatchcase
from pathlib import Path

HERE = Path(__file__).resolve().parent

# A change here can break anything, so it runs every pull request row.
CI = [".github/workflows/ci.yml", ".github/actions/*", ".github/checks/plan.py",
      ".github/checks/lib.sh", ".github/scripts/retry-on-429.sh"]
GRADLE = ["gradle/*", "gradlew*", "build.gradle", "settings.gradle", "gradle.properties", "buildSrc/*"]
LIBRARIES = ["sceneview/*", "arsceneview/*", "sceneview-core/*"]
DEMO = ["samples/android-demo/*", "samples/common/*", "assets/*", "tools/fetch-assets.sh"]
DOCS = ["llms*.txt", "README.md", "samples/README.md", "docs/docs/*", "agents/*"]

CHECKS = [
    # Fast, needs no build: runs for every change, so a verdict always rests on something.
    dict(name="repo", paths=["*"], node=22, minutes=10),

    dict(name="libraries", gradle=True, assets="android tv", robolectric=True,
         paths=GRADLE + LIBRARIES + ["samples/common/*", "samples/android-tv-demo/*"]),
    dict(name="api", gradle=True, paths=GRADLE + LIBRARIES + ["sceneview-compose/*", "sceneview-web/*",
                                                             "arsceneview-depth-ml/*"]),
    dict(name="build", gradle=True, assets="android tv",
         paths=GRADLE + LIBRARIES + DEMO + ["sceneview-compose/*", "arsceneview-depth-ml/*",
                                           "samples/android-tv-demo/*", "samples/android-starter/*"]),
    dict(name="demo", shards=2, gradle=True, assets="android", robolectric=True, paths=GRADLE + LIBRARIES + DEMO),
    dict(name="snippets", gradle=True, node=22,
         paths=GRADLE + LIBRARIES + DOCS + ["sceneview-compose/src/*", "arsceneview-depth-ml/src/*",
                                           "mcp/src/*", "mcp/scripts/*", "mcp/packages/*", "samples/recipes/*",
                                           "website-static/*.html", "tools/snippets-check/*", "tools/extract-doc-snippets.js",
                                           "tools/check-doc-signatures.mjs", "tools/api-surface/*"]),
    dict(name="web", gradle=True, node=22,
         paths=GRADLE + ["sceneview-core/*", "sceneview-web/*", "website-static/js/*", "tools/test-web-*",
                         "samples/web-demo/tests/*-bundle.spec.ts", "samples/web-demo/site/kotlin-bundle/*"]),
    dict(name="compose", gradle=True, robolectric=True,
         paths=GRADLE + ["sceneview-core/*", "sceneview-compose/*", "samples/desktop-demo/*",
                         "sceneview/src/main/*/GltfRequiredExtensions.kt", "sceneview/src/main/*/GltfLimits.kt",
                         "sceneview/src/main/*/ModelLoader.kt", "sceneview/src/main/*/utils/File.kt"]),
    # A new project outside this repository must build with what we publish.
    dict(name="consumer", gradle=True, node=22,
         paths=GRADLE + ["*/build.gradle*", "*/consumer-rules.pro", ".github/release/*.gradle", ".github/release/maven-bundle.sh", "tools/consumer-floor/*", "samples/android-starter/*",
                         "mcp/src/android-*.ts", "mcp/scripts/*android-starter.js"]),
    # The quickstart page, followed in Google's new-project template with the published version.
    dict(name="quickstart", gradle=True, paths=["docs/docs/quickstart.md", "tools/consumer-floor/follow-quickstart.py"]),
    dict(name="mcp", node=22, history=True,
         paths=DOCS + ["mcp/*", "*/api/*.api", "api-surface/*", "tools/api-surface/*", "samples/recipes/*",
                       "samples/android-starter/*", "sceneview-web/README.md", "sceneview-web/*.d.ts",
                       "sceneview-web/npm/viewer/*.d.mts", "website-static/js/sceneview.js",
                       "assets/catalog.json", "assets/manifest.json", "biome.json", "gemini-extension.json",
                       "tools/consumer-floor/gradle.properties"]),
    dict(name="site", gradle=True, assets="web", node=24, python="3.13", history=True,
         paths=["website-static/*", "docs/*", "samples/web-demo/site/*", "tools/*site*",
                "tools/test-home-journey.cjs", "tools/test-model-*.cjs", "tools/test-hero-fit.cjs",
                "tools/*docs*", "tools/*dokka*", "llms.txt", "CHANGELOG.md", "CONTRIBUTING.md",
                "DEPRECATION.md", ".github/scripts/build-site.sh", ".github/workflows/docs.yml",
                ".github/workflows/requirements/docs*.txt"]),
    dict(name="workers", node=22, paths=["telemetry-worker/*", "tools/ask-ar-proxy/*", "tools/sketchfab-proxy/*"]),

    dict(name="lint", night=True, gradle=True, assets="android"),
    dict(name="demo-release", night=True, gradle=True, assets="android", robolectric=True),
    dict(name="browser", night=True, assets="web-demo", node=22),
]


def select(files):
    whole = any(fnmatchcase(f, p) for f in files for p in CI)
    return [c for c in CHECKS if not c.get("night") and (
        whole or any(fnmatchcase(f, p) for f in files for p in [*c["paths"], f".github/checks/{c['name']}.sh"]))]


def named(names):
    known = [c["name"] for c in CHECKS]
    without = {n[1:] for n in names if n.startswith("-")}
    if unknown := {n.removeprefix("-") for n in names} - {*known, "all", "pr"}:
        sys.exit(f"unknown check: {', '.join(sorted(unknown))}. Known: {', '.join(known)}")
    return [c for c in CHECKS if c["name"] not in without and (
        "all" in names or c["name"] in names or "pr" in names and not c.get("night"))]


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--files")
    args.add_argument("--names")
    args = args.parse_args()
    if args.names:
        rows = named(args.names.replace(",", " ").split())
    else:
        text = sys.stdin.read() if args.files == "-" else Path(args.files).read_text()
        rows = select([line for line in text.splitlines() if line])
    if not rows:
        sys.exit("no check selected: nothing would prove this change")
    for row in rows:
        assert (HERE / f"{row['name']}.sh").exists(), f"{row['name']}.sh is missing"
    jobs = []
    for row in rows:
        job = {k: v for k, v in row.items() if k not in ("paths", "night", "shards")}
        parts = row.get("shards", 1)
        jobs += [job] if parts == 1 else [{**job, "shard": f"{i + 1}/{parts}"} for i in range(parts)]
    print(json.dumps(jobs))


if __name__ == "__main__":
    main()

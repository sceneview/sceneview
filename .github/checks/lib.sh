# shellcheck shell=bash
# Shared by the checks: source it, then call the functions. Starts at the repository root.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."

# Gradle, run again only when a Maven repository answered 429 (see the script).
gradle() {
  bash .github/scripts/retry-on-429.sh ./gradlew --max-workers="${GRADLE_WORKERS:-3}" \
    -Pkotlin.daemon.jvmargs=-Xmx4g --stacktrace "$@"
}

# ran_tests <folder>...: each folder must hold JUnit XML reports with at least one test that ran.
# A test task that ran nothing is green for Gradle; here it is a failure.
ran_tests() {
  python3 - "$@" <<'PY'
import os, sys, xml.etree.ElementTree as ET
from pathlib import Path
bad, lines = False, []
for folder in sys.argv[1:]:
    ran = skipped = 0
    for report in Path(folder).rglob("*.xml"):
        root = ET.parse(report).getroot()
        for suite in [root] if root.tag == "testsuite" else root.iter("testsuite"):
            skip = int(suite.get("skipped") or 0)
            ran, skipped = ran + int(suite.get("tests") or 0) - skip, skipped + skip
    lines.append(f"{folder}: {ran} tests ran, {skipped} skipped")
    if ran == 0:
        bad = True
        lines[-1] = f"::error::{folder}: no test ran"
print("\n".join(lines))
if path := os.environ.get("GITHUB_STEP_SUMMARY"):
    with open(path, "a") as out:
        out.write("\n".join(f"- {line}" for line in lines) + "\n")
sys.exit(bad)
PY
}

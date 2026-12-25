#!/usr/bin/env bash
# Android/iOS demo catalogue parity report. ADVISORY by decision (#3650): it always exits 0,
# with one `::warning` per finding and a job-summary table. A gap is the normal state of a
# port, so a blocking check would turn every Android-first demo red. A stale warning is fixed
# in parity-manifest.yml, not by muting this job.
#
# Compares the `id = "..."` of every Android `*Fragment.kt`, the iOS ids (GeneratedScenes.swift,
# regenerated here, plus the aliases of DemoDeepLinkRegistry.swift) and parity-manifest.yml,
# including its section banners and header tally: they are comments, so nothing else reads them.
#
# Usage: bash .claude/scripts/check-demo-id-parity.sh
#        PARITY_SKIP_IOS_COLLATE=1 keeps the GeneratedScenes.swift already there
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 0

skip() {
    echo "::warning file=parity-manifest.yml,title=Demo parity (setup)::$1"
    [ -z "${GITHUB_STEP_SUMMARY:-}" ] || printf '## Demo catalogue parity (advisory)\n\nNot run: %s\n' "$1" >> "$GITHUB_STEP_SUMMARY"
    exit 0
}
bash samples/android-demo/scripts/collate-demos.sh --kt-only > /dev/null || skip "collate-demos.sh --kt-only failed."
[ "${PARITY_SKIP_IOS_COLLATE:-0}" = 1 ] || bash samples/ios-demo/scripts/collate-ios-demos.sh > /dev/null \
    || skip "collate-ios-demos.sh failed."
python3 -c 'import yaml' 2> /dev/null || skip "PyYAML is not installed (\`pip install pyyaml\`)."

python3 - <<'PYEOF' || skip "the report itself failed, see the job log."
import os
import re
from collections import Counter
from pathlib import Path

import yaml

ID = r'"([a-z0-9-]+)"'
STATUSES = ["android-only", "stub", "working"]
fragments = Path("samples/android-demo/src/main/java/io/github/sceneview/demo/fragments")
ios = Path("samples/ios-demo/SceneViewDemo")
ledger = Path("parity-manifest.yml").read_text(encoding="utf-8")
generated_swift = (ios / "Views/Demos/GeneratedScenes.swift").read_text(encoding="utf-8")
registry_swift = (ios / "DemoDeepLinkRegistry.swift").read_text(encoding="utf-8")


def swift_literal(text, declaration):
    """The body of `declaration = [ … ]`, on one line or many."""
    return re.search(re.escape(declaration) + r" = \[(.*?)(?:\n    )?\]\n", text, re.S)[1]


android = {re.search(rf"id\s*=\s*{ID}", f.read_text(encoding="utf-8"))[1]
           for f in fragments.glob("*Fragment.kt") if f.name != "DemoFragment.kt"}
generated = set(re.findall(ID, swift_literal(generated_swift, "static let allowedIds: Set<String>")))
aliases = dict(re.findall(rf"{ID}: {ID}", swift_literal(registry_swift, "static let legacyAliases: [String: String]")))
residual = set(re.findall(ID, swift_literal(registry_swift, "static let residualIds: Set<String>")))
screens = generated_swift.split("static func destination(for id: String) -> AnyView? {")[1].split("default: return nil")[0]
real = set(re.findall(rf"case {ID}", screens))
real |= {alias for alias, target in aliases.items() if target in real}
allowed = generated | set(aliases) | residual

data = yaml.safe_load(ledger)
rows = data["demos"]
status = {row.get("id"): row.get("iosStatus") for row in rows}
count = Counter(status.values())
found = []

# ── the rows themselves ─────────────────────────────────────────────────────
found += [f"manifest has a duplicate row for id '{i}'" for i, n in Counter(r.get("id") for r in rows).items() if n > 1]
for row in rows:
    if row.get("iosStatus") not in STATUSES:
        found.append(f"manifest row '{row.get('id')}' has invalid iosStatus '{row.get('iosStatus')}' (must be one of {STATUSES})")
    if row.get("iosStatus") != "working" and not str(row.get("reason", "")).strip():
        found.append(f"manifest row '{row.get('id')}' has iosStatus '{row.get('iosStatus')}' but no 'reason'")

# ── the rows against both apps ──────────────────────────────────────────────
for i in sorted(android - set(status)):
    found.append(f"Android demo '{i}' is in iOS's allowedIds but has no parity-manifest.yml row." if i in allowed else
                 f"Android demo '{i}' has NEITHER an iOS registry entry NOR a parity-manifest.yml row (#2769): add the "
                 "iOS scene, or declare it 'stub'/'android-only'.")
for i in sorted(android & set(status)):
    if status[i] == "working" and not (i in allowed and i in real):
        found.append(f"manifest declares '{i}' as iosStatus: working, but iOS does not resolve it to a real destination.")
    if status[i] == "stub" and i not in allowed:
        found.append(f"manifest declares '{i}' as iosStatus: stub, but the id is not in iOS's allowedIds at all.")
    if status[i] == "stub" and i in real:
        found.append(f"manifest declares '{i}' as iosStatus: stub, but iOS now resolves it to a REAL destination: promote it.")
    if status[i] == "android-only" and i in allowed:
        found.append(f"manifest declares '{i}' as iosStatus: android-only, but the id IS in iOS's allowedIds.")
for i in sorted(set(status) - android, key=str):
    found.append(f"parity-manifest.yml row '{i}' is not a current Android canonical id: remove or fix the row.")
for row in data.get("iosOnly", []):
    if row.get("iosId") in android | set(status):
        found.append(f"iOS-only scene '{row.get('iosId')}' also appears in the Android catalogue or ledger.")
    if row.get("iosId") not in real:
        found.append(f"iOS-only scene '{row.get('iosId')}' has no live iOS scene.")

# ── the counts and sections written in its comments ─────────────────────────
header, _, body = ledger.partition("\ndemos:\n")
banners = re.split(r"^\s*#\s*─+\s*([a-z][a-z-]*)\s*\((\d+)\).*$", body, flags=re.M)
sections = [(banners[k], int(banners[k + 1]), re.findall(r"^\s*-\s+id:\s*(\S+)", banners[k + 2], re.M))
            for k in range(1, len(banners), 3)]
if sections:
    found += [f"row '{i}' sits above every section banner." for i in re.findall(r"^\s*-\s+id:\s*(\S+)", banners[0], re.M)]
for name, n in Counter(s[0] for s in sections).items():
    if n > 1 or name not in STATUSES:
        found.append(f"section banner '{name}' is a duplicate or not a valid iosStatus.")
for name in STATUSES:
    if count[name] and name not in [s[0] for s in sections]:
        found.append(f"{count[name]} row(s) with iosStatus: {name} but no '# ─── {name} (N) ───' section banner.")
for name, claimed, ids in (s for s in sections if s[0] in STATUSES):
    if claimed != count[name]:
        found.append(f"the '{name}' section banner declares ({claimed}) but {count[name]} row(s) have that iosStatus.")
    found += [f"row '{i}' has iosStatus: {status[i]} but is filed under the '{name}' section."
              for i in ids if status.get(i) in STATUSES and status[i] != name]
for total, *claimed in re.findall(r"Of the (\d+) Android ids?:\s*(\d+) working,\s*(\d+) stub,\s*(\d+) android-only", header):
    if [int(total), *map(int, claimed)] != [len(rows), count["working"], count["stub"], count["android-only"]]:
        found.append(f"the header says {total} ids: {' / '.join(claimed)}; the file has {len(rows)}: "
                     f"{count['working']} / {count['stub']} / {count['android-only']}.")

# ── report ──────────────────────────────────────────────────────────────────
print(f"Android canonical ids: {len(android)}")
print(f"iOS allowedIds:        {len(allowed)}  (generated={len(generated)} aliases={len(aliases)} residual={len(residual)})")
print(f"parity-manifest.yml:   {len(rows)} rows\n")
for f in found:
    print(f"::warning file=parity-manifest.yml,title=Demo parity (drift)::{f}")
print(f"{len(found)} discrepancies (advisory, never fails the build).")
if os.environ.get("GITHUB_STEP_SUMMARY"):
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
        out.write(f"## Demo catalogue parity (advisory — never fails the build)\n\n"
                  f"Android {len(android)} ids · iOS {len(allowed)} · ledger {len(rows)} rows · {len(found)} discrepancies\n\n"
                  + "".join(f"- {f}\n" for f in found))
PYEOF

"""Publish each docs page's Markdown source next to its HTML, for AI agents.

`/docs/nodes/` is also served as `/docs/nodes.md`, and every page's <head> points at it with
`<link rel="describedby" type="text/markdown">`. An agent can then fetch the one section it
needs instead of the whole `llms.txt`. The Markdown is the page's source as written (front
matter removed): the docs use no include syntax, so nothing is left unresolved.
"""

from pathlib import Path
import itertools
import re


def on_page_read_source(page, config, **kwargs):
    properties = (Path(__file__).resolve().parents[2] / "gradle.properties").read_text(encoding="utf-8")
    version = re.search(r"^VERSION_NAME\s*=\s*(\S+)", properties, re.MULTILINE)
    if not version:
        raise ValueError("VERSION_NAME missing from gradle.properties")
    content = page.file.content_string.replace("{{ sceneview_version }}", version.group(1))
    # The sceneview-web browser bundle needs the Filament.js runtime it was built against.
    toml = (Path(__file__).resolve().parents[2] / "gradle" / "libs.versions.toml").read_text(encoding="utf-8")
    filament_web = re.search(r'^filamentWeb\s*=\s*"([^"]+)"', toml, re.MULTILINE)
    if not filament_web:
        raise ValueError("filamentWeb missing from gradle/libs.versions.toml")
    content = content.replace("{{ filament_web_version }}", filament_web.group(1))
    if page.file.src_uri == "contributing.md":
        content = re.sub(r"\]\(([^ )]+)\)", lambda m: m[0] if re.match(r"(?:[a-z][\w+.-]*:|/|#)", m[1]) else f"](https://github.com/sceneview/sceneview/blob/main/{m[1]})", content)
    return content


def on_page_markdown(markdown, page, config, **kwargs):
    # A redirect stub (`redirect:` front matter) is noindex and only forwards the reader:
    # keep it out of the search index too, or a search lands on "This guide has moved".
    if page.meta.get("redirect"):
        page.meta["search"] = {"exclude": True}
    return markdown


def on_page_context(context, page, config, **kwargs):
    # contributing.md is copied from the root CONTRIBUTING.md at deploy time (docs.yml), so the
    # theme's "Edit this page" link would open docs/docs/contributing.md, which is not in the repo.
    if page.file.src_uri == "contributing.md":
        page.edit_url = "https://github.com/sceneview/sceneview/edit/main/CONTRIBUTING.md"
    return context


def _markdown_path(url: str) -> str:
    # "" -> "index.md", "nodes/" -> "nodes.md", "codelabs/codelab-ar-compose/" -> "codelabs/codelab-ar-compose.md"
    return (url.rstrip("/") or "index") + ".md"


def on_post_page(output, page, config, **kwargs):
    if page.markdown is None or page.file.src_uri.endswith(".txt"):
        return output
    relative = _markdown_path(page.url)
    target = Path(config["site_dir"]) / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    title = page.title or ""
    body = page.markdown
    if title and not body.lstrip().startswith("# "):
        body = f"# {title}\n\n{body}"
    target.write_text(body, encoding="utf-8")
    link = f'<link rel="describedby" type="text/markdown" href="{config["site_url"].rstrip("/")}/{relative}">'
    # tools/prepare-site.py resolves the star count into website-static/ before this build.
    home_file = Path(__file__).resolve().parents[2] / "website-static/index.html"
    home = home_file.read_text(encoding="utf-8") if home_file.exists() else ""
    stars = re.search(r'<span data-github-stars>([0-9.]+k?)</span>', home)
    if stars:
        output = output.replace('<span data-github-stars></span>', '<span data-github-stars>' + stars[1] + '</span>')
    return output.replace("</head>", f"  {link}\n</head>", 1)


# CHANGELOG.md is too large for GitHub to render, so readers go to the per-release notes.
FULL_NOTES = "https://github.com/sceneview/sceneview/releases"
SOURCE_NOTES = "https://github.com/sceneview/sceneview/blob/main/CHANGELOG.md"
# Entries about the project's own machinery, not the SDK or its apps.
MAINTAINER_LABEL = re.compile(r"^(?:CI|Repository|Tooling|Test(?:s|ed)?|Build|Internal|Release(?: process| workflow)?|QA|Agents?|Docs tooling|Website tooling|Developer tooling|Maintainers?|Infrastructure|Follow-ups?|What's still in flight|Closed without code|Verified fixed|Sample-app review)\b", re.I)
MAINTAINER_DETAIL = re.compile(r"`[^`]*(?:/|\.(?:sh|py|ts|yml|yaml|mjs|cjs|kts))[^`]*`|\b[\w.-]+\.(?:sh|py|yml|yaml|mjs|cjs)\b|\b(?:samples|mcp|tools|gpt|scripts|\.github|\.codex-plugin|\.claude)/|memory-backup-|\bgit (?:checkout|revert|reset)\b|\(\s*P[123]\s*\)|\bCI\b|\bworkflows?\b|GitHub-hosted runners?|\bRobolectric\b|Maven Central rate|\bfunding(?:\.json| manifest)\b|\bchangelog fragments?\b|\bfragment changelog\b|\btowncrier\b|\brelease tags?\b|\btagged as a patch\b|\bstore listings?\b|\b(?:App|Play) Store (?:listing|production|release|deploy|submission)|\bdeploy(?:s|ed|ment)?\b|\bAAB\b|\bscreenshot diff\b|\.filamat\b|\bmatc\b|^Verified on\b|\baudit\b")
# The maintainers' agent set-up, release secrets and repository chores.
INTERNAL_DETAIL = re.compile(r"\b(?:CLAUDE|AGENTS)\.md\b|\bCodex (?:CLI|delegat\w*|prompt)|\bworktrees?\b|\bPostToolUse\b|\bpre-push gate\b|\bClaim Gate\b|\bmulti-agent\b|\bship-blocker\b|\brebase[- ]rescue\b|\bvisual revert\b|\brejected visuals\b|\bplaceholder items\b|\bMarketplace clone\b|\bGitHub Secrets\b|\bDistribution certificate\b|\bprovisioning profile\b|\$\{\{|\bdevice-QA\b|\bworking method\b|\bDependabot\b|\bscan replay bench(?:mark)?\b|\bversion bumper\b|\bGA4\b|\bsubmission packet\b", re.I)
# Prices, plans and payments are not release highlights: the paid MCP gateway of 4.0 is gone,
# and support goes through Open Collective and GitHub Sponsors.
COMMERCIAL = re.compile(r"\bStripe\b|\bcheckout\b|\bbilling\b|\bpricing\b|\bpaid[- ]tiers?\b|\bPro tier\b|\bFREE_TOOLS\b|\bmcp-gateway\b|\bMCP Gateway\b|\bpurchases?\b|\bpayments?\b|\btips? fund\b|[$€£]\s?\d|\d\s?[€£]", re.I)
# Companies are named only with public evidence that their app ships SceneView (a checked store
# build, a public build file or a Maven Central POM). Lenskart ships Sceneform Maintained, Safie's
# evidence is a public talk, and Arte, Lascade (SmartRuler) and Forty rest on their teams' word:
# bullets naming them stay in the full notes on GitHub.
UNPROVEN_BRANDS = re.compile(r"\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b")
# Wording fixed for the public page; CHANGELOG.md keeps the history as written.
PUBLIC_WORDING = (
    (re.compile(r"\brefonte from\b"), "redesigned from"),
    (re.compile(r"\brefonte\b"), "redesign"),
    # Spatial answer is a demo app screen (samples/android-demo), not a library API.
    (re.compile(r"^Android: add Spatial answer, an offline dimension parser and strict versioned payload shown as\b"),
     "Demo app (Android): Spatial answer, an offline dimension parser and strict versioned payload, is shown as"),
    (re.compile(r"\bsceneview\.github\.io/(view|open)\b"), r"sceneview.dev/\1"),
    # Other viewers did open .3mf (three.js has a 3MF loader), so the claim stays out of the highlights.
    (re.compile(r", that nothing on Android or the web could view"), ""),
)
# Release dates missing from old headings, as published on GitHub Releases.
RELEASE_DATES = {
    "4.0.1": "2026-04-13", "4.0.0": "2026-04-12", "4.0.0-rc.1": "2026-04-11", "3.6.2": "2026-04-07",
    "3.3.0": "2026-03-24", "3.1.2": "2026-03-20", "3.1.1": "2026-03-19", "3.0.0": "2026-03-15",
    "2.3.0": "2025-04-19",
}
# Versions with notes in CHANGELOG.md that were never tagged or published.
UNPUBLISHED = {"4.36.0": "4.37.0", "3.1.0": "3.1.1"}
# Published releases whose notes are on GitHub Releases only.
EXTERNAL_RELEASES = {
    "3.2": ("2026-03-20", "https://github.com/sceneview/sceneview/releases/tag/v3.2.0",
            "New node types: PhysicsNode, DynamicSkyNode, FogNode, ReflectionProbeNode, LineNode, PathNode, "
            "BillboardNode and TextNode."),
}
# Summaries on the index prefer a library change over demo app, website, docs or MCP news.
NOT_LIBRARY = re.compile(r"\b(?:demos?|demo's|android-demo|ios-demo|samples?|sample apps?|3D Scan|website|sceneview\.dev|playground|README|docs?|documentation|branding|Play listing|MCP|sceneview-mcp|GPT|Thanks)\b", re.I)
# Index summary of a release whose highlights are all demo app, sample or website changes.
DEMO_ONLY = "Demo app and sample updates; no library change among the highlights."
# A minor version whose latest patch does not say what the minor was about.
MINOR_SUMMARIES = {
    "3.0": "Compose-native rewrite: the entire public API is redesigned around Jetpack Compose.",
}
BREAKING = re.compile(r"(?im)^### [^\n]*\bbreaking\b(?! fix)|^- (?:Breaking\b|[^\n]*\(breaking\b)|\bno deprecated overload\b")
REF = "\x00"


def first_sentence(text):
    """The first whole sentence; abbreviations such as "e.g." do not end it."""
    guarded = re.sub(r"\b(e\.g|i\.e|vs|etc|approx|Inc|cf)\.", lambda m: m[0].replace(".", "\u2024"), text)
    sentence = re.split(r'(?<=[.!?])\s+(?=[A-Z("`])', guarded.strip())[0]
    sentence = sentence.replace("\u2024", ".").strip()
    return sentence if sentence.endswith((".", "!", "?")) else sentence + "."


def without_references(text):
    """Issue, pull request and commit references go; the words that only pointed at them go too."""
    commit = r"`?\b(?=[0-9a-f]*[a-f])(?=[0-9a-f]*\d)[0-9a-f]{7,40}\b`?"
    # A link whose text is a reference ("[#12](…)", "[PR #12](…)", "[`abc1234`](…)") becomes a marker.
    text = re.sub(r"\[[^\]]*?(?:#\d+|" + commit + r")[^\]]*\]\([^)]*\)", REF, text)
    text = re.sub(r"(?:\b(?:issue|PR|pull request|audit|umbrella)\s+)?#\d+(?:\s+[A-Z]+-\d+(?:\.\.\.\d+)?)?", REF, text)
    text = re.sub(r"\(\s*" + commit + r"\s*\)", "(" + REF + ")", text)
    text = re.sub(r"\bP[123]\s*[—–:-]\s*", "", text)
    # "#1, #2, and #3" is one marker.
    text = re.sub(REF + r"(?:\s*(?:,\s*(?:and\s+)?|and\s+|[&+/–-]\s*)" + REF + ")+", REF, text)

    def parenthesis(match):
        # Keep the parts of "(…)" that say something once the reference and its connector are gone.
        parts = [part.strip() for part in re.split(r"[,;]", match[1])]
        kept = [part for part in parts if part and REF not in part
                and not re.fullmatch(r"(?:part of|follow-up|via|umbrella|closes|reopens|PR \d+/\d+|Sprint-\d+|workstream \d+|P\d\w?|[A-Z]{2,}-[A-Z0-9]+)", part)]
        return " (" + ", ".join(kept) + ")" if kept else ""

    text = re.sub(r"'s " + REF, "'s work", text)  # "ported from @radcli14's #1"
    nested = r"(?:[^()]|\([^()]*\))*"  # a link target inside the parenthesis
    text = re.sub(r"\s*\((" + nested + REF + nested + r")\)", parenthesis, text)
    text = re.sub(r"^(Thanks to .+?) for " + REF + r"\.?$", r"\1 for their contributions.", text)
    # "added in #5159 now applies" / "the wording from #4521" / "Fixed #1: text".
    text = re.sub(r"\s+(?:in|of|from|via|see|by|per|to|for|with|after|since)\s+" + REF, "", text)
    text = re.sub(r"^\s*" + REF + r"\s*:?\s*", "", text)
    text = text.replace(REF, "")
    text = re.sub(r"\s*\(\s*(?:[–,;&]|and|\s)*\)", "", text)
    text = re.sub(r",(?:\s*,)+", ",", text)
    text = re.sub(r"\s{2,}", " ", text)
    # Space before a closing mark goes; a leading dot (".glb", ".firstPerson") keeps its space.
    text = re.sub(r"\s+([.,;:])(?!\w)", r"\1", text)
    return re.sub(r"\(\s+", "(", text).replace(" )", ")").strip()


def public_wording(sentence):
    for pattern, replacement in PUBLIC_WORDING:
        sentence = pattern.sub(replacement, sentence)
    return sentence


def highlight(bullet):
    """One complete sentence for a top-level release-note bullet, or None for maintainer detail."""
    text = " ".join(re.split(r"\n[ \t]+[-*] ", bullet)[0].split())[2:]
    titled = re.match(r"\*\*(.+?)\*\*\s*(.*)", text)
    label = re.sub(r"[*`]", "", titled[1]).strip() if titled else ""
    if titled and titled[2].lstrip().startswith(":") and ":" not in label:
        # "**Demo app**: detail" reads as the scope prefix "Demo app:".
        label, titled = label.rstrip(". ") + ":", re.match(r"(.*?)\s*:\s*(.*)", label + ": " + titled[2].lstrip()[1:].strip())
    elif titled and re.fullmatch(r"\[[^\]]+\]", label):
        label = label[1:-1] + ":"  # "**[Android AR]** Fix …" is a scope too
    if MAINTAINER_LABEL.match(label or text) or MAINTAINER_DETAIL.search(label or ""):
        return None
    rest = titled[2].strip() if titled else ""
    rest = rest[1:].strip() if rest.startswith(".") else rest  # "**Label**. Detail"
    if titled and label.endswith(":") and rest:
        sentence = label + " " + first_sentence(rest)
    elif titled and len(label) < 45 and rest:
        # "**Label** — detail" and "**Label**, and detail" continue the label; a capital starts a sentence.
        joiner = "" if rest[:1] in ",;:" else " " if rest[:1].islower() or rest[:1] in "—–+&(/" else ". "
        sentence = label.rstrip(". ") + joiner + first_sentence(rest)
    elif titled:
        sentence = label.rstrip(". ") + "."
    else:
        sentence = first_sentence(text)
    if titled and len(sentence) > 240:
        if label.endswith(":") and rest:
            # A scope prefix keeps its first clause, not the bare scope.
            clause = re.split(r"(?<!e\.g)[:;]\s|\s[—–]\s", first_sentence(rest))[0].rstrip(" .,")
            sentence = label + " " + clause + "."
        else:
            # A short label keeps the clause that continues it: "**People Occlusion** — X occludes …".
            lead = re.sub(r"^(?:\((?:[^()]|\([^()]*\))*\)\s*)+", "", rest)
            joiner = " — " if lead[:1] in "—–" else " " if lead[:1].islower() else ""
            clause = re.split(r"(?<!e\.g)[:;]\s|\s[—–]\s", re.sub(r"\s+\((?:[^()]|\([^()]*\))*\)", "",
                              first_sentence(lead.lstrip("—– "))))[0].rstrip(" .,") if joiner else ""
            if len(label + joiner + clause) >= 240:
                clause = clause.split(", ")[0]
            sentence = label.rstrip(". :") + (joiner + clause if len(clause.split()) > 3 and len(label + joiner + clause) < 240 else "") + "."
    sentence = public_wording(without_references(sentence).replace("**", ""))
    if (MAINTAINER_DETAIL.search(sentence) or INTERNAL_DETAIL.search(sentence) or COMMERCIAL.search(sentence)
            or UNPROVEN_BRANDS.search(sentence) or len(sentence) < 12):
        return None
    return sentence


def release_heading(heading):
    """A release heading keeps its version and date; the batch name after them stays in the full notes."""
    version = re.match(r"## (v?\d+\.\d+\.\d+(?:-[\w.]+)?)", heading)
    if not version:
        return without_references(heading)
    date = re.search(r"\d{4}-\d{2}-\d{2}", heading)
    date = date[0] if date else RELEASE_DATES.get(version[1].lstrip("v"))
    return f"## {version[1]}" + (f" — {date}" if date else "")


def public_section(section):
    """Release headings keep version and date; each top-level bullet becomes one highlight sentence,
    and a category named twice in one release (### Fixed … ### Fixed — iOS) is listed once."""
    heading = release_heading(section.splitlines()[0])
    lines, categories, category, skipping = [heading], {}, None, False
    version = re.match(r"## v?(\S+)", heading)
    if version and version[1] in UNPUBLISHED:
        lines.append(f"\n!!! note\n    {version[1]} was never published; its changes first shipped in {UNPUBLISHED[version[1]]}.")
    for block in re.finditer(r"(?m)^(### [^\n]+)$|^- [^\n]*(?:\n(?:[ \t]+[^\n]*|(?=\n)))*", section):
        if block[1]:
            # "### Added — detail of one batch" keeps only its category.
            title = without_references(block[1])[4:].strip()
            name, detail = (re.split(r"\s+[—–]\s+", title, maxsplit=1) + [""])[:2]
            category = "### " + name
            # Tests, CI, tooling or sales sections are maintainer notes, not release highlights.
            skipping = bool(MAINTAINER_LABEL.match(name) or MAINTAINER_LABEL.match(detail) or COMMERCIAL.search(title))
            continue
        if skipping:
            continue
        sentence = highlight(block[0])
        if sentence:
            categories.setdefault(category, []).append("- " + sentence)
    for name, bullets in categories.items():
        if name:
            lines.append("\n" + name + "\n")
        lines.extend(bullets)
    if not categories:
        prose = [p for p in re.split(r"\n\s*\n", "\n".join(section.splitlines()[1:]).strip())
                 if p.strip() and not p.lstrip().startswith(("#", "-", "|", "```", "!!!"))]
        sentence = without_references(first_sentence(" ".join(prose[0].split()))) if prose else ""
        lines.append("\n" + (sentence if sentence and not MAINTAINER_DETAIL.search(sentence)
                              and not COMMERCIAL.search(sentence) else "Maintenance and stability updates."))
    return repository_links("\n".join(lines) + "\n")


def repository_links(text):
    """Relative links in CHANGELOG.md point into the repository on GitHub."""
    import posixpath

    def link(match):
        target = match[1]
        if target.startswith("#"):
            return f"]({SOURCE_NOTES}{target})"
        if re.match(r"(?:[a-z][\w+.-]*:|/)", target):
            return match[0]
        return f"](https://github.com/sceneview/sceneview/blob/main/{posixpath.normpath(target)})"

    return re.sub(r"\]\(([^ )]+)\)", link, text)


# A minor version whose release closed a platform says so first, with a link.
MINOR_NOTICES = {
    "4.68": "Last release for SwiftUI (iOS, macOS, visionOS), Flutter and React Native: "
            "they are [end of life](../end-of-life.md) at 4.68.0.",
}


def front_matter(title, description):
    quoted = lambda value: '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'
    return f"---\ntitle: {quoted(title)}\ndescription: {quoted(description)}\n---\n\n"


def plain(markdown):
    return re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", markdown).replace("**", "").replace("`", "")


def brief(summary, limit=200):
    """A long index summary keeps its scope and first clause; it is never cut mid-sentence."""
    if len(summary) <= limit:
        return summary
    scope = re.match(r"(?:[^:]{1,40}: )?", summary)[0]
    clause = re.split(r"(?<!e\.g)[:;]\s|\s[—–]\s", summary[len(scope):])[0].rstrip(" .,")
    shorter = scope + clause + "."
    return shorter if len(shorter) < len(summary) and len(clause.split()) >= 3 else summary


def changelog_pages(source):
    """Group the release history by minor version as public highlights; full notes stay on GitHub."""
    groups = {}
    for match in re.finditer(r"^## (?:v)?(\d+)\.(\d+)(?:\.\d+)?[^\n]*\n([\s\S]*?)(?=^## |\Z)", source, re.M):
        minor = f"{match[1]}.{match[2]}"
        groups.setdefault(minor, []).append(public_section(match[0]))
    intro = (f"[All versions](../changelog.md) · [Full release notes on GitHub]({FULL_NOTES})\n\n"
             "Highlights of each release. The full notes on GitHub list every change and pull request.\n\n")
    entries, pages = [], {}
    for minor, sections in groups.items():
        latest = sections[0]
        date = re.search(r"\d{4}-\d{2}-\d{2}", latest.splitlines()[0])
        bullets = re.findall(r"^(?:### (.+)|- (.+))$", latest, re.M)
        # The scope of a bullet is its category and what comes before its first colon, dash or parenthesis.
        library = [b for c, b in zip(itertools.accumulate((c for c, _ in bullets), lambda prev, c: c or prev), (b for _, b in bullets))
                   if b and not NOT_LIBRARY.search(c) and not NOT_LIBRARY.search(re.split(r":\s|\s[—–]\s|\s\(", b, maxsplit=1)[0][:80])]
        if library:
            summary = brief(plain(library[0]))
        elif any(b for _, b in bullets):
            # Only demo, sample or website highlights: say so instead of leading with one of them.
            summary = DEMO_ONLY
        else:
            summary = "Maintenance and stability updates."
        summary = MINOR_SUMMARIES.get(minor) or summary
        version = re.match(r"## v?(\S+)", latest)
        if version and version[1] in UNPUBLISHED:
            summary = f"Never published; its changes first shipped in {UNPUBLISHED[version[1]]}."
        if minor in MINOR_NOTICES:
            summary = MINOR_NOTICES[minor].replace("](../", "](")
        if any(BREAKING.search(section) for section in sections):
            summary += " Includes breaking changes."
        described = f"SceneView {minor}.x release highlights" + (f" ({date[0]})" if date else "") + ": " + plain(summary)
        if len(described) > 160:
            described = f"SceneView {minor}.x release highlights" + (f" ({date[0]})" if date else "") + ", with links to the full release notes on GitHub."
        pages[f"changelog/{minor}.md"] = (front_matter(f"SceneView {minor}.x release notes", described)
                                          + f"# SceneView {minor}.x\n\n" + intro
                                          + (f"!!! note\n    {MINOR_NOTICES[minor]}\n\n" if minor in MINOR_NOTICES else "")
                                          + "\n".join(sections))
        entries.append((minor, f"- [SceneView {minor}.x](changelog/{minor}.md)" + (f" — {date[0]}" if date else "") + f"\n\n    {summary}"))
    known = sorted(tuple(int(n) for n in minor.split(".")) for minor in groups)
    for minor, (date, url, summary) in EXTERNAL_RELEASES.items():
        if minor not in groups and known and known[0] < tuple(int(n) for n in minor.split(".")) < known[-1]:
            entries.append((minor, f"- [SceneView {minor}.x]({url}) — {date}\n\n    {summary} Release notes on GitHub."))
    entries.sort(key=lambda entry: tuple(int(n) for n in entry[0].split(".")), reverse=True)
    newest, oldest = entries[0][0], entries[-1][0]
    pages["changelog.md"] = (front_matter("Changelog", f"SceneView release highlights by minor version, from {oldest} to {newest}, "
                                          "with links to the full release notes on GitHub.")
                             + "# Changelog\n\nRelease highlights, grouped by minor version. Dates and summaries describe the latest "
                             f"patch in each group. Every change and pull request is in the [full release notes on GitHub]({FULL_NOTES}).\n\n"
                             + "\n\n".join(text for _, text in entries) + "\n")
    return pages


def on_files(files, config, **kwargs):
    from mkdocs.structure.files import File
    root = Path(__file__).resolve().parents[2]
    source = (root / "CHANGELOG.md").read_text(encoding="utf-8")
    for name, content in changelog_pages(source).items():
        existing = files.get_file_from_path(name)
        if existing:
            files.remove(existing)
        files.append(File.generated(config, name, content=content))
    return files


def label_table(content):
    """Attach each column heading; every table of two or more columns stacks on narrow screens."""
    from html import escape, unescape
    heads = re.findall(r"<th\b[^>]*>(.*?)</th>", content, re.S)
    # Long identifiers may break after API punctuation, never inside a word.
    content = re.sub(r"(<code>)(.*?)(</code>)",
                     lambda code: code[1] + "".join(
                         part if part.startswith("<") else re.sub(r"([.(:=,/])", r"\1<wbr>", part)
                         for part in re.split(r"(<[^>]+>)", code[2])) + code[3],
                     content, flags=re.S)
    if len(heads) < 2:
        return content
    labels = [escape(unescape(re.sub(r"<[^>]+>", "", h)).strip(), quote=True) for h in heads]
    if re.search(r'<table[^>]* class="', content):
        content = re.sub(r'(<table[^>]* class=")', r'\1stacked-table ', content, count=1)
    else:
        content = content.replace("<table", '<table class="stacked-table"', 1)
    def row(match):
        column = iter(labels)
        return re.sub(r"<(td|th)(\s[^>]*)?>", lambda cell: '<' + cell[1] + (cell[2] or '') + ' data-label="' + next(column, '') + '">', match[0])
    return re.sub(r"<tr\b[^>]*>.*?</tr>", row, content, flags=re.S)


def on_page_content(html, page, config, **kwargs):
    return re.sub(r"<table\b[^>]*>.*?</table>", lambda m: label_table(m[0]), html, flags=re.S)

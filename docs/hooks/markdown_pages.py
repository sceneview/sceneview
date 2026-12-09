"""Publish each docs page's Markdown source next to its HTML, for AI agents.

`/docs/nodes/` is also served as `/docs/nodes.md`, and every page's <head> points at it with
`<link rel="describedby" type="text/markdown">`. An agent can then fetch the one section it
needs instead of the whole `llms.txt`. The Markdown is the page's source as written (front
matter removed): the docs use no include syntax, so nothing is left unresolved.
"""

from pathlib import Path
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


FULL_NOTES = "https://github.com/sceneview/sceneview/blob/main/CHANGELOG.md"
# Entries about the project's own machinery, not the SDK or its apps.
MAINTAINER_LABEL = re.compile(r"^(?:CI|Repository|Tooling|Tests?|Build|Internal|Release(?: process)?|QA|Agents?|Docs tooling|Website tooling|Maintainers?)\b", re.I)
MAINTAINER_DETAIL = re.compile(r"`[^`]*(?:/|\.(?:sh|py|ts|yml|yaml|mjs|cjs|kts))[^`]*`|\b[\w.-]+\.(?:sh|py|yml|yaml|mjs|cjs)\b|\b(?:samples|mcp|tools|gpt|scripts|\.github|\.codex-plugin|\.claude)/|memory-backup-|\bgit (?:checkout|revert|reset)\b|\(\s*P[123]\s*\)|\bCI\b|\bworkflows?\b|GitHub-hosted runners?|\bRobolectric\b|Maven Central rate|\bfunding(?:\.json| manifest)\b|\bchangelog fragments?\b|\bfragment changelog\b|\btowncrier\b|\brelease tags?\b|\btagged as a patch\b|\bstore listings?\b|\b(?:App|Play) Store (?:listing|production|release|deploy)|\bdeploy(?:s|ed|ment)?\b|\bAAB\b|\bscreenshot diff\b|\.filamat\b|\bmatc\b|^Verified on\b|\baudit\b")


def first_sentence(text):
    """The first whole sentence; abbreviations such as "e.g." do not end it."""
    guarded = re.sub(r"\b(e\.g|i\.e|vs|etc|approx|Inc|cf)\.", lambda m: m[0].replace(".", "\u2024"), text)
    sentence = re.split(r"(?<=[.!?])\s+(?=[A-Z(])", guarded.strip())[0]
    sentence = sentence.replace("\u2024", ".").strip()
    return sentence if sentence.endswith((".", "!", "?")) else sentence + "."


def without_references(text):
    text = re.sub(r"\s*\((?:\[#\d+\]\([^)]*\)[,; ]*)+\)", "", text)
    text = re.sub(r"\[#\d+\]\([^)]*\)", "", text)
    text = re.sub(r"\s*\((?:#\d+[,; ]*)+\)", "", text)
    text = re.sub(r"(?:\b(?:issue|PR|pull request|audit)\s+)?#\d+(?:\s+[A-Z]+-\d+(?:\.\.\.\d+)?)?", "", text)
    text = re.sub(r"\bP[123]\s*[—–:-]\s*", "", text)
    text = re.sub(r",?\s*\bP[123] of\s*(?=\))", "", text)  # "(SplatNode, P2 of #123)" once the reference is gone
    text = re.sub(r"\s*\(\s*(?:[–,;&]|and|\s)*\)", "", text)
    return re.sub(r"\s{2,}", " ", text).replace(" .", ".").replace(" ,", ",").strip()


def highlight(bullet):
    """One complete sentence for a top-level release-note bullet, or None for maintainer detail."""
    text = " ".join(re.split(r"\n[ \t]+[-*] ", bullet)[0].split())[2:]
    titled = re.match(r"\*\*(.+?)\*\*\s*(.*)", text)
    label = re.sub(r"[*`]", "", titled[1]).strip() if titled else ""
    if titled and titled[2].lstrip().startswith(":"):
        # "**Demo app**: detail" reads as the scope prefix "Demo app:".
        label, titled = label.rstrip(". ") + ":", re.match(r"(.*?)\s*:\s*(.*)", label + ": " + titled[2].lstrip()[1:].strip())
    if MAINTAINER_LABEL.match(label or text) or MAINTAINER_DETAIL.search(label or ""):
        return None
    rest = titled[2].strip() if titled else ""
    if titled and label.endswith(":") and rest:
        sentence = label + " " + first_sentence(rest)
    elif titled and len(label) < 45 and rest:
        joiner = " " if rest[:1].islower() else ". "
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
            sentence = label.rstrip(". :") + "."
    sentence = without_references(sentence).replace("**", "")
    if MAINTAINER_DETAIL.search(sentence) or len(sentence) < 12:
        return None
    return sentence


def public_section(section):
    """Headings stay; each top-level bullet becomes one complete highlight sentence."""
    lines, category, kept, skipping = [], None, False, False
    heading = section.splitlines()[0]
    lines.append(without_references(heading))
    for block in re.finditer(r"(?m)^(### [^\n]+)$|^- [^\n]*(?:\n(?:[ \t]+[^\n]*|(?=\n)))*", section):
        if block[1]:
            # "### Added — detail of one batch" keeps only its category.
            category = re.sub(r"\s+[—–]\s+.*$", "", without_references(block[1]))
            # Tests, CI or tooling sections are maintainer notes, not release highlights.
            skipping = bool(MAINTAINER_LABEL.match(category[4:].strip()))
            continue
        if skipping:
            continue
        sentence = highlight(block[0])
        if sentence:
            if category:
                lines.append("\n" + category + "\n")
                category = None
            lines.append("- " + sentence)
            kept = True
    if not kept:
        prose = [p for p in re.split(r"\n\s*\n", "\n".join(section.splitlines()[1:]).strip())
                 if p.strip() and not p.lstrip().startswith(("#", "-", "|", "```"))]
        sentence = without_references(first_sentence(" ".join(prose[0].split()))) if prose else ""
        lines.append("\n" + (sentence if sentence and not MAINTAINER_DETAIL.search(sentence)
                              else "Maintenance and stability updates."))
    return repository_links("\n".join(lines) + "\n")


def repository_links(text):
    """Relative links in CHANGELOG.md point into the repository on GitHub."""
    import posixpath

    def link(match):
        target = match[1]
        if target.startswith("#"):
            return f"]({FULL_NOTES}{target})"
        if re.match(r"(?:[a-z][\w+.-]*:|/)", target):
            return match[0]
        return f"](https://github.com/sceneview/sceneview/blob/main/{posixpath.normpath(target)})"

    return re.sub(r"\]\(([^ )]+)\)", link, text)


# A minor version whose release closed a platform says so first, with a link.
MINOR_NOTICES = {
    "4.68": "Last release for SwiftUI (iOS, macOS, visionOS), Flutter and React Native: "
            "they are [end of life](../end-of-life.md) at 4.68.0.",
}


def changelog_pages(source):
    """Group the release history by minor version as public highlights; full notes stay on GitHub."""
    groups = {}
    for match in re.finditer(r"^## (?:v)?(\d+)\.(\d+)(?:\.\d+)?[^\n]*\n([\s\S]*?)(?=^## |\Z)", source, re.M):
        minor = f"{match[1]}.{match[2]}"
        groups.setdefault(minor, []).append(public_section(match[0]))
    intro = (f"[All versions](../changelog.md) · [Full release notes on GitHub]({FULL_NOTES})\n\n"
             "Highlights of each release. The full notes on GitHub list every change and pull request.\n\n")
    pages = {f"changelog/{minor}.md": f"# SceneView {minor}.x\n\n" + intro
             + (f"!!! note\n    {MINOR_NOTICES[minor]}\n\n" if minor in MINOR_NOTICES else "")
             + "\n".join(sections)
             for minor, sections in groups.items()}
    entries = []
    for minor, sections in groups.items():
        latest = sections[0]
        date = re.search(r"\d{4}-\d{2}-\d{2}", latest.splitlines()[0])
        bullet = re.search(r"^- (.+)$", latest, re.M)
        summary = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", bullet[1]) if bullet else "Maintenance and stability updates."
        summary = re.sub(r"[*`]", "", summary)
        if minor in MINOR_NOTICES:
            summary = MINOR_NOTICES[minor].replace("](../", "](")
        entries.append(f"- [SceneView {minor}.x](changelog/{minor}.md) — {date[0] if date else 'Date not recorded in release history'}\n\n    {summary}")
    pages["changelog.md"] = ("# Changelog\n\nRelease highlights, grouped by minor version. Dates and summaries describe the latest "
                             f"patch in each group. Every change and pull request is in the [full release notes on GitHub]({FULL_NOTES}).\n\n"
                             + "\n\n".join(entries) + "\n")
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

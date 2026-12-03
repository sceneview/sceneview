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
    if page.file.src_uri == "contributing.md":
        content = re.sub(r"\]\(([^ )]+)\)", lambda m: m[0] if re.match(r"(?:[a-z][\w+.-]*:|/|#)", m[1]) else f"](https://github.com/sceneview/sceneview/blob/main/{m[1]})", content)
    return content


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


def changelog_pages(source):
    """Group the canonical release history by major/minor, repairing repository links."""
    import posixpath
    groups = {}
    for match in re.finditer(r"^## (?:v)?(\d+)\.(\d+)(?:\.\d+)?[^\n]*\n([\s\S]*?)(?=^## |\Z)", source, re.M):
        minor = f"{match[1]}.{match[2]}"
        section = match[0]
        # Private agent/tooling paths do not belong in the public release view.
        paragraphs = re.split(r"\n\s*\n", section)
        section = "\n\n".join(p for p in paragraphs if not re.search(r"\.claude/|memory-backup-|5th launch.*3rd sample", p))
        section = re.sub(r"(#\d+`?)\s*[- ]\s*P[123]\b[- ]*", r"\1 ", section)
        section = re.sub(r"\bP[123]\s*[—–:-]\s*", "", section)
        # A truncated paragraph is replaced by its complete leading sentence.
        def complete_paragraph(m):
            paragraph = m[0]
            if not re.search(r"(?:\.\.\.|…)\s*$", paragraph):
                return paragraph
            plain = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", paragraph)
            title = re.match(r"- \*\*(.+?)\*\*", plain, re.S)
            if title:
                return "- " + title[1].rstrip(". ") + "."
            sentences = re.split(r"(?<=[.!?])\s+(?=[A-Z])", plain)
            return sentences[0] if len(sentences) > 1 else "- Maintenance and stability updates."
        section = re.sub(r"(?m)^- [^\n]*(?:\n[ \t]+[^\n]+)*", complete_paragraph, section)

        def repository_link(link):
            target = link[1]
            if target.startswith("#"):
                return f"](https://github.com/sceneview/sceneview/blob/main/CHANGELOG.md{target})"
            if re.match(r"(?:[a-z][\w+.-]*:|/)", target):
                return link[0]
            target = posixpath.normpath(target)
            return f"](https://github.com/sceneview/sceneview/blob/main/{target})"

        section = re.sub(r"\]\(([^ )]+)\)", repository_link, section)
        groups.setdefault(minor, []).append(section)
    pages = {f"changelog/{minor}.md": f"# SceneView {minor}.x\n\n[All versions](../changelog.md)\n\n" + "\n".join(sections)
             for minor, sections in groups.items()}
    entries = []
    for minor, sections in groups.items():
        latest = sections[0]
        heading = latest.splitlines()[0]
        date = re.search(r"\d{4}-\d{2}-\d{2}", heading)
        # Summarize the first actual release bullet; preserve repository links above.
        bullet = re.search(r"^- (.+(?:\n[ \t]+[^\n]+)*)", latest, re.M)
        summary = " ".join(bullet[1].split()) if bullet else "See the release notes for changes."
        summary = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", summary)
        summary = re.sub(r"[*`]", "", summary)
        summary = re.split(r"(?<=[.!?])\s+(?=[A-Z])", summary)[0]
        if len(summary) > 220:
            title = re.match(r"- \*\*(.+?)\*\*", bullet[0]) if bullet else None
            summary = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", title[1]) if title else "Maintenance and stability updates."
        if not summary.endswith(('.', '!', '?')):
            summary += "."
        entries.append(f"- [SceneView {minor}.x](changelog/{minor}.md) — {date[0] if date else 'Date not recorded in release history'}\n\n    {summary}")
    pages["changelog.md"] = "# Changelog\n\nRelease history from the repository, grouped by minor version. Dates and summaries describe the latest patch in each group.\n\n" + "\n\n".join(entries) + "\n"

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
    """Attach each column heading without changing inline markup or copied text."""
    from html import escape, unescape
    heads = re.findall(r"<th\b[^>]*>(.*?)</th>", content, re.S)
    if len(heads) <= 2:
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

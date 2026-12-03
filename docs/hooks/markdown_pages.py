"""Publish each docs page's Markdown source next to its HTML, for AI agents.

`/docs/nodes/` is also served as `/docs/nodes.md`, and every page's <head> points at it with
`<link rel="alternate" type="text/markdown">`. An agent can then fetch the one section it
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
    link = f'<link rel="alternate" type="text/markdown" href="{config["site_url"].rstrip("/")}/{relative}">'
    return output.replace("</head>", f"  {link}\n</head>", 1)


def changelog_pages(source):
    """Group the canonical release history by major/minor, repairing repository links."""
    import posixpath
    groups = {}
    for match in re.finditer(r"^## (?:v)?(\d+)\.(\d+)(?:\.\d+)?[^\n]*\n([\s\S]*?)(?=^## |\Z)", source, re.M):
        minor = f"{match[1]}.{match[2]}"
        section = match[0]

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
    pages["changelog.md"] = "# Changelog\n\nRelease history from the repository, grouped by minor version.\n\n" + "\n".join(
        f"- [SceneView {minor}.x](changelog/{minor}.md)" for minor in groups
    ) + "\n"
    return pages


def on_files(files, config, **kwargs):
    from mkdocs.structure.files import File
    source = (Path(__file__).resolve().parents[2] / "CHANGELOG.md").read_text(encoding="utf-8")
    for name, content in changelog_pages(source).items():
        existing = files.get_file_from_path(name)
        if existing:
            files.remove(existing)
        files.append(File.generated(config, name, content=content))
    return files

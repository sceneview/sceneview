"""Apply the shared site links to Dokka HTML before publishing it."""

import argparse
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
HEADER_LOGO = re.compile(
    r'<header\b[^>]*\bid="navigation-wrapper"[^>]*>\s*'
    r'<a\b[^>]*\bclass="library-name--link"[^>]*>[^<]*</a>'
)
STYLESHEET = '<link rel="stylesheet" href="/assets/api-navigation.css">'
NAV_MARKER = 'class="sceneview-api-nav"'


def add_navigation(directory):
    nav = (ROOT / "docs/dokka/site-navigation.html").read_text(encoding="utf-8").rstrip()
    updated = present = 0
    for page in directory.rglob("*.html"):
        html = page.read_text(encoding="utf-8")
        if NAV_MARKER in html:
            present += 1
            continue
        if 'id="navigation-wrapper"' not in html:
            continue  # Dokka also emits sidebar fragments and redirect pages.
        header = HEADER_LOGO.search(html)
        if header is None or "</head>" not in html:
            raise ValueError(f"{page}: unexpected Dokka header markup")
        html = html[:header.end()] + "\n" + nav + html[header.end():]
        html = html.replace("</head>", f"{STYLESHEET}\n</head>", 1)
        page.write_text(html, encoding="utf-8")
        updated += 1
    if not (updated or present):
        raise ValueError(f"{directory}: no Dokka pages found")
    print(f"Dokka navigation: updated {updated} pages, already present on {present} ({directory})")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directories", type=Path, nargs="+")
    for directory in parser.parse_args().directories:
        add_navigation(directory)

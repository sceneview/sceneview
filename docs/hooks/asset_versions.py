"""Give the docs' own CSS and JS URLs the deploy's ?v=<token>, like the rest of sceneview.dev.

The CDN keeps CSS and JS for 4 h. tools/prepare-site.py versions the static site before the
deploy; this hook versions what the docs load with the same token (the deployed commit):
stylesheets/extra.css and its @imports of the site's design-tokens.css and chrome.css, and the
site scripts the overrides add (/assets/theme.js, analytics.js, site-data.js, sponsors-slot.js).
Material's own files are named by their content (bundle.<hash>.min.js) and are left alone.
"""

import functools
import importlib.util
from pathlib import Path

_spec = importlib.util.spec_from_file_location(
    "prepare_site", Path(__file__).resolve().parents[2] / "tools" / "prepare-site.py")
site = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(site)


@functools.cache
def token() -> str:
    return site.asset_token()


def on_post_page(output, page, config, **kwargs):
    return site.version_html(output, token())


def on_post_template(output_content, template_name, config, **kwargs):
    # 404.html is a static template: it never goes through on_post_page.
    return site.version_html(output_content, token()) if template_name.endswith(".html") else output_content


def on_post_build(config, **kwargs):
    for sheet in Path(config["site_dir"]).rglob("*.css"):
        text = sheet.read_text(encoding="utf-8")
        versioned = site.version_css(text, token())
        if versioned != text:
            sheet.write_text(versioned, encoding="utf-8")

#!/usr/bin/env python3
"""Resolve release placeholders and GitHub stars, and version CSS, JS and share-image URLs, before the static site deploys."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.request import Request, urlopen

REPO = Path(__file__).resolve().parents[1]


def github_stars():
    """Resolve once per build; credentials never enter the generated HTML."""
    raw = os.environ.get('GITHUB_STARS')
    if raw is None:
        headers = {'Accept': 'application/vnd.github+json', 'User-Agent': 'sceneview-site-build'}
        if os.environ.get('GITHUB_TOKEN'):
            headers['Authorization'] = 'Bearer ' + os.environ['GITHUB_TOKEN']
        try:
            request = Request('https://api.github.com/repos/sceneview/sceneview', headers=headers)
            with urlopen(request, timeout=10) as response:
                raw = json.load(response).get('stargazers_count')
        except Exception:
            return ''
    try:
        count = int(raw)
        if count <= 0:
            return ''
        if count < 1000:
            return str(count)
        # Truncated, never rounded up: 1,397 stars reads 1.3k (#4922).
        return f'{count // 100 / 10:.1f}'.removesuffix('.0') + 'k'
    except (ValueError, TypeError, OverflowError):
        return ''


# ── CSS and JS versions ──────────────────────────────────────────────────────
# sceneview.dev's CDN serves CSS and JS with max-age=14400 (4 h). A URL without a version kept
# a returning visitor on the previous deploy's stylesheet or script under the new HTML: black
# /preview/ and /embed/ frames, a broken docs search. Every local CSS or JS URL in the deployed
# pages, stylesheets and scripts therefore ends in ?v=<token>, set here at deploy time.
# Nothing in the sources needs bumping: a hand-written ?v=5.12 is replaced by the token too.
#
# The token is the deployed commit, not a hash of each file. docs.yml rebuilds
# js/sceneview-web.js and copies js/sceneview.js into /web-demo/ after this script, and builds
# the docs (docs/hooks/asset_versions.py) in a later step: a hash computed here would be wrong
# for the rebuilt bundle, while GITHUB_SHA is the same in every step of the job.
CONTENT_HASHED = re.compile(r'\.[0-9a-f]{8,}\.min\.(?:css|js)$')  # MkDocs Material: bundle.f1e3a3a5.min.js
TAG = re.compile(r'<(?:script|link)\b[^>]*>', re.I)
TAG_URL = re.compile(r"""(\s(?:src|href|data-scene-src)\s*=\s*)(?:"([^"]*)"|'([^']*)')""", re.I)
BLOCK = re.compile(r'(<(script|style)\b([^>]*)>)(.*?)(</\2\s*>)', re.I | re.S)
SCRIPT_TYPE = re.compile(r"""\stype\s*=\s*["']?([^"'\s>]+)""", re.I)
CSS_IMPORT = re.compile(r"""(@import\s+(?:url\(\s*)?)(["']?)([^"'()\s;]+)\2""", re.I)
# A quoted path that starts with /, ./ or ../ and names a .css, .js or .mjs file: what scripts
# pass to import(), script.src, new URL() or a selector. 'sceneview.js' alone is prose.
JS_URL = re.compile(r"""(['"`])((?:\.{1,2}/|/(?!/))[^'"`\s<>]*?\.(?:css|m?js)(?:[?#][^'"`\s<>]*)?)\1""", re.I)
# Third-party or generated scripts, left byte for byte: pinned (js/filament/RUNTIME.json),
# rebuilt after this script (js/sceneview-web.js) or published as is. None names a site CSS or JS URL.
NOT_SITE_CODE = ('js/filament/', 'js/sceneview.js', 'js/sceneview-web.js', 'js/widget-fallback.js', 'js/qrcode-vendor.js')


def asset_token(environ=None):
    """The deployed commit (GITHUB_SHA), else the checkout's HEAD, else 'dev'; 12 characters."""
    environ = os.environ if environ is None else environ
    raw = environ.get('GITHUB_SHA', '')
    if not raw:
        try:
            raw = subprocess.run(['git', 'rev-parse', 'HEAD'], cwd=REPO, capture_output=True, text=True, timeout=10).stdout
        except (OSError, subprocess.SubprocessError):
            raw = ''
    return re.sub(r'[^0-9A-Za-z]', '', raw)[:12] or 'dev'


def versioned(url, token):
    """`url` with v=<token> if it is a local CSS or JS file; other parameters and #fragment kept."""
    rest, hash_mark, fragment = url.partition('#')
    path, _, query = rest.partition('?')
    if (re.match(r'(?:[a-z][a-z0-9+.-]*:|//)', url, re.I) or not re.search(r'\.(?:css|m?js)$', path, re.I)
            or CONTENT_HASHED.search(path)):
        return url
    params = [p for p in re.split(r'&(?:amp;)?', query) if p and p.split('=', 1)[0] != 'v']
    return path + '?' + '&'.join(params + ['v=' + token]) + hash_mark + fragment


def version_css(text, token):
    return CSS_IMPORT.sub(lambda m: m[1] + m[2] + versioned(m[3], token) + m[2], text)


def version_js(text, token):
    return JS_URL.sub(lambda m: m[1] + versioned(m[2], token) + m[1], text)


def version_html(text, token):
    """Version <script src>, <link href> and data-scene-src, and the URLs in inline scripts and styles."""
    def block(m):
        opening, kind, attributes, body, closing = m.groups()
        script_type = SCRIPT_TYPE.search(attributes)
        if kind.lower() == 'style':
            body = version_css(body, token)
        elif not script_type or script_type[1].lower() in ('module', 'text/javascript', 'application/javascript'):
            body = version_js(body, token)
        return opening + body + closing

    def attribute(m):
        quote, value = ('"', m[2]) if m[2] is not None else ("'", m[3])
        return m[1] + quote + versioned(value, token) + quote

    text = BLOCK.sub(block, text)
    return TAG.sub(lambda m: TAG_URL.sub(attribute, m[0]), text)


# ── Share images ─────────────────────────────────────────────────────────────
# A page's social card (og:image, twitter:image) is an absolute https://sceneview.dev/ URL. The CDN served the
# replaced og-image.png under that URL for more than a day (10/12/2026), and LinkedIn, Slack and X keep their own
# copy per URL. The deployed URL carries a hash of the image file: a new image is a new URL, and an unchanged image
# keeps its URL, with every copy already cached, from one deploy to the next.
SHARE_IMAGE = re.compile(r"""(<meta\s+(?:property|name)=["'](?:og|twitter):image["']\s+content=["'])https://sceneview\.dev/([^"'?#]+)(?:\?[^"'#]*)?(["'])""", re.I)


def version_share_images(text, site):
    """`text` with each og:image and twitter:image of a file in `site` stamped ?v=<12 hex of its SHA-256>."""
    def stamp(m):
        image = site / m[2]
        if not image.is_file():
            return m[0]
        return f'{m[1]}https://sceneview.dev/{m[2]}?v={hashlib.sha256(image.read_bytes()).hexdigest()[:12]}{m[3]}'
    return SHARE_IMAGE.sub(stamp, text)


def version_tree(root, token, site=None):
    """Version every local CSS/JS URL in root's pages, stylesheets and own scripts, in place, and the share
    images of its pages against `site` (the deployed site root, default root)."""
    changed = 0
    for path in sorted(root.rglob('*')):
        relative = path.relative_to(root).as_posix()
        kind = path.suffix.lower()
        # tools/ holds the style checker, which compares URLs as written in the sources.
        if not path.is_file() or kind not in ('.html', '.css', '.js', '.mjs') or relative.startswith('tools/'):
            continue
        if kind in ('.js', '.mjs') and relative.startswith(NOT_SITE_CODE):
            continue
        text = path.read_text(encoding='utf-8')
        new = {'.html': version_html, '.css': version_css}.get(kind, version_js)(text, token)
        if kind == '.html':
            new = version_share_images(new, site or root)
        if new != text:
            path.write_text(new, encoding='utf-8')
            changed += 1
    return changed


def prepare(source, properties, deprecation=Path(__file__).resolve().parents[1] / "DEPRECATION.md", versions_toml=Path(__file__).resolve().parents[1] / "gradle/libs.versions.toml", web_demo=None, asset_version=None):
    matches = re.findall(r'^VERSION_NAME\s*=\s*(\S+)\s*$', properties.read_text(), re.M)
    if len(matches) != 1 or not re.fullmatch(r'\d+\.\d+\.\d+(?:[-+][\w.-]+)?', matches[0]):
        raise ValueError('Expected one valid VERSION_NAME in gradle.properties')
    version = matches[0]
    policy = deprecation.read_text()
    sdk_eol = re.search(r'^\| `SceneViewSwift`[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    demo_eol = re.search(r'^\| SceneView Demo for iOS[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    if not sdk_eol or not demo_eol:
        raise ValueError('Missing canonical package/demo retirement versions in DEPRECATION.md')
    filament_web = re.search(r'^filamentWeb\s*=\s*"(\d+\.\d+\.\d+(?:[-+][\w.-]+)?)"\s*$', versions_toml.read_text(), re.M)
    if not filament_web:
        raise ValueError('Missing canonical filamentWeb version in gradle/libs.versions.toml')
    replacements = {'{{GITHUB_STARS}}': github_stars(),
                    '{{SCENEVIEW_VERSION}}': version,
                    '{{SCENEVIEW_EOL_VERSION}}': sdk_eol[1],
                    '{{SCENEVIEW_APPLE_DEMO_VERSION}}': demo_eol[1],
                    '{{FILAMENT_WEB_VERSION}}': filament_web[1]}
    for path in source.rglob('*.html'):
        text = path.read_text()
        for token, value in replacements.items():
            text = text.replace(token, value)
        text = re.sub(r'<span\b[^>]*\bdata-github-stars[^>]*>\s*</span>', '', text)
        path.write_text(text)
    (source / 'version.json').write_text(json.dumps({'version': version}) + '\n')
    print(f'Static website version: {version}')
    asset_version = asset_version or asset_token()
    for root in (source, web_demo):
        if root is not None and root.is_dir():
            print(f'CSS and JS URLs versioned ?v={asset_version}, share images by content: {version_tree(root, asset_version, source)} files in {root}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=Path('website-static'))
    parser.add_argument('--properties', type=Path, default=Path('gradle.properties'))
    parser.add_argument("--deprecation", type=Path, default=Path(__file__).resolve().parents[1] / "DEPRECATION.md")
    parser.add_argument("--versions-toml", type=Path, default=Path(__file__).resolve().parents[1] / "gradle/libs.versions.toml")
    # docs.yml copies samples/web-demo/site to /web-demo/ after this script: the deploy run
    # (no --source) versions its URLs in place too. A run on another --source leaves it alone.
    parser.add_argument('--web-demo', type=Path, help='also version this tree (default with no --source: samples/web-demo/site)')
    args = parser.parse_args()
    if args.web_demo is None and args.source == Path('website-static'):
        args.web_demo = Path('samples/web-demo/site')
    prepare(args.source, args.properties, args.deprecation, args.versions_toml, args.web_demo)

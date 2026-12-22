"""Build-time GitHub data must never depend on a visitor's browser, and deployed CSS and JS URLs carry the deploy's version."""
from html.parser import HTMLParser
import hashlib
import importlib.util
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch, MagicMock
from urllib.parse import parse_qs, urlsplit

spec = importlib.util.spec_from_file_location('prepare_site', Path(__file__).with_name('prepare-site.py'))
site = importlib.util.module_from_spec(spec)
spec.loader.exec_module(site)

REPO = Path(__file__).resolve().parents[1]
TOKEN = '0123456789ab'
# docs.yml runs this file before every deploy: it carries the docs hook's tests too, so a hook that
# stops versioning the docs stops the deploy (tools/test-docs-asset-versions.py).
docs_spec = importlib.util.spec_from_file_location('test_docs_asset_versions', Path(__file__).with_name('test-docs-asset-versions.py'))
docs_tests = importlib.util.module_from_spec(docs_spec)
docs_spec.loader.exec_module(docs_tests)
DocsAssetVersionTests = docs_tests.DocsAssetVersionTests


class BuildDataTests(unittest.TestCase):
    def test_explicit_counts_and_invalid_values(self):
        for raw, expected in [('1301', '1.3k'), ('1310', '1.3k'), ('1397', '1.3k'), ('1405', '1.4k'), ('999', '999'), ('2000', '2k'), ('0', ''), ('', ''), ('<script>', ''), ('-3', '')]:
            with self.subTest(raw=raw), patch.dict(os.environ, {'GITHUB_STARS': raw}, clear=True), patch.object(site, 'urlopen') as api:
                self.assertEqual(site.github_stars(), expected)
                api.assert_not_called()

    def test_api_uses_optional_token_and_handles_failure(self):
        for token in ['', 'test-build-token']:
            response = MagicMock()
            response.__enter__.return_value.read.return_value = b'{"stargazers_count": 1376}'
            with patch.dict(os.environ, {'GITHUB_TOKEN': token}, clear=True), patch.object(site, 'urlopen', return_value=response) as api:
                self.assertEqual(site.github_stars(), '1.3k')
                request = api.call_args.args[0]
                self.assertEqual(request.full_url, 'https://api.github.com/repos/sceneview/sceneview')
                self.assertEqual(request.get_header('Authorization'), 'Bearer ' + token if token else None)
        with patch.dict(os.environ, {}, clear=True), patch.object(site, 'urlopen', side_effect=OSError('offline')):
            self.assertEqual(site.github_stars(), '')

    def test_html_has_resolved_count_or_no_empty_span(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            props = root / 'gradle.properties'
            props.write_text('VERSION_NAME=9.8.7\n')
            policy = root / 'policy.md'
            policy.write_text('| `SceneViewSwift` | 4.68.0 |\n| SceneView Demo for iOS | 4.69.7 |\n')
            page = root / 'index.html'
            for raw in ['1301', '']:
                page.write_text('<a>GitHub<span data-github-stars>{{GITHUB_STARS}}</span></a>')
                with patch.dict(os.environ, {'GITHUB_STARS': raw}, clear=True):
                    site.prepare(root, props, policy)
                self.assertEqual(page.read_text(), '<a>GitHub<span data-github-stars>1.3k</span></a>' if raw else '<a>GitHub</a>')


def local_asset(url):
    parts = urlsplit(url)
    return not parts.scheme and not parts.netloc and re.search(r'\.(?:css|m?js)$', parts.path) is not None


def has_token(url):
    return parse_qs(urlsplit(url).query).get('v') == [TOKEN]


class Loads(HTMLParser):
    """What a page loads, read by the standard HTML parser rather than by prepare-site's own patterns."""
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.urls, self.scripts, self.in_script = [], [], False

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag in ('script', 'link'):
            self.urls += [attrs[name] for name in ('src', 'href', 'data-scene-src') if attrs.get(name)]
        self.in_script = tag == 'script' and not attrs.get('src') and attrs.get('type', 'text/javascript') in ('text/javascript', 'module')

    def handle_endtag(self, tag):
        self.in_script = False

    def handle_data(self, data):
        if self.in_script:
            self.scripts.append(data)


def quoted_paths(js):
    """Every quoted /, ./ or ../ path to a .css, .js or .mjs file in a script, with its query."""
    return [m[1] for m in re.finditer(r"""['"`]((?:\.{0,2}/)[^'"`\s]*?\.(?:css|m?js)(?:\?[^'"`\s]*)?)['"`]""", js) if not m[1].startswith('//')]


def imports(css):
    return re.findall(r"""@import\s+(?:url\()?\s*['"]?([^'")\s;]+)""", css)


class AssetVersionTests(unittest.TestCase):
    """The CDN keeps CSS and JS for 4 h: an unversioned URL pairs a new page with the previous deploy's file."""

    def test_token_is_the_deployed_commit(self):
        with patch.dict(os.environ, {'GITHUB_SHA': '0123456789abcdef0123456789abcdef01234567'}, clear=True):
            self.assertEqual(site.asset_token(), TOKEN)
        with patch.dict(os.environ, {}, clear=True):
            with patch.object(site.subprocess, 'run', return_value=MagicMock(stdout='fedcba9876543210\n')) as git:
                self.assertEqual(site.asset_token(), 'fedcba987654')
                self.assertEqual(git.call_args.args[0], ['git', 'rev-parse', 'HEAD'])
            with patch.object(site.subprocess, 'run', side_effect=OSError('no git')):
                self.assertEqual(site.asset_token(), 'dev')
        with patch.dict(os.environ, {'GITHUB_SHA': '"><script>'}, clear=True):
            self.assertRegex(site.asset_token(), r'^[0-9A-Za-z]+$')

    def test_local_css_and_js_urls_take_the_token_and_nothing_else_does(self):
        for url, expected in [
            ('/assets/v2.css', '/assets/v2.css?v=0123456789ab'),
            ('/assets/v2.css?v=5.12', '/assets/v2.css?v=0123456789ab'),
            ('js/sceneview.js?v=4.79.0', 'js/sceneview.js?v=0123456789ab'),
            ('../js/filament/filament.js', '../js/filament/filament.js?v=0123456789ab'),
            ('./qrcode-vendor.js', './qrcode-vendor.js?v=0123456789ab'),
            ('/m.mjs?a=1#top', '/m.mjs?a=1&v=0123456789ab#top'),
            ('https://cdn.jsdelivr.net/npm/sceneview-web@4.79.0/sceneview-web.js', None),
            ('//cdn.example.com/x.js', None),
            ('https://fonts.googleapis.com/css2?family=Inter', None),
            ('../assets/javascripts/bundle.a5f9d56c.min.js', None),
            ('../assets/stylesheets/main.57a0d79d.min.css', None),
            ('/assets/data/apps.json', None), ('/favicon.svg', None), ('/llms.txt', None),
        ]:
            with self.subTest(url=url):
                self.assertEqual(site.versioned(url, TOKEN), expected or url)
                self.assertEqual(site.versioned(site.versioned(url, TOKEN), TOKEN), expected or url)

    def test_vendored_scripts_are_left_byte_for_byte(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            loader = "import('/assets/x.js'); var css = '/assets/y.css';"
            for name in (*site.NOT_SITE_CODE, 'assets/own.js'):
                path = root / (name + 'engine.js' if name.endswith('/') else name)
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(loader, encoding='utf-8')
            site.version_tree(root, TOKEN)
            for name in site.NOT_SITE_CODE:
                with self.subTest(name=name):
                    path = root / (name + 'engine.js' if name.endswith('/') else name)
                    self.assertEqual(path.read_text(encoding='utf-8'), loader)
            self.assertIn('/assets/x.js?v=' + TOKEN, (root / 'assets/own.js').read_text(encoding='utf-8'))

    def test_theme_check_matches_any_deploy(self):
        # A page cached from the previous deploy can run next to a fresh script.js: its theme.js check
        # must not carry the new token.
        script = (REPO / 'website-static/script.js').read_text(encoding='utf-8')
        self.assertNotIn('script[src="/assets/theme.js"]', script)
        line = next(l for l in script.splitlines() if 'document.scripts' in l and 'theme' in l)
        self.assertEqual(site.version_js(line, TOKEN), line)

    def test_pages_styles_and_inline_scripts(self):
        page = ('<script src="/assets/theme.js"></script><link rel="stylesheet" href="/assets/v2.css?v=5.12">'
                "<link rel='modulepreload' href='/assets/m.mjs'><link rel=\"preload\" as=\"image\" href=\"/assets/h.webp\">"
                '<script type="text/plain" data-scene-src="../js/sceneview.js?v=4.79.0"></script>'
                '<script src="https://www.googletagmanager.com/gtag/js?id=G-1" async></script>'
                "<script>var S = ['/js/filament/filament.js']; import('../js/qrcode-min.js');</script>"
                '<script type="module">import {q} from "./q.js";</script>'
                '<script type="application/ld+json">{"url": "/not-a-script.js"}</script>'
                '<style>@import url("/assets/x.css");</style>'
                "<pre><code>&lt;script src=\"/js/sceneview.js\"&gt; load('/js/sceneview.js')</code></pre>")
        out = site.version_html(page, TOKEN)
        for url in ['/assets/theme.js', '/assets/v2.css', '/assets/m.mjs', '../js/sceneview.js', '/js/filament/filament.js',
                    '../js/qrcode-min.js', './q.js', '/assets/x.css']:
            self.assertIn(url + '?v=' + TOKEN, out)
        for kept in ['href="/assets/h.webp"', 'gtag/js?id=G-1"', '"url": "/not-a-script.js"',
                     '&lt;script src="/js/sceneview.js"&gt;', "load('/js/sceneview.js')</code>"]:
            self.assertIn(kept, out)
        self.assertNotIn('5.12', out)
        self.assertNotIn('4.79.0', out)
        self.assertEqual(site.version_html(out, TOKEN), out)
        css = "@import url('/a.css') layer(x);@import url(/b.css);@import \"c.css\" screen;@import url('https://e.com/d.css');src:url('/f.woff2')"
        self.assertEqual(site.version_css(css, TOKEN), "@import url('/a.css?v=0123456789ab') layer(x);@import url(/b.css?v=0123456789ab);"
                         "@import \"c.css?v=0123456789ab\" screen;@import url('https://e.com/d.css');src:url('/f.woff2')")

    def test_deployed_site_and_web_demo_load_no_unversioned_css_or_js(self):
        def code_only(directory, names):
            return [n for n in names if (Path(directory) / n).is_file() and Path(n).suffix not in ('.html', '.css', '.js', '.mjs')]
        with tempfile.TemporaryDirectory() as directory:
            root, demo = Path(directory) / 'site', Path(directory) / 'web-demo'
            shutil.copytree(REPO / 'website-static', root, ignore=code_only)
            shutil.copytree(REPO / 'samples/web-demo/site', demo, ignore=code_only)
            # Vendored and generated scripts, and the style checker, stay byte for byte.
            for prefix in site.NOT_SITE_CODE:
                self.assertTrue((root / prefix).exists(), f'{prefix} is not in website-static any more')
            untouched = {p: p.read_bytes() for prefix in (*site.NOT_SITE_CODE, 'tools/')
                         for p in ((root / prefix).rglob('*') if prefix.endswith('/') else [root / prefix]) if p.is_file()}
            with patch.dict(os.environ, {'GITHUB_STARS': ''}):
                site.prepare(root, REPO / 'gradle.properties', web_demo=demo, asset_version=TOKEN)
            checked = {root: 0, demo: 0}
            for tree in (root, demo):
                for path in sorted(tree.rglob('*')):
                    name = path.relative_to(tree).as_posix()
                    if path.suffix == '.html':
                        page = Loads()
                        page.feed(path.read_text())
                        urls = page.urls + [u for script in page.scripts for u in quoted_paths(script)]
                    elif path.suffix == '.css':
                        urls = imports(path.read_text())
                    elif path.suffix in ('.js', '.mjs') and not name.startswith((*site.NOT_SITE_CODE, 'tools/')):
                        urls = quoted_paths(path.read_text())
                    else:
                        continue
                    for url in filter(local_asset, urls):
                        checked[tree] += 1
                        self.assertTrue(has_token(url), f'{name}: {url}')
            # 40-odd pages each load theme.js, analytics.js and v2.css; v2.css imports 36 sheets.
            self.assertGreater(checked[root], 200)
            self.assertGreaterEqual(checked[demo], 4)
            self.assertIn("@import url('/assets/chrome.css?v=0123456789ab')", (root / 'assets/v2.css').read_text())
            # The web demo loads both engine scripts `async`, found by id (#5700): versioned all the same.
            for engine in (r'filament/filament\.js', r'sceneview\.js'):
                self.assertRegex((demo / 'index.html').read_text(), r'<script src="/?js/' + engine + r'\?v=0123456789ab" async id="')
            for path, before in untouched.items():
                self.assertEqual(path.read_bytes(), before, path)
            # script.js leaves the theme to theme.js when a page loads it: its check must still match.
            theme = re.compile(re.search(r'return /(.+?)/\.test\(', (root / 'script.js').read_text())[1])
            for page in root.rglob('*.html'):
                html = page.read_text()
                if 'src="script.js' in html and '/assets/theme.js' in html:
                    srcs = re.findall(r'<script src="([^"]*theme\.js[^"]*)"', html)
                    self.assertTrue(any(theme.search(src) for src in srcs), page.name)
            self.assertEqual(site.version_tree(root, TOKEN) + site.version_tree(demo, TOKEN), 0)

    def test_deploy_run_also_versions_the_web_demo_it_copies_later(self):
        # docs.yml runs `python3 tools/prepare-site.py` with no argument, then copies samples/web-demo/site.
        page = '<script src="js/sceneview.js"></script>'
        with tempfile.TemporaryDirectory() as directory:
            checkout = Path(directory)
            for tree in ('website-static', 'samples/web-demo/site', 'other'):
                (checkout / tree).mkdir(parents=True)
                (checkout / tree / 'index.html').write_text(page)
            (checkout / 'gradle.properties').write_text('VERSION_NAME=9.8.7\n')
            def run(*args):
                subprocess.run(['python3', str(Path(__file__).with_name('prepare-site.py')), *args], cwd=checkout, check=True,
                               capture_output=True, env={**os.environ, 'GITHUB_STARS': '', 'GITHUB_SHA': TOKEN})
                return [(checkout / tree / 'index.html').read_text() == page for tree in ('website-static', 'samples/web-demo/site', 'other')]
            self.assertEqual(run(), [False, False, True])
            for tree in ('website-static', 'samples/web-demo/site'):
                self.assertEqual((checkout / tree / 'index.html').read_text(), f'<script src="js/sceneview.js?v={TOKEN}"></script>')
                (checkout / tree / 'index.html').write_text(page)
            # A run on another --source, like tools/test-home-journey.cjs's, leaves the checkout's trees alone.
            self.assertEqual(run('--source', 'other'), [True, True, False])


class ShareImageTests(unittest.TestCase):
    """The CDN and the social networks keep a share image per URL: the URL carries a hash of the image."""

    def test_share_images_carry_a_hash_of_the_file(self):
        card = b'\x89PNG card'
        digest = hashlib.sha256(card).hexdigest()[:12]
        page = ('<meta property="og:image" content="https://sceneview.dev/og-image.png">\n'
                '<meta property="og:image:alt" content="https://sceneview.dev/og-image.png">\n'
                '<meta name="twitter:image" content="https://sceneview.dev/og-image.png?v=old">\n'
                '<meta property="og:image" content="https://sceneview.dev/missing.png">\n'
                '<meta property="og:image" content="https://example.com/og-image.png">\n'
                '<img src="/og-image.png">')
        with tempfile.TemporaryDirectory() as directory:
            # The deploy layout: the site and the web demo are two trees; the web demo's card is a file of the site.
            checkout = Path(directory)
            root, demo = checkout / 'website-static', checkout / 'web-demo-site'
            root.mkdir(); demo.mkdir()
            (root / 'og-image.png').write_bytes(card)
            (root / 'index.html').write_text(page)
            (demo / 'index.html').write_text(page)
            (checkout / 'gradle.properties').write_text('VERSION_NAME=9.8.7\n')
            (checkout / 'DEPRECATION.md').write_text('| `SceneViewSwift` | x | 4.68.0 |\n| SceneView Demo for iOS | x | 4.68.0 |\n')
            (checkout / 'libs.versions.toml').write_text('filamentWeb = "1.72.1"\n')
            with patch.dict(os.environ, {'GITHUB_STARS': ''}):
                site.prepare(root, checkout / 'gradle.properties', checkout / 'DEPRECATION.md', checkout / 'libs.versions.toml', demo, TOKEN)
            for html in (root / 'index.html', demo / 'index.html'):
                with self.subTest(page=str(html.relative_to(checkout))):
                    self.assertEqual(html.read_text(), page
                                     .replace('og:image" content="https://sceneview.dev/og-image.png"', f'og:image" content="https://sceneview.dev/og-image.png?v={digest}"')
                                     .replace('og-image.png?v=old', f'og-image.png?v={digest}'))
            # A second deploy of the same image keeps the URL; a new image is a new URL.
            site.version_tree(root, 'fedcba987654')
            self.assertIn(f'og-image.png?v={digest}"', (root / 'index.html').read_text())
            (root / 'og-image.png').write_bytes(card + b'!')
            site.version_tree(root, TOKEN)
            self.assertNotIn(digest, (root / 'index.html').read_text())

    def test_every_page_names_its_share_image_in_the_stamped_form(self):
        pages = [p for p in (REPO / 'website-static').rglob('*.html') if 'og:image"' in p.read_text(encoding='utf-8')]
        self.assertGreater(len(pages), 40)
        for page in pages + [REPO / 'samples/web-demo/site/index.html']:
            text = page.read_text(encoding='utf-8')
            for tag in re.findall(r'<meta\b[^>]*\b(?:property|name)="(?:og|twitter):image"[^>]*>', text):
                with self.subTest(page=str(page.relative_to(REPO)), tag=tag):
                    self.assertRegex(tag, site.SHARE_IMAGE)
                    self.assertTrue((REPO / 'website-static' / site.SHARE_IMAGE.search(tag)[2]).is_file())
            # The card's alt text says what the image shows, the same on every page that shares it.
            if 'content="https://sceneview.dev/og-image.png"' in text:
                for alt in re.findall(r'<meta (?:property="og:image:alt"|name="twitter:image:alt") content="([^"]*)"', text):
                    with self.subTest(page=str(page.relative_to(REPO)), alt=alt):
                        self.assertEqual(alt, 'Night Circuit: a concept car on a wet start grid under floodlights, rendered by SceneView Web')


if __name__ == '__main__':
    unittest.main()

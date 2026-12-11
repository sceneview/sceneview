"""Check that the docs hook versions the docs' own CSS and JS, without a browser or MkDocs install."""
import importlib.util
import os
from pathlib import Path
import re
import tempfile
import unittest
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('asset_versions', REPO / 'docs/hooks/asset_versions.py')
hook = importlib.util.module_from_spec(spec)
spec.loader.exec_module(hook)

SHA = 'c0ffee0123456789c0ffee0123456789c0ffee01'
TOKEN = SHA[:12]
# The head of a built docs page (quickstart/), as MkDocs Material and docs/overrides write it.
MATERIAL_PAGE = '''<head>
      <link rel="stylesheet" href="../assets/stylesheets/main.57a0d79d.min.css">
      <link rel="stylesheet" href="../assets/stylesheets/palette.fb2fffe2.min.css">
      <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
      <link rel="stylesheet" href="https://fonts.googleapis.com/css?family=Inter:300,400&display=fallback">
      <link rel="stylesheet" href="../stylesheets/extra.css">
  <script src="/assets/analytics.js"></script>
  <script src="/assets/theme.js"></script>
  <script>__md_scope=new URL("..",location),__md_hash=e=>[...e].reduce(((e,_)=>(e<<5)-e+_.charCodeAt(0)),0)</script>
</head><body>
<script src="/assets/site-data.js" defer></script>
<script src="/assets/sponsors-slot.js" defer></script>
<script id="__config" type="application/json">{"base": "/docs/", "search": "../assets/javascripts/workers/search.973d3a69.min.js"}</script>
<script src="../assets/javascripts/bundle.a5f9d56c.min.js"></script>
<pre><code>&lt;script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.79.0/sceneview-web.js"&gt;&lt;/script&gt;</code></pre>
</body>'''


class DocsAssetVersionTests(unittest.TestCase):
    """A docs page must not pair new HTML with the previous deploy's extra.css, chrome.css or theme.js."""

    def setUp(self):
        hook.token.cache_clear()
        patcher = patch.dict(os.environ, {'GITHUB_SHA': SHA})
        patcher.start()
        self.addCleanup(patcher.stop)
        self.addCleanup(hook.token.cache_clear)

    def test_the_docs_use_the_site_token(self):
        self.assertEqual(hook.token(), TOKEN)
        self.assertEqual(hook.token(), hook.site.asset_token())

    def test_page_versions_its_own_files_and_leaves_material_and_cdn_ones(self):
        out = hook.on_post_page(MATERIAL_PAGE, page=None, config={})
        for url in ['../stylesheets/extra.css', '/assets/analytics.js', '/assets/theme.js', '/assets/site-data.js', '/assets/sponsors-slot.js']:
            self.assertIn(f'"{url}?v={TOKEN}"', out)
        self.assertEqual(out.count('?v='), 5)
        for kept in ['main.57a0d79d.min.css"', 'palette.fb2fffe2.min.css"', 'bundle.a5f9d56c.min.js"', 'search.973d3a69.min.js"}',
                     'css?family=Inter:300,400&display=fallback"', 'new URL("..",location)', 'sceneview-web.js"&gt;']:
            self.assertIn(kept, out)

    def test_every_site_file_the_overrides_load_is_versioned(self):
        loaded = 0
        for template in (REPO / 'docs/overrides').rglob('*.html'):
            out = hook.on_post_page(template.read_text(encoding='utf-8'), page=None, config={})
            for tag in re.findall(r'<(?:script|link)\b[^>]*>', out):
                url = re.search(r'\s(?:src|href)="([^"{]+\.(?:css|js))(\?[^"]*)?"', tag)
                if url and not url[1].startswith(('http:', 'https:', '//')):
                    loaded += 1
                    self.assertEqual(url[2], f'?v={TOKEN}', f'{template.name}: {tag}')
        self.assertGreaterEqual(loaded, 4)  # theme.js, analytics.js, site-data.js, sponsors-slot.js

    def test_404_page_is_versioned_and_other_templates_are_left(self):
        link = '<link rel="stylesheet" href="/docs/stylesheets/extra.css">'
        self.assertIn(f'extra.css?v={TOKEN}', hook.on_post_template(link, template_name='404.html', config={}))
        self.assertEqual(hook.on_post_template(link, template_name='sitemap.xml', config={}), link)

    def test_extra_css_imports_the_versioned_site_sheets(self):
        with tempfile.TemporaryDirectory() as site_dir:
            extra = Path(site_dir) / 'stylesheets/extra.css'
            material = Path(site_dir) / 'assets/stylesheets/main.57a0d79d.min.css'
            extra.parent.mkdir(parents=True)
            material.parent.mkdir(parents=True)
            extra.write_text((REPO / 'docs/docs/stylesheets/extra.css').read_text(encoding='utf-8'), encoding='utf-8')
            material.write_text('@import url("https://fonts.googleapis.com/css?family=Inter");body{color:red}', encoding='utf-8')
            before = material.read_text(encoding='utf-8')
            hook.on_post_build(config={'site_dir': site_dir})
            text = extra.read_text(encoding='utf-8')
            self.assertIn(f'@import url("/assets/design-tokens.css?v={TOKEN}")', text)
            self.assertIn(f'@import url("/assets/chrome.css?v={TOKEN}")', text)
            self.assertNotRegex(text, r'@import url\("[^"?]+"\)')
            self.assertEqual(material.read_text(encoding='utf-8'), before)

    def test_mkdocs_runs_the_hook(self):
        hooks = re.search(r'^hooks:\n((?:  .*\n)+)', (REPO / 'docs/mkdocs.yml').read_text(encoding='utf-8'), re.M)
        self.assertIsNotNone(hooks)
        self.assertRegex(hooks[1], r'(?m)^  - hooks/asset_versions\.py$')


if __name__ == '__main__':
    unittest.main()

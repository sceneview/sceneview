"""Check release grouping and source-link repair without a browser or MkDocs install."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('markdown_pages', Path(__file__).resolve().parents[1] / 'docs/hooks/markdown_pages.py')
hook = importlib.util.module_from_spec(spec)
spec.loader.exec_module(hook)


class ChangelogTests(unittest.TestCase):
    def test_patch_releases_stay_together(self):
        pages = hook.changelog_pages('# Changelog\n\n## v4.69.7 — date\nA\n## v4.69.0 — date\nB\n## v4.68.0 — date\nC\n')
        self.assertEqual(set(pages), {'changelog.md', 'changelog/4.69.md', 'changelog/4.68.md'})
        self.assertIn('v4.69.7', pages['changelog/4.69.md'])
        self.assertIn('v4.69.0', pages['changelog/4.69.md'])
        self.assertNotIn('v4.68.0', pages['changelog/4.69.md'])
        self.assertNotIn('v4.69.7', pages['changelog.md'])

    def test_index_uses_latest_patch_date_and_summary(self):
        pages = hook.changelog_pages('## v4.69.7 — 2026-12-02\n### Fixed\n- **Fixed loading** across\n  Android and desktop. More detail.\n## v4.69.0 — 2026-11-30\n- Earlier change.\n')
        index = pages['changelog.md']
        self.assertIn('SceneView 4.69.x', index)
        self.assertIn('2026-12-02', index)
        self.assertIn('Fixed loading across Android and desktop.', index)
        self.assertNotIn('Earlier change', index)
        self.assertNotIn('More detail', index)

    def test_missing_historical_date_is_explicit(self):
        index = hook.changelog_pages('## 2.3.0\n- Updated rendering.\n')['changelog.md']
        self.assertIn('Date not recorded in release history', index)
        self.assertIn('Updated rendering.', index)

    def test_repository_links_and_external_links(self):
        pages = hook.changelog_pages('## v4.1.0\n[policy](DEPRECATION.md) [source](sceneview/src/main/Test.kt#L2) [web](https://example.com)\n')
        text = pages['changelog/4.1.md']
        self.assertIn('https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md', text)
        self.assertIn('https://github.com/sceneview/sceneview/blob/main/sceneview/src/main/Test.kt#L2', text)
        self.assertIn('[web](https://example.com)', text)

    def test_every_repository_release_is_retained_once(self):
        import re
        source = (Path(__file__).resolve().parents[1] / 'CHANGELOG.md').read_text()
        pages = hook.changelog_pages(source)
        headings = re.findall(r'^## (?:v)?\d+\.\d+.*$', source, re.M)
        output = '\n'.join(text for path, text in pages.items() if path != 'changelog.md')
        for heading in headings:
            self.assertEqual(output.count(heading+'\n'), source.count(heading+'\n'), heading)
        self.assertGreater(len(pages), 50)
        self.assertLess(len(pages['changelog.md']), 22000)


class PublicMarkdownTests(unittest.TestCase):
    def test_multi_column_tables_keep_markup_and_escape_labels(self):
        table = '<table class="comparison"><thead><tr><th>Target</th><th>Status &amp; support</th><th>Start here</th></tr></thead><tbody><tr><td>Web</td><td>Alpha</td><td><a href="/docs/quickstart-web/">Web quickstart</a></td></tr></tbody></table>'
        result = hook.label_table(table)
        self.assertIn('class="stacked-table comparison"', result)
        self.assertIn('data-label="Status &amp; support"', result)
        self.assertIn('<td data-label="Start here"><a href="/docs/quickstart-web/">Web quickstart</a>', result)
        self.assertEqual(result.count('class='), 1)

    def test_two_column_tables_keep_native_layout(self):
        table = '<table><tr><th>Name</th><th>Value</th></tr><tr><td>A</td><td>B</td></tr></table>'
        self.assertEqual(hook.label_table(table), table)

    def test_public_release_summaries_do_not_truncate_or_expose_agent_paths(self):
        source = '## v4.69.0 — 2026-12-02\n### Fixed\n- **Fixed loading** ' + 'extra detail ' * 60 + '.\n\n- Internal command: `.claude/scripts/private.py`.\n\n- #2612 P1 — Fixed camera framing.\n'
        pages = hook.changelog_pages(source)
        self.assertNotIn('.claude/', pages['changelog/4.69.md'])
        self.assertNotIn('#2612 P1', pages['changelog/4.69.md'])
        self.assertIn('Fixed loading.', pages['changelog.md'])
        self.assertNotIn('…', pages['changelog.md'])


if __name__ == '__main__':
    unittest.main()

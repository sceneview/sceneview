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
        self.assertLess(len(pages['changelog.md']), 15000)


if __name__ == '__main__':
    unittest.main()

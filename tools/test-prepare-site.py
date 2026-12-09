"""Build-time GitHub data must never depend on a visitor's browser."""
import importlib.util
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, MagicMock

spec = importlib.util.spec_from_file_location('prepare_site', Path(__file__).with_name('prepare-site.py'))
site = importlib.util.module_from_spec(spec)
spec.loader.exec_module(site)


class BuildDataTests(unittest.TestCase):
    def test_explicit_counts_and_invalid_values(self):
        for raw, expected in [('1301', '1.3k'), ('1310', '1.3k'), ('1397', '1.4k'), ('999', '999'), ('2000', '2k'), ('0', ''), ('', ''), ('<script>', ''), ('-3', '')]:
            with self.subTest(raw=raw), patch.dict(os.environ, {'GITHUB_STARS': raw}, clear=True), patch.object(site, 'urlopen') as api:
                self.assertEqual(site.github_stars(), expected)
                api.assert_not_called()

    def test_api_uses_optional_token_and_handles_failure(self):
        for token in ['', 'test-build-token']:
            response = MagicMock()
            response.__enter__.return_value.read.return_value = b'{"stargazers_count": 1376}'
            with patch.dict(os.environ, {'GITHUB_TOKEN': token}, clear=True), patch.object(site, 'urlopen', return_value=response) as api:
                self.assertEqual(site.github_stars(), '1.4k')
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


if __name__ == '__main__':
    unittest.main()

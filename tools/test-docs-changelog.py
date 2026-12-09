"""Check release grouping and source-link repair without a browser or MkDocs install."""
import importlib.util
from pathlib import Path
import re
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

    def test_internal_notes_are_not_highlights(self):
        pages = hook.changelog_pages('## v4.9.0 — 2026-12-02\n### Changed\n- Cache Robolectric jars in hosted CI so Maven Central rate limits stop failing jobs.\n- **The project\'s funding manifest is published.** Details.\n- **Load models faster.** Details.\n### Tests\n- **AR runs on an emulator.** Details.\n')
        text = pages['changelog/4.9.md']
        self.assertNotIn('Robolectric', text)
        self.assertNotIn('funding', text)
        self.assertNotIn('emulator', text)
        self.assertIn('Load models faster.', pages['changelog.md'])

    def test_release_process_notes_are_not_highlights(self):
        pages = hook.changelog_pages('## v4.6.0 — 2026-12-02\n- Play Store release deploy no longer blocked by AAB validation.\n- Adopted a towncrier-style fragment changelog.\n- A release that ships a breaking change can no longer be tagged as a patch.\n- Splats on the web (SplatNode, P2 of #123).\n')
        index = pages['changelog.md']
        self.assertNotIn('Play Store', index)
        self.assertIn('Splats on the web (SplatNode).', index)

    def test_scope_prefix_keeps_its_first_clause(self):
        long_rest = 'Rerun Record captures a dense point cloud (e.g. Pixel 9): ' + 'raw depth is kept where confident, ' * 10 + 'and saved.'
        pages = hook.changelog_pages('## v4.8.0 — 2026-12-02\n- **Demo (Android):** ' + long_rest + '\n')
        self.assertIn('Demo (Android): Rerun Record captures a dense point cloud (e.g. Pixel 9).', pages['changelog/4.8.md'])
        pages = hook.changelog_pages('## v4.7.0 — 2026-12-02\n- **Demo app**: a file now opens on a default layout. More.\n')
        self.assertIn('Demo app: a file now opens on a default layout.', pages['changelog/4.7.md'])
        # A release whose highlights are all demo changes does not lead the index with one of them.
        self.assertIn(hook.DEMO_ONLY, pages['changelog.md'])

    def test_undated_headings_take_the_github_release_date(self):
        pages = hook.changelog_pages('## 2.3.0\n- Updated rendering.\n')
        self.assertIn('- [SceneView 2.3.x](changelog/2.3.md) — 2025-04-19', pages['changelog.md'])
        self.assertIn('## 2.3.0 — 2025-04-19', pages['changelog/2.3.md'])
        self.assertIn('Updated rendering.', pages['changelog.md'])
        # A version with no known date shows none, rather than a placeholder sentence.
        index = hook.changelog_pages('## 1.9.0\n- Updated rendering.\n')['changelog.md']
        self.assertIn('- [SceneView 1.9.x](changelog/1.9.md)\n', index)
        self.assertNotIn('not recorded', index)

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
        # Headings keep their version and date; issue numbers are dropped from the public view.
        versions = re.findall(r'^## (v?\d+\.\d+(?:\.\d+)?)\b', source, re.M)
        output = '\n'.join(text for path, text in pages.items() if path != 'changelog.md')
        for version in versions:
            self.assertEqual(len(re.findall(r'^## ' + re.escape(version) + r'\b', output, re.M)),
                             len(re.findall(r'^## ' + re.escape(version) + r'\b', source, re.M)), version)
        self.assertNotRegex(output, r'#\d{3,}')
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

    def test_two_column_tables_stack_and_code_breaks_after_punctuation(self):
        table = '<table><tr><th>Name</th><th>Value</th></tr><tr><td><code>io.github.x</code></td><td>B</td></tr></table>'
        result = hook.label_table(table)
        self.assertIn('class="stacked-table"', result)
        self.assertIn('<td data-label="Value">B</td>', result)
        self.assertIn('<code>io.<wbr>github.<wbr>x</code>', result)

    def test_single_column_tables_keep_native_layout(self):
        table = '<table><tr><th>Name</th></tr><tr><td>A</td></tr></table>'
        self.assertEqual(hook.label_table(table), table)

    def test_public_release_summaries_do_not_truncate_or_expose_agent_paths(self):
        source = '## v4.69.0 — 2026-12-02\n### Fixed\n- **Fixed loading** ' + 'extra detail ' * 60 + '.\n\n- Internal command: `.claude/scripts/private.py`.\n\n- #2612 P1 — Fixed camera framing.\n'
        pages = hook.changelog_pages(source)
        self.assertNotIn('.claude/', pages['changelog/4.69.md'])
        self.assertNotIn('#2612 P1', pages['changelog/4.69.md'])
        self.assertIn('Fixed loading.', pages['changelog.md'])
        self.assertNotIn('…', pages['changelog.md'])


    def test_end_of_life_release_says_so_first(self):
        pages = hook.changelog_pages('# Changelog\n\n## v4.68.0 — 2026-11-11\n### Added\n- **TRELLIS.2 on Runware.** Detail.\n')
        self.assertIn('[end of life](end-of-life.md) at 4.68.0', pages['changelog.md'])
        self.assertNotIn('TRELLIS', pages['changelog.md'])
        self.assertIn('!!! note\n    Last release for SwiftUI', pages['changelog/4.68.md'])
        self.assertIn('](../end-of-life.md)', pages['changelog/4.68.md'])
        self.assertIn('TRELLIS.2 on Runware', pages['changelog/4.68.md'])


def real_pages():
    source = (Path(__file__).resolve().parents[1] / 'CHANGELOG.md').read_text()
    return hook.changelog_pages(source)


class PublicContentTests(unittest.TestCase):
    """What the generated pages must never say again, on synthetic notes and on the real CHANGELOG.md."""

    @classmethod
    def setUpClass(cls):
        cls.pages = real_pages()
        cls.text = '\n'.join(cls.pages.values())

    def test_commercial_notes_are_not_published(self):
        source = ('## v4.0.0 — 2026-04-12\n### New — MCP Gateway (Cloudflare Workers + Stripe)\n- Anonymous checkout: no login wall.\n'
                  '### Added\n- 4 plans: Free / Pro (€19) / Team (€49) / Enterprise.\n'
                  '- Updated Open Collective: logo, cover, tiers (Backer $10, Sponsor $50), 10 tags.\n'
                  '- Website: "Pricing" nav item now appears on every page.\n'
                  '- Track support purchase launches and pending payments.\n'
                  '- Load models faster on every device.\n')
        page = hook.changelog_pages(source)['changelog/4.0.md']
        for word in ('Stripe', 'checkout', '€', '$1', 'Pricing', 'purchase', 'payments', 'MCP Gateway'):
            self.assertNotIn(word, page)
        self.assertIn('Load models faster on every device.', page)
        self.assertNotRegex(self.text, r'Stripe|€|£|\$\s?\d|\bPricing\b|\bPro tier\b|mcp-gateway|MCP Gateway|\bpurchases?\b|\bpayments?\b|\bpaid[- ]tiers?\b|FREE_TOOLS')

    def test_unproven_brands_are_neutralized(self):
        # Companies are named only with public evidence (a checked store build, a public build file, a
        # Maven Central POM). Arte, Lascade and Forty rest on their teams' word; Lenskart ships Sceneform
        # Maintained and Safie's evidence is a conference talk, so the pages do not list them as users.
        source = ('## v4.79.0 — 2026-12-02\n### Changed\n'
                  '- README: Arte (Arte: 3D Art Gallery Studio) added to "Used in", confirmed by the team.\n'
                  '- README: Lascade (AR Measure Tape: SmartRuler) added to the apps confirmed by their team.\n'
                  '- Website: the home page now lists Wikiloc and Forty, confirmed by their teams.\n'
                  '- **Lenskart and Safie described by their actual proof.** Details.\n'
                  '- Website: GeneXus and TruVideo are listed from their Maven Central POMs.\n')
        page = hook.changelog_pages(source)['changelog/4.79.md']
        self.assertNotRegex(page, r'\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b')
        self.assertIn('GeneXus and TruVideo', page)
        self.assertNotRegex(self.text, r'\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b')

    def test_internal_tooling_is_not_published(self):
        self.assertNotRegex(self.text, r'(?i)CLAUDE\.md|AGENTS\.md|\bworktrees?\b|PostToolUse|Claim Gate|multi-agent|working method'
                                       r'|GitHub Secrets|Distribution certificate|provisioning profile|\$\{\{|device-QA|Marketplace clone'
                                       r'|visual revert|placeholder items|rebase[- ]rescue|Codex (?:CLI|delegat|prompt)|GA4|version bumper'
                                       r'|Dependabot|submission packet|scan replay bench')
        self.assertNotRegex(self.text, r'(?m)^### (?:Infrastructure|Follow-up|Tested|What\'s still in flight|Developer tooling)')
        source = ('## v4.0.0 — 2026-04-12\n### Follow-up issues filed during the rebase rescue\n- Port the dragon demo.\n'
                  '### Infrastructure\n- 21 GitHub Secrets configured.\n### Tested\n- Ran on a Pixel 9.\n'
                  '### Added\n- Removed 14 `PostToolUse` reminder hooks redundant with `CLAUDE.md`.\n- Load models faster on every device.\n')
        page = hook.changelog_pages(source)['changelog/4.0.md']
        for word in ('dragon', 'Secrets', 'Pixel 9', 'PostToolUse', '### Infrastructure', '### Tested'):
            self.assertNotIn(word, page)
        self.assertIn('Load models faster on every device.', page)

    def test_removed_references_leave_no_punctuation(self):
        h = hook.highlight
        self.assertEqual(h('- Fixed [#5313](u), [#5314](u), and [#5316](u): restarts no longer leak shared anchors.'),
                         'Fixed: restarts no longer leak shared anchors.')
        self.assertEqual(h('- Cache component instance handles on every access ([#1](u), [#2](u), part of [#4](u)).'),
                         'Cache component instance handles on every access.')
        self.assertEqual(h('- **Asset-pack module dropped** ([`c2fe9010`](https://github.com/sceneview/sceneview/commit/c2fe9010)) — 186 MB saved.'),
                         'Asset-pack module dropped — 186 MB saved.')
        self.assertEqual(h('- Thanks to @someone for [#820](u), [#821](u) and [#2574](u).'), 'Thanks to @someone for their contributions.')
        self.assertNotRegex(self.text, r',,|\(\s*[,;)]|\bpart of \)|\bFixed,|\(see \)|\bvia \)|\. —|\b[a-f0-9]{7,40}\b(?<=\d[a-f0-9]{6})(?=\))')

    def test_labels_join_their_detail_cleanly(self):
        h = hook.highlight
        self.assertEqual(h('- **`ModelNode.isEditable`** — `SideEffect` was resetting it.'), 'ModelNode.isEditable — `SideEffect` was resetting it.')
        self.assertEqual(h('- **A 3MF is an untrusted file**, and it is opened like one.'), 'A 3MF is an untrusted file, and it is opened like one.')
        self.assertEqual(h('- **All modules aligned to 3.3.0.** — sceneview, arsceneview.'), 'All modules aligned to 3.3.0 — sceneview, arsceneview.')
        self.assertEqual(h('- **[Android AR]** Fix `DepthMeshNode` never rendering.'), 'Android AR: Fix `DepthMeshNode` never rendering.')
        self.assertIn('for `.3mf`, `.glb` and `.gltf`', h('- The app is now an "Open with" target for `.3mf`, `.glb` and `.gltf` — prints open in 3D.'))
        self.assertIn('`com.google.ar.sceneform.*`', self.pages['changelog/3.0.md'])
        self.assertNotRegex(self.text, r'[a-z]\.(?:3mf|glb|gltf),|\b\w+\. \+ ')

    def test_public_wording(self):
        h = hook.highlight
        self.assertEqual(h('- **MultiModelDemo** — refonte from a carousel to a tabletop display.'),
                         'MultiModelDemo — redesigned from a carousel to a tabletop display.')
        self.assertEqual(h('- Website: open any 3D model from a link at sceneview.github.io/view.'),
                         'Website: open any 3D model from a link at sceneview.dev/view.')
        self.assertEqual(h('- **SceneView opens .3mf**, the format print flows emit, that nothing on Android or the web could view.'),
                         'SceneView opens .3mf, the format print flows emit.')
        self.assertNotRegex(self.text, r'refonte|sceneview\.github\.io/(?:view|open)|nothing on Android or the web could view|^- Android: add Spatial answer')

    def test_headings_keep_version_and_date_and_categories_merge(self):
        source = ('## v4.1.0 — iOS V1 honest + Android rendering uplift (2026-05-11)\n### New — Rerun\n- **Rerun bridge** streams AR frames.\n'
                  '### Fixed\n- Fixed a crash on resume.\n### New — Bridge\n- **Swift bridge** matches Kotlin.\n')
        page = hook.changelog_pages(source)['changelog/4.1.md']
        self.assertIn('## v4.1.0 — 2026-05-11\n', page)
        self.assertNotIn('honest', page)
        self.assertEqual(page.count('### New'), 1)
        self.assertIn('- Rerun bridge streams AR frames.\n- Swift bridge matches Kotlin.', page)
        self.assertNotRegex(self.text, r'(?m)^## v?\d+\.\d+\.\d+(?:-[\w.]+)? — (?!\d{4}-\d{2}-\d{2}$)')
        for page_text in self.pages.values():
            for release in re.split(r'(?m)^## ', page_text)[1:]:
                categories = re.findall(r'(?m)^### (.+)$', release)
                self.assertEqual(len(categories), len(set(categories)), release.splitlines()[0])

    def test_unpublished_and_missing_versions(self):
        self.assertIn('4.36.0 was never published; its changes first shipped in 4.37.0.', self.pages['changelog/4.36.md'])
        self.assertIn('3.1.0 was never published; its changes first shipped in 3.1.1.', self.pages['changelog/3.1.md'])
        self.assertRegex(self.pages['changelog.md'], r'4\.36\.x\]\(changelog/4\.36\.md\) — [\d-]+\n\n    Never published')
        # 3.2.0 is on GitHub but missing from CHANGELOG.md: the index links its release instead of leaving a gap.
        self.assertIn('[SceneView 3.2.x](https://github.com/sceneview/sceneview/releases/tag/v3.2.0) — 2026-03-20', self.pages['changelog.md'])
        self.assertNotIn('3.2.x', hook.changelog_pages('## v4.69.0 — 2026-11-18\n- Load models faster on every device.\n')['changelog.md'])
        self.assertNotIn('Date not recorded', self.text)

    def test_pages_carry_a_title_and_description(self):
        for path, page in self.pages.items():
            meta = re.match(r'---\ntitle: "([^"]+)"\ndescription: "([^"]+)"\n---\n', page)
            self.assertIsNotNone(meta, path)
            self.assertLessEqual(len(meta[2]), 200, path)
        self.assertIn('title: "SceneView 4.79.x release notes"', self.pages['changelog/4.79.md'])
        self.assertIn('title: "Changelog"', self.pages['changelog.md'])

    def test_index_summaries_prefer_library_changes_and_flag_breaking_releases(self):
        source = ('## v4.76.0 — 2026-11-26\n### Added\n- Demo: "Your team ships SceneView?" card on Home.\n'
                  '- **ModelNode warns** when two live nodes share one model instance.\n### Breaking\n- `isRendering` is removed.\n')
        index = hook.changelog_pages(source)['changelog.md']
        self.assertIn('ModelNode warns when two live nodes share one model instance. Includes breaking changes.', index)
        self.assertNotIn('Includes breaking', hook.changelog_pages('## v3.4.0 — 2026-03-26\n### Breaking fix\n- Orbit drag fixed.\n')['changelog.md'])
        index = self.pages['changelog.md']
        self.assertRegex(index, r'4\.38\.x\]\([^)]+\) — [\d-]+\n\n    [^\n]*Includes breaking changes\.')
        self.assertRegex(index, r'4\.76\.x\]\([^)]+\) — [\d-]+\n\n    ModelNode')
        self.assertNotRegex(index, r'\n    (?:Demo app|Demo):')
        self.assertIn('https://github.com/sceneview/sceneview/releases', index)
        self.assertNotIn('blob/main/CHANGELOG.md)', index)

    def test_public_pages_do_not_link_the_unrendered_changelog_file(self):
        # GitHub does not render CHANGELOG.md (too large); readers go to the docs pages or the GitHub releases.
        root = Path(__file__).resolve().parents[1]
        public = list((root / 'website-static').glob('*.html')) + list((root / 'docs/docs').rglob('*.md'))
        for path in public:
            self.assertNotIn('blob/main/CHANGELOG.md', path.read_text(), path)

    def test_no_stale_hand_written_changelog(self):
        # The hook generates docs/docs/changelog.md from CHANGELOG.md; a hand-written copy went stale at 3.3.0.
        self.assertFalse((Path(__file__).resolve().parents[1] / 'docs/docs/changelog.md').exists())

if __name__ == '__main__':
    unittest.main()

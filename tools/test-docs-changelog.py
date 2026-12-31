"""Check release grouping and source-link repair without a browser or MkDocs install."""
import contextlib
import importlib.util
import inspect
import io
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

    def test_old_pages_name_the_current_version(self):
        pages = hook.changelog_pages('## v4.10.0 — date\nA\n## v4.9.0 — date\nB\n## 2.3.0\nC\n')
        self.assertNotIn('old version', pages['changelog/4.10.md'])
        for minor in ('4.9', '2.3'):
            self.assertIn(f'SceneView {minor} is an old version.** The current version is {{{{ sceneview_version }}}}: '
                          '`io.github.sceneview:sceneview:{{ sceneview_version }}`', pages[f'changelog/{minor}.md'])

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
        pages = hook.changelog_pages('## 2.3.0\n- Updated the rendering pipeline.\n')
        # 2.3.1 to 2.3.5 are on GitHub Releases only: the index dates the group by 2.3.5 and says where they are.
        # The summary names the release it describes, since the date is the later patch's.
        self.assertIn('- [SceneView 2.3.x](changelog/2.3.md) — 2026-12-22\n\n    2.3.0: Updated the rendering pipeline. 2.3.1 to 2.3.5 are maintenance', pages['changelog.md'])
        self.assertIn('!!! note\n    2.3.1 to 2.3.5 are maintenance releases', pages['changelog/2.3.md'])
        self.assertIn('## [2.3.0](https://github.com/sceneview/sceneview/releases/tag/v2.3.0) — 2025-04-19', pages['changelog/2.3.md'])
        # A version with no known date shows none, rather than a placeholder sentence.
        index = hook.changelog_pages('## 1.9.0\n- Updated the rendering pipeline.\n')['changelog.md']
        self.assertIn('- [SceneView 1.9.x](changelog/1.9.md)\n', index)
        self.assertNotIn('not recorded', index)

    def test_repository_links_and_external_links(self):
        pages = hook.changelog_pages('## v4.1.0\nSee the [policy](DEPRECATION.md), the [source](sceneview/src/main/Test.kt#L2) and the [web](https://example.com) page.\n')
        text = pages['changelog/4.1.md']
        self.assertIn('https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md', text)
        self.assertIn('https://github.com/sceneview/sceneview/blob/main/sceneview/src/main/Test.kt#L2', text)
        self.assertIn('[web](https://example.com)', text)

    def test_every_repository_release_is_retained_once(self):
        import re
        source = (Path(__file__).resolve().parents[1] / 'CHANGELOG.md').read_text()
        pages = hook.changelog_pages(source)
        # Headings keep their version and date; issue numbers are dropped from the public view.
        # A heading that names another release than its notes (hook.RELABELED) is published under the right one.
        relabeled = source
        for heading, release in hook.RELABELED.items():
            self.assertIn(heading, source)
            relabeled = relabeled.replace(heading, release)
        versions = re.findall(r'^## (v?\d+\.\d+(?:\.\d+)?)\b', relabeled, re.M)
        output = '\n'.join(text for path, text in pages.items() if path != 'changelog.md')
        for version in versions:
            self.assertEqual(len(re.findall(r'^## \[?' + re.escape(version) + r'\b', output, re.M)),
                             len(re.findall(r'^## ' + re.escape(version) + r'\b', relabeled, re.M)), version)
        # 3.6: the notes GitHub Releases gives 3.6.1 are published as 3.6.1, and the page says what 3.6.2 fixed.
        self.assertIn('## [v3.6.1](https://github.com/sceneview/sceneview/releases/tag/v3.6.1) — 2026-04-03', pages['changelog/3.6.md'])
        self.assertIn('## [3.6.0](https://github.com/sceneview/sceneview/releases/tag/v3.6.0) — 2026-03-30', pages['changelog/3.6.md'])
        self.assertNotIn('v3.6.2]', pages['changelog/3.6.md'])
        self.assertIn('3.6.2 fixes a crash in `AugmentedFaceNode`', pages['changelog/3.6.md'])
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

    def test_file_extensions_do_not_break_after_their_leading_dot(self):
        table = '<table><tr><th>Format</th><th>Load</th></tr><tr><td><code>.usdz</code>, <code>.reality</code></td><td><code>ModelNode.load("fox.glb")</code></td></tr></table>'
        result = hook.label_table(table)
        self.assertIn('<code>.usdz</code>', result)
        self.assertIn('<code>.reality</code>', result)
        self.assertIn('<code>ModelNode.<wbr>load(<wbr>"fox.<wbr>glb")</code>', result)

    def test_single_column_tables_keep_native_layout(self):
        table = '<table><tr><th>Name</th></tr><tr><td>A</td></tr></table>'
        self.assertEqual(hook.label_table(table), table)

    def test_public_release_summaries_do_not_truncate_or_expose_agent_paths(self):
        source = '## v4.69.0 — 2026-12-02\n### Fixed\n- **Fixed loading on slow networks** ' + 'extra detail ' * 60 + '.\n\n- Internal command: `.claude/scripts/private.py`.\n\n- #2612 P1 — Fixed camera framing.\n'
        pages = hook.changelog_pages(source)
        self.assertNotIn('.claude/', pages['changelog/4.69.md'])
        self.assertNotIn('#2612 P1', pages['changelog/4.69.md'])
        self.assertIn('Fixed loading on slow networks.', pages['changelog.md'])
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
                  '- README: GeneXus and TruVideo are listed from their Maven Central POMs.\n')
        page = hook.changelog_pages(source)['changelog/4.79.md']
        self.assertNotRegex(page, r'\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b')
        self.assertIn('GeneXus and TruVideo', page)
        self.assertNotRegex(self.text, r'\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b')

    def test_internal_tooling_is_not_published(self):
        self.assertNotRegex(self.text, r'(?i)CLAUDE\.md|AGENTS\.md|\bworktrees?\b|PostToolUse|Claim Gate|multi-agent|working method'
                                       r'|GitHub secrets?\b|Distribution certificate|provisioning profile|\$\{\{|device-QA|Marketplace clone'
                                       r'|visual revert|placeholder items|rebase[- ]rescue|Codex (?:CLI|delegat|prompt)|GA4|version bumper'
                                       r'|Dependabot|submission packet|scan replay bench|_API_KEY\b[^.\n]*\bsecret|merge grader|agent jobs'
                                       r'|content gate|PR-review gate|self-hosted\b[^.\n]*\brunner|/issue-batch|\bpre-push\b|\bmutants?\b'
                                       r'|\bfork (?:PRs?|pull requests?)\b|\bQA pass\b|\[skip ci\]|\bThe gateway\b'
                                       r'|\.(?:cursor|windsurf)rules\b|copilot-instructions|automation-map|agent harness'
                                       r'|store listings?|(?<!Google )Play listing|App Review|release pipeline|changelog lint|npm token'
                                       r'|\bdetekt\b|\bBiome\b|AR replay QA runs|(?-i:Device QA)|Maestro 3D|zoom-QA|\bthis PR\b|pool AVD|emulator leg'
                                       r'|verified end-to-end|render (?:tests?|goldens?)|Auto-filed|missing-verdict|blocking verdict'
                                       r'|self-modification guard|android-tooling|android_cli_|mutation-tested|issue-form|stale-bot|simctl'
                                       r'|Cloudflare Worker|[Rr]epo guards|freshness guards|screenshots are captured|screenshot regression'
                                       r'|(?m:^- (?:Its|Relatedly|The same|The helper|The suite|Hardened the same)\b)')
        # Notes whose first sentence reads as public but whose text is about the maintainers' automation.
        for sentence in ('Claude now starts some work without being asked.', 'A dispatched review used to review the wrong code entirely.',
                         'The weekly community-metrics PR no longer carries `[skip ci]` in its commit subject.',
                         '`ARCORE_API_KEY` GitHub secret present', 'The merge grader was being loaded', 'Add pre-push quality gate script.',
                         '/issue-batch skill rewritten', 'self-hosted macOS runner', '24 mutants'):
            self.assertNotIn(sentence, self.text)
        h = hook.highlight
        self.assertIsNone(h('- Claude now starts some work without being asked. `issue-intake.yml` gains a\n  trigger on new issues.'))
        self.assertIsNone(h('- A dispatched review used to review the wrong code entirely. `actions/checkout` checked out main.'))
        self.assertIsNone(h('- The weekly community-metrics PR no longer carries `[skip ci]` in its commit subject. `CI Gate` is required.'))
        self.assertIsNone(h('- **The event-driven agent jobs now carry daily budgets.** Details.'))
        self.assertIsNone(h('- **Fork pull requests no longer route to the self-hosted macOS runner.** Details.'))
        self.assertIsNone(h('- **`.cursorrules` and `.github/copilot-instructions.md` handed Copilot a stale coordinate.** Details.'))
        # Store listings, release automation and notes that only continue the one before them.
        self.assertIsNone(h('- **Store listings**: the Play listing says what 3D Scan gives.'))
        self.assertIsNone(h('- Play listing: the promo video is now portrait.'))
        self.assertIsNone(h('- **Releases no longer use an npm token ([#5128](u)).** Trusted publishing only.'))
        self.assertIsNone(h('- **A blocking verdict now names its own cause.** The red check read `REVIEW_INCOMPLETE` and nothing else.'))
        self.assertIsNone(h('- Its `check_device` claimed "either `android` or `adb` is fine", then required `adb`.'))
        self.assertIsNone(h('- **The same gate could also pass while comparing no screenshot at all.** Details.'))
        # A library change keeps its highlight when its detail only says how it was checked.
        self.assertEqual(h('- **The build moved to Android Gradle Plugin 9.4.0.** Two bumps failed no matter how often Dependabot rebased.'),
                         'The build moved to Android Gradle Plugin 9.4.0.')
        self.assertIn('The build moved to Android Gradle Plugin 9.4.0 on Gradle 9.7.1.', self.pages['changelog/4.35.md'])
        self.assertIn('`sceneview-swift` SPM mirror retired in favor of monorepo-direct package resolution.', self.pages['changelog/4.4.md'])
        # A new public API stays, though its label is about QA: the page names the API, not the QA run.
        self.assertIn('`LocalARSessionProbe` lets one probe hand a recorded ARCore session to every `ARSceneView` below it and '
                      'watch its frames; `ARReplayProbe` counts the frames replayed and the anchors tracking, records the frame at '
                      'which the first plane tracked', self.pages['changelog/4.66.md'])
        self.assertNotIn('AR replay QA grades every demo on real checks.', self.pages['changelog/4.66.md'])
        # A highlight written for the page belongs to its release and label: another release with the same label
        # publishes its own words.
        self.assertEqual(h('- **API consistency polish ([#1844](u)).** Tier-2 Wave-4 follow-ups bundled:', '4.12.0'),
                         hook.HIGHLIGHTS[('4.12.0', 'API consistency polish')])
        self.assertEqual(h('- **API consistency polish.** `Node.scale` takes a `Float` everywhere.', '4.90.0'),
                         'API consistency polish. `Node.scale` takes a `Float` everywhere.')
        self.assertIsNone(h('- **AR replay QA grades every demo on real checks.** The demo QA uses it.', '4.90.0'))
        self.assertEqual(h('- **HitResultNode defaults to plane-only.** Caught by the device-QA pass; `ARScene.kt` updated.'),
                         'HitResultNode defaults to plane-only.')
        self.assertEqual(h('- `ViewNode.WindowManager.resume()` now arms the retry listener. It reddened the Render Tests workflow.'),
                         '`ViewNode.WindowManager.resume()` now arms the retry listener.')
        self.assertNotRegex(self.text, r'(?m)^### (?:Infrastructure|Follow-up|Tested|What\'s still in flight|Developer tooling)')
        source = ('## v4.0.0 — 2026-04-12\n### Follow-up issues filed during the rebase rescue\n- Port the dragon demo.\n'
                  '### Infrastructure\n- 21 GitHub Secrets configured.\n### Tested\n- Ran on a Pixel 9.\n'
                  '### Added\n- Removed 14 `PostToolUse` reminder hooks redundant with `CLAUDE.md`.\n- Load models faster on every device.\n')
        page = hook.changelog_pages(source)['changelog/4.0.md']
        for word in ('dragon', 'Secrets', 'Pixel 9', 'PostToolUse', '### Infrastructure', '### Tested'):
            self.assertNotIn(word, page)
        self.assertIn('Load models faster on every device.', page)

    def test_test_bench_and_other_apps_are_not_published(self):
        # Sentences a fresh read of sceneview.dev found on 2026-12-09: the maintainers' test bench, review
        # rounds, internal tools, AI sessions and the author's other apps.
        for sentence in ('Restored internal asset tooling', 'PhysicsDemo layout refined for Pixel 9 QA.', 'iOS demo `MARKETING_VERSION` blind spot.',
                         '186 MB on-disk repo cleanup', 'Removed a stale verification TODO', 'Tier-2 Wave 4 security review',
                         'feedback-worker: closed security + correctness blockers from review', 'iOS QA mode deep-link arg.',
                         'feedback-worker: minor cleanups deferred from the hardening review.', 'lower-priority review follow-ups.',
                         'Post-merge Tier-2 review follow-up', 'Sprint-1 placement UX kit', '(Pixel 9 device review)',
                         '`qa_mode` now actually freezes auto-rotation.', '`multi-model` is deliberately NOT in the iOS set.',
                         'future AI sessions do not know exists', 'derives `autoAnimate` from QA mode',
                         'A release whose PR auto-merges is now always tagged.', 'One QA state-pin extra instead of two.',
                         'A QA launch (`--ez qa_mode true`)', 'with `DESIGN.md`.', 'Stale counts on the marketing surfaces.',
                         '"Scene ready" in QA mode.', 'as in ARMV.', 'AR replay QA grades every demo on real checks.',
                         'Demo app (SV QA build)', '(a 246 cm sofa in Will It Fit)', 'submitted for App Store review'):
            self.assertNotIn(sentence, self.text)
        self.assertNotRegex(self.text, r'\bQA\b|qa_mode|qaMode|\bSprint-\d|\bTier-\d|(?i:review follow-ups?\b|review[- ]nits?|hardening review)'
                                       r'|feedback-worker|DESIGN\.md|MARKETING_VERSION|\bTODO\b|(?i:auto-merg)|marketing surfaces?'
                                       r'|AI sessions?|\bARMV\b|Will It Fit|internal asset tooling')
        # The change a bench aside qualifies still publishes.
        self.assertIn('- `DimensionMarks`: the width tag stands in front of its line by half a tag, like the depth tag beside its own, '
                      'so a tag turned to a camera off to the side no longer swings into the box and gets cut.\n', self.pages['changelog/4.79.md'])
        self.assertIn('- iOS: the estimated AR placement stands at least 0.6 of its reach ahead.\n', self.pages['changelog/4.64.md'])
        self.assertIn('no longer flips the model fully upside-down when an orbit drag is carried past the top or bottom pole.\n',
                      self.pages['changelog/4.19.md'])
        self.assertIn('now document the placement UX kit — `PlaneDiscoveryGuide`', self.pages['changelog/4.19.md'])
        self.assertIn('against five privacy / misuse / threading regressions: `ARSceneView(playbackDatasetUri = …)`', self.pages['changelog/4.11.md'])
        self.assertIn('and the per-platform status.\n', self.pages['changelog/4.27.md'])
        self.assertIn('whose AR coaching kept running after the session had already failed.\n', self.pages['changelog/4.35.md'])
        self.assertIn('was raised (0.28 → 0.45) — the grounded-vs-floating contrast', self.pages['changelog/4.26.md'])
        self.assertIn('`SceneView(onFrame = …)` now fires only for frames that actually reached the surface', self.pages['changelog/4.35.md'])
        h = hook.highlight
        # The bench and review rounds in the published sentence: an aside goes, a subject drops the note.
        self.assertEqual(h('- Fixed the orbit drag past the pole (Pixel 9 device review).'), 'Fixed the orbit drag past the pole.')
        self.assertEqual(h('- **iOS: placement stands 0.6 of its reach ahead, as in ARMV ([#1](u)).** Details.'),
                         'iOS: placement stands 0.6 of its reach ahead.')
        self.assertEqual(h('- `DimensionMarks`: the width tag no longer gets cut (a 246 cm sofa in Will It Fit).'),
                         '`DimensionMarks`: the width tag no longer gets cut.')
        self.assertEqual(h('- Fixed the demo screens whose text sat under the system bars; aligned the palette with `DESIGN.md`.'),
                         'Fixed the demo screens whose text sat under the system bars.')
        self.assertEqual(h('- `sceneview-compose` is now documented in the agent skill — a module future AI sessions do not know exists.'),
                         '`sceneview-compose` is now documented in the agent skill.')
        self.assertEqual(h('- `arsceneview`: harden `ARRecorder` against five regressions surfaced by Tier-2 Wave 4 security review: '
                           '`playbackDatasetUri` allowlists `content://`.'),
                         '`arsceneview`: harden `ARRecorder` against five regressions: `playbackDatasetUri` allowlists `content://`.')
        self.assertEqual(h('- The shadow floor was raised (0.28 → 0.45) after on-device QA measured the pool near-invisible — it now reads.'),
                         'The shadow floor was raised (0.28 → 0.45) — it now reads.')
        self.assertEqual(h('- llms.txt now documents the Sprint-1 placement UX kit.'), 'llms.txt now documents the placement UX kit.')
        for note in ('- **`qa_mode` now actually freezes auto-rotation.** Details.', '- **iOS QA mode deep-link arg.** Details.',
                     '- **One QA state-pin extra instead of two ([#3455](u)).**', '- PhysicsDemo layout refined for Pixel 9 QA',
                     '- Review-nit follow-ups from the perf PRs.',
                     '- Post-merge Tier-2 review follow-up for the new `renderQuality`: fixed a line.',
                     '- **`DESIGN.md` now prescribes Material 3 and Apple HIG instead of a house look.** Details.',
                     # Internal tools, anywhere in the note.
                     '- feedback-worker: minor cleanups deferred from the hardening review.',
                     '- **Upload cap enforced.** The feedback-worker now checks `Content-Length`.',
                     '- **iOS demo `MARKETING_VERSION` blind spot** ([`04e75ad5`](u)) — `sync-versions.sh` covers it.',
                     '- **A release whose PR auto-merges is now always tagged ([#3361](u)).** GitHub skips the event.',
                     '- **Disabled asset-pack module dropped** ([`c2fe9010`](u)) — 186 MB on-disk repo cleanup. Still tracked in git.',
                     '- Restored internal asset tooling (glTF geometry checker, KTX2/meshopt asset pass) removed in #5381.',
                     '- **Demo app (SV QA build): an "AR Recording" launcher shortcut ([#5049](u)).** The store app is unchanged.',
                     '- **`multi-model` is deliberately NOT in the iOS set**, a divergence. An App Store capture build has no key.',
                     '- Removed a stale verification TODO in the Android demo.', '- **Stale counts on the marketing surfaces.** Details.',
                     '- The macOS demo is submitted for App Store review on every release.'):
            self.assertIsNone(h(note), note)
        # Cutting a bench aside never clears the maintainer detail the rest of the sentence carries.
        self.assertIsNone(h('- `feedback_stitch_mandatory.md` memory rule rewritten to drop Google Stitch as the\n  mandated UI source — '
                            'reference-driven + `DESIGN.md` tokens is the new SceneView demo workflow.'))
        self.assertNotIn('feedback_stitch_mandatory', self.text)
        # A TODO deep in a note's detail is not the note's subject.
        self.assertEqual(h('- **The docs no longer promise a camera mode the SDK cannot honor.** A `TODO(#1049)` went with it.'),
                         'The docs no longer promise a camera mode the SDK cannot honor.')

    def test_tests_and_bench_findings_are_not_published(self):
        # Test classes and counts, the maintainers' emulator, the QA state pin, the store screenshot compositor and a
        # build "you signed off" are the bench, not the release (independent review, 2026-12-09).
        for sentence in ('`testSearchReturnsResults`', 'Feedback (FeedbackContextTest)', '`DeepLinkRouterTest.kt` updated',
                         'reproducible in-repo', 'the last build you signed off', 'store build can no longer be pinned',
                         'The AR screenshot now shows the app', 'refused frames after the home hero loads are the emulator',
                         '89 unit tests for MCP validator', '834 tests across all tools.', '(590 tests)', '2360 tests across 98 suites',
                         'Add 63 KMP tests', 'Fix 8 MCP test regressions', 'Severity: moderate (CVSS 6.1).', 'in the same set',
                         'What the check does not cover', 'Package name `io.github.sceneview.demo` matches the Cloud Console',
                         '`AndroidManifest.xml` carries'):
            self.assertNotIn(sentence, self.text)
        self.assertIn('\n- MCP v3.4.9: `create_3d_artifact` tool.\n', self.pages['changelog/3.4.md'])
        self.assertIn('\n- Updated MCP tool count: 22 → 26 tools.\n', self.pages['changelog/3.6.md'])
        self.assertIn('the iOS entity-drag delta bug, and a new Engine-backed test tier that pins the transform caches',
                      self.pages['changelog/4.17.md'])
        h = hook.highlight
        self.assertEqual(h('- Fixed the pose write and the drag delta (`NodeSmoothFollowTest` pins it).'),
                         'Fixed the pose write and the drag delta.')
        self.assertEqual(h('- MCP v3.4.9: `create_3d_artifact` tool (590 tests).'), 'MCP v3.4.9: `create_3d_artifact` tool.')
        self.assertEqual(h('- Updated the MCP tool count: 22 → 26 tools, 2360 tests across 98 suites.'),
                         'Updated the MCP tool count: 22 → 26 tools.')
        for note in ('- iOS: `testSearchReturnsResults` hit the live Sketchfab API.', '- `LargeModelLoadTest` no longer fails on timing.',
                     '- **Feedback (FeedbackContextTest):** fix stale KDoc mentioning the removed `route` key.', '- 834 tests across all tools.',
                     '- **The demo tells you what changed since the last build *you* signed off.** Details.',
                     '- **The grass-prim strip is now reproducible in-repo.** Details.',
                     '- **Demo cold start: the refused frames are the emulator, not the helmet.** Details.',
                     '- **The store build can no longer be pinned to a state.** The seam (`--es qa_state <id>`) is gone.',
                     '- **The AR screenshot now shows the app.** It is composited by `compose.py` from a capture.',
                     '- A flaky search test could fail unrelated PRs on a transient TLS error.',
                     '- `postcss` bumped to 8.5.14 in the same set — resolves an XSS.',
                     '- **What the check does not cover:** indices stored in a `data:` buffer.'):
            self.assertIsNone(h(note), note)
        # What only the detail says does not drop the note: "in-repo", a test class, the emulator it was checked on.
        self.assertEqual(h('- **`ModelNode.centerOrigin` aligns the bounding box with the origin.** The in-repo demos passed a no-op.'),
                         '`ModelNode.centerOrigin` aligns the bounding box with the origin.')
        self.assertEqual(h('- **Snackbars no longer overlap the bottom navigation.** `DemoScaffoldTest` covers it on `emulator-5554`.'),
                         'Snackbars no longer overlap the bottom navigation.')
        self.assertIn('\n- Android demo snackbars no longer overlap the bottom navigation.', self.pages['changelog/4.33.md'])
        self.assertEqual(h('- Demo app: the tabs no longer hang offline or on the emulator.'),
                         'Demo app: the tabs no longer hang offline or on the emulator.')
        page = hook.changelog_pages('## v4.3.6 — 2026-05-15\n\nInvestigation confirmed every surface is healthy:\n'
                                    '- `Config.CloudAnchorMode.ENABLED` is set in `sessionConfiguration`\n\n### Changed\n\n'
                                    '- Cloud Anchor errors now name the API restriction that refused them.\n'
                                    '### Security — `fast-xml-parser` bumped via npm overrides ([Dependabot alert #139](u))\n\n'
                                    '- **Severity**: moderate (CVSS 6.1).\n')['changelog/4.3.md']
        self.assertNotIn('CloudAnchorMode', page)
        self.assertNotIn('Severity', page)
        self.assertIn('- Cloud Anchor errors now name the API restriction that refused them.', page)

    def test_website_and_design_notes_are_not_published(self):
        # /docs/changelog/4.79/ read as a log of the demo app and the website (visual review, 2026-12-09): a named
        # look in typefaces and palette names, the playground's header in pixels, a flash in milliseconds, a stale
        # "/demos/ redirects to the playground", and "Fixed:" under "### Fixed".
        page = self.pages['changelog/4.79.md']
        for sentence in ('Atelier', 'Newsreader', 'ink primary actions', 'cobalt', 'sceneview.dev playground', '570 px', '~85 ms',
                         '/demos/', 'Fixed: collaborative'):
            self.assertNotIn(sentence, page)
        for line in ('\n- Demo: a new look.\n',
                     '- Demo app: the launcher icon keeps its cube on a blue background, in light and dark, so it no longer fades into '
                     'a light home screen.\n',
                     '- Demo: switching from AR View to Showcase no longer flashes the light window background; the incoming tab starts '
                     'fading in halfway through the outgoing fade.\n',
                     '\n### Fixed\n\n- Demo: when the ARCore availability lookup fails',
                     '\n- Collaborative-session restarts no longer leak shared anchors, forget per-node counters, or accept stale node '
                     'mutations.\n',
                     '- Record `PlacementScene` AR sessions by passing a `SceneRecorder` surface mirrorer',
                     '- Android now releases scenes and other Filament resources when Compose abandons a composition'):
            self.assertIn(line, page)
        # Across every release: nothing on how the website looks, no design jargon in a demo app or website note.
        self.assertNotRegex(self.text, r'(?i)hero film|\bbrand mark\b|touch icons?|adoption section|logo ticker')
        self.assertNotRegex(self.text, r'\bcobalt\b|\bNewsreader\b|for ~\d+ ms|design tokens|color roles|state layers|motion-handover')
        self.assertNotRegex(self.text, r'(?m)^- (?:Demo|Website)\b[^\n]*\d ?px\b')
        for minor, sentence in (('4.77', 'Rebuild the static website'), ('4.77', 'Fit the website\'s dragon'),
                                ('4.77', 'eight-model Playground gallery'), ('4.77', 'Keep the dragon canvas'),
                                ('4.77', 'Shopify 3D landing page'), ('4.67', 'The website home page follows Material 3'),
                                ('4.58', 'The website\'s home hero film'), ('4.57', 'home hero is a night circuit'), ('4.7', 'model picker'),
                                ('3.6', 'Removed Three.js'), ('3.6', 'demo pages crashing'), ('3.3', 'CSS-only animation with fade edges'),
                                ('4.52', 'its stage is in the design tokens')):
            self.assertNotIn(sentence, self.pages[f'changelog/{minor}.md'], sentence)
        # What a note says about the SDK, its apps, its docs or a tool a developer uses on the web (the web SDK, its
        # viewer, /view, /open, /rerun, the docs routes, snippets, the MCP server) stays, website or not.
        for minor, line in (('4.57', '- A catalog of 61 real products at real size, on the website and in the Android demo.\n'),
                            ('3.5', '- Fixed CDN versions in README (1.2.0 → 3.5.1) and website (1.4.0 → 3.5.1).\n'),
                            ('4.54', '- Website and README: a sponsors page lists the sponsor tiers.\n'),
                            ('4.64', '- Docs and website drop unsourced figures and stale facts.\n'),
                            ('4.58', '- Website and docs: a calmer top bar and smoother scroll on the home page.\n'),
                            ('4.64', 'and a clear "not scanned yet" look.\n'),
                            ('4.35', '- The hosted MCP server has a permanent address of its own — `https://mcp.sceneview.dev/mcp`'),
                            ('4.38', 'the [migration guide](https://sceneview.github.io/migration/) lists them'),
                            ('4.78', "- Bring back the website's demo and reference pages that had turned into redirects: the 3D viewer"),
                            ('4.57', '- Website: every model on `/view` stands in a lit photo studio.\n'),
                            ('4.57', '- Website: a recording hosted elsewhere opens on the AR session page.\n'),
                            ('4.57', "- Website: the AR session page's header keeps its buttons on screen.\n"),
                            ('4.56', "- Website: the AR session page opens the apps' recordings with the matching Rerun viewer.\n"),
                            ('4.53', "- The website's model viewers tone-map with Filmic, like Android and the Kotlin/JS bundle.\n"),
                            ('4.44', "- The playground's iOS snippets now compile against SceneViewSwift.\n"),
                            ('4.35', '- `sceneview.dev/open` renders a printable model instead of dead-ending on it.\n'),
                            ('4.6', '- sceneview.github.io/docs/ and /api/ no longer serve the landing page.\n'),
                            ('4.0', '- `https://sceneview.dev/open/?demo=<id>` resolves to the published Play Store / App Store apps'),
                            ('4.0', '- Playground: new "AR Debug (Rerun)" example in the `ar-spatial` category.\n'),
                            ('3.6', '- Fixed sceneview.js version mismatch (runtime 1.5.0 → 3.6.0).\n'),
                            ('3.6', '- Improved synthetic IBL fallback lighting for Claude Artifacts.\n'),
                            ('4.49', '- Demo app: the loading cover now hands over to a demo\'s first rendered frame in 150 ms instead of 350 ms.\n'),
                            ('4.61', 'every depth image a Pixel 4a stamps a hair after its camera frame.\n'),
                            ('4.77', '- Demo app: Catch the flyers becomes a blue butterfly garden.\n'),
                            ('4.11', '\n- Cross-platform parity table in `cheatsheet-ios.md`'),
                            ('4.0', '- `MaterialLoader.createUnlitColorInstance(color)`.\n'),
                            ('4.35', '- SceneView opens `.3mf` — the format AI print flows emit.\n'),
                            ('4.58', '- Android AR: `ARSceneView` now draws every detected surface, not only the one in the center of the screen.\n')):
            self.assertIn(line, self.pages[f'changelog/{minor}.md'], line)
        h = hook.highlight
        # The website's presentation: its subject is the website, or it names the website and nothing else.
        for note in ('- sceneview.dev playground: a shorter header (it started at 570 px, now 360 px).',
                     '- **Website: Shopify 3D landing page ([#1](u)).** Details.', '- Rebuild the static website around Home and Docs.',
                     "- Fit the website's dragon against its animation envelope.", '- Use the blue prism brand mark across the main website.',
                     '- Website: the home page hero is calmer.', '- Refreshed sceneview.dev with Android and iOS badges.',
                     "- Bring back the website's hero film on Android phones.", '- Use the new logo across the docs site.',
                     '- Fixed two demo pages that crashed on the website.', '- Website: the model-viewer fallback is gone.',
                     '- Website: a new hero for demo galleries and Android badges.', '- Website: the playground/docs tab bar is calmer.',
                     '- Keep the dragon canvas and controls in separate rows, including a 440 px mobile canvas.'):
            self.assertIsNone(h(note), note)
        for note in ('- Website and README: a sponsors page lists the tiers.', '- A catalog of real products, on the website and in the Android demo.',
                     '- Orbit drag now stops at the [poles](https://sceneview.dev/camera/).', '- Website and docs: a calmer top bar on the home page.',
                     '- Docs and website: a calmer top bar.', '- Website and docs headers are calmer.', '- Website & README headers are calmer.',
                     '- Website, README: the install links work again.', '- iOS website links open the App Store.',
                     '- Website: open any 3D model from a link at `sceneview.dev/view`.', '- Website: `/rerun/?url=` opens a hosted recording.',
                     "- Website: `sceneview-web`'s `DEFAULT_SKYBOX_URL` resolves.", '- Website: sceneview.js 3.6.0 loads on every page.',
                     '- Website: SceneView Web loads faster.', '- Website: `<scene-view>` tags load lazily.', '- Website: the viewer opens any glTF.',
                     '- Website: embeds keep their aspect ratio.', '- Website: the AR session page opens hosted recordings.',
                     '- Website: the MCP server answers again.', '- Website: llms.txt lists every page.', '- Website: the snippets compile.',
                     '- Website: every code tab copies.', '- Playground: a new example in the AR category.',
                     '- Website: links to an older API reference version keep working.',
                     '- Website: models in Claude Artifacts get a fallback light.',
                     '- sceneview.github.io/docs/ and /api/ no longer serve the landing page.'):
            self.assertEqual(h(note), note[2:], note)
        self.assertFalse(hook.website('Models stream from `https://cdn.sceneview.dev` again.'))
        # Design detail goes from a demo app or website note; its change, code spans, defaults and bounds stay.
        for note, expected in (('- Demo: the tab no longer flashes for ~85 ms; the incoming tab fades in.',
                                'Demo: the tab no longer flashes; the incoming tab fades in.'),
                               ('- Demo: the splash no longer flickers for about 85 ms.', 'Demo: the splash no longer flickers.'),
                               ('- Demo: the splash no longer flickers for up to 2 ms.', 'Demo: the splash no longer flickers.'),
                               ("- Website: the AR session page's header keeps its buttons on screen between 601 and 720 px.",
                                "Website: the AR session page's header keeps its buttons on screen."),
                               ('- Demo app: the cover hands over in 150 ms instead of 350 ms (new `motion-handover` token).',
                                'Demo app: the cover hands over in 150 ms instead of 350 ms.'),
                               ('- Demo: the Settings sheet opens from the toolbar — ink actions on paper.',
                                'Demo: the Settings sheet opens from the toolbar.'),
                               ('- Demo: new "Atelier" look — ink primary actions on paper, Newsreader display titles (downloadable fonts).',
                                'Demo: a new look.'),
                               ('- Demo app: the icon sits on a SceneView cobalt background.', 'Demo app: the icon sits on a blue background.'),
                               ('- Demo app: the butterflies are cobalt blue.', 'Demo app: the butterflies are blue.')):
            self.assertEqual(h(note), expected, note)
        for note in ('- Demo app: titles use Newsreader.', '- Demo app: buttons follow the color roles.', '- Demo app: buttons show state layers.',
                     '- Demo app: the menu is set in a new typeface.'):
            self.assertIsNone(h(note), note)
        for note in ('- `TextNode`: `fontSize` is in px, 64 px by default.', '- `CameraGestureDetector` treats a move under 8 px as a tap.',
                     '- The hosted MCP server no longer needs an `Authorization` token.', '- `TextNode` accepts custom typefaces.',
                     '- `EnvironmentLoader` gains a "Studio" style preset.', '- Drawing: strokes use `androidx.ink` brushes.',
                     '- `CameraGestureDetector` treats a short move (under 8 px) as a tap.', '- `ARSession` waits for 300 ms after a resume.',
                     '- Demo app: strokes use `androidx.ink` brushes.', '- Demo app: sign-in no longer needs an `Authorization` token.',
                     '- Demo app: `Color.cobalt` tints the selected card.', '- Demo app: Inter-app links open the right demo.',
                     '- Demo app (phones under 600 dp): the picker fits on one screen.',
                     '- Demo app: the shutter waits for focus (default 250 ms).', '- Demo app: labels keep their size (minimum 12 dp).'):
            self.assertEqual(h(note), note[2:], note)
        # A "### Website" section is the website's, except its notes on a tool a developer uses; a prefix that repeats
        # its section's title goes, and the next word takes a capital only when it is a plain lower-case word.
        page = hook.changelog_pages('## v3.6.0 — 2026-03-26\n### Website\n- Removed Three.js from every page.\n'
                                    '- CSS-only animation with fade edges.\n- Fixed sceneview.js version mismatch.\n### Fixed\n'
                                    '- Fixed [#1](u), [#2](u): restarts no longer leak shared anchors.\n- Fix: the orbit drag stops at the poles.\n'
                                    '- Fixed: iOS demo keeps its anchors.\n- Fixed: llms.txt lists every page.\n- Fixed: glTF models load again.\n'
                                    '- Fixed: npm installs resolve.\n- Fixed: sceneview-web loads again.\n'
                                    '### Changed\n- Fix: `dispose()` frees the engine.\n### Docs\n- docs: a parity table maps the AR surfaces to iOS.\n'
                                    )['changelog/3.6.md']
        self.assertNotIn('Three.js', page)
        self.assertNotIn('CSS-only', page)
        for line in ('\n- Fixed sceneview.js version mismatch.\n', '\n- Restarts no longer leak shared anchors.\n',
                     '\n- The orbit drag stops at the poles.\n', '\n- iOS demo keeps its anchors.\n', '\n- llms.txt lists every page.\n',
                     '\n- glTF models load again.\n', '\n- npm installs resolve.\n', '\n- sceneview-web loads again.\n',
                     '\n- Fix: `dispose()` frees the engine.\n', '\n- A parity table maps the AR surfaces to iOS.\n'):
            self.assertIn(line, page)

    def test_website_rule_reads_prose_and_keeps_library_privacy_and_docs(self):
        # Second review of #5626: an address in a code span or next to an API name, a note without a scope, privacy
        # and a docs note in a "### Website" section are not the website's presentation.
        h = hook.highlight
        for note in ('- `DEFAULT_IBL_URL` now points at `https://sceneview.dev/assets/environments/neutral_ibl.ktx`.',
                     '- `ModelLoader` follows the redirect from sceneview.github.io.',
                     '- Camera gestures treat a move under 8 px as a tap.', '- Text nodes accept custom typefaces.',
                     '- Web: the canvas is 300 px tall by default.', '- Tracking pauses for 300 ms after a resume.',
                     '- Website: the privacy policy says what the SDK collects.', '- Website: cookie consent is asked once.',
                     '- The demo telemetry stays off until you turn it on on the website.'):
            self.assertEqual(h(note), note[2:], note)
        for note in ('- Old links to sceneview.github.io open the home page.', '- Paid support is listed on the teams page.',
                     '- Demo app: titles use Geist.', '- Keep the dragon canvas and scene controls in separate rows.'):
            self.assertIsNone(h(note), note)
        for sentence in ('The codelabs on sceneview.dev compile.', 'KDoc on sceneview.dev lists every parameter.',
                         'The website and React Native samples agree.', 'The website and Flutter plugin agree.',
                         'The sceneview.dev/embed page keeps its frame.', 'The sceneview.dev/preview page keeps its frame.'):
            self.assertFalse(hook.website(sentence), sentence)
        # A named look or theme is a new one, with the article the sentence already has; cobalt in any spelling is blue.
        for note, expected in (('- Demo app: the settings offer a new "Atelier" look.', 'Demo app: the settings offer a new look.'),
                               ('- Demo app: A new "Atelier" look ships.', 'Demo app: A new look ships.'),
                               ('- Demo app: a "Night" theme joins the settings.', 'Demo app: a theme joins the settings.'),
                               ('- Demo app: the "Dark" theme is the default.', 'Demo app: the theme is the default.'),
                               ('- Demo app: a calmer "Atelier" look.', 'Demo app: a calmer look.'),
                               ('- Demo app: its "Atelier" look is calmer.', 'Demo app: its look is calmer.'),
                               ('- Demo app: the icon is Cobalt blue.', 'Demo app: the icon is blue.'),
                               ('- Demo: new "Atelier" look — ink primary actions on paper.', 'Demo: a new look.'),
                               ('- Demo app: the icon is cobalt-blue.', 'Demo app: the icon is blue.'),
                               ('- Demo app: Cobalt tints the cards.', 'Demo app: blue tints the cards.'),
                               ('- **Demo app.** Cobalt tints the cards.', 'Demo app. Blue tints the cards.'),
                               ('- Demo app: the cards — cobalt accents mark the selected one.', 'Demo app: the cards — blue accents mark the selected one.')):
            self.assertEqual(h(note), expected, note)
        # Third review: an address is read only when it is a path, every API name keeps the note, a privacy page or
        # banner is presentation, a bold label is a scope, and the design's own words make a note the demo's.
        for note in ('- `ARSceneView` loads its default environment from sceneview.dev.',
                     '- `HDRLoader` reads the sceneview.dev environments.',
                     '- `Node.worldScale` matches the sceneview.dev playground.', '- `SceneView { }` matches the website.',
                     '- `engine.destroy()` frees what the website loaded.', '- `io.github.sceneview.Scene` matches the website.',
                     '- `DEFAULT_ENVIRONMENT_URL` points at the website.', '- `rememberModel()` loads sceneview.dev models.',
                     '- `ModelLoader.load(url)` loads sceneview.dev models.', '- `NodeList<ModelNode>` lists the website models.',
                     '- Models load from `https://sceneview.dev/models/robot.glb` with CORS.',
                     '- Website: consent is asked before analytics load.', '- Website: telemetry stays off in the docs.',
                     '- Website: cookies are set only after you accept.', '- Website: no personal data leaves the page.',
                     '- Website: GDPR requests go to one address.', '- Website: the privacy page says what the SDK collects.',
                     '- Website: the consent dialog asks once and remembers a refusal.',
                     '- Website: the cookie banner is gone: nothing is stored.',
                     # A code span or a type name makes a note the library's, whatever words it uses.
                     '- `StrokeNode` keeps its ink on a tracking loss.', '- `AugmentedImageNode` tracks a marker printed on paper.',
                     '- `SceneView` reads the Compose color roles for its background.',
                     '- The `theme` attribute accepts the "Dark" theme.',
                     '- Text nodes accept custom typefaces.'):
            self.assertEqual(h(note), note[2:], note)
        for note in ('- Use the new logo across `sceneview.dev`.', '- The `playground` tab bar is calmer.',
                     '- Website: the cookie banner has rounded corners and a new font.',
                     '- Website: the privacy page has a new hero.', '- The home page\'s consent banner uses Geist and a 12 px radius.',
                     '- **Demo app.** Titles use Geist (downloadable fonts with system fallbacks).',
                     '- New "Atelier" look — ink primary actions on paper, hairline cards.',
                     '- Website: the cookie consent banner has rounded corners.', '- Website: the privacy policy page has a new hero.',
                     '- Website: the consent prompt has a new font.', '- Website: the privacy link moved to the footer.',
                     '- Website: the consent buttons are larger.', '- Website: the cookie dialogs are calmer.',
                     '- Website: the telemetry toggles are aligned.', '- Website: the privacy policy uses Geist.',
                     '- A calmer `Get started` button on the home page.', '- Move the `View in 3D` button above the fold on the landing page.',
                     '- Remove `Three.js` from the landing page.', '- Old `Playground` links open the home page.',
                     '- A calmer hero and footer on `https://sceneview.dev`.', '- The `/playground.html` tab bar is calmer.',
                     '- A calmer footer on `https://sceneview.dev/`.', '- The privacy policy on the website uses Geist.',
                     '- Fixes vs. the demo: text renders at 64 px.', '- Ink on paper for every card.', '- New design tokens for the cards.',
                     '- Calmer color roles for the cards.', '- Softer state layers for the cards.'):
            self.assertIsNone(h(note), note)
        # A named look in a note without a scope is the demo's: it loses its name.
        self.assertEqual(h('- A "Night" theme for the cards.'), 'A theme for the cards.')
        # A bold label is a scope only in a note without code: these are the library's.
        self.assertEqual(h('- **Shadow samples.** `shadowOptions` blurs over 4 px.'), 'Shadow samples. `shadowOptions` blurs over 4 px.')
        self.assertEqual(h('- **No demo code in the library.** `ImageNode` clamps to 4096 px.'),
                         'No demo code in the library. `ImageNode` clamps to 4096 px.')
        # A named look keeps the words before it, a code span included.
        self.assertEqual(h('- Demo app: the `AppTheme` "Night" theme is darker.'), 'Demo app: the `AppTheme` theme is darker.')
        site = hook.changelog_pages('## v3.6.0 — 2026-03-26\n### Website\n- New hero with a parallax cube. The docs link moved '
                                    'to the footer.\n- Website: the privacy policy names every cookie.\n')['changelog/3.6.md']
        self.assertNotIn('parallax', site)
        self.assertIn('\n- The privacy policy names every cookie.\n', site)
        page = hook.changelog_pages('## v3.6.0 — 2026-03-26\n### Website\n- Fix Docs 404 (redirect page).\n'
                                    '- Website: the privacy page lists every cookie.\n- Removed Three.js from every page.\n'
                                    '### Fixed\n- Fixed: adb reconnects to the phone.\n- Fixed: arcore sessions resume.\n'
                                    '- Fixed: react-native builds again.\n- Fixed: model-viewer comparisons load.\n'
                                    '- Fixed: android-demo opens again.\n')['changelog/3.6.md']
        for line in ('\n- Fix Docs 404 (redirect page).\n', '\n- The privacy page lists every cookie.\n',
                     '\n- adb reconnects to the phone.\n', '\n- arcore sessions resume.\n', '\n- react-native builds again.\n',
                     '\n- model-viewer comparisons load.\n', '\n- android-demo opens again.\n'):
            self.assertIn(line, page)
        self.assertNotIn('Three.js', page)

    def test_website_rule_review_of_480(self):
        # Review of the 4.80 rules: a privacy page element is presentation until a fact verb governs data, a nested
        # type or a one-word call is an API name, an asset address anywhere in a code span is the library's, a page
        # address is the website's, and a platform or library word keeps a note's facts in its scope.
        h = hook.highlight
        for note in ('- Website: the cookie banner lists its buttons in one row.',
                     '- Website: the privacy link shares the footer row with the sponsors link.',
                     '- Website: the privacy page stores its scroll position.',
                     '- The `Playground` link moved on the website.', '- New hero on `https://sceneview.dev/shopify/`.',
                     '- A calmer header on `sceneview.dev/teams`.'):
            self.assertIsNone(h(note), note)
        for note in ('- Website: the privacy page lists every cookie.',
                     '- Website: the consent dialog asks once and remembers a refusal.',
                     '- Website: the cookie banner is gone: nothing is stored.',
                     '- Website: the privacy page says what the SDK collects.',
                     '- `Texture.Builder()` reads images hosted on sceneview.dev.',
                     '- `View.BloomOptions` match the sceneview.dev playground.', '- `Scene { }` matches the website.',
                     '- `curl -I https://sceneview.dev/models/robot.glb` returns CORS headers.',
                     '- `engine.view.setBloomOptions()` matches the website.',
                     '- `scene.environment.IndirectLight` matches the website.',
                     '- ARCore augmented images: a marker printed on paper is tracked from 2 m.',
                     '- Android: AR drawing keeps its ink on a tracking loss.'):
            self.assertEqual(h(note), note[2:], note)
        self.assertEqual(h('- **Filament MSAA samples.** The default is 4, and text renders at 64 px.'),
                         'Filament MSAA samples. The default is 4, and text renders at 64 px.')
        self.assertEqual(h('- **No demo code in the library.** Image nodes clamp to 4096 px.'),
                         'No demo code in the library. Image nodes clamp to 4096 px.')
        # Second review: a platform beside a demo, or after the label, leaves the note the demo's, and a named look
        # stays the design's on any platform.
        for note in ('- **iOS demo.** Titles use Newsreader at 32 px.', '- **Demo (Android).** Cards use Geist at 14 px.',
                     '- **Demo app.** Android titles use Newsreader at 32 px.',
                     '- **Demo app polish.** Titles use Newsreader at 32 px.'):
            self.assertIsNone(h(note), note)
        self.assertEqual(h('- New "Atelier" look on Android and iOS — ink primary actions on paper.'),
                         'New look on Android and iOS.')
        # A ": " or " — " scope that names a demo is the demo's whatever else it names, and the named look decides
        # before it loses its name.
        for note in ('- `model-viewer` demo: titles use Newsreader at 32 px.', '- Compose demo: titles use Geist at 14 px.',
                     '- SDK samples: cards use Geist at 14 px.', '- iOS demo (SketchfabService): cards use Geist at 14 px.',
                     '- New "Atelier" look for the iOS app, with ink primary actions on paper.',
                     '- iOS: new "Atelier" look with ink primary actions on paper.',
                     '- The "Night" theme on Android uses color roles and state layers.'):
            self.assertIsNone(h(note), note)
        self.assertEqual(h('- `model-viewer` demo: Recenter flies from the current pose (it started at 570 px, now 360 px).'),
                         '`model-viewer` demo: Recenter flies from the current pose.')
        # An asset with a longer extension, or an asset folder, is the library's; a UI label with a placeholder or
        # markup, and a file name in capitals, are not API names; a call and type arguments still are.
        for note in ('- Pose detection loads `https://sceneview.dev/models/pose.tflite`.',
                     '- Quick Look opens `https://sceneview.dev/models/chair.reality`.',
                     '- Environments now load from `https://sceneview.dev/environments/`.',
                     '- Pose detection loads `https://sceneview.dev/ml/pose.tflite`.',
                     '- `Box(1f)` matches the website.', '- `Node<T>` matches the website.',
                     '- `Position(0f, 1f, 0f)` matches the website.', '- `Text("Hello world")` matches the website.',
                     '- `Scene { ModelNode() }` matches the website.', '- `Node<out T>` matches the website.'):
            self.assertEqual(h(note), note[2:], note)
        for note in ('- The `Open {model}` button moved on the website.', '- The `Home<br>` link moved on the website.',
                     '- `Three.JS` was removed from the website.'):
            self.assertIsNone(h(note), note)
        # In a "### Website" section the same split holds: privacy facts publish, page elements do not.
        site = lambda note: list(hook.published('## v4.80.0 — 2026-12-16\n### Website\n' + note + '\n'))
        for note in ('- Website: the cookie banner lists its buttons in one row.',
                     '- Website: the privacy page stores its scroll position.'):
            self.assertEqual(site(note), [], note)
        for note in ('- Website: the privacy page lists every cookie.', '- Website: the privacy page says what the SDK collects.',
                     # Data that is collected, sent or remembered, a page that tracks, answers and third parties.
                     '- Website: the cookie banner is gone because no data is collected.',
                     '- Website: the consent banner says your choice is remembered for a year.',
                     '- Website: the telemetry toggle: no event is sent until it is on.',
                     '- Website: the consent dialog no longer tracks before you accept.',
                     '- Website: the consent dialog remembers your answer for a year.',
                     '- Website: the privacy page names every third party the SDK calls.',
                     '- Website: the cookie banner sets no cookies until you accept.',
                     '- Website: the privacy page lists the IP address it keeps.',
                     '- Website: the cookie banner is gone: analytics data is no longer sent.',
                     '- Website: the cookie banner is gone: the site does not track you.'):
            self.assertNotEqual(site(note), [], note)
        for note in ('- Website: the privacy link sets its id for anchors.', '- Website: the privacy page sets what the header shows.',
                     '- Website: the privacy page lists its section ids in the sidebar.'):
            self.assertEqual(site(note), [], note)

    def test_follow_ups_and_found_by_phrases(self):
        h = hook.highlight
        # "follow-up" is a review round only as "review follow-ups", a count of them, or a follow-up to a review or PR.
        for note, expected in (('- **AR depth occlusion follow-ups.** `ARSceneView` now occludes models behind people.',
                                'AR depth occlusion follow-ups. `ARSceneView` now occludes models behind people.'),
                               ('- `ModelNode`: follow-up to the scale fix, a scaled model stays centered.',
                                '`ModelNode`: follow-up to the scale fix, a scaled model stays centered.'),
                               ('- Point & Ask: ask a follow-up question without leaving AR.',
                                'Point & Ask: ask a follow-up question without leaving AR.'),
                               ('- **Demo — Museum & Space follow-ups.** Details.', 'Demo — Museum & Space follow-ups. Details.')):
            self.assertEqual(h(note), expected)
        for note in ('- **Demo: Measure review follow-ups.** Details.', '- Review-nit follow-ups from the perf PRs.',
                     '- **AR cleanup batch — 4 follow-ups.** Details.', '- Fixed two drifts (follow-up to the review).'):
            self.assertIsNone(h(note), note)
        self.assertEqual(h('- **`LightEstimator` robustness — 3 follow-ups to #1091 / #1095** (CORR-B audit).'), '`LightEstimator` robustness.')
        self.assertIn('Demo — Museum & Space follow-ups.', self.pages['changelog/4.49.md'])
        # Only a QA or review round after "after" is the bench; the change after it stays.
        self.assertEqual(h('- Fixed a crash after rotation found in QA.'), 'Fixed a crash after rotation.')
        self.assertEqual(h('- `ARSession` resumes after the QA-reported pause/resume race, without dropping anchors.'),
                         '`ARSession` resumes after the pause/resume race, without dropping anchors.')
        self.assertEqual(h('- Hardened the recording feature after a review — capped the recording at 60 s.'),
                         'Hardened the recording feature — capped the recording at 60 s.')
        # The 3D Scan's own review screen is not a review round.
        self.assertEqual(h('- 3D Scan: coming back from the review screen keeps the scan.'),
                         '3D Scan: coming back from the review screen keeps the scan.')
        # A bench clause is cut at the last boundary before it: the clauses before it stay.
        self.assertEqual(h('- Placement stands ahead; the reticle follows the floor; the tag turns to the camera, as in ARMV.'),
                         'Placement stands ahead; the reticle follows the floor; the tag turns to the camera.')

    def test_code_paths_are_repository_paths(self):
        path = hook.code_path
        for text in ('`samples/android-demo`', '`docs/docs/llms.txt`', '`react-native/`', '`~/.gradle`', '`**/*.md`',
                     '`flutter/sceneview_flutter`', '`tools/release.sh`', '`./gradlew :sceneview:test`', '`a/b/c`',
                     '`rememberModelInstance(loader, "models/file.glb")`'):
            self.assertTrue(path(text), text)
        for text in ('`setExposure(16, 1/125, 100)`', '`X.X / Y.Y MB`', '`<GeometryNode unlit={true} />`', '`/view`',
                     '`@sceneview/sceneview-web`', '`sceneview://api`', '`text/markdown`', '`LightNode.shadowColor(_:)`',
                     '`SceneEnvironment.showSkybox = true`', '`bounds.extents.y/2`', '`π/2`', '`sceneview.dev/open`'):
            self.assertFalse(path(text), text)
        # Notes the old rule dropped for a fraction, a closing tag or a member named like a script.
        for minor, line in (('4.1', '- Exposure neutralized — `setExposure(16, 1/125, 100) → (12, 1/200, 200)`'),
                            ('4.0', '- React Native — `<GeometryNode unlit={true} />` exposed through the JS Fabric bridge'),
                            ('4.16', '- Sketchfab viewer — the loading sheet now shows a determinate `LinearProgressIndicator` + `X.X / Y.Y MB`'),
                            ('4.1', '- `LightNode.shadowColor(_:)` — `DirectionalLightComponent.Shadow` has no `color` property'),
                            ('4.40', '- Website: open any 3D model from a link at `sceneview.dev/view`.')):
            self.assertIn('\n' + line, self.pages[f'changelog/{minor}.md'], line)
        self.assertEqual(hook.highlight('- **Camera exposure.** `setExposure(16, 1/200, 100)` matches a sunny day.'),
                         'Camera exposure. `setExposure(16, 1/200, 100)` matches a sunny day.')

    def test_bare_labels_are_not_published(self):
        # A label of three words or fewer, with no API name in it, says nothing to a visitor.
        for line in ('Status: stable.', 'React Native.', 'Web demo showcase.', 'TV-only assets split.', 'First-paint black screen.',
                     'Exposure neutralized.', 'Discovery surfaces wired.', 'No-key build.', '1204 tests passing.', 'Sketchfab viewer.',
                     'Documentation improvements.', 'Samples cleanup.', 'Website: hygiene.'):
            self.assertNotRegex(self.text, r'(?m)^(?:- |\*\*)?' + re.escape(line).replace(r'Status:', r'Status:?\*?\*?:?') + '$', line)
        self.assertNotIn('Migration guide: the right 16 KB page-size date.', self.text)
        self.assertIn('Migration guide: Google Play requires 16 KB page-size support for updates of apps targeting API 35+ from '
                      'February 1, 2027.', self.pages['changelog/4.72.md'])
        self.assertNotIn('this broken pair', self.text)
        self.assertNotIn('Note for anyone reading this as a parity fix', self.text)
        for path, page in self.pages.items():
            for line in page.splitlines():
                if line.startswith('- ') and path != 'changelog.md':
                    self.assertFalse(hook.fragment(line[2:]), f'{path}: {line}')
        # Library notes whose label was bare keep their highlight with the first clause of their detail.
        for minor, start in (('4.5', 'visionOS immersive-space skybox. A `SceneView` pulled into a fully immersive `ImmersiveSpace`'),
                             ('4.69', 'AR camera stabilization. Render the camera background with ARCore\'s per-frame EIS compensation'),
                             ('4.70', 'SplatNode upload backpressure. Keep one draw-order texture upload in flight'),
                             ('4.70', 'Stable instant placement. `AnchorNode` content placed by `PlacementScene` retains'),
                             ('4.11', 'ARCore extension one-liners. Thin Kotlin wrappers around frequently-needed ARCore APIs.'),
                             ('4.19', 'Collaborative AR hardening: inbound messages are now bound'),
                             ('4.12', 'API consistency polish: `onSessionFailed` is soft-deprecated in favor of the typed `onSessionFailure`')):
            self.assertIn('\n- ' + start, self.pages[f'changelog/{minor}.md'], start)
        # A release whose prose opens on "**Status:** stable." publishes the sentence after it.
        self.assertIn('Critical bug fix release. All v4.1.0 consumers should upgrade.', self.pages['changelog/4.1.md'])
        h = hook.highlight
        self.assertEqual(h('- **Exposure neutralised** ([`ad81c52a`](u)) — `setExposure(16, 1/125, 100) → (12, 1/200, 200)`.'),
                         'Exposure neutralized — `setExposure(16, 1/125, 100) → (12, 1/200, 200)`.')
        # A version number is news on its own.
        self.assertEqual(h('- **Filament 1.82.0.**'), 'Filament 1.82.0.')
        self.assertFalse(hook.fragment('Filament 1.82.0.'))
        # A bare label that nothing marks as maintainer detail publishes nothing, and says so at generation.
        warnings = []
        self.assertIsNone(h('- **Samples cleanup.**', '4.6.0', warnings.append))
        self.assertIsNone(h('- PhysicsDemo layout refined for Pixel 9 QA', '4.0.0', warnings.append))
        # A label whose detail is maintainer detail is marked: it goes without a warning.
        self.assertIsNone(h('- **No-key build.** The FAB is hidden in CI builds.', '4.3.0', warnings.append))
        self.assertEqual(warnings, ['4.6.0: "Samples cleanup." publishes nothing; give the note a sentence that says what changed.'])
        warnings = []
        hook.changelog_pages('## v4.6.0 — 2026-05-16\n### Changed\n- **Samples cleanup.**\n- Load models faster on every device.\n',
                             warnings.append)
        self.assertEqual(len(warnings), 1)
        stderr = io.StringIO()
        with contextlib.redirect_stderr(stderr):
            hook.report(warnings[0])
        self.assertEqual(stderr.getvalue(), 'changelog pages: ' + warnings[0] + '\n')
        self.assertIn('changelog_pages(source, report)', inspect.getsource(hook.on_files))
        self.assertIsNone(h('- **No-key build.** The FAB is hidden when `apiKey == null` (App Store / no-secret CI builds).'))
        self.assertIsNone(h('- 1204 tests passing'))
        # A label too short to publish before is not brought back by its detail.
        self.assertIsNone(h('- **Sponsorship.** ' + 'GitHub Sponsors is now the single channel, ' * 8 + 'and more.'))
        self.assertEqual(h('- **AR camera stabilization ([#2728](u)).** Render the camera background with EIS compensation. ' + 'More. ' * 50),
                         'AR camera stabilization. Render the camera background with EIS compensation.')
        self.assertEqual(h('- **Collaborative AR hardening** (`CollaborativeSession`, #2569): inbound messages are now bound to the peer id; '
                           + 'a further clause follows, ' * 12 + 'and ends.'),
                         'Collaborative AR hardening: inbound messages are now bound to the peer id.')
        # An API name is news on its own.
        self.assertFalse(hook.fragment('`LightNode.fill(color:intensity:castsShadow:)` factory.'))
        self.assertIn('\n- `LightNode.fill(color:intensity:castsShadow:)` factory.\n', self.pages['changelog/4.2.md'])
        self.assertTrue(hook.fragment('Exposure neutralized.') and hook.fragment('Web demo showcase.'))
        self.assertFalse(hook.fragment('Cache survives across demos.'))
        self.assertIsNone(h('- v4.0.8 and v4.1.0 all shipped this broken pair, but only v4.1.0 was caught.'))
        page = hook.changelog_pages('## v4.0.6 — 2026-05-06\n\n**Status:** stable. Activates the Geospatial demos on store builds.\n')['changelog/4.0.md']
        self.assertIn('\nActivates the Geospatial demos on store builds.\n', page)
        self.assertNotIn('Status', page)

    def test_highlights_and_index_summaries_are_not_repeated(self):
        # A page lists a highlight once, under the release that shipped it first.
        for path, page in self.pages.items():
            bullets = [line for line in page.splitlines() if line.startswith('- ')]
            self.assertEqual(len(bullets), len(set(bullets)), path)
        self.assertEqual(self.pages['changelog/4.16.md'].count('- Sketchfab viewer — models no longer float on a blank background.'), 1)
        self.assertNotIn('- Sketchfab viewer.\n', self.pages['changelog/4.16.md'])
        page = hook.changelog_pages('## v4.9.1 — 2026-12-03\n### Fixed\n- Load models faster on every device.\n- Fix a crash on resume.\n'
                                    '## v4.9.0 — 2026-12-02\n### Added\n- Load models faster on every device.\n')['changelog/4.9.md']
        self.assertEqual(page.count('Load models faster on every device.'), 1)
        self.assertRegex(page, r'## \[v4\.9\.0\][^\n]*\n\n### Added\n\n- Load models faster on every device\.')
        # Each index line says something of its own; a summary an older line gives stays with the older release.
        summaries = re.findall(r'(?m)^- \[SceneView [^\n]+\n\n    (.+)$', self.pages['changelog.md'])
        for newer, older in zip(summaries, summaries[1:]):
            self.assertNotEqual(newer, older)
        self.assertRegex(self.pages['changelog.md'], r'4\.10\.x\]\([^)]+\) — [\d-]+\n\n    Auto-fit camera framing')
        self.assertNotRegex(self.pages['changelog.md'], r'4\.12\.x\]\([^)]+\) — [\d-]+\n\n    Auto-fit camera framing')
        index = hook.changelog_pages('## v4.12.0 — 2026-05-21\n### Added\n- **Auto-fit camera framing**: a new helper fits the model.\n'
                                     '- **AR fog** follows the environment depth.\n## v4.10.0 — 2026-05-17\n### Added\n'
                                     '- **Auto-fit camera framing**: a new helper fits the model.\n')['changelog.md']
        self.assertRegex(index, r'4\.12\.x\]\([^)]+\) — [\d-]+\n\n    AR fog follows the environment depth\.')
        self.assertRegex(index, r'4\.10\.x\]\([^)]+\) — [\d-]+\n\n    Auto-fit camera framing')
        # Two releases of demo updates only name one demo change each.
        index = hook.changelog_pages('## v4.48.0 — 2026-09-28\n- Demo app: Rolling Balls is its own demo.\n'
                                     '## v4.47.0 — 2026-09-28\n- Demo (Android): the home reads like the iOS one.\n')['changelog.md']
        self.assertIn(hook.DEMO_ONLY + ' Rolling Balls is its own demo.', index)
        self.assertIn(hook.DEMO_ONLY + ' The home reads like the iOS one.', index)
        # A narrower scope would read as a library change: the line says "demo updates" alone.
        index = hook.changelog_pages('## v3.1.1 — 2026-03-20\n- autopilot-demo: remove deprecated engine parameter from PlaneNode.\n')['changelog.md']
        self.assertIn('\n    ' + hook.DEMO_ONLY + '\n', index)
        self.assertNotIn('autopilot-demo', index)
        for bullet in ('- Autopilot demo (Android): Remove the deprecated engine parameter from PlaneNode.',
                       '- `autopilot-demo` drops the deprecated engine parameter from PlaneNode.'):
            index = hook.changelog_pages('## v3.1.1 — 2026-03-20\n' + bullet + '\n')['changelog.md']
            self.assertIn('\n    ' + hook.DEMO_ONLY + '\n', index, bullet)
        self.assertRegex(self.pages['changelog.md'], r'3\.1\.x\]\([^)]+\) — [\d-]+\n\n    ' + re.escape(hook.DEMO_ONLY) + '\n')

    def test_share_descriptions_cover_minor_line_when_latest_patch_is_ci_only(self):
        for minor, expected in (
            ('4.15', 'SceneMeshNode adds classified ARCore Streetscape Geometry meshes'),
            ('4.6', 'Unified demo titles and subtitles across Android and iOS'),
        ):
            description = re.search(r'(?m)^description: "(.*)"$', self.pages[f'changelog/{minor}.md'])[1]
            self.assertIn(expected, description)
            self.assertNotIn('Maintenance and stability updates', description)

    def test_4_78_describes_the_separate_demo_tabs(self):
        summary = '3D and AR demos now have separate tabs.'
        self.assertRegex(self.pages['changelog.md'], r'4\.78\.x\]\(changelog/4\.78\.md\) — 2026-11-30\n\n    '
                         + re.escape(hook.DEMO_ONLY + ' ' + summary))
        self.assertIn(f'- Demo app: {summary}', self.pages['changelog/4.78.md'])
        self.assertNotIn('two tabs that say what they hold', self.text.lower())

    def test_demo_class_names_are_preserved_with_historical_context(self):
        notice = 'Demo class and file names refer to the sample code at the time of each release.'
        for minor, identifier in (('4.24', '`ModelViewerDemo`'), ('4.1', 'ModelViewerDemo: helmet')):
            page = self.pages[f'changelog/{minor}.md']
            self.assertEqual(page.count(notice), 1)
            self.assertLess(page.index(notice), page.index(identifier))
        self.assertNotIn(notice, self.pages['changelog/4.18.md'])  # SceneViewDemo is the app name.
        self.assertNotIn(notice, self.pages['changelog/4.78.md'])

    def test_published_text_is_american_english(self):
        spell = hook.us_spelling
        self.assertEqual(spell('Colour, centre and grey are neutralised; behaviour in the catalogue, in millimetres, is recognised.'),
                         'Color, center and gray are neutralized; behavior in the catalog, in millimeters, is recognized.')
        self.assertEqual(spell('Centred, labelled and cancelled colours; a greyed parameterisation honours its synchronisation.'),
                         'Centered, labeled and canceled colors; a grayed parameterization honors its synchronization.')
        # Code spans, link targets, file names, identifiers and words that are the same in both are left alone.
        self.assertEqual(spell('`colour_space` and `HomeCatalogue` in [the guide](docs/colour.md) and colour.xml'),
                         '`colour_space` and `HomeCatalogue` in [the guide](docs/colour.md) and colour.xml')
        self.assertEqual(spell('Surprise me, otherwise exercise a precise promise; COLOUR stays; four tours of your hour.'),
                         'Surprise me, otherwise exercise a precise promise; COLOUR stays; four tours of your hour.')
        # A plural noun, a quoted UI string and a camelCase identifier stay; "stylised" and "centring" change.
        self.assertEqual(spell('The analyses run; "Replay + analyse" and “colourful rain” stay; greyScale stays.'),
                         'The analyses run; "Replay + analyse" and “colourful rain” stay; greyScale stays.')
        self.assertEqual(spell('A stylised model, re-centring the camera, analysed.'), 'A stylized model, re-centering the camera, analyzed.')
        self.assertIn('"Replay + analyse" mode in the AR Recording demo.', self.pages['changelog/4.15.md'])
        prose = re.sub(r'`[^`\n]*`|"[^"\n]*"|“[^”]*”|\]\([^)\n]*\)|https?://\S+', ' ', self.text)
        self.assertNotRegex(prose, r'(?i)\b(?:colou?rs?\w*(?<=our)|colour\w*|centre[sd]?|\w*metres?|grey\w*|catalogue[sd]?|analogue'
                                   r'|\w*(?:neutral|normal|organ|recogn|stabil|standard|summar|synchron|linear|parameter|optim|initial'
                                   r'|serial|visual|custom|ellips|styl)is(?:e[sd]?|ing|ation)|behaviour\w*|favour\w*|honour\w*|labell\w*'
                                   r'|cancell(?:ed|ing)|artefacts?|analys(?:e|ed|ing)|centring)\b')

    def test_removed_references_leave_no_punctuation(self):
        h = hook.highlight
        self.assertEqual(h('- Fixed [#5313](u), [#5314](u), and [#5316](u): restarts no longer leak shared anchors.'),
                         'Fixed: restarts no longer leak shared anchors.')
        self.assertEqual(h('- Cache component instance handles on every access ([#1](u), [#2](u), part of [#4](u)).'),
                         'Cache component instance handles on every access.')
        self.assertEqual(h('- **Asset-pack module dropped** ([`c2fe9010`](https://github.com/sceneview/sceneview/commit/c2fe9010)) — 186 MB saved.'),
                         'Asset-pack module dropped — 186 MB saved.')
        self.assertEqual(h('- Thanks to @someone for [#820](u), [#821](u) and [#2574](u).'), 'Thanks to @someone for their contributions.')
        prose = re.sub(r'`[^`\n]*`', '`code`', self.text)
        # A call such as "vibrate()" keeps its parentheses on the index, where code is plain text.
        self.assertNotRegex(prose, r',,|(?<!\w)\(\s*[,;)]|\bpart of \)|\bFixed,|\(see \)|\bvia \)|\. —|\b[a-f0-9]{7,40}\b(?<=\d[a-f0-9]{6})(?=\))|\b(?:pre|post)- (?!and )|\bat \[\]')
        # Code keeps its own punctuation, and a commit in a code span is a reference like any other.
        self.assertEqual(h('- The parameter `currentVersion: @escaping () -> String? = bundleVersion` was losing isolation ([#9](u)).'),
                         'The parameter `currentVersion: @escaping () -> String? = bundleVersion` was losing isolation.')
        self.assertIn('`ARSceneView(sceneUnderstanding = ...)`', h('- arsceneview: new `ARSceneView(sceneUnderstanding = ...)` parameter groups four flags.'))
        self.assertEqual(h('- Bump Compose BOM to `2026.05.01` (commit `6a2b4b4d1`).'), 'Bump Compose BOM to `2026.05.01`.')
        self.assertEqual(h('- DemoRouter compile — breakage since `2556c467` fixed.'), 'DemoRouter compile — breakage fixed.')
        # A sentence that leans on the reference it loses is not published.
        self.assertIsNone(h('- The caveat pointed readers at\n  [#3072], which tracks another problem.'))
        self.assertIsNone(h('- #2855 moved the phone class to set v2.'))
        self.assertIsNone(h('- **Frames are re-captured from a post-#2897 build**, clearing the caveat.'))
        self.assertIsNone(h('- **Known consequence — #2897 becomes live.** The intensity is applied as an exponent.'))
        # A bare "#1" is a rank, not an issue.
        self.assertEqual(h('- **Docs no longer call SceneView "the #1 open-source 3D & AR SDK".** The claim could not be checked.'),
                         'Docs no longer call SceneView "the #1 open-source 3D & AR SDK".')
        self.assertIn('"the #1 open-source 3D & AR SDK"', self.pages['changelog/4.41.md'])
        # A reference that names the thing after it keeps its preposition.
        self.assertEqual(h('- **iOS sample — `ARLightingDemo.swift` companion to #1151 fillLightNode port** ([#1155](u))'),
                         'iOS sample — `ARLightingDemo.swift` companion to the fillLightNode port.')
        self.assertEqual(h('- **Picking fixed** — the guard added in #5159 now applies to every node.'), 'Picking fixed — the guard added now applies to every node.')

    def test_labels_join_their_detail_cleanly(self):
        h = hook.highlight
        self.assertEqual(h('- **`ModelNode.isEditable`** — `SideEffect` was resetting it.'), '`ModelNode.isEditable` — `SideEffect` was resetting it.')
        # A label keeps its code spans, so "`dispose()`" keeps its parentheses; a path in a label reads as plain words.
        self.assertEqual(h('- **Web: `dispose()` frees the engine.**'), 'Web: `dispose()` frees the engine.')
        self.assertIn('`SceneView.mainLight(_:)` + `SceneView.fillLight(_:)` modifiers.', self.pages['changelog/4.2.md'])
        self.assertIn('iOS `ViewNode<Content>` documentation is now accurate.', self.pages['changelog/4.15.md'])
        # Code spans do not count against a label's length: a short label still joins its detail.
        self.assertIn('`PhysicsNode.applyImpulse` applies an impulse. It used `addForce`', self.pages['changelog/4.39.md'])
        self.assertEqual(h('- **Web: `sceneview-web.d.ts` matches the Kotlin source.**'), 'Web: sceneview-web.d.ts matches the Kotlin source.')
        # A site route or a URI in a code span is public; a parenthesis that only names a repository path goes.
        self.assertIn('Web viewer (`sceneview.js`, behind `/view`, `/open`, the playground and the web demo): ten site models',
                      self.pages['changelog/4.58.md'])
        self.assertEqual(h('- **`rememberModelInstance(modelLoader, "https://…")` now loads the URL.** Details.'),
                         '`rememberModelInstance(modelLoader, "https://…")` now loads the URL.')
        self.assertEqual(h('- **Flutter** ([`flutter/sceneview_flutter`](flutter/sceneview_flutter)) — `GeometryNode(..., unlit: true)` constructor.'),
                         'Flutter — `GeometryNode(..., unlit: true)` constructor.')
        # A label that ends on a comma or a colon still ends as a sentence.
        self.assertEqual(h('- **`realWorldSizeMeters` is measured, not estimated,** for the three new rows (2.19 m). More.'),
                         '`realWorldSizeMeters` is measured, not estimated.')
        self.assertEqual(h('- **iOS demo — Model Viewer at parity with Android:**\n  - **Picker cards:** the same cards.'),
                         'iOS demo — Model Viewer at parity with Android.')
        self.assertNotRegex(self.text, r'(?m)^- .*[:,;]\.$')
        self.assertEqual(h('- **A 3MF is an untrusted file**, and it is opened like one.'), 'A 3MF is an untrusted file, and it is opened like one.')
        self.assertEqual(h('- **All modules aligned to 3.3.0.** — sceneview, arsceneview.'), 'All modules aligned to 3.3.0 — sceneview, arsceneview.')
        self.assertEqual(h('- **[Android AR]** Fix `DepthMeshNode` never rendering.'), 'Android AR: Fix `DepthMeshNode` never rendering.')
        self.assertIn('for `.3mf`, `.glb` and `.gltf`', h('- The app is now an "Open with" target for `.3mf`, `.glb` and `.gltf` — prints open in 3D.'))
        self.assertIn('`com.google.ar.sceneform.*`', self.pages['changelog/3.0.md'])
        self.assertNotRegex(self.text, r'[a-z]\.(?:3mf|glb|gltf),|\b\w+\. \+ ')

    def test_cuts_keep_code_quotes_and_parentheses_whole(self):
        h = hook.highlight
        # A long label-and-clause bullet is not cut inside a code span, a quote or a parenthesis.
        long_tail = ' More detail follows here.' * 12
        self.assertEqual(h('- **iOS ARSceneView(groundingShadows:)** — entities placed in `onTapOnPlane` now get RealityKit\'s '
                           '`GroundingShadowComponent(castsShadow: true)` automatically.' + long_tail),
                         'iOS ARSceneView(groundingShadows:) — entities placed in `onTapOnPlane` now get RealityKit\'s '
                         '`GroundingShadowComponent(castsShadow: true)` automatically.')
        # A clause that only quotes the maintainers' QA notes, in French, leaves a bare label: nothing is published.
        self.assertIsNone(h('- **First-paint black screen** ([`5cae550a`](u)) — QA pass on 2026-05-11 flagged "Demos noires sur first '
                            'paint (Camera Controls) — ~5-10s pendant lesquels l\'écran est noir". `LightingDemo` already had a scrim.' + long_tail))
        self.assertEqual(h('- Reworked the Android demo app after a full QA pass: Floor and Wall placement are one entry.'),
                         'Reworked the Android demo app: Floor and Wall placement are one entry.')
        # A full stop inside a parenthesis does not end the sentence.
        self.assertEqual(h('- UI migrated: `RootScreen.kt` (4 tab labels), `ArViewTab.kt` (full launcher screen. Status messages). Next.'),
                         'UI migrated: `RootScreen.kt` (4 tab labels), `ArViewTab.kt` (full launcher screen. Status messages).')
        # "'s #N" credits work only when the reference ends the phrase.
        self.assertEqual(h('- ios-demo: demos render with an image-based light, matching `ModelViewerDemo`\'s #2114 IBL fix.'),
                         'ios-demo: demos render with an image-based light, matching `ModelViewerDemo`\'s IBL fix.')
        self.assertEqual(h('- The skybox paints the HDR (ported from [@radcli14](https://github.com/radcli14)\'s [#1](u)).'),
                         'The skybox paints the HDR (ported from [@radcli14](https://github.com/radcli14)\'s work).')
        # The label alone stays when the detail joined to it is maintainer detail.
        self.assertEqual(h('- **Android Auto sample: SceneView Drive** — `samples/android-auto-demo` shows SceneView as an Android Auto app.'),
                         'Android Auto sample: SceneView Drive.')
        # A note whose own marks never close is not published, and code spans pair from the left.
        self.assertIsNone(h('- Fixed the "unterminated quote in a note.'))
        self.assertEqual(h('- `SceneView` / `ARSceneView` now share one renderer.'), '`SceneView` / `ARSceneView` now share one renderer.')
        for path, page in self.pages.items():
            for line in page.splitlines():
                if line.startswith(('- ', '## ', '### ', '    ')):
                    self.assertTrue(hook.balanced(line), f'{path}: {line}')
        # The pages are in English; "façade" is an English word.
        self.assertNotRegex(self.text.replace('façade', 'facade'),
                            r'\b(?:les|des|sur|pour|avec|une|est|sont|dans|pendant|lesquels|noires?|refonte|déjà|être)\b|[éèêàçùûôîï]')

    def test_versions_link_their_github_release_only_when_it_has_notes(self):
        # release.yml publishes each version's CHANGELOG.md section as its release notes; a few releases have none.
        for version in ('4.50.0', '4.46.0', '4.41.0', '4.33.0', '3.5.0', '4.0.7', '4.0.3', '4.0.1', '4.36.0', '3.1.0'):
            self.assertNotIn(f'releases/tag/v{version})', self.text, version)
            self.assertRegex(self.text, r'(?m)^## v?' + re.escape(version) + r'(?: — |$)', version)
        for version in ('4.79.0', '4.0.0', '3.0.0', '2.3.0'):
            self.assertRegex(self.text, r'(?m)^## \[v?' + re.escape(version) + r'\]\(https://github\.com/sceneview/sceneview/releases/tag/v'
                             + re.escape(version) + r'\) — ', version)
        source = (Path(__file__).resolve().parents[1] / 'CHANGELOG.md').read_text()
        for version in hook.NO_RELEASE_NOTES | set(hook.UNPUBLISHED):
            self.assertRegex(source, r'(?m)^## v?' + re.escape(version) + r'\b', version)
        # No page promises that GitHub lists every change.
        self.assertNotRegex(self.text, r'(?i)every change|full (?:release )?notes')

    @unittest.skipUnless(__import__('os').environ.get('CHANGELOG_CHECK_RELEASES'), 'set CHANGELOG_CHECK_RELEASES=1 to ask GitHub')
    def test_release_list_matches_github(self):
        import json
        import subprocess
        out = subprocess.run(['gh', 'api', 'repos/sceneview/sceneview/releases?per_page=100', '--paginate', '--jq',
                              '.[] | select(.draft | not) | {tag: .tag_name, body: (.body // "")}'],
                             capture_output=True, text=True, check=True).stdout
        bodies = {r['tag']: r['body'] for r in map(json.loads, out.splitlines())}
        source = (Path(__file__).resolve().parents[1] / 'CHANGELOG.md').read_text()
        empty = set()
        for version in re.findall(r'(?m)^## v?(\d+\.\d+\.\d+(?:-[\w.]+)?)\b', source):
            body = re.sub(r'<!--.*?-->|^\*\*Full Changelog\*\*:[^\n]*', '', bodies.get('v' + version, ''), flags=re.S | re.M)
            if not body.strip() and version not in hook.UNPUBLISHED:
                empty.add(version)
        self.assertEqual(empty, set(hook.NO_RELEASE_NOTES))

    def test_descriptions_never_need_html_escaping(self):
        page = hook.changelog_pages('## v4.9.0 — 2026-12-02\n- **Load "quoted" models** with <tags> & more.\n')['changelog/4.9.md']
        description = re.search(r'(?m)^description: "(.*)"$', page)[1]
        self.assertNotRegex(description, r'["<>&]|\\"')
        for path, page in self.pages.items():
            self.assertNotRegex(re.search(r'(?m)^description: "(.*)"$', page)[1], r'["<>&]|\\"', path)
        with self.assertRaises(ValueError):
            hook.front_matter('Changelog', 'A & B')

    def test_public_wording(self):
        h = hook.highlight
        self.assertEqual(h('- **MultiModelDemo** — refonte from a carousel to a tabletop display.'),
                         'MultiModelDemo — redesigned from a carousel to a tabletop display.')
        self.assertEqual(h('- Demo app: share any 3D model as a link at sceneview.github.io/view.'),
                         'Demo app: share any 3D model as a link at sceneview.dev/view.')
        self.assertEqual(h('- **SceneView opens .3mf**, the format print flows emit, that nothing on Android or the web could view.'),
                         'SceneView opens .3mf, the format print flows emit.')
        self.assertNotRegex(self.text, r'refonte|sceneview\.github\.io/(?:view|open)|nothing on Android or the web could view|^- Android: add Spatial answer')
        # The maintainers' verdicts on the old state and their internal pass names stay in CHANGELOG.md.
        self.assertNotRegex(self.text, r'(?i)\b(?:honest(?:ly)?|truthful(?:ly)?|lying|Tier-S|god class|film-mode pass)\b')
        self.assertIn('Remove inaccurate "implemented" badges from the Flutter demo.', self.text)
        self.assertIn('Screen recording stops when you leave the demo, and after Save to Photos the controls no longer offer the moved file.', self.text)
        self.assertIn('Documented that the Web renderer cannot recycle Filament entity ids', self.text)

    def test_headings_keep_version_and_date_and_categories_merge(self):
        source = ('## v4.1.0 — iOS V1 honest + Android rendering uplift (2026-05-11)\n### New — Rerun\n- **Rerun bridge** streams AR frames.\n'
                  '### Fixed\n- Fixed a crash on resume.\n### New — Bridge\n- **Swift bridge** matches Kotlin.\n')
        page = hook.changelog_pages(source)['changelog/4.1.md']
        self.assertIn('## [v4.1.0](https://github.com/sceneview/sceneview/releases/tag/v4.1.0) — 2026-05-11\n', page)
        self.assertNotIn('honest', page)
        self.assertEqual(page.count('### New'), 1)
        self.assertIn('- Rerun bridge streams AR frames.\n- Swift bridge matches Kotlin.', page)
        self.assertNotRegex(self.text, r'(?m)^## \[?v?\d+\.\d+\.\d+(?:-[\w.]+)?(?:\]\([^)]+\))? — (?!\d{4}-\d{2}-\d{2}$)')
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
        # Breaking changes are read in CHANGELOG.md, where a heading's detail says so, but only for what the page publishes.
        flagged = lambda source: 'Includes breaking' in hook.changelog_pages(source)['changelog.md']
        self.assertTrue(flagged('## v4.0.0 — 2026-04-12\n### New — Declarative Compose DSL (breaking rename, additive)\n- `Scene { }` replaces `SceneView { }`.\n'))
        self.assertFalse(flagged('## v4.0.0 — 2026-04-12\n### API surface — non-breaking by design\n- `Scene { }` is added.\n'))
        self.assertFalse(flagged('## v4.29.0 — 2026-08-20\n### Changed\n- `/release` derives the version from the changelog fragments (breaking → minor).\n- Faster loads.\n'))
        index = self.pages['changelog.md']
        for minor in ('4.38', '4.4', '4.0'):
            self.assertRegex(index, minor.replace('.', r'\.') + r'\.x\]\([^)]+\) — [\d-]+\n\n    [^\n]*Includes breaking changes\.')
        self.assertNotRegex(index, r'4\.29\.x\]\([^)]+\) — [\d-]+\n\n    [^\n]*Includes breaking')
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

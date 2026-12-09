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
        # 2.3.1 to 2.3.4 are on GitHub Releases only: the index dates the group by 2.3.4 and says where they are.
        # The summary names the release it describes, since the date is the later patch's.
        self.assertIn('- [SceneView 2.3.x](changelog/2.3.md) — 2026-10-10\n\n    2.3.0: Updated rendering. 2.3.1 to 2.3.4 are maintenance', pages['changelog.md'])
        self.assertIn('!!! note\n    2.3.1 to 2.3.4 are maintenance releases', pages['changelog/2.3.md'])
        self.assertIn('## [2.3.0](https://github.com/sceneview/sceneview/releases/tag/v2.3.0) — 2025-04-19', pages['changelog/2.3.md'])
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
            self.assertEqual(len(re.findall(r'^## \[?' + re.escape(version) + r'\b', output, re.M)),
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
        self.assertIn('`sceneview-swift` SPM mirror retired in favour of monorepo-direct package resolution.', self.pages['changelog/4.4.md'])
        # A new public API stays, though its label is about QA.
        self.assertIn('AR replay QA grades every demo on real checks.', self.pages['changelog/4.66.md'])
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
        self.assertIn('iOS `ViewNode<Content>` documentation is now honest.', self.pages['changelog/4.15.md'])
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
        # A clause that only quotes the maintainers' QA notes, in French, leaves the label alone.
        self.assertEqual(h('- **First-paint black screen** ([`5cae550a`](u)) — QA pass on 2026-05-11 flagged "Demos noires sur first '
                           'paint (Camera Controls) — ~5-10s pendant lesquels l\'écran est noir". `LightingDemo` already had a scrim.' + long_tail),
                         'First-paint black screen.')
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
        self.assertEqual(h('- Website: open any 3D model from a link at sceneview.github.io/view.'),
                         'Website: open any 3D model from a link at sceneview.dev/view.')
        self.assertEqual(h('- **SceneView opens .3mf**, the format print flows emit, that nothing on Android or the web could view.'),
                         'SceneView opens .3mf, the format print flows emit.')
        self.assertNotRegex(self.text, r'refonte|sceneview\.github\.io/(?:view|open)|nothing on Android or the web could view|^- Android: add Spatial answer')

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

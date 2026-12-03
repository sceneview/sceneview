# PR 1 pass 6 — source corrections, 2026-12-03

This section is the current handoff; the older pass reports below are historical. The checkout was clean at the start. Changes remain unstaged and uncommitted, following the explicit pass-6 instruction. No push, publication or PR action was attempted.

Read `DESIGN.md` and both supplied reports in `profile-private/plans/coherence-2026-12/`. Root `llms.txt` is absent from this sparse checkout. Every “implemented” entry below means a source correction, **not** a browser acceptance result.

## Browser QA findings

| ID | Source correction implemented |
| --- | --- |
| QA-01 | `v2.css`: shared interstitial shell is a full-width column with a growing content row, shared grid/gutter, wrapping text, and no oversized body pseudo-element. Applies to every `/go/*` page. |
| QA-02 | `geometry-demo.html`: removed all inline calls to `loadScene` / `addUserShape`; preset/Add/Reset listeners are registered inside `SVSceneGate.run`, with Reset reading the current preset on each click. Searched the entire site: the only other `run` use is Scene Lab; it has no inline handlers referring to the callback. Node tests execute the actual listener wiring and reject the original broken handlers. |
| QA-03 | `home.css` / `v2.css`: moved theme-image visibility out of the scoped page sheet into the shared component layer, selecting both Home scan and Use Cases posters from the root theme. Removed the old important declarations. |
| QA-04 | `v2.css` / `scene-gate.css` / `chrome.css`: one activation component in normal flow, with its own margin after the poster; auto-height gallery frames and no inherited fixed aspect ratio while pending. Attribution is in a separate flow row. Removed earlier important position/paint overrides that would win in the reversed important-layer order. |
| QA-05 | `v2.css`: `.page-intro > .card` retains shared card padding rather than the introduction's direct-div padding reset. Home already uses `.hero-card.card`. |
| QA-06 | `v2.css`: action-to-code sibling margin is 24 px, including Web's hero. |
| QA-07 | `v2.css`: long links in prose/list cells can wrap anywhere; list cells have zero minimum inline size. |
| QA-08 | `v2.css`: Shopify main sections use the shared grid and 16 px gutter; pricing has a 12 px grid gap. |
| QA-09 | `v2.css`: the activation fill and ink are `primary` / `on-primary` on every page, including Geometry. Removed its local paint override. |
| QA-10 | `geometry-demo.html` / `v2.css`: the title is an h1, help and counter are plain text; removed their chip classes. Shared button arrows apply only to anchors. |
| QA-11 | `v2.css`: model and lighting controls have capsule radii, outline edges and independent padding. |
| QA-12 | `scene-lab.html`: any nonempty `stats.failed` yields “Scene incomplete”; abort and success remain distinct. A missing primary model leaves the poster visible. Node exercises six failures, partial failure, abort and success. |
| QA-13 | `preview/embed.html`: missing/invalid model URL shows guidance and a link to the model chooser, with the canvas hidden; valid URLs reveal the canvas. |
| QA-14 | `showcase.html` / `v2.css`: removed empty SVG device/browser illustrations. Android uses its real theme-specific capture; web/live cards use existing real model/Geometry images. Removed the Apple/TV visual frames because no corresponding capture was supplied. The live section uses page ground and normal text. |
| QA-15 | HTML headings: removed terminal periods and changed authored page/section labels to sentence case while retaining product names and acronyms. |
| QA-16 | `production.html`: removed all card dates and the checked date in prose, plus stale “dated” metadata. `privacy.html`: changed website identity to `sceneview.dev`, retaining the legal update date. `teams.html`: “Upgrading from 2.x”; historical migration versions remain. |

## Blind capture review

| ID | Source correction implemented |
| --- | --- |
| P1.1 | QA-09: shared activation colour pair; no Geometry paint override. |
| P1.2 | QA-05: restore the existing card component's internal padding. |
| P1.3 | QA-06: action/code sibling spacing. |
| P1.4 | `v2.css`: code remains horizontally scrollable, with a content-width inner code element and explicit right padding. It does not expand the document. |
| P2.1 | `v2.css`: text links use one underline, no bottom border, and inherited inline typography. |
| P2.2 | QA-11: model and relighting buttons use capsule controls. |
| P2.3 | HTML / `v2.css`: selects share an inset CSS chevron in `.select-control`; native arrows are suppressed and right padding reserved. |
| P2.4 | `geometry-demo.html`: Add shape is secondary; activation is the one primary action while the poster is present. |
| P2.5 | QA-10: semantic heading, plain help/counter. |
| P2.6 | `v2.css`: pending Geometry frame follows its actual poster height; activation follows in its own row. The real poster's ground silhouette is clipped so its black sky corners expose the themed frame. This contour crop needs visual review. |
| P2.7 | `v2.css`: pending Scene Lab uses the poster's natural height and a separate activation row, removing the reserved blank stage height and overlay button. |
| P2.8 | `v2.css`: Web scene frame is explicitly full width with a media radius. |
| P2.9 | QA-03: shared theme selection applies to existing light/dark Use Cases captures. |
| P2.10 | `v2.css`: badge text uses `text`, with an `outline` border, including status and clickable license badges. |
| P2.11 | `v2.css`: platform icons are monochrome in both themes and align to the start of their container. |
| P2.12 | `production.html`: removed dates; retained build/dependency labels already use the shared small prose style. |
| P2.13 | QA-16: changed the action's historical version to 2.x; preserved historical guide descriptions as explicitly requested. |
| P2.14 | `v2.css`: View's nested introduction has no second horizontal gutter; the AI window fills its parent grid. |

P3 items, one line each:

- P3.1: Playground scene viewport uses media radius; dock metadata shares small type and 12 px padding/gap.
- P3.2: Scene Lab measured values use code type; panel headings use text ink; Budget does not split its inequality.
- P3.3: Showcase tester card is full width, left aligned, and moved below the app grid.
- P3.4: AI column labels share padding/borders; preview receives matching inset; avatars share plain treatment and user bubbles receive outline edges.
- P3.5: Inline code uses raised surface without horizontal padding that produces punctuation gaps.
- P3.6: Page/section headings use sentence case without final periods; product/model names keep their spelling.
- P3.7: Production build/check dates and old policy domain removed; legal update date and historical migration references retained.
- P3.8: Shared button component suppresses generated navigation arrows on local button elements; Add shape label simplified.
- P3.9: Larger production logo measure, start-aligned platform statistics, “Platform availability” heading, shorter Privacy/View lead-in spacing, card-radius privacy table and one-column mobile Companies summary.

## Files and verification

- Shared components/layout: `assets/v2.css`; removed obsolete activation definitions in `assets/chrome.css` and `assets/scene-gate.css`; moved visibility rules from `assets/home.css`.
- Functional changes: `geometry-demo.html`, `scene-lab.html`, `preview/embed.html`; these pages also load the existing shared theme initializer and header behavior so their theme control works.
- Content/media and headings: `showcase.html`, `production.html`, `privacy.html`, `teams.html`, plus heading/select markup in Home, Playground, Docs, Credits, Web, AI, Platforms, Shopify, Open, Rerun, Preview, 404 and the MCP/Web interstitials.
- Tests: `tools/test-scene-gate.cjs` audits event attributes in every HTML page, allowing only self-contained `this` member calls and rejecting all free identifiers, including unquoted handlers. It tests original QA-02 failures, actual Geometry listener wiring and Scene Lab outcomes. `tools/test-website.cjs` now expects production evidence without stale dates. The coherence checker/tests also reject page-local `.scene-activate` definitions.
- Changelog: `changelog.d/unreleased-site-single-style.md`; no generated file changed.

Validation actually run:

```text
Website coherence OK (39 public pages, 40 stylesheets).
# tests 54
# pass 54
# fail 0
# tests 50
# pass 50
# fail 0
CSS syntax OK (40 stylesheets).
Inline JavaScript syntax OK (181 scripts).
```

The 54-test suite is `node --test tools/test-website-coherence.cjs tools/test-scene-gate.cjs`. The 50-test existing suite is `test-website.cjs`, `test-hero-fit.cjs`, `test-model-input.cjs`, `test-site-viewer-api.cjs`, run from the existing `/private/tmp/sceneview-site-tests` fixture directory with `SITE_ASSET_ROOT` pointing there. Its source links read this checkout. Running that suite directly in the sparse checkout after updating the obsolete production-date assertion gives 48 passes and two ENOENT failures (missing dragon GLB and manifest); the prepared fixtures give 50 passes. No fixture was replaced or source tree expanded. CSS parsing used the existing tinycss2 installation; classic scripts compiled with Node `vm.Script`. `git diff --check` passes. No SDK source changed or SDK build ran. Tests do not establish computed layout, visual contrast, cropping quality or GPU behavior.

Browser attempts: the integrated browser returned `The browser access host is unavailable`. Existing Playwright with system Chrome then failed before creating a page (`Target page, context or browser has been closed`, Chrome `SIGABRT`, process cleanup `EPERM`). No package installed, screenshot produced or interaction accepted. The pre-existing server at `http://localhost:8899` answered HTTP 200 and was left running. The independent browser QA must replay every row in both themes at 375×812 and 1440×900, including Geometry after activation and all users of the shared stylesheet.

Device actions: none on Pixel 9, Pixel 4a, emulator-5554 or any other Android device. No ADB commands, package installs/uninstalls/launches, device/emulator/server starts or stops. A task-owned headless Chrome launch was attempted and exited with SIGABRT; the personal browser profile was not used.

---

# PR 1 — One of each (implementation pass 4)

Implemented on the current agent branch, 2026-12-03. This section supersedes earlier implementation status below. Read `DESIGN.md` and `relecture-gemini-pr1-passe3.md`. `llms.txt` is absent from this sparse checkout. No browser, staging, commit, push, publication or PR action was performed, as explicitly requested for this pass.

## Shared components

- **`website-static/assets/v2.css`:** a delimited **Components** section in the final `components` cascade layer owns `.page-intro`, `.card`, `.btn` / `.btn--primary` / `.btn--secondary`, `.field`, `.badge`, `.media` and `.code`. Existing semantic classes remain as script/layout hooks. Their component layout rules moved into this section; their alternate fills, borders, padding, radii, shadows and CTA typography were removed. The shared header theme control also moved here rather than remaining a checker exception.
- **`website-static/assets/pages/*.css`, `assets/home.css`, `assets/chrome.css`, `shopify/shopify.css`, `assets/site.css`:** removed the former component definitions. Remaining page rules arrange content, scene controls, media and component children. This includes less obvious card/action aliases such as `app-sdk`, `tip`, `plan`, `chapter-copy`, `cta` and `quick-link`. Guide steps and FAQ disclosures reuse `.card`.
- **Public HTML:** attached the shared classes to cards, CTA links/buttons, URL inputs, selects, status/licence badges, media frames and preformatted code. Repeated CTA hooks remain intact; the canonical primary class is assigned at most once per document. Live viewer model titles and detected-platform states remain application content rather than marketing introductions.
- **`website-static/tools/check-coherence.mjs`:** definitions of card/button/field classes outside the marked entry-sheet section now fail, including page aliases, nested media rules and functional selectors. Component-child typography such as `.card h2` remains permitted. The explicit exception map has one justification per control: visually hidden file upload, scene-toolbar icon controls, and official store/browser artwork. The checker remains a source heuristic, not a computed-style audit.
- **`tools/test-website-coherence.cjs`:** tests reject definitions in entry/page CSS, attempted page-local Components markers and functional-selector bypasses. **`tools/test-site-viewer-api.cjs`:** accepts additional attributes on the model select, so attaching `.field` does not break the existing runtime contract fixture.

## Blind review, point by point

All entries below describe source changes; visual acceptance remains pending the parent capture audit.

| Review | Correction |
| --- | --- |
| P1.1 Geometry mobile | Scene/canvas/poster remain in `.geometry-stage`; controls are a full-width static card below it. Removed local fixed positioning and translation. Component-layer flow rules apply before and after activation. Existing real `assets/demos/geometry.webp` and scene-gate “View in 3D” consent are retained. The colour input initializes from the generated primary role **before** the engine consent callback, so it is populated on mobile too. |
| P1.2 Works today | `.uc-pill` and its former variants use `.badge`: text-dim on surface-raised, with no inherited opacity or pale status fill. Calculated role contrast is **5.33:1 dark / 8.04:1 light**. |
| P2.1 Platforms grid | Removed featured-card column spanning, switched every column to `minmax(0,1fr)`, kept responsive equal columns and gap 12. |
| P2.2 Geometry desktop | Same static, full-width controls row below the bounded stage; no translated floating panel across the scene. |
| P2.3 Credits licences | Licence links use the same neutral `.badge`, with the same measured contrasts; cobalt fill removed. |
| P2.4 Playground URL | Text/URL inputs and selects use the same capsule `.field`; disabled text retains text-dim at full opacity. |
| P2.5 AI preview | Both preview and inner scene slot use media geometry. “Rendered by SceneView” moved inside the scene slot, inset by space-12. |
| P2.6 Web demo | `.media` fills the available width; removed the 720 px maximum on the live-demo frame. Shared media radius and clipping apply. |
| P2.7 Web code | `.code` has equal space-24 padding, internal horizontal scrolling, preserved lines and a max-content code child. |
| P2.8 Production | One column below 480 px; brand headings use manual hyphenation, normal word breaking and normal overflow wrapping. |
| P2.9 Intros/subsections | Shared introduction puts heading and body on the left in the same column, max 62ch. Removed centred subtitle margins and the narrow centred Privacy/Companies content widths and Credits note. |
| P2.10 Home active dot | Uses on-inverse against inverse: **17.20:1 dark / 17.06:1 light**. |
| P2.11 CTA geometry | Capsule, size-action height, automatic width, left-aligned label/arrow with a fixed token gap; mobile retains that contract even in column action groups. |
| P2.12 Card geometry | Shared surface, 1 px hairline, radius-card, space-24 padding, no shadow or branded fill. Shared card grids use gap 12. |
| P3.1 Inline links | One component-layer underline rule covers prose links, table/list/definition content and `.text-link`. Buttons and badges retain their own interactive shape. Existing DEPRECATION.md is linked. |
| P3.2 Intro top spacing | Shared space-48 top / space-32 bottom padding; Sponsors and Scene Lab now use `.page-intro` too. |
| P3.3 Select chevron | `.field` explicitly retains the native select arrow with inset end padding and theme colour-scheme. Geometry’s select uses the same class. |
| P3.4 Disabled text | Shared `.field:disabled` uses text-dim without opacity reduction, overriding the old 0.45 opacity. |
| P3.5 URL parameter | `?url=<model>` carries `.nowrap` in Open; the shared rule wins over its old URL wrapping treatment. |
| P3.6 Web wording/code | Removed the initial empty code line and contradictory “Two lines” comment; replaced “The lightest way” with “Add interactive 3D models to your website.” |
| P3.7 Poster/units | Scene Lab mobile stage matches the poster’s 5:4 ratio, with top object alignment rather than a square letterbox. Credits model sizes use a nonbreaking space before MB. |

## Verification

Actual output from the completed checks:

```text
Website coherence OK (39 public pages, 40 stylesheets).
# tests 49
# pass 49
# fail 0
# tests 50
# pass 50
# fail 0
CSS syntax OK (40 stylesheets).
Inline JavaScript syntax OK (63 scripts).
```

- Targeted suite: `node --test tools/test-website-coherence.cjs tools/test-scene-gate.cjs`.
- Existing suite: `test-website.cjs`, `test-hero-fit.cjs`, `test-model-input.cjs`, `test-site-viewer-api.cjs`. Direct execution here reports 48 passes and two missing-asset fixture failures. All **50** pass from the already existing `/private/tmp/sceneview-site-tests` directory with `SITE_ASSET_ROOT` pointing there. Its tools/site links resolve to this checkout; no fixture or sparse-checkout configuration was changed.
- Every stylesheet was parsed recursively with the existing tinycss2 installation at `/private/tmp/sceneview-css-tools`. Classic inline scripts were compiled with Node `vm.Script`.
- WCAG luminance calculations used the actual generated token values for both themes. They establish the stated role-pair contrasts; they do not measure browser pixels.
- `git diff --check` passes. No SDK code changed or SDK build ran. Generated design tokens, DESIGN.md, model assets and generated changelogs were not edited.

**Parent verification:** rerun the light/dark capture matrix at 375×812 and 1440×900 for every page sharing v2.css. Verify Geometry before/after consent, scene-slot labels, native select arrows, long licence badges, Home layout/selection, right-edge code scrolling and the Scene Lab poster. No screenshot or computed-layout result is claimed here. The static checker cannot prove viewport primary-action counts, text fit or all selector-cascade effects.

**Device actions:** none. No ADB commands, package installs/uninstalls/launches, device/emulator starts/stops, or server changes.

---

# PR 1 — Gemini pass 2 corrections (implementation pass 3)

Implemented on `codex/site-un-seul-style`, 2026-12-03. No browser, staging, commit, push or PR operation was performed: this brief explicitly assigns the commit and visual audit to the parent. This section supersedes the older handoff and audit status below. `llms.txt` is absent from this sparse checkout; `DESIGN.md` and the complete supplied Gemini review were read.

## P1 — all eight addressed in source

1. **Credits / Privacy empty heroes:** removed the opaque `::before` rules in `assets/pages/credits.css` and `privacy.css`, and the obsolete fixed-header offset. Both existing `<h1>` elements now have no covering layer. Shared chrome aligns their containers to `--grid` / `--gutter`.
2. **Geometry mobile footer collision:** `assets/chrome.css` places all Geometry information, presets, controls and attribution in normal document flow at every width, before the common footer. The stage and loading overlay have bounded sizes.
3. **Geometry desktop panel geometry:** the multi-line panel uses `--radius-card`, padding 16 and gap 12. Presets occupy a separate wrapping row. Attribution has its own row. Select width no longer inherits the full-width form-control rule.
4. **Production Volkswagen overflow:** shared `.app-card` rules give every card padding, `min-width:0` and wrapping headings. Cards have a 12 px gap and independent borders.
5. **Home product selector:** `assets/home.css` uses two equal columns at every width, a card-radius outer container, padding and gap 12, and independently bordered capsule tabs. Labels can wrap; obsolete mobile border removal was removed.
6. **Platforms contrast:** status badges and code strings use `--text-dim` instead of `--hairline`. In `platforms-showcase.html`, Apple images become inline copies of the existing vector with `currentColor`; shared CSS provides explicit icon sizes and `--text`.
7. **Web code:** `web.html` uses semantic `<pre><code>` for the existing multiline snippet. Shared pre rules preserve whitespace and use internal horizontal scrolling. Every stylesheet declaration using `--web-code` explicitly disables ligatures; the shared semantic code rule does too. Legacy code-card line wrapping in `assets/site.css` was repaired.
8. **Open gutter:** `assets/chrome.css` gives its main content `--grid`, `--gutter` and section padding; inline code wraps at usable boundaries, while long URLs can break as needed.

## P2 — all outstanding items addressed in source

1. **Theme control:** the old span's 9 px circle/border is removed, leaving one glyph. Text/icon use `--text`; the control edge uses `--outline`. Shared focus outlines use `--text`.
2. **Open structure:** removed the duplicate brand link from `open/index.html`; its page background is `--page`, with the existing common header/footer and no boxed footer radius.
3. **Geometry primary actions:** Reset uses a surface fill with outline and normal text. The scene activation control is secondary on this page, leaving Add Shape as the one primary action.
4. **View / Web heading backgrounds:** already fixed before this pass; not reimplemented.
5. **Hero surfaces / shadows:** removed the Companies and Use Cases covering pseudo-elements. Shared introduction rules use the page ground. Companies glance cards start at least 24 px after the introduction, use gap 12 and explicitly have no shadow.
6. **Hero alignment / Teams height:** `assets/chrome.css` aligns AI, Platforms, Showcase and Web introductions to their headings. Companies and Credits use the shared grid width. Generic page introductions, including Teams, use 48 px top / 32 px bottom padding and a wider heading measure rather than the old tall 13-character column. Intro text is body size, left aligned, immediately after the heading.
7. **Radii / tangent rules / gaps:** Playground stage and dock, AI preview, Home selector and Geometry stage use container/media radius roles. App grids have no top rule and gap 12; nested Credits / Showcase grids remove redundant lateral padding. Playground model pills have independent outline borders and gaps.
8. **Selection / controls:** Scene Lab quality links, Playground lighting/model controls and code tabs use `--inverse` / `--on-inverse`. Playground dock text uses `--text-dim` with 12 px padding and gaps. View category borders use `--outline`.
9. **Primary colour:** generated cobalt tokens were already fixed and were not edited. AI user avatars and bubbles now use `--surface-raised` / `--text`, including dark-theme overrides.
10. **Grid widths:** Scene Lab bar/main and View container use `--grid` / `--gutter`. View sample lists explicitly reset list padding, markers and inline margins, removing the approximately 40 px browser-default indent.
11. **Geometry ground:** stage background is `--surface`. Its WebGL context now permits alpha and clears transparently, so the canvas uses the frame's theme ground instead of a hard-coded dark colour.

## P3 — small fixes included

1. AI title-bar empty dots are hidden; Conversation / Preview tracking is zero.
2. Reset's generated arrow is suppressed. Native colour swatches are rounded in WebKit and Firefox; activation stays inside the bounded stage.
3. Credits license-note paragraphs use the available card width.
4. Playground poster uses `object-fit:cover` with a media radius. **Tradeoff:** the real portrait capture is cropped to fill the existing stage; the parent should check the subject remains useful on mobile.
5. Docs / Production introduction text uses the same left-aligned body treatment as other page intros.
6. View lock icon gets a 4 px optical top offset.

## Static enforcement and verification

`website-static/tools/check-coherence.mjs` now rejects non-none shadows on card classes, zero radius on named containers unless declared edge-to-edge, code typography without an explicit ligature opt-out, and flattening/wrapping declarations on pre selectors. Eight new regression cases exercise rejection and allowed floating/edge-to-edge cases. This is a conservative source check: it does not resolve computed cascade, prove viewport-specific primary-action counts, or detect every possible class name.

Actual output:

```text
Website coherence OK (39 public pages, 40 stylesheets).
# tests 35
# pass 35
# fail 0
# tests 50
# pass 50
# fail 0
CSS syntax OK (40 stylesheets).
Inline JavaScript syntax OK (63 scripts).
```

- Targeted suite: `node --test tools/test-website-coherence.cjs tools/test-scene-gate.cjs`.
- Existing suite: `tools/test-website.cjs`, `test-hero-fit.cjs`, `test-model-input.cjs`, `test-site-viewer-api.cjs`. Direct execution in the sparse checkout produced 48 passes and two ENOENT failures (missing dragon GLB and manifest). All 50 passed from the existing `/private/tmp/sceneview-site-tests` fixture directory, with `SITE_ASSET_ROOT` pointing there. Its tools/site links read this checkout; no fixture was replaced or sparse checkout expanded.
- CSS parsing used the existing tinycss2 installation through `PYTHONPATH=/private/tmp/sceneview-css-tools`, recursively checking grouping rules and declarations. The initial system Python lacked tinycss2; no dependency was installed. Classic inline scripts were compiled with Node `vm.Script`.
- WCAG luminance calculation over generated dark/light roles, against page, surface and raised surface: minimum `text` contrast **11.19 / 14.38**, `text-dim` **5.33 / 8.04**, `outline` **4.08 / 3.92**. These verify the chosen role pairs; computed browser styles and glyph rendering remain for visual review.
- `git diff --check` passes. No SDK code changed or SDK build was run. Generated design tokens and `DESIGN.md` were not edited.

**Parent handoff:** rerun the light/dark desktop/mobile screenshot audit across every page sharing `v2.css`. In particular verify Geometry after activation, the transparent WebGL ground, Apple vectors, Home selector wrapping, Teams height and the Playground poster crop. No visual result is claimed as browser-verified in this pass.

**Device actions:** none. No ADB commands; no installs, uninstalls, launches, package changes, device/emulator starts or stops, or server changes.

---

# PR 1 visual-audit corrections — 2026-12-03

The nine audit items are implemented in the working tree of `codex/site-un-seul-style`. No commit, staging, push or PR action was attempted in this follow-up: the explicit brief assigns those steps to the parent. The earlier migration report is retained below as historical context.

1. **Icon ligatures:** `companies.html`, `ai-3d.html`, `web.html` and `platforms-showcase.html` no longer contain Material icon classes. Decorative icons were removed because adjacent text already names their purpose. Comparison checks, dashes and architecture connectors use accessible inline SVGs, `currentColor`, 20 px. `tools/check-coherence.mjs` rejects any element class containing `material-symbols` or `material-icons`; regression fixtures cover both spellings and quote styles.
2. **Web visibility:** `assets/pages/web.css` no longer paints an opaque, absolutely positioned `::before` over the hero. Its content is ordinary HTML and needs no JavaScript to become visible. Removed obsolete fixed-header spacing.
3. **Mobile geometry:** `geometry-demo.html` wraps only the canvas and poster in `.geometry-stage`, so the activation button belongs to the scene frame. `assets/pages/geometry-demo.css` and the higher shared chrome layer place all information, presets, controls and attribution in normal flow at widths ≤820 px. The real poster is `assets/demos/geometry.webp` (20,080 bytes, 750×270), cropped from the existing desktop Geometry audit capture at `/private/tmp/claude-501/audit-pr1/dark/d-dark-localhost:8899_geometry-demo.png` (x450, y140, 750×270), excluding its UI. It is not the unrelated legacy `geometry.jpg`. Engine consent remains unchanged.
4. **Empty frames:** `assets/pages/showcase.css` removes the opaque hero cover, exposing the actual title and introduction. `assets/scene-gate.css` keeps gallery canvases invisible until `.scene-live`, so a loading or missing model cannot cover the real poster. `assets/pages/ai-3d.css` bounds the chair preview with an explicit aspect ratio and removes the extra header offset; `ai-3d.html` removes the perpetual typing decoration. Existing model paths are unchanged.
5. **Platforms:** `assets/pages/platforms-showcase.css` removes body header compensation and uses `--page` for the hero and CTA backgrounds. Shared header markup is retained.
6. **Eyebrows:** removed eyebrow elements across the public HTML, including the AI/platform/Web hero badges and the playground stage label. The production section retains an ordinary heading and its accessible ID. Documentation maturity information now appears in body sentences. The checker rejects uppercase declarations with tracking greater than 0.02em regardless of family (including equivalent rem/px literals); tests cover Inter, mono and the allowed boundary. This static check cannot resolve inherited declarations across selectors.
7. **Decoration:** `sponsors.html` and `assets/v2.css` remove the large cube and generated 01/02/03 prefixes; the work entries use one content column. `ai-3d.html` removes decorative step digits; the three app guide stylesheets remove numbered pseudo-element boxes.
8. **Home selector:** `assets/home.css` uses two equal columns on mobile, allows labels to wrap and keeps every tab inside the available width.
9. **Fonts:** `assets/v2.css` contains `button, input, select, textarea { font: inherit; }`. `assets/chrome.css` also overrides the viewer fallback's inline system font with `--web-small` and shared colour roles. Malformed adjacent declarations encountered in the shared button/activation overrides were repaired.

`changelog.d/unreleased-site-single-style.md` records the audit fixes. No generated file, SDK source, model asset or external redirect was changed.

Verification actually run:

```text
Website coherence OK (39 public pages, 40 stylesheets).
# tests 27
# pass 27
# fail 0
# tests 50
# pass 50
# fail 0
Inline JavaScript syntax OK (63 scripts).
CSS syntax OK (all site stylesheets).
```

The 27 tests are `node --test tools/test-website-coherence.cjs tools/test-scene-gate.cjs`. The existing four-file suite initially reported 48 passes and two ENOENT failures in the sparse checkout (dragon GLB and manifest absent). It then passed all 50 from the already prepared `/private/tmp/sceneview-site-tests` fixture directory with `SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests`; its `tools` and `website-static` links read this checkout. No sparse checkout expansion was performed. Inline classic scripts were compiled with Node's `vm.Script`; all CSS was parsed recursively with tinycss2. `git diff --check` passes.

**Pending parent verification:** no browser was opened and no new screenshot matrix was produced, per the brief. The parent must rerun the 53-page light/dark audit at 375×812 and 1440×900, including no-JavaScript Web visibility, Geometry flow after activation, the chair poster during model loading/failure, header alignment and computed control/fallback fonts. These visual outcomes remain unverified locally. No SDK build was needed.

**Device actions:** none. No ADB commands, package installs/uninstalls/launches, device or emulator starts/stops, or server changes.

---

# Single-style website migration

This work extends the existing WIP on `codex/site-un-seul-style`. No SDK source, generated design tokens, redirect destinations or page URLs were changed. No push or PR creation was performed; the parent script owns those steps.

## 1. Generated values

`website-static/assets/v2.css` imports `design-tokens.css`; the old `tokens.css` is deleted. The entry sheet owns the existing motion/layout constants and semantic syntax colours. All site CSS reads generated colour, font, type, space and shape roles. Page rules remain isolated through CSS scope and cascade layers while every public document links the same entry sheet. `chrome.css`, `home.css`, `site.css`, `support.css`, `scene-gate.css`, `assets/pages/*.css` and `shopify/shopify.css` were migrated. The support prompt no longer fetches its own stylesheet. Former inline declarations and UI display states use stylesheet classes.

The legacy desktop grid remains 1,280 px, expressed as `--space-32 * 40`; see the reference gaps below. The generated `--size-content-max` remains unchanged and is used by narrow viewer content.

## 2. Public pages and chrome

39 public pages pass the gate. Each links only `/assets/v2.css`, has one site header/footer, and uses the same five navigation URLs. Existing short refresh stubs, including `/demos/`, retain their destinations and are excluded from public-document checks. The demos destination, `/playground.html`, gets the same engine consent policy. Viewer-specific toolbars in Rerun and the scene loading lab remain present below the shared header.

## 3. Purge

Removed gradient backgrounds/text, glow elements, decorative chapter numbers and obsolete version callouts. Source-visible copy has no banned superlatives or manual semantic versions. Metadata, script values and URL/cache versions are outside the visible-copy check. No version exceptions are currently needed. Historical platform retirement text links to the existing details without inventing a replacement release number. The main-page product labels no longer mention Shopify; existing `/shopify/` destination URLs remain intact.

## 4. Home

Removed the paint, macro and everywhere animation-only chapters. The live scene and posters use the page ground. Existing transparent catalogue captures of the same models replace white-background home posters, without generating product imagery. Container, media and control radii read their respective generated roles. The mobile home has an explicit “View in 3D” control.

## 5. Renderer lifecycle

`scene-gate.js` defers engine requests for width ≤820 px, coarse pointer, reduced motion and Save-Data. AI and platform galleries expose real static model posters, start only one desktop entry automatically, dispose the active renderer before opening another and allow stopped entries to reopen. Web uses its real Toy Car poster. Playground waits before loading Filament/SceneView and uses a WebP converted from its existing dragon capture. That conversion is the only new bitmap. Existing fullscreen demo canvases are bounded to scene frames so shared chrome remains reachable.

## 6. MkDocs

`docs/mkdocs.yml` selects Inter and JetBrains Mono. `docs/docs/stylesheets/extra.css` copies the generated light/dark roles, labels their origin and keeps the existing Material layout. A MkDocs build was not run: this sparse checkout lacks the full documentation/build environment.

## 7. Static gate and regressions

`check-coherence.mjs` rejects literal CSS colours, legacy imports/links, additional document stylesheets, inline CSS, banned visible copy, manual visible versions, gradient text, unsupported font families, uppercase code-family labels, multiple eager canvas/model-viewer elements and inconsistent chrome/navigation. It scans every local CSS file as well as recursive imports. The CI path filter includes the two new test files and runs them in the existing free static job.

Real final output:

```text
Website coherence OK (39 public pages, 40 stylesheets).
# tests 50
# pass 50
# fail 0
# tests 22
# pass 22
# fail 0
Inline JavaScript syntax OK (175 scripts).
CSS syntax OK
```

The existing suite was run with its four requested test files from `/private/tmp/sceneview-site-tests`, where `website-static` and `tools` link to this checkout. Only the missing source fixture files were materialized there from Git or the existing asset cache; release asset SHA-256 values were checked against the manifest. `SITE_ASSET_ROOT` points at that temporary fixture. The sparse checkout was not expanded. The 22 new tests cover static diagnostics, all four engine-consent criteria and gallery disposal/reopening. `git diff --check` passes.

## Verification limits and reference gaps

- Browser access discovery returned `The browser access host is unavailable`. No viewport/theme screenshot matrix or blind capture review was completed. These remain unverified; Node checks do not prove visual layout, GPU rendering, accessibility contrast outside the tested syntax roles, or real pointer interaction.
- `DESIGN.md` §5 still names generated `tokens.css`, while the explicit brief names `design-tokens.css`. This change follows the brief and leaves the generated reference untouched.
- The generated content maximum is 480 px. The reference does not give a wide desktop website grid token; retaining the existing 1,280 px grid avoids an unrequested layout change. A source-token decision is still needed in `profile-private/design/`.
- The reference has no browser support policy for CSS scope/cascade layers. Their rendering support could not be checked in the unavailable browser.
- No Android, iOS or SDK build was run because no SDK code changed.
- Device actions: none. No ADB commands, installs, uninstalls, launches, package changes, emulator actions or device/server starts/stops.

## Commit handoff blocker

All edits remain in the current branch's working tree. Staging failed before any commit:

```text
fatal: Unable to create '/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-site-un-style/index.lock': Operation not permitted
```

The active sandbox does not permit the Git index write, despite the advertised writable `.git` root; escalation is unavailable. No alternate index, repository or credential path was used. The complete binary patch is `/private/tmp/sceneview-single-style.patch` and includes new tests, the real-capture poster, this report and the changelog fragment. The existing checkout already contains those changes; the patch is a backup, not something to apply on top of them.

Planned logical commits for the parent script:

1. `fix(website): migrate public pages to generated design roles` — site HTML/CSS/JS except the checker, existing-suite expectation updates, scene lifecycle tests and changelog fragment.
2. `docs: align MkDocs fonts and colours with generated roles` — the two MkDocs files.
3. `test(website): enforce single-style coherence in CI` — checker, coherence regression tests, CI wiring and this report.

## Touched HTML pages

- `website-static/ai-3d-ar-app-android.html`
- `website-static/ai-3d.html`
- `website-static/companies.html`
- `website-static/credits.html`
- `website-static/docs.html`
- `website-static/embed/index.html`
- `website-static/furniture-fit-stairs-doors.html`
- `website-static/geometry-demo.html`
- `website-static/go/android/index.html`
- `website-static/go/chatgpt/index.html`
- `website-static/go/claude/index.html`
- `website-static/go/codex/index.html`
- `website-static/go/discord/index.html`
- `website-static/go/github/index.html`
- `website-static/go/index.html`
- `website-static/go/ios/index.html`
- `website-static/go/mcp/index.html`
- `website-static/go/npm/index.html`
- `website-static/go/sponsor/index.html`
- `website-static/go/web/index.html`
- `website-static/index.html`
- `website-static/open/index.html`
- `website-static/photo-to-3d-shopify.html`
- `website-static/platforms-showcase.html`
- `website-static/playground.html`
- `website-static/preview/embed.html`
- `website-static/preview/index.html`
- `website-static/privacy.html`
- `website-static/production.html`
- `website-static/rerun/index.html`
- `website-static/scene-lab.html`
- `website-static/shopify/index.html`
- `website-static/showcase.html`
- `website-static/sponsors.html`
- `website-static/teams.html`
- `website-static/use-cases.html`
- `website-static/view.html`
- `website-static/web.html`

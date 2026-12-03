# Pass 12a — site pages after the blind pass-11 review

Status: source corrections and automated checks complete; **visual acceptance is still pending**. No commit, push or PR was made, as requested for this pass. No files under `docs/`, `samples/`, `.well-known/` or the generated `website-static/js/sceneview-web.js` bundle were changed.

Read `DESIGN.md`, both supplied reviews, and all supplied site screenshots (`/private/tmp/claude-501/cap-p11/sceneview/*-{d,m}.jpg`) before editing the corresponding pages. Contact sheets used for inspection are `/private/tmp/p12-before-0.jpg` through `p12-before-7.jpg`; the Playground desktop crop was also inspected at full width. The table below distinguishes what was seen in those **before** captures from the resulting source changes. It does not claim that after captures were observed.

## Point-by-point changes

| Brief | Pages and files | Before capture → screen change implemented |
|---|---|---|
| 1 · C1 | All static headers, home GitHub action; `tools/prepare-site.py`, `.github/workflows/docs.yml` | Empty GitHub star spans → `{{GITHUB_STARS}}` is resolved once at build time from an explicit count or GitHub, optionally authenticated with `GITHUB_TOKEN`. Counts use compact rounding; invalid/unavailable/zero values remove the entire span. A live API read returned **1393**, displayed as **1.4k**. The workflow supplies its existing GitHub token. The browser does not fetch star data; GitHub was removed from static CSP connect sources. Rerun's existing interception of its third-party viewer's update request remains local and does not send that request. |
| 2 · C2 | `assets/v2.css`, `assets/chrome.css`; all headers | The redundant Menu capsule was visible next to the five desktop links → the component layer now hides it above 820 px and retains the mobile menu. Shared chrome normalizes header button sizing, theme-button margin and current-link pseudo-elements. **Pixel equality with `/docs/quickstart/` has not been measured.** The docs template's empty star span remains a 12b integration concern; this pass does not edit docs. |
| 3 · Web API | `web.html`, `playground.html`, `assets/spatial.js`, `tools/test-site-viewer-api.cjs` | Uppercase helper code and 18 incompatible API cards → lowercase `sceneview.createViewer`, promise-based loading, numeric `setCameraOrbit(theta, phi, distance)`, `setCameraTarget`, and `destroy`. Checked against the actual `sceneview-web` Main.kt registry and TypeScript declarations in the main repository/HEAD. Public snippets explain that the site's live preview uses a separate internal helper. Install cards now contain scrollable `pre/code` blocks and Copy buttons. The bundler example imports the package for its side effect, then reads `window.sceneview`. Intro says Alpha; the Android production-equivalence and bundle-size claims were removed. |
| 4 · Docs entry | `docs.html` | Supported-platform detour → meta refresh and canonical point directly to `/docs/`, with a one-line fallback. The five navigation links and shared footer remain to preserve the existing contract. |
| 5 · App identity | `shopify/index.html`, `photo-to-3d-shopify.html`, `furniture-fit-stairs-doors.html`, `ai-3d-ar-app-android.html`, home section anchor, `v2.css` | Four app pages appeared without context; Shopify had touching icon/text and concatenated prices → each opens with “An app built with SceneView” linking to `/#built-with-sceneview`. Visible package labels are replaced by “Android app”; store URLs retain their IDs. Shopify is the single app page. The photo article is short and links to it, without a repeated screenshot or prices. Shopify prices contain actual spaces (`$0 · Free`, `$49 / 30 days`, `$19 one-time`), icon gap is 16 px, main uses the shared width/gutter, and FAQs use the shared details treatment. |
| 6 · Viewer roles | `demos/index.html`, `embed/index.html`, `preview/index.html`, `preview/embed.html`, `open/index.html`, `view.html`, `v2.css` | Demos duplicated Playground; embed had site chrome and two signatures; preview had two bars and no mobile gutter → Demos is a short directory linking to Playground and Showcase. Embed contains only the iframe viewer and one “Powered by SceneView” link. Preview retains only the main site header, uses the page ground and site gutters. Model viewers accept both `?model=` and `?url=`; old links remain valid. The coherence checker explicitly requires zero header/footer only for the iframe endpoint and retains the regular-page contract elsewhere. |
| 7 · Layout | `ai-3d.html`, `production.html`, `companies.html`, `platforms-showcase.html`, `web.html`, `geometry-demo.html`, `scene-lab.html`, `go/*`; shared `v2.css` | AI preview was a narrow slice and mobile chat clipped → poster returns to normal 4:3 flow and chat has no maximum height. Production's heading appeared below its paragraph → explicit desktop grid rows place the heading first. Company action text can wrap inside its border and status pills cannot break inside words. Platform support gets the shared container/gutter. Web's badge leaves the activation control's position. Geometry attribution wraps as a single aligned group. Scene Lab grid children can shrink and its Models table has its own bordered scroll area. Go pages have 24 px flow spacing and wrapped action rows. **375/1440 overflow measurements are pending browser access.** |
| 8 · C3 | `rerun/index.html`, `v2.css` | Second full-width recording toolbar, truncated URL and icon-only mobile action → recording controls now sit inside the page intro on the site grid; one page h1 remains. Share/Open in app keep labels on mobile. Loaded metadata can appear inside that intro. URL placeholder reads “Recording URL (.rrd)”, input wraps independently of Load, and Play badge has padding/margin. |
| 9 · Showcase | `showcase.html`, `assets/demos/web-catalogue.webp`, `v2.css` | Duplicate dark car Web Demo with Sketchfab copy → one Web Demo card, linking to `/web-demo/`, uses the supplied current light capture showing the KitchenAid mixer and SceneView/Icosa Gallery/Poly Haven catalogues. Apple-demo sentence removed. Play action uses the same outlined button as other actions. The live section now contains Geometry only. **`samples/web-demo/site/` is not extracted in this worktree and was not edited; adding the Web Demo return link remains for its owner.** |
| 10 · Contradictions | `companies.html`, `ai-3d.html`, `web.html` | Weekly-release claim and old Kotlin names → companies states “Releases are published without a fixed schedule,” consistent with the dated entries inspected in `CHANGELOG.md`; code names are `SceneView`/`ARSceneView`; Android TV stays Alpha. `/comparison/` is an existing redirect to `/docs/comparison/`, so its monthly-release claim and any conflicting docs platform labels must be reconciled in 12b. No docs source changed here. |
| 11 · Public copy | `use-cases.html`, `scene-lab.html`, `companies.html`, `credits.html`, `assets/sponsors.js` | In-review issue notes, raw filenames, unexplained metrics and self/Guest sponsor entries → room page title is “Room scan — SceneView”, removes review/issue blocks and replaces the terrace bug log with measurement guidance. Third SwiftUI note is a disclosure like the others. Source links say what the code does. Scene Lab has a session-measurement intro and SceneView title suffix. Sponsor script filters Guest, the project name and the collective's own profile. Policy/support/governance/credit links use readable labels. The terminal output no longer has a shell prompt. |
| 12 · Playground | `playground.html`, `assets/spatial.js`, `assets/posters/dragon-web.webp` | AR photograph and a pre-load placeholder → a real studio-rendered dragon thumbnail copied from the repository's Web Demo assets, plus useful public-package code before 3D activation. Generated orbit/target coordinates have at most three decimals, with numeric argument validation. Files requiring conversion get a clear GLB-export placeholder rather than a copyable internal converter call. The products link now explains that the gallery offers models to inspect. |
| 13 · P3 | home, Teams, sponsors, app FAQ, privacy, credits, viewer; `v2.css` | Two-card home rows left an empty third column → two equal columns, one on mobile. Teams offers sit in three compact columns, one on mobile. Open Collective buttons use their label width. Adoption destination links are underlined. Open FAQ question gets the same surface/border/padding as closed questions. Home's “Open a model” uses an existing transparent car render; the white-backed Expressive Robot thumbnail is omitted from its credit entry while preserving its attribution. Viewer product thumbnails get the outline role as a mid-tone ground in dark mode so black objects remain readable. Privacy table terms do not split inside words and the table scrolls within its container. Web Demo product-thumbnail styling belongs to the unextracted sample and remains unchanged. |
| C4 · Direct docs links | Shared static footers and legacy AI/SwiftUI entry links | Desktop quickstart now goes directly to `/docs/compose-multiplatform/`. Static links to retired SwiftUI codelabs go directly to the retirement policy; the AI entry goes to the reference-and-prompts section. No docs page was edited. |

## Verification

Actual output from the checks run for this pass:

```text
node website-static/tools/check-coherence.mjs
Website coherence OK (39 public pages, 39 stylesheets).

node tools/check-docs-coherence.mjs
Docs coherence OK (62 Markdown pages; 246 documented historical/external version occurrences).

SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests node --test tools/test-*.cjs
# tests 155
# pass 155
# fail 0

python3 tools/test-prepare-site.py
Ran 3 tests
OK

python3 tools/test_generate_sitemap.py
Ran 8 tests
OK

git diff --check
(no output; exit 0)
```

The JavaScript suite includes the five-link contract, internal-helper API checks, a new public-package example execution/argument check, model framing, renderer activation gating, tone mapping, sponsor self/Guest filtering and the existing model-conversion checks. Existing model/catalogue checks now consistently respect `SITE_ASSET_ROOT`, because this worktree omits the physical GLBs and asset manifests. No Gradle build or device test is relevant to the HTML/CSS/build-script changes.

Browser QA was attempted through a locally assembled site at `http://127.0.0.1:8912`: Playwright's installed Chrome exited immediately with `SIGABRT` (`browserType.launch: Target page, context or browser has been closed`). The integrated browser then returned `The browser access host is unavailable`. Consequently there are **no new pass-12 screenshots, no observed pixel comparison, no measured overflow assertion and no blind after-review**. Logs: `/private/tmp/p12-browser.log`, `/private/tmp/p12-all-tests.log`, `/private/tmp/p12-public-tests.log`. The screenshot harness is `/private/tmp/p12-browser.cjs`; its intended cases are 375×812 and 1440×900, light and dark. This must run once browser access is available before visually accepting the pass. A Blender attempt to rerender the credits thumbnail also aborted; no generated result was used.

Deferred to 12b: docs-only P1/P2 items, comparison/changelog content reached through docs redirects, docs-header star integration and pixel comparison, Android-TV labels inside docs. Local missing platform GLBs, raw local 404 and “preview could not load” artifacts were not treated as site defects.

Device actions: **none**. No adb commands, installation, uninstallation, app launches, emulator operations or server start/stop on any device. Only the task's local HTTP preview was started and stopped.

---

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


## Pass 7 — MkDocs shares the site reference; pass 6 follow-up

Scope: local changes on `codex/site-un-seul-style`. No commit, push or publication, as requested for this pass. Browser acceptance belongs to the parent's subsequent build served under `/docs/`; the changes below are implemented, not yet visually accepted.

### Documentation

1. `docs/overrides/partials/header.html` copies the site's logo, five links and Theme control, with Docs active. Material's search dialog remains accessible from Search. Sections opens the existing mobile drawer. `docs/mkdocs.yml` removes both navigation-tabs features; section navigation stays in the sidebar. Page URLs and the generated API tree are unchanged.
2. `docs/overrides/partials/footer.html` copies the site's footer, including its link groups. No second Material footer is rendered.
3. `docs/docs/stylesheets/extra.css` copies the generated dark/light roles, web typography, and shared chrome rules, with provenance comments. Material primary, background, foreground variants, accent, code, table and link colours refer to roles. The page uses `--page`; selection uses the inverse pair. Native-only font stacks are omitted. `docs/overrides/main.html` loads `/assets/theme.js`, provided by the surrounding site at deployment.
4. `docs/hooks/markdown_pages.py` substitutes `{{ sceneview_version }}` from root `gradle.properties` / `VERSION_NAME` in `on_page_read_source`, before YAML metadata parsing. The HTML, descriptions and exported Markdown receive the same resolved version. Missing VERSION_NAME fails the build. Installation and current-release claims are tokenized, including stale quickstart and recipe recommendations. Frozen source-evidence links remain at their inspected revision.
5. The anti-slop scan found two promotional descriptions in `free-3d-models.md`: “Stunning visual” becomes “Globe model”; “Next-gen space station” becomes “Lunar space station”. No section emoji or eyebrow remains. The ↔ in the Apple API-mapping heading expresses a relationship and is retained.
6. `tools/check-docs-coherence.mjs` checks overrides, navigation, active Docs link, Material search, shared theme script, allowed font families, superlatives, section emoji, eyebrows, and all numeric release references. Exceptions require exact source context and a reason; stale exceptions fail. `tools/docs-version-exceptions.json` is the auditable historical/external inventory. `tools/test-docs-coherence.cjs` exercises acceptance and rejection, including stale current releases, missing chrome and historical references. `.github/workflows/ci.yml` runs the checker and tests in `website-coherence`, triggered by docs, version, checker or inventory changes.

### Pass 6 findings

| Finding | Implementation | Browser replay still required |
|---|---|---|
| NEW-01, P1 | Platform viewer frames with deferred controls use automatic height; the activation button remains in normal flow below the poster. | All five unique entries, both sizes and themes; button clipping and activation. |
| NEW-02 | `assets/theme.js` owns theme initialization, persistence, accessible labels and toggling for the common header. All 16 missing routes load it. Duplicate handlers in `v2.js` / `site.js` and early initializers in Open / Rerun are removed. Rerun's local button delegates to it and a theme observer restarts its viewer. Material uses the same `sceneview-theme` choice and `data-theme`, synchronized to its body scheme. | Toggle and reload each route; navigate site → docs → site; Material search and drawer. |
| NEW-03 | `#d-budget` wraps and permits long measured values to break. | Auto / Low detail at desktop and mobile widths. |
| NEW-04 | View toast uses `--inverse` / `--on-inverse`. | Load the local 3MF and Copy link in both themes. |
| NEW-05 | AI example activation buttons use secondary page/text roles. The hero retains the primary activation. | Scroll through every example at desktop width. |
| NEW-06 | Preview Share starts disabled with “Choose a model to share it.” The reason is associated via `aria-describedby`; a model enables Share and hides the reason. | Empty state and valid model; native share delivery remains outside automated verification. |
| P2.6 | Geometry's real capture is cropped inside a separate media frame, removing the black sky corners; the activation action stays outside that crop. No generated or recoloured imagery. | Light poster / frame continuity and useful crop at both sizes. |
| P2.7 | Scene Lab's deferred fox poster uses a bottom-aligned 2:1 crop, removing the original image's large transparent top area. | Fox including feet and activation action at 375 px. |
| P2.8 | Web failure overlay spans its full parent and uses `--radius-media`. | Force model failure and inspect overlay dimensions in both themes. |
| P2.14 | The scoped AI window max-width of 1100 px is removed, aligning the window with the shared content grid. | Window and heading x positions at 1440 px. |
| P3-01 | Showcase's scoped 640 px callout constraint and automatic horizontal margins are removed. | Callout aligns with the shared container and remains left aligned. |
| One-off console exception | `assets/spatial.js` defers camera fit when canvas width or height is zero. A runtime regression test exercises hidden → visible resize. This addresses an invalid-aspect path; the original gesture sequence was not reproduced in a browser. | Repeat the original Playground interaction sequence and local-3MF replay. |

### Verification actually run

- `node website-static/tools/check-coherence.mjs`: `Website coherence OK (39 public pages, 40 stylesheets).` The checker now also requires the common theme script wherever the masthead appears, including short redirects.
- `node tools/check-docs-coherence.mjs`: `Docs coherence OK (61 Markdown pages; 352 documented historical/external version occurrences).` Changelog is excluded.
- `node --test tools/test-*.cjs` in the sparse checkout after the test updates: `# tests 124`, `# pass 122`, `# fail 2`. The only failures are missing `samples/web-demo/site/models/animated_dragon.glb` and `assets/manifest.json`.
- The same test suite in `/private/tmp/sceneview-pass7-tests`, with `tools`, `website-static`, `docs` and `gradle.properties` linked to this checkout and the existing supplied fixture directories linked from `/private/tmp/sceneview-site-tests`, with `SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests`: `# tests 124`, `# pass 124`, `# fail 0`. Fixtures were not rewritten. This includes shared-theme persistence/Material synchronization and zero-width camera-fit regressions.
- `/private/tmp/claude-501/docs-build/venv/bin/mkdocs build -f docs/mkdocs.yml -d /private/tmp/sceneview-pass7-docs`: exit 0, `Documentation built in 16.15 seconds`, MkDocs 1.6.1 / Material 9.8.2. The generated quickstart says `SceneView 4.79.0 sets these floors`. Build warnings: missing contributing.md in this sparse checkout; relative llms.txt link; absent cairosvg/PIL social-card dependencies; existing spatial-audio anchor links. No generated API source was edited.
- Exact `website-coherence` test selection (`node --test tools/test-website-coherence.cjs tools/test-scene-gate.cjs tools/test-docs-coherence.cjs`): `# tests 63`, `# pass 63`, `# fail 0`.
- JavaScript syntax checks and `git diff --check`: exit 0.
- No browser acceptance or new screenshots in this pass: the parent requested a subsequent browser verification of the assembled site. No SDK / Gradle build was needed or run.

Device actions: none on Pixel 9 wireless, Pixel 4a `09291JEC223501` or `emulator-5554`; no install, uninstall, launch, start or stop. No adb server, emulator or Gradle daemon action. No browser process or local server started/stopped.

### Every current-version replacement

The tables below list source locations; multiple tokens on one line are counted individually. Historical “since” boundaries, frozen package versions and external requirements are not upgraded. The changelog is unchanged and intentionally outside this inventory.

50 lines; 51 version tokens.

| Source | Previous version(s) | Reason |
|---|---|---|
| `docs/docs/3d-ar-library.md:23` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:24` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:26` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:37` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:60` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:108` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:181` |  | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/3d-ar-library.md:182` |  | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/ai-context.md:17` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/ai-context.md:18` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/android-xr-emulator.md:127` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/android-xr.md:63` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/android-xr.md:339` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/android-xr.md:341` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/cheatsheet.md:19` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/cheatsheet.md:20` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/codelabs/codelab-3d-compose.md:32` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/codelabs/codelab-ar-compose.md:15` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/comparison.md:30` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/compose-multiplatform.md:16` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/index.md:36` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/index.md:98` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/index.md:107` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:670` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:671` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:674` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:675` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:874` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/migration.md:875` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/nodes.md:17` | 4.79.0, 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/platforms.md:49` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/platforms.md:93` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/quickstart-tv.md:12` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/quickstart.md:21` | 4.63.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/quickstart.md:127` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md:3` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md:25` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/ar-measure-and-fit.md:3` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/ar-measure-and-fit.md:8` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/glb-animation-studio-relight.md:3` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/glb-animation-studio-relight.md:8` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/migrate-2x-to-4x.md:3` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/migrate-2x-to-4x.md:17` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/migrate-2x-to-4x.md:19` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/migrate-2x-to-4x.md:29` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/migrate-2x-to-4x.md:95` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/native-ar-product-placement.md:3` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/recipes/native-ar-product-placement.md:14` | 4.76.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/sceneform-replacement.md:24` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |
| `docs/docs/sceneform-replacement.md:25` | 4.79.0 | Current installation or release description; now `{{ sceneview_version }}`. |

### Every retained numeric version occurrence

Each occurrence is listed, including repeated versions on one line. The JSON inventory also stores exact source context for CI.

| Source | Version | Reason |
|---|---|---|
| `docs/docs/3d-ar-library.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/3d-ar-library.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/3d-ar-library.md:15` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/3d-ar-library.md:27` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/3d-ar-library.md:29` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/3d-ar-library.md:134` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/ai-development.md:110` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/android-xr-emulator.md:23` | `35.6.7` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr-emulator.md:130` | `1.0.0-beta01` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr-emulator.md:133` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr-emulator.md:399` | `35.6.7` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr-emulator.md:402` | `8.9.1` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr-emulator.md:415` | `35.6.7` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:17` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:18` | `1.0.0-beta01` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:19` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:20` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:66` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:67` | `1.0.0-beta01` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:344` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:345` | `1.0.0-beta01` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/android-xr.md:346` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/architecture.md:5` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/architecture.md:230` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/cheatsheet-ios.md:2` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/cheatsheet-ios.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/cheatsheet-ios.md:7` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/cheatsheet-ios.md:21` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/cheatsheet-ios.md:857` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/cheatsheet-ios.md:858` | `1.0.0-beta02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/cheatsheet.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/codelab-3d-swiftui.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/codelab-3d-swiftui.md:45` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/codelab-ar-swiftui.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/codelab-ar-swiftui.md:34` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/guide-dynamic-sky.md:11` | `3.2.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/codelabs/guide-lines-text.md:11` | `3.2.0` | Historical introduction of physics or annotation geometry in SceneView 3.2.0. |
| `docs/docs/codelabs/guide-physics.md:11` | `3.2.0` | Historical introduction of physics or annotation geometry in SceneView 3.2.0. |
| `docs/docs/codelabs/index.md:13` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/codelabs/index.md:14` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/community.md:18` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/compose-multiplatform.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/compose-multiplatform.md:55` | `1.8.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:68` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:243` | `0.6.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:243` | `0.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:252` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:254` | `1.74.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:254` | `1.72.1` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:255` | `1.52.3` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:294` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:296` | `0.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:299` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:316` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:343` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/compose-multiplatform.md:363` | `1.8.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:11` | `0.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:13` | `0.7.3` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:14` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:15` | `1.79.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:18` | `1.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:23` | `0.4.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:26` | `0.6.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:52` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:84` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:85` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:87` | `0.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:90` | `0.6.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:92` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:93` | `1.79.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:93` | `0.9.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:97` | `0.6.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:128` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:146` | `1.72.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:152` | `0.7.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:153` | `0.6.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:179` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/desktop-filament.md:208` | `0.3.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/faq.md:12` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/faq.md:202` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/formats.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:13` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:18` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:22` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:23` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:63` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:66` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:117` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:121` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:146` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:169` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:170` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/index.md:190` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/migration.md:3` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:3` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:11` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:11` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:21` | `4.69.6` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:21` | `4.69.7` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:27` | `4.54.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:106` | `4.53.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:111` | `4.53.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:131` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:354` | `4.15.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:391` | `4.11.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:445` | `4.4.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:532` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:533` | `4.68.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:550` | `4.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:607` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:611` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:673` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:678` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:682` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:682` | `3.6.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:691` | `1.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:699` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:701` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:716` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:734` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:752` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:775` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:795` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:801` | `4.54.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:833` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:851` | `3.6.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:870` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:871` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:1096` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:1131` | `1.10.5` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:1132` | `1.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:1161` | `1.77.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/migration.md:1161` | `1.57.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/performance.md:419` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/platforms.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:21` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:22` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:23` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:27` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:28` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:55` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:63` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:113` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:119` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:125` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/platforms.md:131` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-flutter.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-flutter.md:18` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-ios.md:2` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-ios.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-ios.md:7` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-ios.md:48` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-ios.md:54` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-react-native.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-react-native.md:11` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/quickstart-tv.md:13` | `1.0.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/quickstart.md:27` | `9.4.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/quickstart.md:27` | `9.5.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/quickstart.md:28` | `2.4.21` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/quickstart.md:32` | `4.18.0` | Pinned SceneView compatibility release for the older AGP 8 / compileSdk 36 toolchain. |
| `docs/docs/recipes.md:9` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes.md:11` | `4.63.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/recipes.md:13` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md:21` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md:84` | `1.1.0-alpha02` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/recipes/android-mobile-jetpack-xr-bridge.md:155` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/ar-measure-and-fit.md:242` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/blender-pipeline.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/recipes/glb-animation-studio-relight.md:99` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/ios-visual-polish.md:2` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/recipes/ios-visual-polish.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/recipes/ios-visual-polish.md:8` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/recipes/migrate-2x-to-4x.md:22` | `9.4.0` | External dependency, toolchain requirement or recorded external verification; not the SceneView release. |
| `docs/docs/recipes/migrate-2x-to-4x.md:113` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/recipes/native-ar-product-placement.md:106` | `4.76.0` | Frozen source link or source-inspection evidence; changing it would claim unperformed verification. |
| `docs/docs/samples-ios.md:2` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples-ios.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples-ios.md:8` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples-ios.md:16` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:10` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:64` | `4.69.7` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:66` | `4.69.7` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:133` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/samples.md:146` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/sceneform-replacement.md:29` | `4.18.0` | Pinned SceneView compatibility release for the older AGP 8 / compileSdk 36 toolchain. |
| `docs/docs/sceneform-replacement.md:118` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/showcase.md:7` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/showcase.md:64` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/showcase.md:182` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |
| `docs/docs/troubleshooting.md:80` | `4.28.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:3` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:3` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:3` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:10` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:10` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:10` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:13` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:13` | `2.3.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:14` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:14` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:14` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:16` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:16` | `1.66.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:16` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:16` | `1.51.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:17` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:18` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:21` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:21` | `3.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:21` | `1.56.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:22` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:22` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:22` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:31` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:31` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:65` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:65` | `1.56.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:65` | `1.48.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:65` | `2.0.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:66` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:66` | `1.66.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:66` | `1.51.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:66` | `2.2.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:67` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:67` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:67` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:67` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:68` | `2.3.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:68` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:68` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:68` | `2.2.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:69` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:69` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:69` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:69` | `2.2.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:70` | `3.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:70` | `1.56.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:70` | `1.53.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:70` | `2.1.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:71` | `4.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:71` | `1.71.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:71` | `1.53.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:71` | `2.3.20` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:72` | `4.67.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:72` | `1.77.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:72` | `1.57.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:72` | `2.4.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:81` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:81` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:81` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:87` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:88` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:91` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:92` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:101` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:101` | `2.0.21` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:101` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:102` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:104` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:104` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:108` | `1.17.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:109` | `8.9.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:130` | `1.56.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:130` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:132` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:132` | `1.66.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:133` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:133` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:138` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:139` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:139` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:139` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:139` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:140` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:141` | `1.66.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:141` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:144` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:156` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:169` | `1.48.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:169` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:171` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:171` | `1.51.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:171` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:171` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:171` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:172` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:174` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:176` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:176` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:176` | `3.0.0-alpha04` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:182` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:187` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:187` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:210` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:212` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:212` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:213` | `2.3.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:231` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:235` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:263` | `2.3.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:268` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:278` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:280` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:281` | `2.3.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:283` | `4.40.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:290` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:294` | `4.67.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:300` | `9.4.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:309` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:310` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:313` | `4.67.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:314` | `4.67.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:317` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:317` | `1.77.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:317` | `1.52.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:317` | `1.57.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:320` | `1.77.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:325` | `3.0.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:404` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:406` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:424` | `4.38.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:429` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:429` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:429` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:429` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:431` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:435` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:435` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:453` | `4.40.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:463` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:463` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:463` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:464` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:464` | `8.9.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:465` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:465` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:465` | `1.68.2` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:466` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:467` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:468` | `2.3.0` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:468` | `2.3.1` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:469` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:470` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:470` | `1.77.3` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:471` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:472` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:473` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/upgrading-from-2-3.md:474` | `2.3.4` | Historical migration boundary, API introduction or dependency comparison. |
| `docs/docs/visionos-spatial.md:3` | `4.68.0` | Frozen end-of-life package or sample release; must not track current Android releases. |

## Pass 8 — SDK homepage and developer journey (2026-12-03)

Implemented locally; no commit or publication, as requested by the pass-specific brief. Automated checks are green. Visual acceptance is still open: no viewport/theme screenshot matrix or blind screenshot review was possible. Browser inventory returned `The browser access host is unavailable`; the native fallback returned `Computer Use was not approved to use Google Chrome`. The independent reviewer reviewed code only.

1. **Hero and common header.** `website-static/index.html` now introduces the Android open source SDK in one sentence, with a real night-circuit render, `Get started` linking directly to `/docs/quickstart/`, GitHub and a copyable Gradle dependency. Removed the app switcher and hero credits. The existing footer links discreetly to `/credits.html`. `tools/prepare-site.py` reads only `gradle.properties` → `VERSION_NAME`, substitutes `{{SCENEVIEW_VERSION}}` in HTML (including structured data) and generates `/version.json`. `.github/workflows/docs.yml` runs it before copying `website-static/` to `site/`; version changes trigger deployment. `assets/site-data.js` uses the JSON fallback for unresolved install text and disables Copy until a valid version is available. Stars come from GitHub's public API, cached in `sessionStorage`; an error leaves the GitHub link without a count. The common header on all static pages and `docs/overrides/partials/header.html` has the same GitHub icon/count; the five navigation links are unchanged. Restricted CSPs allow that API host.
2. **The code is the scene.** `assets/home-demo.js` restores the chair / fox / toy-car experiment from the old homepage concept, using the current SDK. One canvas, beside the Compose snippet; a native range input changes the actual model transform and the copyable `scaleToUnits` literal. Selection updates the model path, poster and accessible canvas label. The snippet explicitly sets `centerOrigin = Position(0f, 0f, 0f)` to match the browser transform; Fox uses its first animation in both previews. Desktop engine requests wait for intersection. Mobile, coarse pointers, reduced motion and Save-Data wait for the existing `View in 3D` consent gate. Executed tests invoke the real SDK's mouse and touch control handlers and verify orbit changes, rather than relying on an image or CSS. This does not constitute a real GPU/browser gesture test.
3. **Honest interactions.** Removed the old static chapters and inactive relight buttons that said “Move the car”, “Walk round it”, “A product page that turns”, or “Each set downloads as you scroll”. The hero is explicitly captioned as a render. Only the model/code section promises a live scene. Videos offer native playback controls.
4. **Images and scans.** Removed the Peugeot/automotive-brand mismatch, the Vespa/Sceneform pairing and the mixer/table claim. Two existing scan MP4s are restored with `controls muted playsinline preload="none"` and real posters. They never autoplay, including on Save-Data. Extracted and inspected frames from both 12-second videos; they show a terrace and a kitchen reconstruction. No duplicate adjacent chapter images remain. Complete homepage image inventory follows below.
5. **One adoption record.** `assets/data/apps.json` is the single list consumed by Home, Production and Companies through `assets/site-data.js`. It uses names and dependency observations already present in the repository: Volkswagen Group apps (one entry, four logos/links), Philips Hue, IKEA, Medal, Bitkey, Vocable, GeneXus Augmented Reality and TruVideo camera SDK. Existing Production logos are reused. Vocable now uses its own app icon from its public repository; provenance is recorded in `assets/brand/used-in/vocable-logo-source.txt`. Team-confirmed entries without supplied logos were not added. The renderer includes source/store links and evidence categories; failed data loading or disabled JS leaves an adoption-record link. The previous no-JS full-list expectation was intentionally changed to this fallback because the requested list is loaded from one JSON source.
6. **Android demo.** The homepage uses the existing Google Play badge asset and existing `io.github.sceneview.demo` store URL. No App Store badge. The Playground and quickstart also link onward to that Android demo.
7. **Where SceneView fits.** Three concise rows compare its role with Filament, Unity and Three.js; the full explanation links to `/docs/comparison/`. Android stable and web Alpha remain explicit.
8. **Playground.** Removed duplicate model pills; one model selector remains, with search that rebuilds its options while preserving the currently displayed model. A real poster is present before engine loading. Removed the Icosahedron sample because it had no matching poster; URL/local-file 3MF loading remains supported. `assets/spatial.js` updates the code after successful loading, with the displayed model URL, lighting, animation, camera and orbit limits; loading/failure states do not present old scene code as current. Internal animation names are shown as readable `Animation 1`, etc. Import/share/motion/reset controls wait for activation. The rover camera now fits a generated union of its 23 animation envelopes, sampled at 120 Hz, rather than a rest-pose box. `assets/rover-bounds.json` was produced by `tools/generate-hero-bounds.mjs`, whose optional source/destination/rate and conservative rigid-box mode preserve the original dragon defaults. Tests bind the rover envelope to the deployed GLB SHA-256 and project its bounds through every orbit angle at phone and desktop aspects. `/view.html` is linked as “61 real products in 3D”.
9. **Journey.** Home → `/docs/quickstart/`; the quickstart's Next steps now links to `/playground.html`; Playground → Android demo. Home also links directly to the Playground, Android demo and `/view.html`. Changes to other pages are limited to the requested common GitHub header and its API CSP permission; broader content/doc repairs remain for pass 9.

### Homepage image inventory

Paths below are relative to `website-static/`. Model credits remain in `/credits.html`; no generated credit entries were edited.

| File | What it shows | Accompanying text |
| --- | --- | --- |
| `assets/home/hero-circuit-1280.webp` | Red concept car on a wet, illuminated night circuit | “3D and AR for Jetpack Compose”; caption: “A glTF scene rendered with SceneView Web. Web is Alpha.” |
| `assets/home/vp-chair.webp` | Orange upholstered Sheen Chair | “The code is the scene”; selector “Sheen chair”; code path `models/SheenChair.glb` |
| `assets/home/vp-fox.webp` | Low-poly orange fox | Same section, after choosing “Fox”; code path `models/Fox.glb` |
| `assets/home/vp-car.webp` | Green toy car above red fabric | Same section, after choosing “Toy car”; code path `models/ToyCar.glb` |
| `assets/brand/used-in/volkswagen-logo.svg` | Volkswagen logo | “Volkswagen Group apps” / “Volkswagen on Google Play” |
| `assets/brand/used-in/audi-logo.svg` | Audi rings | Same group / “myAudi on Google Play” |
| `assets/brand/used-in/porsche-logo.svg` | Porsche wordmark | Same group / “My Porsche on Google Play” |
| `assets/brand/used-in/cupra-logo.svg` | CUPRA mark | Same group / “My CUPRA on Google Play” |
| `assets/brand/used-in/philips-hue-logo.svg` | Philips Hue logo | “Philips Hue”; Google Play build |
| `assets/brand/used-in/ikea-wordmark-black.svg` | IKEA logo | “IKEA”; Google Play build |
| `assets/brand/used-in/medal-logo-black.svg` | Medal logo | “Medal”; Google Play build |
| `assets/brand/used-in/bitkey-logo-black.svg` | Bitkey logo | “Bitkey”; Public build dependency |
| `assets/brand/used-in/vocable-logo.png` | Vocable app icon, green speech mark on purple | “Vocable”; Public build dependency |
| `assets/brand/used-in/genexus-logo-white.svg` | GeneXus logo | “GeneXus Augmented Reality”; Maven Central dependency |
| `assets/brand/used-in/truvideo-logo-white.svg` | TruVideo logo | “TruVideo camera SDK”; Maven Central dependency |
| `assets/brand/stores/google-play-badge-trimmed.png` | Official Google Play badge | “Try 3D and AR on Android”; accessible name “Get the SceneView demo on Google Play” |
| `assets/demos/scan-terrace-dark.webp` | Terrace reconstruction, video poster | “A terrace scan captured with the demo on a Pixel 9, replayed in the browser. Tap play to watch.” Video: `assets/demos/scan-terrace-dark.mp4` |
| `assets/demos/scan-kitchen-dark.webp` | Kitchen reconstruction, video poster | “A kitchen scan replayed as a cutaway in SceneView Web. Tap play to watch.” Video: `assets/demos/scan-kitchen-dark.mp4` |

### Verification and intentional test changes

Real outputs:

```text
node website-static/tools/check-coherence.mjs
Website coherence OK (39 public pages, 40 stylesheets).

node tools/check-docs-coherence.mjs
Docs coherence OK (61 Markdown pages; 352 documented historical/external version occurrences).

node --test tools/test-*.cjs
# tests 134
# pass 134
# fail 0

SITE_ROOT=/private/tmp/sceneview-pass8-preview node --test tools/test-website.cjs tools/test-hero-fit.cjs tools/test-model-input.cjs tools/test-site-viewer-api.cjs tools/test-home-journey.cjs
# tests 61
# pass 61
# fail 0

Static website version: 4.79.0
Compiled 61 inline classic scripts.
```

The full suite ran from the existing `/private/tmp/sceneview-pass7-tests` fixture directory with `SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests`. Its `tools`, `website-static`, docs and version-property links read this checkout; its supplied catalogue/manifest and sample GLBs cover files absent from the sparse checkout. The build-prepared suite used copied root HTML in `/private/tmp/sceneview-pass8-preview`, prepared with the actual Python build step; its assets link to this checkout. No fixture assets were rewritten. Direct sparse-checkout runs initially reported the already-known missing manifest/dragon files, as well as obsolete content expectations that were then updated. `git diff --check` passes. Node syntax checks pass for all three changed/new runtime modules; 61 inline classic scripts were compiled. Both scan videos report `duration=12.000000`.

`tools/test-website.cjs` intentionally replaces universe-switcher assertions with the single-scene/developer-navigation contract and checks the shared JSON adoption list plus its static fallback. `tools/test-site-viewer-api.cjs` intentionally drops homepage relight/pill/old-code/removed-Icosahedron expectations, accepts the build version token in source metadata, and tests current scene code, search and retained custom-file loading. Existing contrast/API checks remain. `tools/test-hero-fit.cjs` adds rover provenance and framing checks. `tools/test-home-journey.cjs` adds build/fallback version, API/cache/failure stars, lazy/consent lifecycle, actual scale transforms, real SDK mouse/touch handlers and the raw five-page content contract. Both CI workflows run the new journey tests.

The read-only independent code review found pivot, Fox animation, copied camera settings, poster, quickstart navigation and pre-consent control issues; these were corrected. It provided no visual approval. Actual GPU rendering, browser-native video playback, responsive layout at 375×812 and 1440×900, both themes, and the blind capture review remain unverified. A temporary local server returned HTTP 200 and was then stopped after browser access failed. No Android builds were needed.

Device actions: **none**. No ADB commands, installations, uninstallations, launches, device starts/stops, emulator changes or ADB-server changes. No commit, push or PR operation was performed.

## Pass 9 — site consistency, broken entry points and documentation (2026-12-03)

This pass preserves the staged pass 8 work. It changes shared chrome and the explicitly requested home/Playground links and metadata, not their product journey or scene design. No commit, push, deployment or PR creation was performed: the pass-specific instruction says **do not commit**.

### Point-by-point result

| Brief | Changes and evidence | Verification limit |
|---|---|---|
| 1. One site | All public pages use the same five navigation destinations, icon theme control, mobile menu and footer. MkDocs imports the actual generated tokens and `chrome.css`, with its section/search controls in a toolbar below the header. Rerun has one theme switch, a recording toolbar, no reserved viewer height before a recording opens, and matching page/footer backgrounds. Geometry controls now precede the scene. Scene Lab retains its tool bar below the shared header. Showcase drops the retired iOS card and the entire empty Platform gallery; surviving cards use real Android/web/geometry captures. AI quote squares and chat avatars are removed. Donation scripts, CSS and all imports are removed; Sponsors remains the funding destination. | Responsive appearance and GPU rendering have not been approved visually. |
| 2. Nothing broken | AI previews require explicit activation and retain their real poster beforehand. `/open/` explains demo/model parameters and links examples; its empty state no longer uses error styling. `/view.html?url=` retains the existing `showEmpty()` path, covered by regression tests. Public footers omit Scene Lab and Rerun; the demo list has direct Playground, View, Geometry and Web links. Lab progress names the primary Fox instead of implying that the displayed Fox is a sofa. The changelog is generated from root `CHANGELOG.md` into **87 minor-version pages and a 3,523-character index**, retaining every release heading; **50 relative repository links** become absolute GitHub source links. Contributing links receive the same repair at build time. Material's GitHub source widget is replaced with a plain link, as is the shared header's client-side stats lookup. Documentation tables scroll within their container and retain whole code terms. | HTTP 200 checks and the strict docs build verify local routes; no claim of a live external link crawl or interactive browser validation. |
| 3. Platform truth | Read the tracked `DEPRECATION.md` blob, materialized unchanged in this sparse checkout, and cross-checked `CHANGELOG.md`. **SDK packages: 4.68.0. Apple demo app: 4.69.7.** Android is Stable; web and desktop are Alpha. Apple/Flutter/React Native docs are grouped under End of life; the full repeated notice remains only on Platforms. Removed Apple store promotions and retired platform tiles. Companies names Maven Central/npm, not retired publication targets. WebXR wording distinguishes the actual Kotlin/JS `WebXRSession` APIs from the site's plain JavaScript viewer, which does not expose XR sessions. Public code examples name `SceneView.modelViewer()`. Retirement values in visible static copy are build tokens resolved from `DEPRECATION.md`. | WebXR browser/device behavior was not exercised. Internal `SVSceneGate` runtime calls remain intentionally: they enforce poster/consent behavior, and are not documented as SDK API. |
| 4. One Docs entry | Every main “Docs” link goes to `/docs/`. `/docs.html` redirects to `/docs/platforms/` and retains an accessible fallback link. The MkDocs landing page is a short target selector and developer reference index; its duplicate marketing pitch and archived-platform installation tabs are removed. | Hosting must publish the assembled root plus `/docs/`, as the existing workflow does. |
| 5. Footer | One footer content across public pages and MkDocs: Samples, API reference, Migration guide, Contributing, Discord, Changelog, Credits, Privacy, the four demos, Sponsors and Production. No internal tools, “All demos” misdirection, or selective “Made with SceneView” app list. | External API-reference hosting is not built by this documentation-only check. |
| 6. App pages | Added existing real app captures to Shopify, photo-to-3D Shopify, furniture fit, and Android AI/AR app pages. Shopify's large decorative cube is replaced by its actual product-review capture. WebP sizes: **Shopify 15,814 bytes; Will It Fit 40,022 bytes; 3D AR Viewer 55,776 bytes**. Four pages reuse three relevant source captures. Exact source paths and processing are recorded in `website-static/assets/apps/SOURCES.md`. | These are retained app captures, not fresh device captures from this session. |
| 7. Copy | Public website/reference links and visible hostnames use `sceneview.dev`. Companies no longer claims weekly releases on retired registries or shows a stale last-check version/date. Production says “See the dependency”. AI copy asks users to review/test generated code. The exclusive Compose-library claim is replaced by the verifiable “an open-source Compose-native 3D and AR library for Kotlin”. `/go/` offers explicit Android, browser and docs choices, without detection or automatic redirect. `/go/ios/` explains retirement. | The actual default environment CDN hostname is retained where Companies describes the implementation. Domain routing is a separate owner decision below. |
| 8. Small P3 fixes | A collapsed mobile Menu replaces the second navigation row. Theme is an icon with an accessible label updated by the shared theme controller. The contradictory “One scene. Three surfaces.” heading was already absent in pass 8; the maintained target list has three entries. | Actual 375×812 and 1440×900 layout remains unverified. |

### Files changed in this pass

- `website-static/**/*.html`: shared header/footer destinations, icon theme controls and mobile Menu; `sceneview.dev` links/metadata. Home and Playground changes are limited to those requested common elements.
- `website-static/rerun/index.html`, `open/index.html`, `geometry-demo.html`, `scene-lab.html`: tool-specific startup, empty-state, toolbar and progress corrections described above.
- `website-static/showcase.html`, `platforms-showcase.html`, `ai-3d.html`, `web.html`, `companies.html`, `production.html`, `go/index.html`, `go/ios/index.html`: remove empty/retired material, clarify platform/API copy and human entry paths.
- `website-static/shopify/index.html`, `furniture-fit-stairs-doors.html`, `photo-to-3d-shopify.html`, `ai-3d-ar-app-android.html`, and `assets/apps/*`: app screenshots, text alternatives and provenance.
- `website-static/assets/chrome.css`, `v2.css`, `site-data.js`, `scene-gate.js`: shared menu/footer styling, removal of donation CSS, removal of GitHub API calls while preserving install-version/adoption-data behavior, explicit poster activation. `support.js` and `support.css` are deleted.
- `docs/overrides/partials/header.html`, `footer.html`, new `source.html`, and `docs/overrides/main.html`: shared chrome, docs toolbar, simple GitHub source link and public-domain metadata.
- `docs/docs/stylesheets/extra.css`: imports canonical tokens/chrome instead of copied definitions; adapts Material controls/tables.
- `docs/docs/index.md`, `docs/mkdocs.yml`: developer entry index and archive navigation. Other changed Markdown guides remove duplicate EOL banners, repair repository links or normalize public URLs; `showcase.md` also removes the exclusivity claim. The generated `CHANGELOG.md` was not edited.
- `docs/hooks/markdown_pages.py`: virtual index/minor-release pages, preserved Markdown alternates and repository links. `.github/workflows/docs.yml` no longer copies the entire changelog into a single page.
- `llms.txt`: public website hostname. `tools/prepare-site.py`: retirement-version tokens read from canonical policy, alongside the existing current-release token.
- `tools/docs-version-exceptions.json`: remove exceptions whose obsolete banner/index lines were deleted. `tools/check-docs-coherence.mjs` and `website-static/tools/check-coherence.mjs`: `/docs/` navigation contract; generated Contributing is excluded from handwritten-version checking like the generated changelog.
- Tests: update navigation/domain/widget expectations in `test-website.cjs`, `test-site-viewer-api.cjs`, `test-home-journey.cjs`, `test-website-coherence.cjs`, `test-scene-gate.cjs`; add `test-site-consistency.cjs` and `test-docs-changelog.py`. Both CI workflows run the new regressions and watch their inputs.
- `changelog.d/site-consistency-and-docs.md`: change fragment. This report is appended without replacing the earlier passes.

### Actual verification output

```text
node website-static/tools/check-coherence.mjs
Website coherence OK (39 public pages, 39 stylesheets).

node tools/check-docs-coherence.mjs
Docs coherence OK (61 Markdown pages; 323 documented historical/external version occurrences).

SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests node --test tools/test-*.cjs
# tests 139
# pass 139
# fail 0

python3 tools/test-docs-changelog.py
Ran 3 tests
OK

SITE_ROOT=/private/tmp/sceneview-pass9-preview SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests node --test tools/test-website.cjs tools/test-hero-fit.cjs tools/test-model-input.cjs tools/test-site-viewer-api.cjs tools/test-home-journey.cjs tools/test-site-consistency.cjs
# tests 65
# pass 65
# fail 0

DYLD_FALLBACK_LIBRARY_PATH=/opt/homebrew/lib /private/tmp/sceneview-pass9-venv/bin/mkdocs build --strict -f docs/mkdocs.yml -d /private/tmp/sceneview-pass9-docs
INFO - Documentation built in 14.22 seconds

Static website version: 4.79.0
All static release and retirement tokens resolved.
Compiled 60 inline classic scripts.
```

Local HTTP checks returned **200** for `/`, `/open/`, `/view.html?url=`, `/go/`, `/docs/`, `/docs/platforms/`, `/docs/changelog/` and `/docs/changelog/4.79/`.

The full JavaScript suite uses the existing sparse-checkout fixture directory `/private/tmp/sceneview-pass7-tests`: its tool/site/docs symlinks read this checkout and its sample GLBs come from the retained asset fixture. The prepared suite uses copied HTML with build tokens resolved. Both workflow YAML files parse. `git diff --check` passes. Initial failures exposed stale `/docs.html` fixture expectations and an incomplete mock DOM; these were corrected, with an added desktop manual-preview regression. Direct source runs also hit sample GLBs absent from the sparse checkout; the supplied asset fixture was used rather than skipping the tests. No Android/Gradle build is relevant to these site/doc changes.

### Independent review and browser limitation

An independent read-only source review found and prompted corrections to the remaining Material GitHub widget, copied docs chrome, Rerun's hidden initialization container and old visible hostnames. A second source review confirmed those fixes. This is **source review, not blind visual approval**.

The attempted Chrome headless process exited with `SIGABRT` before a page opened. The CUA browser inventory reported `The browser access host is unavailable`; the native Chrome fallback returned `Computer Use was not approved to use Google Chrome`. Consequently no new responsive page screenshots, actual GPU-rendered scenes, touch/drag behavior or blind screenshot review can be claimed. These remain required before visual sign-off under `DESIGN.md`. This pass does not claim that the design PR is ready to merge.

### Decisions for Thomas — not made in this pass

1. **Canonical public hosting:** should `sceneview.dev` remain in the address bar? The visible text and canonical metadata now use it, but the externally managed `sceneview.dev → sceneview.github.io` redirect/DNS configuration was not changed. Decide whether to remove that redirect and make `.dev` the serving domain, or explicitly retain the redirect.
2. **Long-term home for app marketing pages:** retain the four app pages on the SDK site, or make the studio hub the canonical product home and redirect these URLs? This pass improves the requested pages in place; it does not choose a migration or remove their content.

Device actions: **none**. No ADB commands; no installs, uninstalls, launches, starts or stops on the Pixel 9, Pixel 4a, emulator or ADB server. The only attempted application launch was the failed desktop Chrome QA process.

## Pass 10 — paid support, serving domain, remaining site audit items (2026-12-03)

This pass starts from the committed passes 8 and 9. Changes are left **uncommitted**, as requested in the pass-10 brief; the parent owns the commit and PR. Domain serving and deployment remain with the separate domain session. No CNAME or workflow was changed.

### 1. Teams and source of every support amount

| Offer | Public amount and scope | Source |
|---|---|---|
| Incident | **$600**; one reproducible problem; within 3 business days, a minimal reproduction, cause, and workaround or costed fix | `git show ddbb7cb494d:website-static/companies.html`, `#commercial-support`; wording retained |
| 2.3 LTS | **$1,800 for 90 days**; one identified integration; answers within 2 business days; up to 1 day of work per month, further work quoted; **$600** previously paid for an Incident deducted | Same historical section; wording retained |
| Sceneform → SceneView diagnostic | **$500**; app and Sceneform dependencies reviewed, migration path and estimate; migration quoted after diagnostic, no public migration price grid or imposed deadline | Thomas's 2026-12-03 brief; confirmed in `profile-private/plans/_archive/2026-11/rentable-2026-11-23/README.md:88` (diagnostic-only amount) |

`website-static/teams.html` uses the existing `.card` / `.btn` components. One primary action opens email to `hello@sceneview.dev`. The optional form opens that same mailbox with structured integration details; its submit is secondary. Open Source Collective contracts and invoices, payment precedes all work, and the complete SDK remains Apache 2.0. The process is an actual ordered list without link arrows. Removed the custom-feature service pitch. `companies.html` → Versioning and support links directly to `/teams.html#commercial-support`.

No support amounts or contractual terms were added to the five main pages. Sponsors describes voluntary funding and loads sponsorship terms separately. The five-page static contract passes. The previously retained forbidden English sales word in the separate Shopify page and matching CSS selectors was renamed to “plans”; it no longer occurs anywhere in `website-static/`.

### 2. Public domain and indexing

The preceding pass had already migrated most HTML metadata, root `llms.txt` and documentation links. This pass replaces the remaining old hostname in serving sources, including URL-encoded viewer examples, the viewer's default environment URLs, its source map, package/funding metadata, SVG share artwork, analytics selectors, doc structured data, retained Markdown references, robots and the sitemap generator. GitHub repository URLs and `mcp.sceneview.dev` remain unchanged.

**25 additional tracked files** migrated from the old hostname in this pass (comparison against the current HEAD); the earlier pass had already handled the rest. All **53 static HTML pages** now have canonical, `og:url`, and absolute `og:image` / `twitter:image` metadata on `https://sceneview.dev`. The metadata pass includes utility/noindex pages and redirects; their existing indexing directives remain authoritative. MkDocs `site_url` is exactly `https://sceneview.dev/docs/`. Root `llms.txt` was already migrated, and there is no tracked `website-static/llms.txt` in this checkout; its assembled copy comes from the root reference.

The generated root sitemap contains **21 URLs**, including `/docs/`, the assembled `/web-demo/`, and both AI reference documents. It enumerates all indexable public HTML, excludes every `/go/*`, 404, noindex utilities and redirect-only pages. `robots.txt` points to the root and documentation sitemaps on `.dev`. The generator retains history-based dates and handles the omitted sample tree in a sparse checkout using the shared viewer as the available source for `/web-demo/`; complete checkouts retain both sources.

`check-coherence.mjs` rejects the old hostname in every public HTML file (including short redirects), sitemap, robots, root reference and the static reference when present, and requires canonical plus `og:url`. `check-docs-coherence.mjs` checks the exact MkDocs serving URL.

Remaining old-domain occurrences are intentionally outside served content: historical `CHANGELOG.md` and existing changelog fragments; generated knowledge archives; retained QA captures/fixtures and earlier report entries; the supplied repository `AGENTS.md` instructions; deployment workflow comments and the external `sceneview/sceneview.github.io` repository identifier. These are history, instructions, or deployment ownership, and were left intact. No old hostname remains in `website-static/`, documentation sources, or root `llms.txt`.

### 3. Audit checklist, preserving previous fixes

| Item | Result in this pass |
|---|---|
| Sponsors (§5) | Restored live tier cards and supporter wall with the existing card/button components. `assets/sponsors.js` reads tier name, amount, currency, interval and includes-description from the public Open Collective GraphQL JSON API, then reads active backers and avatars from `/sceneview/members/all.json`. Deduplicates profiles, omits admins/host and unsafe URLs. The static fallback has ledger links and a funding explanation, with no amount or face. Both API paths have a timeout and independent fallbacks. |
| Historical sponsorship reference | Read `git show 5652dada:website-static/sponsors.html`, including its final JSON member script. The old static tier amounts are **not copied**. The live endpoint currently returns Backer **$5/month**, Supporter **$25/month**, Bronze **$100/month**, Silver **$250/month**, Gold **$500/month**, with annual invoice equivalents in its descriptions. These are API observations, not constants in shipped HTML/JS. Runtime source is `https://api.opencollective.com/graphql/v2`, `collective(slug: "sceneview") { tiers { nodes { name description slug amount { value currency } interval } } }`. |
| Home browser demos (§9.14) | One content card each for `/web-demo/` and `/view.html`, using existing real rendered posters, no extra canvas. Poster sizes: **22,038** and **28,632 bytes**. Shared footer links remain. |
| Built with SceneView (§9.1) | Added the two existing real Android app captures to `assets/data/apps.json` and a lower home gallery. `site-data.js` renders 3D AR Viewer and Will It Fit from that catalogue. Existing production-evidence records remain on Home, Production and Companies; app-gallery records are excluded from those evidence rows. Capture provenance remains in `assets/apps/SOURCES.md`; no generated imagery or fresh device capture. |
| AI 3D | Pass 9 had already removed the empty avatar elements; verified the conversation markup. No repeat edit. |
| Showcase (§6) | Pass 9 had already removed the retired/empty iOS/TV cards and Platform gallery placeholders, kept real Android/Web media and set section ink/ground to theme roles. Verified source and retained those fixes. |
| Rerun | Retained the single site header and unbranded session toolbar. Empty state now flows in the document, without a fixed full-screen overlay or clipped page/footer. Footer uses `--page`. Added **116,808-byte** `assets/demos/example.rrd`, copied unchanged from tracked `samples/ios-demo/SceneViewDemoTests/Fixtures/android-cross-platform.rrd`, plus an explicit example link. Its `RRF2` header declares 0.38.1, matching the current web viewer. Playback still needs browser verification. |
| Embed / Preview | Added an explicit Damaged Helmet sample link to each empty state, using the existing `model` parameter and public Khronos sample asset. Embed's example stays inside its empty-state message so the error overlay cannot cover it. |
| Teams process | Ordered steps have no anchors or arrow decorations; all support terms and contact are described above. |
| Privacy | Both personal Gmail contact occurrences replaced by `hello@sceneview.dev`. |
| Footer (§5) | Static pages and MkDocs share Samples, Showcase, API reference, Android/Web/Desktop quickstarts, Migration guide, Contributing and Discord. No Scene lab link. Archived targets remain available from the docs archive. |

### Verification and limits

Actual output:

```text
node website-static/tools/check-coherence.mjs
Website coherence OK (39 public pages, 39 stylesheets).

node tools/check-docs-coherence.mjs
Docs coherence OK (61 Markdown pages; 323 documented historical/external version occurrences).

cd /private/tmp/sceneview-pass7-tests
node --test tools/test-website.cjs tools/test-hero-fit.cjs tools/test-site-viewer-api.cjs tools/test-model-input.cjs
# tests 56
# pass 56
# fail 0

python3 tools/test_generate_sitemap.py
Ran 8 tests
OK

python3 tools/generate-sitemap.py --check
Sitemap is up to date.
```

The JavaScript run uses the retained sparse-checkout fixture directory, whose `website-static` and `tools` symlinks resolve to this worktree and whose sample GLBs supply the files missing locally. An initial direct worktree run failed only on the two missing GLBs and the old assumption that Sponsors has exactly two external funding links. Updated that expectation to check the first two destinations, and added live-data rendering, deduplication, unsafe-avatar and offline-fallback regressions. The final 56-test run passes. No Android/Gradle build is relevant.

Live public JSON requests succeeded for tier details and supporters. No personal data from these responses was copied into the shipped source. Browser rendering, API CORS behavior in the actual page, responsive light/dark captures, sample model interaction, Rerun playback and blind visual review remain for the announced browser pass; this source/check pass does not claim visual sign-off.

Device actions: **none**. No ADB commands, installation, uninstallation, launch, start or stop on Pixel 9, Pixel 4a, emulator-5554 or the ADB server.

Additional actual verification:

```text
DYLD_FALLBACK_LIBRARY_PATH=/opt/homebrew/lib /private/tmp/sceneview-pass9-venv/bin/mkdocs build --strict -f docs/mkdocs.yml -d /private/tmp/sceneview-pass10-docs
INFO - Documentation built in 23.92 seconds

Five-page static contract OK.
Sitemap entries: 21
```

The 25 migrated files are:

- `DEPRECATION.md`
- `assets/manifest.json`
- `docs/docs/ai-development.md`
- `docs/docs/llms-full.txt`
- `docs/docs/privacy.md`
- `docs/docs/structured-data.json`
- `docs/mkdocs.yml`
- `tools/generate-sitemap.py`
- `tools/test-model-input.cjs`
- `tools/test-site-viewer-api.cjs`
- `tools/test_generate_sitemap.py`
- `website-static/.well-known/README.md`
- `website-static/assets/analytics.js`
- `website-static/credits.html`
- `website-static/embed/README.md`
- `website-static/funding.json`
- `website-static/js/package.json`
- `website-static/js/sceneview-web.js`
- `website-static/js/sceneview-web.js.map`
- `website-static/js/sceneview.js`
- `website-static/js/widget-fallback.README.md`
- `website-static/og-image.svg`
- `website-static/robots.txt`
- `website-static/sitemap.xml`
- `website-static/view.html`

Final metadata inspection verified **exactly one matching canonical and `og:url` on each of 53 HTML pages**, with absolute `.dev` share-image URLs. This caught and corrected pre-existing trailing-slash differences on short `/go/` routes. The copied RRD fixture matches the tracked source byte for byte. The strict documentation build generates `https://sceneview.dev/docs/` for the landing canonical and `og:url`, and its sitemap has no old-domain URL.

Additional related regressions, after updating the isolated coherence fixtures to include the new canonical/OG/indexing-file contract:

```text
cd /private/tmp/sceneview-pass7-tests
node --test tools/test-site-consistency.cjs tools/test-website-coherence.cjs tools/test-home-journey.cjs
# tests 57
# pass 57
# fail 0
```

The coherence regression suite intentionally contains one old-hostname fixture to prove rejection; it is not public content. `git diff --check` passes. The branch remains `codex/site-un-seul-style`; no commit, push, CNAME or deployment workflow mutation was performed.

## Pass 11 — public documentation for external developers

Scope: content and rendering in the existing documentation. Earlier passes already replaced the `/docs.html` platform cards with a redirect to `/docs/platforms/`; that entry now reaches a Desktop Alpha section linking to a real setup guide. The shared static footer is unchanged. No commit, push or deployment was performed: this pass explicitly leaves the commit to the parent.

### 1. Desktop and decision records

`docs/docs/compose-multiplatform.md` is now an external-app guide: published Maven dependency using `{{ sceneview_version }}`, imported `SceneViewer`/`ModelSource.Url`, JDK 21 requirement, Alpha status, model-load error callback, supported viewer features, and a source-checkout command clearly scoped to running the sample. The prior decision text and obsolete node counts are retained only in Git history. Public signatures were inspected through `git show HEAD:sceneview-compose/src/commonMain/kotlin/io/github/sceneview/compose/{SceneViewer,ModelSource}.kt`; this sparse worktree does not contain those source directories on disk. The guide links to the desktop sample rather than describing proposed integration work.

### 2. Removed pages and retained URLs

All paths below are relative to `docs/docs/`. Each retired page remains a short title, sentence and destination link at its original URL, outside the sidebar. No redirect plugin was added. The removed text is recoverable from Git history; there is no duplicate internal copy in the build. `docs/mkdocs.yml` also explicitly excludes `internal/` should future contributor notes be placed there.

| Retained short page | Destination |
|---|---|
| `desktop-filament.md` | `compose-multiplatform.md` — desktop Alpha setup and sample |
| `filament-artifacts.md` | `performance.md` — supported material/performance guidance |
| `recipes/demo-settings-sheet.md` | `integrations.md#material-3-material-design` |
| `recipes/sketchfab-streaming.md` | `recipes.md#load-a-model-from-a-url` |
| `recipes/ar-measure-and-fit.md` | `nodes.md#anchornode` |
| `recipes/native-ar-product-placement.md` | `codelabs/codelab-ar-compose.md` |
| `recipes/glb-animation-studio-relight.md` | `recipes.md#animation` |
| `recipes/migrate-2x-to-4x.md` | `upgrading-from-2-3.md` |
| `ai-development.md` | `ai-agents.md` |
| `ai-context.md` | `ai-agents.md#reference-and-prompts` |
| `quickstart-ios.md` | `end-of-life.md` |
| `quickstart-flutter.md` | `end-of-life.md` |
| `quickstart-react-native.md` | `end-of-life.md` |
| `cheatsheet-ios.md` | `end-of-life.md` |
| `visionos-spatial.md` | `end-of-life.md` |
| `samples-ios.md` | `end-of-life.md` |
| `recipes/ios-visual-polish.md` | `end-of-life.md` |
| `codelabs/codelab-3d-swiftui.md` | `end-of-life.md` |
| `codelabs/codelab-ar-swiftui.md` | `end-of-life.md` |

The four recipes explicitly labelled as not compiled/run have had their unverified code removed, not silently relabelled as verified. Demo-only scaffold, QA settings and Sketchfab resolver code are gone. `try.md` loses the agent installation post-mortem and stale catalogue counts. The format roadmap issue table is removed. Public prose across `nodes.md`, `cheatsheet.md`, `architecture.md`, `performance.md`, `recipes.md`, `troubleshooting.md`, `migration.md` and `upgrading-from-2-3.md` no longer presents issue identifiers as reader instructions. `integrations.md`, `nodes.md` and `samples.md` use descriptive document-link labels instead of raw repository Markdown filenames. Contributor instructions and the generated changelog remain distinct contributor/history material.

### 3. Contradictions resolved and sources

| Question | Retained answer and source |
|---|---|
| Upgrade a 2.x application | Target the current 4.x release directly; do not install an intermediate 3.x. `migration.md` explains that its 2.x-to-3.x section records the historical Compose transition. `upgrading-from-2-3.md` distinguishes the historical 2.3.4 patch path from the current API migration. Source: existing upgrade guide and its 2.x-to-4.x mapping, consistent with root `llms.txt`. Root `MIGRATION.md` is absent from this checkout; the actual public migration source is `docs/docs/migration.md`. |
| AI setup | `ai-agents.md` is the only setup reference. Keep `codex mcp add sceneview -- npx -y sceneview-mcp` and matching TOML; omit local-clone plugin commands from the external-app path. The Claude plugin includes Android and Web skills **and** registers MCP, so manual MCP configuration is an alternative, not a second mandatory registration. Source inspected: tracked `.claude-plugin/plugin.json` (`skills` and `mcpServers`) and `.codex-plugin/mcp.json`. `llms-full.txt` now links to this reference. |
| Web API | `window.sceneview` is lowercase; use `createViewer`, await `loadModel`, then methods exported by `SceneViewJS`/`NodeHandle`. Do not mix the separate site helper's `SceneView` API into the npm package. Source inspected: tracked `sceneview-web/src/jsMain/kotlin/io/github/sceneview/web/{Main,SceneViewJS}.kt`, `sceneview-web/sceneview-web.d.ts`, and the release workflow's published bundle name. Remove the monorepo `implementation(project(...))` installation and the unrelated site-helper example. |
| Node count | Remove the claim rather than invent a cross-platform count. Counts were inconsistent (27, 46+, 48+). `showcase.md`, `cheatsheet.md`, `platforms.md`, `try.md`, `llms-full.txt`, `manifest.json` and `structured-data.json` now describe node capabilities without a count. Historical changelog entries are untouched. |
| Versions | Current Markdown dependency examples use `{{ sceneview_version }}`. Delete the obsolete release-specific recipe heading. Refresh exact historical/external exceptions to remove deleted text; 246 occurrences remain documented. Version-synchronized machine metadata and compact reference keep their existing release synchronization mechanism. |
| Retired platforms | One `end-of-life.md` reference: SDKs frozen at 4.68.0 (November 2026), Apple demo separately at 4.69.7. Source: `DEPRECATION.md`. Remove installation sections from `platforms.md`, `3d-ar-library.md`, `samples.md` and the old Apple package-install instructions in `migration.md`; `architecture.md` points to the same policy. |

The example URL `/models/helmet.glb` returned HTTP 404 in a real request and was replaced in the new Web and Desktop guides with the Khronos Toy Car GLB, verified HTTP 200 and identified as CC0. The versioned npm browser bundle also returned HTTP 200. This is URL/source validation, not a claim that the viewer was exercised in a browser.

### 4–7. Markdown, code, mobile and images

- `docs/mkdocs.yml`: remove the custom Kotlin fence that bypassed normal highlighting; use SuperFences with the installed Pygments Kotlin lexer. Generated HTML now contains keyword-token spans.
- `codelabs/codelab-3d-compose.md`: separate prose from lists so Python Markdown renders actual list elements. General public-page cleanup fixes the same missing separators where present. Existing fenced `text` architecture diagrams stay fenced; the issue-shaped heading disappeared with the internal scaffold recipe.
- `ar-recording.md`: list recording states as separate inline-code values so the table contains neither escaped pipes nor literal HTML entity text. The retired React Native table is no longer public setup.
- `stylesheets/extra.css`: give highlighted code a dedicated top row for Copy, using existing spacing tokens. Retain the pass-7 horizontal-scroll table wrapper and non-breaking code cells for platform, comparison and privacy tables. There is no separate `arcamera-privacy` page in this checkout; `docs/privacy` is covered by the same table rule.
- Add actual repository captures to `quickstart.md`, `recipes.md` (model loading), `nodes.md` (geometry), `quickstart-web.md`, and both Android codelabs. No generated image, pictogram or decorative SVG was added.
- `use-cases.md`: replace seven hypothetical code examples, several of which relied on undeclared application helpers/materials, with five concrete integration paths, each illustrated by an existing real product/demo capture: Shopify product viewing, AR placement, room measurement, room capture inspection, and procedural geometry. Each case links to the public guide that explains its integration; there is no claim that a generic gallery image depicts an anatomy or face-filter application.

### 8. Checker and verification

`tools/check-docs-coherence.mjs` now rejects public demo internals, unverified-snippet disclaimers, issue-shaped headings outside fenced code, and monorepo project dependencies inside installation code fences. It additionally rejects `SketchfabAssetResolver`. Internal documentation is excluded. `tools/test-docs-coherence.cjs` covers positive and negative cases, including backtick/tilde fences, valid published installation and internal-page exclusion. `tools/docs-version-exceptions.json` removes stale entries from withdrawn pages and retains reasons for historical versions. The existing changelog fragment was extended; `CHANGELOG.md` and the generated API tree were not edited.

Actual checks:

```text
node --test tools/test-docs-coherence.cjs
# tests 21
# pass 21
# fail 0

python3 tools/test-docs-changelog.py
Ran 3 tests
OK

node tools/check-docs-coherence.mjs
Docs coherence OK (62 Markdown pages; 246 documented historical/external version occurrences).

cd /private/tmp/sceneview-pass7-tests
node --test tools/test-site-consistency.cjs tools/test-website-coherence.cjs tools/test-home-journey.cjs tools/test-website.cjs tools/test-site-viewer-api.cjs tools/test-model-input.cjs
# tests 95
# pass 95
# fail 0

python3 tools/test_generate_sitemap.py
Ran 8 tests
OK
```

The site suites use the retained sparse-checkout fixture directory, whose source/tool symlinks resolve to this worktree and whose sample assets cover missing local GLBs. An initial run detected a one-page footer mismatch introduced while changing the Desktop link; that isolated change was removed so the shared footer contract is intact. The corrected 95-test run passes. The sitemap required regenerated last-modified values after compact-reference edits; `website-static/sitemap.xml` was regenerated with the existing tool.

Visual verification is **blocked in this environment**: Chrome headless exits at launch with `SIGABRT` (`browserType.launch: Target page, context or browser has been closed`); the CUA fallback returns `The browser access host is unavailable`. No usable new captures were produced. Consequently, 375×812 and 1440×900 light/dark screenshots, pixel-level Copy/table verification, live browser execution of the Web snippet, and blind capture review remain unverified. Do not treat this pass as visual sign-off. The attempted capture matrix included every documentation source page, not just the changed guides; the failure occurred before a browser page opened. No Android/Gradle build is relevant to this documentation-only change.

Device actions: **none**. No ADB commands, package install/uninstall/launch/start/stop, emulator lifecycle change or ADB-server change on Pixel 9, Pixel 4a or emulator-5554. The only started service was the owned local documentation HTTP preview, stopped after verification.

Final build/link checks (generated site at `/private/tmp/sceneview-pass11-docs`):

```text
DYLD_FALLBACK_LIBRARY_PATH=/opt/homebrew/lib /private/tmp/sceneview-pass9-venv/bin/mkdocs build --strict -f docs/mkdocs.yml -d /private/tmp/sceneview-pass11-docs
INFO - Documentation built in 25.69 seconds (exit 0).

python3 /private/tmp/pass11-links.py
Generated docs: 152 HTML pages; 16374 local documentation links; 163 local images; 274 Kotlin highlight blocks; 0 broken targets.

python3 tools/generate-sitemap.py --check
Sitemap is up to date.

git diff --check
(no output; exit 0)
```

MkDocs emitted its existing Material end-of-life banner and informational notices for intentionally unlisted compatibility pages and absolute site asset URLs; no build warnings or missing-link/anchor diagnostics were introduced. The local link check resolves HTML targets, fragments and image files across the generated docs and existing static assets; it does not claim that every external website was tested. The last rendering inspection also caught and removed literal encoded pipe text in the recording-state table. The preview server owned by this pass has been stopped.

## Pass 12b — documentation after the blind pass-11 review

Scope: documentation only, plus the two legacy site codelab redirects that otherwise created redirect chains. No commit, push or PR creation, as explicitly requested for this pass. The starting working tree was clean. Pass 12a changes were already present and were preserved.

Read `DESIGN.md`, both supplied reviews, and all 122 supplied desktop/mobile documentation captures before editing the corresponding pages. Contact sheets used for that inspection are `/private/tmp/docs-before-0.jpg` through `docs-before-10.jpg`. These are **before** evidence, not screenshots of this pass.

1. **Redirect pages (P1-5).** Nineteen compatibility pages now declare an absolute `redirect:` destination. `docs/overrides/main.html` emits immediate refresh, exactly one destination canonical, and `noindex, follow`; their Markdown supplies a visible fallback. Retired-package pages say “Apple, Flutter and React Native are end of life since 4.68.0. See End of life.” All authored links now bypass these pages, including the shared documentation footer and both legacy site SwiftUI codelab entry points. `recipes.md` lists only the three actual standalone recipes; the current version comes from the existing build token. `tools/check-docs-coherence.mjs` rejects links to redirects in Markdown, HTML, reference links and MkDocs navigation, missing destinations and redirect chains. Nine regression cases cover these behaviors. Existing exact-context historical version exceptions were reconciled in `tools/docs-version-exceptions.json`; no current-release literal was added.
2. **Tables and mobile title (P1-3).** `docs/docs/stylesheets/extra.css` removes max-content table sizing and unbreakable inline code. Tables use available desktop width, normal cell wrapping, and a contained overflow area when narrow. `docs/hooks/markdown_pages.py` adds keyboard-focusable scrolling regions, a visible edge shadow and a written scroll hint; inline code receives `<wbr>` opportunities after `.` and `(` without changing copied text. The generated table structure was checked on `upgrading-from-2-3`, `performance`, `3d-ar-library`, `comparison`, `sceneform-replacement`, `platforms`, `quickstart` and the documentation home. Mobile H1 uses `--web-title` with sufficient specificity to override shared chrome typography, `hyphens: none`, normal word wrapping. **Desktop final-column visibility, mobile scroll interaction and title rendering remain visually unverified** because no browser can run here.
3. **Images (P1-4 / P2-7).** Removed the white AR-camera screenshots from `use-cases.md` and `codelabs/codelab-ar-compose.md`. Android quickstart, recipes and the 3D Compose codelab put their portrait after introductory text and constrain it to 320 px on desktop, 360 px on mobile, centered and below one viewport height. `quickstart-web.md` now shows the supplied real `/web-demo/` browser capture, including the rendered stand mixer, stored at `docs/docs/assets/images/web-demo-browser.jpg`. The supplied screenshot was inspected directly; it is not an AI-generated image or a new capture of the current deployment.
4. **End of life (P2-2).** `platforms.md` retains its Status column, moves maintained rows ahead of retired targets, gives Compose Multiplatform a viewer Alpha status, and replaces the misleading Apple/Flutter/React Native architecture diagram with the maintained Android/web/desktop render paths. Android TV remains Alpha, matching the site; `quickstart-tv.md` now says Alpha in its heading. `faq.md` describes Android, the web and desktop. `recipes/blender-pipeline.md` now has one GLB workflow for maintained targets, with no iOS conversion path. The SwiftUI codelabs leave the Getting started table; `end-of-life.md` links their historical source at the final SDK tag (both paths verified with `git cat-file -e`). Xcode, Flutter and React Native setup requirements move into a clearly marked historical section of `contributing.md`.
5. **Contradictions (P2-5).** `architecture.md` and both Compose codelabs use `SceneView` / `ARSceneView`, including step headings and module diagrams; genuine Filament `Scene` references remain. The FAQ delegates format support to `formats.md`, the single detailed source. `comparison.md` and the FAQ now match the site's “without a fixed schedule” release cadence. `samples.md` and `try.md` share the same 3D/AR tab descriptions, 45 demos / 43 listed on a phone, and a Play badge. The Android demo source is absent from this sparse checkout: counts come from the supplied `samples.md` fallback, while the two-tab rename is recorded in canonical changelog 4.78.0. This count was not independently audited against the app.
6. **Public prose (P2-6).** `samples.md` no longer explains the collator or fragment filenames. Link labels in `platforms`, `faq`, `community`, `cheatsheet` and `sceneform-replacement` name the end-of-life policy rather than its raw repository filename. The desktop section says “Compose Multiplatform desktop viewer.” Developer-oriented source references in `contributing.md` remain appropriate to that guide.
7. **AI claims (C8).** `ai-agents.md` describes API references, setup instructions, examples and validation tools supplied by the MCP server. Removed the first-try compilation promise.
8. **Header (C5).** The documentation tools row no longer adds a second bottom border; the shared masthead owns the single divider. The sidebar home is “Documentation”; the shared site navigation still says “Home.” Search and section navigation remain available.
9. **Nested sitemap requests (C9).** Material's generated `__config.base` was `../..` on nested guides. Its sitemap resolver treats that as a file URL, yielding a parent-folder sitemap request. The `config` override now changes only that generated base value to the directory `/docs/`, preserving the rest of Material's configuration, search and `navigation.instant`. A first build exposed that setting a local Jinja variable before `super()` did not alter the parent scope; the corrected override transforms the inherited configuration output. Built HTML checks assert `/docs/` and `navigation.instant` on all 152 pages and resolve the sitemap to `/docs/sitemap.xml`. Live network behavior remains unverified.
10. **P3 editing.** The changelog generator adds a latest-patch date and a one-line source summary to all 87 minor-version index entries, without editing generated `CHANGELOG.md`. Five historical groups (3.6.x, 3.3.x, 3.1.x, 3.0.x, 2.3.x) have no date in the canonical source and explicitly say “Date not recorded in release history”; no date was invented. `showcase.md` capitalizes “Composable node types.” The troubleshooting code example is indented inside checklist item 3 so item 4 continues the same list. All active codelabs separate Time, Level and What you'll build into distinct paragraphs. `tools/test-docs-changelog.py` covers multiline summaries, latest-patch selection and absent historical dates. `changelog.d/pr1-docs-pass12b.md` records this change.

### Verification and remaining visual gate

Actual results:

```text
node tools/check-docs-coherence.mjs
Docs coherence OK (62 Markdown pages; 252 documented historical/external version occurrences).

node --test tools/test-docs-coherence.cjs tools/test-site-consistency.cjs tools/test-website-coherence.cjs tools/test-home-journey.cjs tools/test-website.cjs tools/test-site-viewer-api.cjs tools/test-model-input.cjs
# tests 126
# pass 126
# fail 0

python3 tools/test-docs-changelog.py
Ran 5 tests
OK
```

The Node suite runs from `/private/tmp/sceneview-pass7-tests`, whose `docs`, `tools` and `website-static` symlinks resolve to this worktree. Initial broader-suite runs exposed two fixture omissions, not application failures: missing sparse-checkout `DEPRECATION.md` and unavailable Git context. The fixture now contains the canonical policy read from HEAD, and the test invocation sets `GIT_DIR` to this branch's existing Git directory. No Git configuration, remotes, tags or worktree metadata were changed.

Final build, local targets and built-HTML contract outputs are appended below. Local targets include files, image assets and fragments, including absolute sceneview.dev documentation links; external services were not exhaustively crawled. MkDocs' existing Material advisory and informational messages about absolute URLs / intentionally unlisted compatibility pages are not build warnings.

**Visual approval remains open.** Chrome headless fails at launch with `browserType.launch: Target page, context or browser has been closed` and `SIGABRT`. CUA inventory reports `Browsers: Error: The browser access host is unavailable`. Consequently no new 375×812 or 1440×900 light/dark captures, rendered table-column measurements, live instant-navigation network trace or blind review of the corrected screens are claimed. The code and HTML structure are checked; the intended screen changes above are not a substitute for after-capture evidence. No preview server was started in this pass because browser access failed before preview.

Device actions: **none**. No ADB commands and no install, uninstall, launch, start or stop on Pixel 9, Pixel 4a or emulator-5554; no emulator or ADB-server lifecycle changes. No Android/Gradle build was needed for these documentation changes.

```text
DYLD_FALLBACK_LIBRARY_PATH=/opt/homebrew/lib /private/tmp/sceneview-pass9-venv/bin/mkdocs build --strict -f docs/mkdocs.yml -d /private/tmp/sceneview-pass12b-docs
INFO - Documentation built in 10.44 seconds (exit 0).

python3 /private/tmp/pass12b-links.py
Generated docs: 152 HTML pages; 16305 local documentation links; 163 local images; 273 Kotlin highlight blocks; 0 broken targets.

python3 /private/tmp/pass12b-contracts.py
Built HTML contracts OK: 152 page configs, 19 redirects, 8 table pages, continuous checklist, dated release index and matching demo summaries.

git diff --check
(no output; exit 0)
```

## Pass 13 — blind review of pass 12

Scope: the supplied P1/P2 brief, with the low-risk P3 items below. **No commit, push, deployment or PR creation**, following the explicit instruction for this pass. The parent owns browser review and publication. Starting tree was clean. `material/search` is preserved. `/shopify/` remains an app page.

Read `DESIGN.md` and `/private/tmp/site-qa-inputs/relecture-gemini-p12.md`. Opened the supplied desktop and mobile captures of every affected page before editing, through contact sheets `/private/tmp/p13-captures-0.jpg` … `p13-captures-4.jpg` and `/private/tmp/p13-mobile-0.jpg` … `p13-mobile-4.jpg`. These are before evidence. No after screenshots are claimed: CUA returned `Browsers: Error: The browser access host is unavailable`. No preview server was started.

### P1 — files, changes and expected screen result

1. **Mobile documentation menu.** `docs/overrides/partials/header.html`: Sections is a native button with a menu SVG and `data-docs-toggle="__drawer"`; Search is a native button targeting `__search`. `website-static/assets/site-data.js` delegates activation to Material's existing checkboxes and focuses its search input. `docs/docs/stylesheets/extra.css`, `.docs-tools .theme-button`: 40 px minimum height, 8/12 px token padding, `--outline` border, capsule shape and shared small type. Expected at 375 px: both controls visible on one row, keyboard activatable, opening the existing drawer/search dialog. The search plugin configuration is unchanged.
2. **Mobile tables.** `docs/hooks/markdown_pages.py`, `label_table()`: tables with more than two headings receive `stacked-table` and escaped plain-text `data-label` values, while cell markup and links remain intact. Removed the scroll hint, wrapper and edge-shadow markup. `docs/docs/stylesheets/extra.css`: native desktop table spacing and borders; under 820 px each row becomes a record, each cell displays its heading above its content, and the original header is visually hidden. Removed forced 32 rem sizing, arbitrary inline-code breaks and the shadow pseudo-element. Site equivalents are in `website-static/assets/v2.css`; authored labels are in `web.html`, `privacy.html`, `companies.html` and `scene-lab.html` (including its dynamically inserted cells). `/comparison/` and the documentation home are generated documentation pages and use the hook. Expected: no missing rightmost column, no horizontal-scroll instruction or trailing vertical line; Android/Web/Desktop “Start here” links visible on the docs home at 375 px. Two-column tables retain their normal layout.
3. **Viewer entry points and page names.** `website-static/open/index.html`: without a model URL or `demo` parameter, forwards to `/view.html`; App Links with `?demo=` retain their behavior. `website-static/preview/index.html`: no-model requests forward to `/view.html`, retaining search/hash; guarded missing legacy share controls so a model request cannot throw before rendering. Existing `?url=` and `?model=` handling was verified in view/open/preview/embed; embed already has noindex and no masthead. `website-static/go/index.html`: H1 becomes “Get SceneView”, keeping Android/browser/docs choices. `/docs/try/` retains “Try SceneView”. `website-static/use-cases.html`: H1, title and social titles are “Room scan with SceneView”; `website-static/rerun/index.html` uses the same link label. Expected: one public URL-input destination, distinct install/demo choices, and an unambiguous room-scan page.
4. **Redirect subjects.** The five recipe stubs now target the exact sections listed in the tables below. `docs/docs/codelabs/codelab-ar-compose.md` adds “Real-size product placement”: preserve metre-authored dimensions by omitting `scaleToUnits`, ground with `centerOrigin = Position(0f, -1f, 0f)`, and distinguish the 30 cm inspection sample. It also explains where the old measurement guide moved. `integrations.md` identifies its bottom-sheet example as the replacement for settings sheets. `recipes.md` explains the former animation/relighting and Sketchfab URLs at their destinations. `recipes/android-mobile-jetpack-xr-bridge.md` links directly to the real-size section. `cheatsheet.md` points to the end-of-life policy without promising a retained Apple cheatsheet. Expected: a subject-specific anchor, and a visible explanation after each redirect, including where a separate recipe no longer exists.
5. **Technical contradictions.** `web.html`, `docs/docs/platforms.md`, `try.md` and `samples.md` distinguish Kotlin/JS WebXR APIs, experimental AR/VR controls in the full web demo on supported devices, and the embedded orbit viewer. Removed Sketchfab from the no-key demo description. Source inspection used `git show HEAD:` for `sceneview-web/.../xr/WebXRSession.kt`, `SceneViewJS.kt`, `Main.kt` and `samples/web-demo/site/index.html` because those modules are sparse-excluded here. The JavaScript demo offers conditional session controls; this pass does not claim an immersive rendering validation. `docs/docs/ai-agents.md` (destination of `/claude-3d.html` and `/docs/ai-context/`) states the actual public file roles and byte sizes. The hook publishes **`llms.txt`: index/rules, 15,249 bytes; `llms-full.txt`: full reference, 673,349 bytes**. `.github/workflows/docs.yml` copies those generated files to the root. Canonical repository input locations remain unchanged so MCP, GPT-knowledge and snippet generators keep receiving the full source; the historical inverse-naming explanation is removed from the published reference. `guide-reflection-probes.md` removes State writes from `onFrame`: global probes need no frame-driven state, local zones sample camera position at 10 Hz from `LaunchedEffect` on the main dispatcher. `showcase.md` uses `SecondaryCamera` and removes the nonexistent `XRScene`. Expected: consistent descriptions and copyable examples with no frame-driven Compose recomposition loop.

### P2 — files, changes and expected screen result

1. **Shopify layout.** `website-static/assets/v2.css`: `body[data-sheet-shopify] main` uses `--size-content-max`; all sections use that one width, the hero is a single-column grid, workflow/FAQ use the same content flow, benefits/plans form bounded three-column grids that collapse on mobile. `.compatibility > div` receives definition-list row spacing/borders; `dd` uses dim text and no default indent. `shopify/index.html` replaces the repeated introductory “Built with SceneView” with “An app by the SceneView maintainers”; the shared footer keeps the single Built with mention. Expected: no half-empty desktop canvas, consistent definition rows, readable plan cards.
2. **Platforms margins.** `v2.css`, `body[data-sheet-platforms-showcase] .platforms-page > main`: width, auto margins and 48 px / gutter padding. The existing `main.page` is nested inside `.platforms-page`, so the prior direct-child body selector never matched. Expected: title/actions aligned with site gutters on both widths.
3. **Local overflows.** `v2.css`: Scene Lab gets a 480 px bounded right track, fixed-layout table and wrapping cells; `scene-lab.html` labels generated rows too. `.web-install__grid` becomes one full-width column. Mobile `.web-demo__canvas-wrap.scene-pending` reserves the poster aspect ratio and lays out its badge then activation button in normal flow. Mobile room-scan code-body/pre padding becomes 8/12 px. `use-cases.html` gives the third SwiftUI accordion the same `card`, logo and summary markup as the first two. Preview's empty-state code has 16 px padding and 24 px separation from the example button, including while its forwarding script is pending. `.credits-card__license.badge` can wrap within the card. `docs/docs/recipes/measure-ar-funnel.md` adds a `.funnel-steps` wrapper; `extra.css` keeps its first-column code identifiers unbroken. Expected: readable Models status, full-width install snippets, no badge/button collision, equal accordions, inset URL example, complete NASA licence label and intact funnel identifiers.
4. **Table hint/vertical line.** Covered by P1-2: the hook no longer emits either element; the obsolete shadow rule was removed.
5. **Nested sitemap 404.** `docs/hooks/markdown_pages.py` now emits Markdown-source discovery as `rel="describedby" type="text/markdown"`. Inspection of the actual Material bundle found its instant-navigation language discovery selects every `link[rel=alternate]`, then resolves `sitemap.xml` from that URL. A Markdown alternate `/docs/recipes/foo.md` therefore caused `/docs/recipes/sitemap.xml`, independently of the already-correct `__config.base`. `docs/overrides/main.html` documents both mechanisms and preserves the `/docs/` base correction. **`navigation.instant` remains enabled.** Expected: root `/docs/sitemap.xml` requests only; no nested recipe/codelab sitemap request. Generated configuration/source-link contracts are checked; a live browser network trace remains for the parent.
6. **ASCII architecture.** `docs/docs/architecture.md` and `android-xr.md` replace fragile box borders with short aligned indented trees in fenced `text` blocks. `extra.css` explicitly applies `--web-code` and disables ligatures; existing `pre` rules contain any overflow. Expected: aligned layers with no broken box edges, internal rather than page-level overflow on a phone.
7. **Duplicate production grids and empty halves.** `website-static/index.html` shows four static linked production logos; the complete dynamic evidence grid remains on `/production.html`. `companies.html` links there instead of instantiating the grid. `v2.css`: `.production-logos` is four columns/two on mobile, `.sc-live-grid` is a full-width single track, `[data-oc-tiers]` is three columns/two below 1024 px/one on mobile; tier cards keep consistent padding, borders and bottom-aligned actions. Expected: each adoption record appears on its owning page, the geometry card fills its row, and sponsor tiers read as cards rather than long bands.
8. **End-of-life language.** `showcase.html` removes retirement from the introduction and has one neutral sentence outside it. `docs/docs/showcase.md` keeps one platform-retirement statement rather than repeating it in metrics. `formats.md` marks Apple, Flutter and React Native rows end of life. Canonical `CONTRIBUTING.md` moves retired tooling into historical context and stops describing Auto/Apple builds as active prerequisites; its docs copy is generated by the existing build workflow. `companies.html` describes ARKit/RealityKit in the past tense. Expected: present-tense platform claims concern maintained targets; historical setup remains available and clearly labeled.
9. **Public prose/code.** `markdown_pages.py` filters private agent-path paragraphs out of generated public changelog pages, removes issue-priority labels and produces a complete short sentence instead of truncating the index at a character limit. Canonical `CHANGELOG.md` is untouched. `performance.md` replaces the audit-origin sentence with a practical example. `playground.html` removes the internal-helper note and adds JavaScript / Kotlin (Compose) tabs using the existing keyboard-accessible tab component; each panel owns its Copy button. `assets/spatial.js` updates the Kotlin example with the current model and motion setting; the JavaScript example uses verified public `sceneview-web` exports. `ai-3d.html` removes the `$` prompt from “32 tools available”. Expected: no private path or priority labels in public release prose, complete summaries, clear example languages and console output formatted as output.

### P3 — low-risk changes and limits

- `v2.css` explicitly uses the theme's `--primary` for `.example-card__code-toggle`; contrast still requires the parent's rendered check. Catalogue image containers use `--surface-raised`; this does not remove white pixels baked into source thumbnails. Re-authoring those images is deferred.
- `.vp-cats` wraps instead of horizontally clipping. No catalogue filtering behavior changed.
- The docs hook copies the same GitHub-star count already resolved into the home page by `prepare-site.py`; there is no second API call or invented fallback count. A local build with unresolved home placeholders will leave it empty; CI's existing preparation step resolves it first.
- `guide-dynamic-sky.md`, `guide-lines-text.md`, `guide-physics.md`: “Since 3.2.0 …”; historical-version exceptions updated to the exact new sentences.
- `extra.css` hides `.headerlink` until its heading is hovered/focused, so the `¶` is not permanently visible at the `/claude-3d.html` destination.

### Redirect inventory

The following inventory records every documentation compatibility redirect and every static HTML refresh redirect present after this pass. Existing redirects outside the requested recipes were preserved. Query/hash behavior of utility pages follows P1-3 above.

| Documentation URL | Destination |
|---|---|
| `/docs/ai-context/` | `/docs/ai-agents/#reference-and-prompts` |
| `/docs/ai-development/` | `/docs/ai-agents/` |
| `/docs/cheatsheet-ios/` | `/docs/end-of-life/` |
| `/docs/codelabs/codelab-3d-swiftui/` | `/docs/end-of-life/` |
| `/docs/codelabs/codelab-ar-swiftui/` | `/docs/end-of-life/` |
| `/docs/desktop-filament/` | `/docs/compose-multiplatform/` |
| `/docs/filament-artifacts/` | `/docs/performance/` |
| `/docs/quickstart-flutter/` | `/docs/end-of-life/` |
| `/docs/quickstart-ios/` | `/docs/end-of-life/` |
| `/docs/quickstart-react-native/` | `/docs/end-of-life/` |
| `/docs/recipes/ar-measure-and-fit/` | `/docs/codelabs/codelab-ar-compose/#step-5-place-a-model` |
| `/docs/recipes/demo-settings-sheet/` | `/docs/integrations/#bottom-sheet-with-ar` |
| `/docs/recipes/glb-animation-studio-relight/` | `/docs/recipes/#animation` |
| `/docs/recipes/ios-visual-polish/` | `/docs/end-of-life/` |
| `/docs/recipes/migrate-2x-to-4x/` | `/docs/upgrading-from-2-3/` |
| `/docs/recipes/native-ar-product-placement/` | `/docs/codelabs/codelab-ar-compose/#real-size-product-placement` |
| `/docs/recipes/sketchfab-streaming/` | `/docs/recipes/#load-a-model-from-a-url` |
| `/docs/samples-ios/` | `/docs/end-of-life/` |
| `/docs/visionos-spatial/` | `/docs/end-of-life/` |

| Static URL | Refresh destination |
|---|---|
| `/ai-3d-ar-app-android.html` | `https://thomasgorisse.github.io/arcamera/` |
| `/changelog/index.html` | `/docs/changelog/` |
| `/claude-3d.html` | `/docs/ai-agents/#reference-and-prompts` |
| `/codelab.html` | `/docs/codelabs/` |
| `/codelabs/codelab-3d-compose/index.html` | `/docs/codelabs/codelab-3d-compose/` |
| `/codelabs/codelab-3d-swiftui/index.html` | `/docs/end-of-life/` |
| `/codelabs/codelab-ar-compose/index.html` | `/docs/codelabs/codelab-ar-compose/` |
| `/codelabs/codelab-ar-swiftui/index.html` | `/docs/end-of-life/` |
| `/codelabs/index.html` | `/docs/codelabs/` |
| `/comparison/index.html` | `/docs/comparison/` |
| `/demos/index.html` | `/playground.html` |
| `/docs.html` | `/docs/` |
| `/faq/index.html` | `/docs/faq/` |
| `/furniture-fit-stairs-doors.html` | `https://thomasgorisse.github.io/willitfit/` |
| `/go/chatgpt/index.html` | `https://chatgpt.com/?q=I%20want%20to%20build%20a%203D%20app%20with%20SceneView.%20Help%20me%20get%20started%20with%20Jetpack%20Compose.` |
| `/go/claude/index.html` | `https://claude.ai/new?q=I%20want%20to%20build%20a%203D%20app%20with%20SceneView.%20Help%20me%20get%20started%20with%20Jetpack%20Compose.` |
| `/go/discord/index.html` | `https://discord.gg/UbNDDBTNqb` |
| `/go/github/index.html` | `https://github.com/sceneview/sceneview` |
| `/go/mcp/index.html` | `https://www.npmjs.com/package/sceneview-mcp` |
| `/go/npm/index.html` | `https://www.npmjs.com/package/sceneview-web` |
| `/go/polar/index.html` | `/sponsors.html` |
| `/go/sponsor/index.html` | `/sponsors.html` |
| `/go/web/index.html` | `https://sceneview.dev/preview/` |
| `/migration/index.html` | `/docs/migration/` |
| `/photo-to-3d-shopify.html` | `https://sceneview.dev/shopify/` |
| `/samples/index.html` | `/docs/samples/` |

Runtime forwarding added this pass: `/open/` without `demo`/model → `/view.html`; `/preview/` without model → `/view.html`. Both preserve query/hash. `/embed/` remains an iframe endpoint.

### Final verification

Actual results from this pass:

```text
node website-static/tools/check-coherence.mjs
Website coherence OK (39 public pages, 39 stylesheets).

node tools/check-docs-coherence.mjs
Docs coherence OK (62 Markdown pages; 251 documented historical/external version occurrences).

GIT_DIR=/Users/thomasgorisse/Projects/sceneview/.git/worktrees/codex-site-un-style node --test tools/test-docs-coherence.cjs tools/test-site-consistency.cjs tools/test-website-coherence.cjs tools/test-home-journey.cjs tools/test-website.cjs tools/test-site-viewer-api.cjs tools/test-model-input.cjs
# tests 127
# pass 127
# fail 0

python3 tools/test-docs-changelog.py
Ran 8 tests
OK

python3 tools/test-prepare-site.py
Ran 3 tests
OK

python3 tools/test_generate_sitemap.py
Ran 8 tests
OK

DYLD_FALLBACK_LIBRARY_PATH=/opt/homebrew/lib /private/tmp/sceneview-pass9-venv/bin/mkdocs build --strict -f docs/mkdocs.yml -d /private/tmp/sceneview-pass13-docs
INFO - Documentation built in 48.93 seconds (exit 0).

python3 /private/tmp/p13-contracts.py
Built HTML contracts OK: 152 page configs and source links; 60 stacked tables; 19 redirects; llms.txt 15249 bytes; llms-full.txt 673349 bytes.

python3 /private/tmp/p13-links.py
Generated docs: 152 HTML pages; 16297 local documentation links; 163 local images; 273 Kotlin highlight blocks; 0 broken targets.

python3 tools/generate-sitemap.py --check
Sitemap is up to date.

Inline JavaScript syntax OK (6 scripts across 5 changed pages).
node --check website-static/assets/site-data.js
node --check website-static/assets/spatial.js
(no output; exit 0)

git diff --check
(no output; exit 0)
```

The Node suite uses the existing `/private/tmp/sceneview-pass7-tests` fixture with symlinked current sources, the canonical deprecation-policy fixture and an explicit existing Git directory. No Git configuration or worktree metadata was changed. New assertions cover native documentation-button activation/focus, three-column labels with preserved link markup, unchanged two-column tables, complete public release summaries, and the reduced production galleries. Outdated tests expecting “Try SceneView” on `/go/` and three complete adoption grids were updated to the requested behavior. A mock initially omitted the Material checkbox ID, and the initial HTML contract matched a historical inline-code mention of `rel="alternate"`; both test errors were corrected before the green runs. The 404 document has no Markdown source by design: all 152 configurations are checked, and the 151 content pages carry source-discovery links.

MkDocs emitted its existing Material advisory and informational absolute-link/unlisted-page messages; strict build succeeded. The local crawler checks document links, fragments and images, including absolute sceneview.dev documentation URLs. It does not claim exhaustive validation of external services. The temporary preview directory is only a filesystem layout for this crawler, not a running server.

**Parent browser review remains required:** 375 px dark and 1440 px light for each changed page, especially the drawer/search, stacked cells and their links, Shopify grids, Models column, Web badge/button, code padding and tier cards; a real instant-navigation network trace; and P3 contrast/thumbnail appearance. The output filenames and roles are verified, but a production deployment has not occurred. Snippets were inspected against source; no Gradle build, device compilation or headset test was run for these website/documentation changes.

Device actions: **none**. Pixel 9 (`192.168.1.177:*`), Pixel 4a (`09291JEC223501`) and `emulator-5554`: no package install/uninstall/launch/start/stop; no emulator or ADB-server lifecycle action. No owned background server remains. No commit was created.

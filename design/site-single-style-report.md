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

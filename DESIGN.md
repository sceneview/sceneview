# DESIGN.md — the one design reference

Read this before you touch any screen, page, stylesheet or theme. It is the same file in every
repository (SceneView, its sites, 3D AR Viewer, Will It Fit, Shopify 3D). The source lives in
`profile-private/design/` (`tokens.json` + this file); copies are generated, never edited in place.
Visual catalogue: Claude Design System "SceneView Studio Design System" (mirror, read-only).

## 1. What we are

One studio, four products, one system. Each product keeps one signature colour; everything else
is shared. We make tools people use, so the page or the screen is about the product working, not
about us decorating it.

| Product | Brand token | Light | Dark |
|---|---|---|---|
| SceneView (SDK, demo, sceneview.dev) | `brand-sceneview` | cobalt #1346D1 | #7D9BFF |
| 3D AR Viewer (ARMV) | `brand-armv` | copper #B86A3C | #D98E5F |
| Will It Fit (+ FitPrint) | `brand-wif` | terracotta #C64220 | #E5714F |
| Shopify 3D | `brand-shopify` | emerald #0B6E41 | #3FBF85 |

Themes: `sceneview-*` (apps, sceneview.dev, dark by default), `armv-*` (app), `studio-*`
(thomasgorisse.github.io: paper #EEEBE5 / ink #1B1A17, light by default). Every theme has light and dark.

## 2. Rules that never bend

1. **Roles, never hex.** Code names roles (`page`, `surface`, `text`, `text-dim`, `primary`,
   `accent`, `brand-*`…). A literal colour in a component is a bug. Every fill owns its ink (`on-*`).
2. **One brand colour per screen.** The brand marks the one main action or the product's name.
   Selection is the inverse pair (`inverse` / `on-inverse`), never the brand colour.
3. **Type.** Apps: the platform face (Roboto, SF Pro), eight styles (`display`, `title`, `headline`,
   `body`, `label`, `caption`, `micro`, `figure`). Sites: Inter, six styles (`web-display` …
   `web-code`), JetBrains Mono only for code and measured values. No serif, no display face, no
   third family. A style comes from the theme; a `fontSize`, `fontFamily` or `font-family` written in a
   screen is a bug.
4. **One of each.** One header, one footer, one stylesheet per site. One sheet, one toast host,
   one state view, one Back policy per app. A new variant is a change to this file first.
5. **Shape & depth.** Controls are capsules (`radius-full`), containers `radius-card` (20), sheets `radius-sheet` (28), media `radius-media` (12). Passive cards stay flat + `hairline`; featured/interactive cards may add `specular` top edge + `shadow-card`; 3D showcase frames may use `shadow-stage` + subtle `stage-glow`; floating chrome uses `shadow-float` / `shadow-sheet`.
6. **Space** comes from the 4-point scale (`space-4` … `space-48`). Gutter 16, gap 12, sections 24+.
7. **Contrast** is measured: 4.5:1 text, 3:1 icons, control edges and focus, in every theme.

## 3. The first screen

The first second shows the product working and finished: one object in majesty, large and sharp,
before any text competes with it on mobile. One thing dominates (one sentence, one visual, one main
action); one accent colour; one type family; nothing is asked (consent, sign-in, form) before the
first emotion. While a real capture waits for a fix, show the best render available today, never a
technical capture (point cloud, torn scan, debug overlay): a freeze never keeps a stopgap in the window.
References (`design/references/`): model-viewer (the astronaut, large, on a plain ground, inviting a
drag) and Linear (the product itself, one accent, no decoration).

## 4. 3D, AR & motion

- 3D proves the product works, never decorates. It sits in a frame on the page's own ground (`stage` is dark only inside full-frame scene screens), never on a white box in a dark page.
- Sites: at most one live canvas per page; mobile (≤ 820 px, coarse pointer, reduced motion, Save-Data) loads a real WebP poster (≤ 150 kB) + "View in 3D" on tap. No scroll-driven 3D or fixed full-screen canvas.
- Apps: scene first; chrome floats on `scene-glass` or dark `ar-scrim` and declares the rectangle it covers.
- Motion uses `motion-*` / `ease-*` tokens and obeys reduced motion. Android/Pixel 4a floor (`Adreno 618`, `minSdk 28`): `RenderEffect` (blur) needs API 31+ and `RuntimeShader` (AGSL) API 33+, with clean opaque/translucent fallback down to API 28; avoid heavy extra render passes over live AR camera (`ColorBufferVk` on CI API 30). Changing home/catalogue 3D lighting or backdrop requires re-capturing pixel-aligned 4a posters.

## 5. Banned (the slop list) vs. Craft

Checked by `check-coherence` in CI where it can be, by the reviewer otherwise.

- **Banned slop:** gradient text (`background-clip: text`), purple-to-blue gradients, neon/multi-colour glow, gratuitous frosted-glass cards outside scene chrome; centred hero blocks over nothing; `100vh` heroes; decorative "01 / 02 / 03"; mono uppercase eyebrows with wide tracking; emoji markers; 3×2 icon-square grids; card left accent bars; multi-colour pastel pills; >1 primary button in view; marketing superlatives (stunning, seamless, next-gen, cutting-edge, unleash, elevate, ultimate, revolutionary, game-changer, world-class, "haute couture"); AI-generated UI or fake product visuals; typed-in version numbers; empty frames, bare spinners; per-card tinted backgrounds; sparkles (✦) or "New" badges; stock/galaxy hero art, apologetic social proof ("not endorsements"), unmeasured claims ("60 fps"), and dated stock armchairs.
- **Allowed craft:** tokenised tonal depth (`shadow-card`, `shadow-stage`), 1 px `specular` edge, subtle brand-derived `stage-glow`, calibrated `motion-*` curves, and interactive View Transitions / shared-element motion.

## 6. How a design change ships

1. **New page, screen or component:** 2–3 **Google Stitch** mock-ups using this file + `tokens.json` on named references first. Choice by Thomas or blind judges becomes the reference for code and merge gate. **Reuse-only tweaks** go straight to code.
2. Code uses tokens only: `design-tokens.css` (sites), `DesignTokens` (apps). No literal colours or arbitrary shadows.
3. The PR attaches captures of every touched page/screen (and shared stylesheet) at 390×844 and 1440×900 (sites) or Pixel 4a / phone (apps), light and dark.
4. `check-coherence` is green and a blind judge reviews against this file: no P1 or P2.
5. **One design PR open at a time, across all repositories.** Finish or close it before starting another.

## 7. Changing this file

Edit `profile-private/design/` only (`tokens.json` + this file, ≤ 100 lines), regenerate with `node design/gen.mjs`, copy outputs to repos, and keep Google Stitch instructions aligned. Never edit a generated copy.

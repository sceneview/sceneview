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
5. **Shape.** Controls are capsules (`radius-full`), containers `radius-card` (20), sheets
   `radius-sheet` (28), media in a card `radius-media` (12). Cards are flat; only what floats has a shadow.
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

## 4. 3D and AR

- 3D is there to prove the product works, never to decorate. It sits in a frame, on the page's own
  ground (`stage` is dark only inside full-frame scene screens), never on a white box in a dark page.
- Sites: at most one live canvas per page. On mobile (≤ 820 px, coarse pointer, reduced motion,
  Save-Data) no 3D engine loads: a real poster (WebP ≤ 150 kB, rendered from the real model) and
  "View in 3D" on tap. No scroll-driven 3D, no fixed full-screen canvas.
- Apps: the scene comes first; chrome floats on `scene-glass` (over 3D) or `ar-scrim` (over the
  camera, dark in every theme) and declares the rectangle it covers.

## 5. Banned (the slop list)

Checked by `check-coherence` in CI where it can be, by the reviewer otherwise.

- Gradient text (`background-clip: text`), purple-to-blue gradients, glow, glassmorphism outside scene chrome.
- Centred hero blocks with a giant headline over nothing; `100vh` heroes; decorative "01 / 02 / 03".
- Mono uppercase eyebrows with wide tracking; emoji as section markers; icon-in-a-rounded-square cards
  in a 3×2 grid; a left accent bar on cards; the same radius and shadow on every block.
- Pastel pill buttons in several colours; more than one primary button in view.
- Superlatives in copy: stunning, seamless, next-gen, cutting-edge, unleash, elevate, ultimate,
  revolutionary, game-changer, world-class, "haute couture". Say what it does, with a number.
- AI-generated images on product pages. Every product visual is a real capture or a real model.
- Version numbers typed by hand in a page (read them at build time) and dates that go stale.
- Empty frames, bare spinners, sections that only make sense with an animation that no longer runs.
- A different tinted background per card; sparkles (✦) and freshness badges ("New", "Updated") shown to users.
- Stock imagery in a store listing or a hero (a galaxy, an abstract render); social proof that apologises
  for itself ("not endorsements" under the logos). A claim with a number nobody measured ("60 fps").
- A dated model in the window (the leather armchair, the stock chair seen everywhere): a showcase
  model is chosen on purpose, modern and classy, with its history and licence on record.

## 6. How a design change ships

1. **New page, screen or component:** a mock-up first, in a Claude "Design" canvas built on this
   system. Thomas approves the canvas. Then code.
   **A change that only reuses what exists** goes straight to code.
2. Code uses tokens only. Sites import the generated `design-tokens.css`; apps the generated `DesignTokens`.
3. The PR attaches captures of **every page or every screen it touches and every page that shares
   its stylesheet**, at 375×812 and 1440×900 (sites) or phone (apps), light and dark.
4. `check-coherence` is green. Another agent reviews the captures blind, against this file: no P1 or P2.
5. **One design PR open at a time, across all repositories.** Finish or close it before starting another.

## 7. Changing this file

Edit `profile-private/design/` only: `tokens.json` for values, this file for rules (100 lines max).
Run `node design/gen.mjs …` to regenerate, copy the outputs, then re-sync the Claude Design System.
Never edit a generated copy. If a rule is missing, add it here before you work around it.

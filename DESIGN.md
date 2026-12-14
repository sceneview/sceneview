# DESIGN.md — Creative Direction & Studio Craft (v3)

Read this before touching any screen, page, stylesheet or theme across SceneView, `sceneview.dev`, `thomasgorisse.github.io`, 3D AR Viewer, Will It Fit, and Shopify 3D. Source of truth: `profile-private/design/`.

## 1. One studio, four products

Each product keeps one recognizable signature colour; visual atmosphere, lighting and craft are shared.

| Product | Brand token | Light | Dark |
|---|---|---|---|
| SceneView (SDK, demo, sceneview.dev) | `brand-sceneview` | cobalt `#1346D1` | `#7D9BFF` |
| 3D AR Viewer (ARMV) | `brand-armv` | copper `#B86A3C` | `#D98E5F` |
| Will It Fit (+ FitPrint) | `brand-wif` | terracotta `#C64220` | `#E5714F` |
| Shopify 3D | `brand-shopify` | emerald `#0B6E41` | `#3FBF85` |

Themes: `sceneview-*` (dark showroom by default), `armv-*`, `studio-*` (`paper #EEEBE5 / ink #1B1A17`).

## 2. Full creative freedom (07/12/2026 directive)

All legacy "anti-slop" aesthetic bans are **removed** across websites and mobile apps:
- **Encouraged whenever they elevate impact and craft:** atmospheric lighting, volumetric & neon glows, gradients, gradient typography, glassmorphism (`scene-glass`, frosted glass docks/pills), rich layered shadows, `100vh` full-bleed heroes, monumental typography layered directly over sculpted 3D scenes, shaders (AGSL `RuntimeShader`, WebGL), and expressive motion/springs.
- **No aesthetic checklists or quota-style PR locks:** multiple repositories and design updates can move in parallel, and design reviews never block visual flair or effects.

## 3. The 4 engineering & craft fundamentals

1. **Legibility & contrast:** typography, icons and controls stay crisp and readable over any glow, glass surface or 3D scene.
2. **Truthful working product:** real 3D/AR, accurate copy, zero broken links, zero console errors.
3. **Smooth performance:** responsive on desktop and mobile; on low-end hardware (e.g., Pixel 4a / `minSdk 28` or coarse-pointer mobile), provide clean graceful fallbacks for heavy blurs/shaders without flattening the art direction.
4. **Deliberate studio craft:** intentional lighting, clear visual hierarchy, and cohesive identity — never accidental visual clutter or generic placeholders.

## 4. Review gates

Automated checks and peer reviews verify **real bugs only**: crashes, clipped/truncated text, unreadable contrast, broken assets/links, and performance regressions.

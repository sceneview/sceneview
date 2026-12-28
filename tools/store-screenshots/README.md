# Store screenshot compositor

`compose.py` turns raw device or CI captures into the exact PNGs synced to
Google Play or the App Store: it crops system bars (and any QA chrome when
applicable), scales frames into a consistent dark Keynote stage built with
`DESIGN.md` tokens and bundled Inter / JetBrains Mono web fonts, and outputs
exact pixel dimensions with zero hand retouching.

It is a compositor, not a capture tool. Real captures come from GitHub CI:

- **3D & Studio demos (phone light/dark + tablet):** `gh workflow run preview.yml -R sceneview/sceneview --ref <branch> -f demos=...`, then `gh run download <id> -n captures` (reads from `.claude/scripts/ci-preview-android.sh`).
- **Real-room AR demos:** `.github/workflows/ar-emulator-bench.yml` replays real Pixel 9 ARCore datasets (`gh run download <id> -n ar-0-1` .. `ar-4-1`, never the `ar-apks` artifact).
- **App Store (iOS):** `samples/ios-demo/appstore-screenshots/README.md` (`xcrun simctl`).

## Running it

Requires Python 3 and Google Chrome / Chromium (zero pip dependencies for all
Play slots; Pillow is only imported lazily when `kind: "ar"` is used for legacy
iOS composite manifests):

```bash
python3 tools/store-screenshots/compose.py --manifest tools/store-screenshots/slots.json
python3 tools/store-screenshots/compose.py --manifest tools/store-screenshots/slots.json --only feature-graphic
uv run --with pillow python3 tools/store-screenshots/compose.py --manifest tools/store-screenshots/slots-ios.json
```

Four slot `kind` modes are supported:

| `kind` | What it draws |
|---|---|
| `shot` *(default)* | Keynote typography header (`kicker`, `caption`, `subcaption`) above an aspect-accurate framed screenshot |
| `split` | Typography header + JetBrains Mono Compose snippet card (`ModelScreen.kt`) above the live rendered frame |
| `banner` | Play feature graphic (`1024x500`): safe-zoned left typography/emblem, right angled multi-card real capture showcase |
| `ar` | Legacy Pillow AR chrome matte-merge (`merge_ar_legacy`) kept for `slots-ios.json` |

## Visual design & Play rules

- Colours align with `DESIGN.md` v3 dark stage (`#0D1117` obsidian ground, `#141A24` surfaces, `#F3F4F6` / `#A4ABB7` ink, `#7D9BFF` / `#1346D1` cobalt accents and calibrated ambient glows).
- **No `QA ×` pill or status/navigation bars may appear** in any store asset: pass exact `crop_top` / `crop_bottom` per slot and inspect every output image before committing.
- **No synthetic AI imagery** replaces app captures on Android: every card and banner surface shows real renders from CI (`preview.yml` or `ar-emulator-bench.yml`) or authorized Pixel captures.
- Look at every output PNG both at full resolution and at Play Search thumbnail width (`~128 px`) before uploading.

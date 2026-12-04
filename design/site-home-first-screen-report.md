# Home first screen — variant 3B

Only the home page changes. New CSS selectors are scoped to `.sdk-home` and defined inside the Components boundaries of `assets/v2.css`. No other page, redirect, generated reference, sample, viewer bundle or route is edited.

## Product captures

- Hero: `website-static/assets/home/hero-armchair.webp`, 900 × 900, 28,700 bytes. Crop `(0, 480, 900, 1380)` of `profile-private/plans/regard-neuf-2026-12-04/captures/gh-apk-06-model-viewer.jpg` (900 × 1950). The whole chair, its feet, shadow and ground remain; status bar, dock, buttons and title are excluded. WebP quality 84, no generated content. The source catalogue identifies the model as Poly Haven's **Modern Arm Chair 01**, by Vibrant Nordic, CC0. Caption links to the source. Fixed image dimensions and a high-priority preload reserve the image area before decoding.
- Android: `website-static/assets/home/android-ar-placement.webp`, 760 × 963, 36,946 bytes. Source: `samples/android-demo/distribution/play-store/en-US/graphics/phone-screenshot-1.png` from this checkout's HEAD, read with `git show` without modifying samples. Crop `(84, 640, 996, 1796)` of the 1080 × 1920 listing graphic, then resize and encode at WebP quality 84. This removes the promotional heading, surrounding layout and rounded screenshot corners. It shows a different brown armchair, fully placed in a real room, with feet visible and no scan debris. The caption identifies the Google Play listing source.

Inspected all JPEG captures in `website-static/assets/demos/` and all PNGs in `docs/docs/screenshots/`, plus the five Android Play phone listing graphics. The demo AR image and the docs AR Model Viewer show surface search without a placed object; point-cloud and room replay captures show tracking diagnostics or incomplete reconstruction. The iOS AR helmet is outdoors and belongs to a different platform. The Play placement capture is the clean Android room placement requested, so no fallback render was needed. No generated image or galaxy is used.

The existing code/render block supports SheenChair, Fox and ToyCar, not the pictured Poly Haven chair; no hero button is added that would open a different model. The existing code/render interaction and explicit mobile engine gate remain. Gradle and platform status move below the demos; version and stars retain their build placeholders. The home page contains no video or unmeasured frame-rate claim.

## Verification

- `node website-static/tools/check-coherence.mjs`: `Website coherence OK (40 public pages, 39 stylesheets).`
- `SITE_ASSET_ROOT=/private/tmp/sceneview-site-tests node --test tools/test-*.cjs`: `# tests 166`, `# pass 166`, `# fail 0`.
- `python3 tools/test-prepare-site.py`: `Ran 3 tests`, `OK`.
- Independent read-only review found no P1/P2 in the HTML/CSS and inspected product images; it explicitly withheld rendered-page approval without browser captures.
- Browser proof is **not verified**: the supplied Playwright installation has no bundled Chromium executable. Retrying with installed Google Chrome launches a process which exits with SIGABRT in the execution sandbox; cleanup reports EPERM. The supported browser UI host also reports `The browser access host is unavailable`. No viewport, contrast, layout shift, overflow or visual pass is claimed. The capture runner is saved at `/private/tmp/site-3b-proof.cjs`, with output destination `/private/tmp/claude-501/site-3b-captures/`; it requests 1440 × 900, 390 × 844 and 375 × 812, both themes, plus Android-section captures and mobile engine-request measurements.
- Commit attempt is **blocked**: `git add` cannot create `/Users/thomasgorisse/Projects/sceneview/.git/worktrees/site-3b/index.lock` (`Operation not permitted`). No commit, push or PR was created. The parent must commit the changes and run browser proof in a process with the required access before opening the PR.
- No device, package, adb server or emulator was installed, uninstalled, launched, started or stopped.

## Deliberately deferred findings from item 8

- Compose code clipping elsewhere: review wrapping and horizontal scrolling with clear overflow affordances in a separate change.
- Large cards with small, repeated chair imagery: tighten media sizing and remove adjacent repeated imagery across the browser exploration section.
- Sister-app screenshots and inconsistent app styles: use consistent capture framing and coordinate visual updates with the apps themselves.
- Production logos and “not endorsements” wording: retain factual dependency evidence, shorten visible copy and move the qualification into the evidence details.

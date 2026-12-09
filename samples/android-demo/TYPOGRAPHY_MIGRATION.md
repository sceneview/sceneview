# Android demo typography migration

The demo mixed downloadable Newsreader/Inter with system text and local sizes.
Every app screen now uses the Android system face and the eight generated styles in
`theme/DesignTokens.kt`. `SceneViewTokens.Type` retains its existing names as aliases;
`SceneViewTypography` uses those aliases with `FontFamily.Default` for all 15 Material
slots and all 15 Expressive emphasized slots. Both colour branches use this typography.
Colours, components, shapes, padding, margins and positioning parameters are unchanged.
Text metrics, including the generated line heights and tracking, follow the shared scale.

The `DESIGN.md` in this checkout still describes the older M3 scale. This migration follows
the task's explicit eight-style mapping and the supplied generated file. That file is
included unchanged (SHA-256 `56db42739c37992a1b6b1e8fa26fef36e38e3a6eaaa08216f5ee856a1c2d1dd0`).

## Shared styles

Sizes and line heights are in sp; weights are numeric font weights.

| Before | After (generated style) | Size / line height / weight |
| --- | --- | --- |
| `Type.display` | `DesignTokens.Type.display` | 32 / 38 / 700 |
| `Type.title` | `DesignTokens.Type.title` | 22 / 28 / 600 |
| `Type.card` | `DesignTokens.Type.headline` | 17 / 22 / 600 |
| `Type.body` | `DesignTokens.Type.body` | 16 / 24 / 400 |
| `Type.caption` | `DesignTokens.Type.caption` | 13 / 18 / 500 |
| New `Type.label` | `DesignTokens.Type.label` | 14 / 20 / 600 |
| New `Type.micro` | `DesignTokens.Type.micro` | 12 / 16 / 500 |
| New `Type.figure` | `DesignTokens.Type.figure` | 13 / 18 / 500 |

| Material slot (including its emphasized variant) | Shared style |
| --- | --- |
| `displayLarge`, `displayMedium`, `displaySmall` | display |
| `headlineLarge`, `headlineMedium`, `headlineSmall`, `titleLarge` | title |
| `titleMedium`, `titleSmall` | headline (`Type.card`) |
| `bodyLarge`, `bodyMedium` | body |
| `bodySmall`, `labelMedium` | caption |
| `labelLarge` | label |
| `labelSmall` | micro |

Newsreader, Inter and JetBrains Mono downloads, provider discovery, the Google Fonts
dependency and its certificate resource are removed. `AtelierMono` and its composition
local use platform monospace. `SignatureVerb` and `FigCaption` use their existing theme
slots with no forced family or italic. `MeasureChip` uses figure with platform monospace.

## Role → style (review correction pass)

A role uses the same size and weight throughout the app, whether it consumes a token
or a Material slot. The correction pass audits the role across `src/main`, including
all Material `Button`/`FilledTonalButton` contents and the custom Scan/Measure actions.

| Role | Before → after | Files under `src/main/java/io/github/sceneview/demo/` |
| --- | --- | --- |
| Sheet/header introduction | What's new and AR: caption 13/500 → body 16/400 (`bodyMedium`); other sheet introductions already use body | `whatsnew/WhatsNewUi.kt`, `ui/ArViewTab.kt`; audited Credits, Support, Feedback, Consent, Push, What's new since, Reconstruction and Scan introductions |
| Filled primary button label | AR and Feedback 17/600, Geospatial 17/600, Spatial Answer 17/600, Debug Overlay 12/500 → label 14/600 (`labelLarge`, Material button default) | `ui/ArViewTab.kt`, `feedback/BugReportSheet.kt`, `common/GeospatialStatusPanel.kt`, `demos/SpatialAnswerDemo.kt`, `demos/DebugOverlayDemo.kt` |
| Custom action button label | Scan's See an example / Open scan 16/400 and Measure sheet actions 17/600 → label 14/600 | `demos/RerunLandingUi.kt`, `demos/MeasureChrome.kt` |
| Card title | What's new image cards and Scan's recording card 22/600; About app/team/action rows 16/400 → headline 17/600 (`titleMedium` / `Type.card`) | `whatsnew/WhatsNewFeatureCard.kt`, `demos/RerunLandingUi.kt`, `ui/RootScreen.kt`, `teamcard/TeamCardUi.kt` |
| Card subtitle | What's new image cards, About apps and About support description 16/400 → caption 13/500 (`bodySmall` / `Type.caption`); Home, AR, Credits and other Scan cards already use this pair | `whatsnew/WhatsNewFeatureCard.kt`, `ui/RootScreen.kt` |
| Secondary text action | Not now / Don't ask again: inherited label → explicit identical `labelLarge` 14/600, with no added weight | `support/SupportSheet.kt` |
| Active Measure mode | caption 13/500 → label 14/600; inactive modes retain caption 13/500 | `demos/MeasureChrome.kt` |
| About identity supporting text | Version caption 13/500 → body 16/400, matching the neighbouring tagline | `ui/RootScreen.kt` |
| Sheet title | Send feedback already uses `headlineSmall` 22/600, exactly the same slot as What's new and Credits and the same metrics as Support's `Type.title`; no further weight override exists | `feedback/BugReportSheet.kt` (verified, unchanged) |

Card subtitles are short descriptions attached to card titles. Instructional paragraphs,
form fields, empty-state explanations and scene/export text retain their separate roles.
The Home hero retains its display heading role. No strings, colours, shapes or layout
parameters change. P3 #2 (Home orphan lines) and #4 (tip-card margins) are outside this
correction request and are unchanged.

`TypographyCoherenceTest` now also checks every filled Material button label, rejecting
styles other than the shared label and local weight overrides. Its parser regression
covers nested callbacks and braces in strings/comments. `MeasureModeTypographyTest`
checks the active 14/600 and inactive 13/500 styles, one-line text and tab bounds for every
selected mode in light and dark themes on a 328 dp row (360 dp phone minus 16 dp per side).
No device capture is claimed by this JVM layout check.

## Local styles replaced

All 17 `TextStyle` constructors in `demos/MeasureChrome.kt` are replaced:

| Use | Before (sp / weight) | After |
| --- | --- | --- |
| Live measurement label | 22 / 700 | title (22 / 600) |
| Measurement label | 18 / 600 | headline (17 / 600) |
| Export caption value | 30 / 700 | display (32 / 700) |
| Export caption details | 14 / 400 | caption (13 / 500); kind uses label (14 / 600) |
| Crosshair hint | 14 / 600 | label (14 / 600) |
| Side-button caption | 12 / 500 | micro (12 / 500) |
| Mode tabs | 13 / 500 or 700, 1 sp tracking | active label (14 / 600), inactive caption (13 / 500), generated tracking |
| Context chip | 14 / 600 | label (14 / 600) |
| Measurement count | 16 / 700 | headline (17 / 600) |
| List title | 20 / 600 | title (22 / 600) |
| Empty-list body | 15 / 400 | body (16 / 400) |
| Row index | 14 / 700 | label (14 / 600) |
| Row kind | 13 / 500 | caption (13 / 500) |
| Row details | 13 / 400 | figure (13 / 500) |
| Row value | 22 / 700 | title (22 / 600) |
| Unit switch | 14 / 600 | label (14 / 600) |
| Confirmation action | 16 / 600 | label (14 / 600) |

Tab shadows, tabular figures (`tnum`), alignment and colours are retained. The two
`DemoScaffold.kt` overrides become `labelMedium` (13 sp) and `labelSmall` (12 sp;
previously forced to 11 sp).

Across the other screens, redundant or conflicting title/label weights are removed.
The two 16 sp caption line-height overrides in ArViewTab and WhatsNewUi are removed.
SupportSheet prices use figure (13 sp / 500). Auto-sizing now starts at the theme micro
size (12 sp) instead of a local 10 sp minimum; the only possible sizes are 12 and 13 sp,
both with the shared 500 weight.
Strong body headings use headline/titleMedium; share/export and home actions use label
(the closest size to their previous 15 sp semibold text). Stronger captions use label.
Muted Ask captions use body; persistent Ask failures use titleMedium. Capture's lighter
secondary line uses body. Selected Measure modes use label; inactive modes use caption. Other selected
tabs/materials/placement values use the shared role without a separate font weight. Caption subtitles use the common caption weight.
Monospace is removed from ordinary labels, Cloud Anchor code text/entry, diagnostic prose,
JSON and command text so they also use the shared platform face.

## Retained exceptions

Numeric readouts keep platform monospace and their Material role on the unified scale
(labelLarge is now 14 sp / 600; labelSmall is 12 sp / 500). Caption-sized readouts use
figure, whose 13 sp / 500 metrics match caption/labelMedium. Other readouts keep their
label roles because figure would change those roles' theme metrics. The source guard
lists each file and its reason:

| File (under `src/main/java/io/github/sceneview/demo/`) | Reason |
| --- | --- |
| `demos/AskInArDemo.kt` | Remaining quota countdown |
| `demos/ArDebugView.kt` | Diagnostic log timestamps; figure matches the previous caption metrics |
| `demos/FeelDemo.kt` | Pressure/displacement measurements |
| `demos/DebugOverlayDemo.kt` | FPS, frame time, node and triangle counts |
| `demos/ARSceneSemanticsDemo.kt` | Semantic coverage percentages; figure matches labelMedium metrics |
| `theme/Atelier.kt` | Measurement pill uses figure and platform monospace |

Scene text and image exports retain pixel sizes and Android `Typeface`. These are scene
content or exported artwork rather than app typography:

| File | Reason |
| --- | --- |
| `demos/ARMeasureDemo.kt` | TextNode measurement texture, `LABEL_FONT_SIZE` |
| `demos/ContactShadowPreviewDemo.kt` | TextNode material-caption textures, theme-derived pixel size |
| `demos/SpatialAnswerDemo.kt` | TextNode dimension texture, 84 px |
| `demos/TwoDInThreeDDemo.kt` | TextNode captions, theme-derived resolution and scene monospace Typeface |
| `demos/TwoDInThreeDVideo.kt` | Video frames drawn to a bitmap using theme-derived sizes |
| `demos/OrbitalARDemo.kt` | Canvas reticle artwork |
| `demos/ARMLObjectLabelDemo.kt` | Bitmap textures for object labels and confidence values |
| `demos/ResultFloorLayer.kt` | Floor-plan label textures |
| `demos/RerunReplayScene.kt` | Replay label textures |
| `demos/RerunPlanUi.kt` | Plan drawing and exported plan artwork |
| `recording/SceneCapture.kt` | Export watermark sized proportionally to the captured image |

World-space handwriting (`demos/internal/Handwriting.kt`, `IncrementalHandwriting.kt`,
`AskDrawing.kt`) and exported plan geometry are scene/export content and are unchanged.
The public SDK's AR coaching is outside `samples/android-demo`, already uses the platform
face and is unchanged. The two inline `SpanStyle` emphases in `PointAndAskDemo.kt` and
`CaptureChromeUi.kt` are retained.

## Verification

The audit covers 752 Kotlin/Java/XML source files in `src/main` outside `theme/`, including
all `.copy(...)` calls. There are no screen-local Compose `TextStyle` constructors, size
or tracking overrides, or whole-text weight overrides. The remaining five `fontSize`
assignments are the exact TextNode expressions above. `TypographyCoherenceTest` rejects
new size, face, tracking and GoogleFont assignments; texture exceptions match exact
expressions, not whole files, and stale exceptions fail. It also checks all token aliases
and all 30 Material/Expressive slots.

- Source audit: `Static typography audit: 0 violations; 5 texture assignments allowed`.
- Raw-unit audit: `Raw text-unit audit: 0 violations; 1 Canvas literal allowed`.
- Generated DesignTokens SHA-256 verified unchanged.
- `git diff --check`: no output, exit 0.
- Fragment lint: `1 changelog.d fragment(s) well-formed.`
- Play notes: 122 UTF-16 code units (limit 500).
- `:samples:android-demo:compileDebugKotlin --no-daemon`: `BUILD SUCCESSFUL in 17m 4s`.

### Correction-pass verification

- Before Gradle: 14 GiB available for compilation and the initial JVM run; both commands
  used `/usr/bin/lockf -k /tmp/mac-build.lock` and `--no-daemon`. `ANDROID_HOME` was set to
  `/Users/thomasgorisse/Library/Android/sdk` after the first invocation reported
  `SDK location not found`.
- `:samples:android-demo:compileDebugKotlin`: `BUILD SUCCESSFUL in 1m 37s`.
- `:samples:android-demo:testDebugUnitTest`, selecting the eight suites below:
  `50 tests completed, 3 failed`, `BUILD FAILED in 4m 55s`.

| JVM suite | Passed / total | Result |
| --- | --- | --- |
| `TypographyCoherenceTest` | 4 / 4 | Source audit, filled-label guard, parser fixture and all theme slots pass |
| `GeospatialScreenTest` | 9 / 9 | Pass |
| `RerunLandingChromeTest` | 5 / 5 | Pass |
| `FeedbackSheetTest` | 7 / 7 | Pass |
| `WhatsNewRowTest` | 6 / 6 | Pass |
| `WhatsNewSheetStatusBarTest` | 4 / 4 | Pass |
| `SupportSheetTest` | 12 / 13 | `longLocalPricesFitEqualHeightTilesWithLargeText`: `1 099,00 ₹ fits at fontScale 1.3` fails. Price sizing and tile layout are unchanged in this correction pass; a pre-correction baseline rerun has not been performed |
| `MeasureModeTypographyTest` | 0 / 2 | Initial non-native rendering reports `Distance is clipped with Distance active` in both themes. The test now uses native graphics, as the existing font/layout tests do; this final test configuration has not been rerun |

- After that run, free disk space fell to **10 GiB**, below the required 11 GiB threshold.
  No further Gradle command was started. The corrected Measure test, the Support failure
  investigation and a green final JVM run remain unverified. The active 14/600 style still
  needs its native-layout result; no width-fit claim is made from the failed legacy run.
- JUnit XML/HTML: `build/test-results/testDebugUnitTest/` and
  `build/reports/tests/testDebugUnitTest/` within this sample. Binary test results were
  redirected to `/private/tmp/sceneview-typo-review-tests/` by an init script.
- `git diff --check`: no output, exit 0. Generated DesignTokens SHA-256 remains
  `56db42739c37992a1b6b1e8fa26fef36e38e3a6eaaa08216f5ee856a1c2d1dd0`.
- No device actions: no install, uninstall, launch, start or stop on any device or emulator.
- Commit blocked: `git add` failed with
  `fatal: Unable to create '.../.git/worktrees/codex-coherence-demo-typo/index.lock': Operation not permitted`.
  No commit, push or PR was created. All changes remain in the assigned worktree on
  `codex/coherence-demo-typo`. Suggested commit message:
  `fix(android-demo): align typography by UI role`.
  The existing typography changelog fragment already covers this same-PR correction.
- Complete tracked/untracked correction patch: `/private/tmp/sceneview-typo-review.patch`.
  The parent must rerun the pending checks when at least 11 GiB are free, investigate
  the Support price test without changing the excluded margins/strings, and commit.

## First-pass files changed

- `TYPOGRAPHY_MIGRATION.md`
- `build.gradle`
- `src/main/java/io/github/sceneview/demo/DemoPreviewPlaceholder.kt`
- `src/main/java/io/github/sceneview/demo/DemoScaffold.kt`
- `src/main/java/io/github/sceneview/demo/common/CloudAnchorCards.kt`
- `src/main/java/io/github/sceneview/demo/common/DemoStatusBanner.kt`
- `src/main/java/io/github/sceneview/demo/common/placement/PlacementChooserScreen.kt`
- `src/main/java/io/github/sceneview/demo/common/placement/PlacementModelPicker.kt`
- `src/main/java/io/github/sceneview/demo/common/placement/TapToPlaceArSession.kt`
- `src/main/java/io/github/sceneview/demo/demos/ARCollaborativeDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/ARPoolDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/ARRecordingUi.kt`
- `src/main/java/io/github/sceneview/demo/demos/ARRerunDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/ARSceneSemanticsDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/ArDebugView.kt`
- `src/main/java/io/github/sceneview/demo/demos/AskInArDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/CaptureChromeUi.kt`
- `src/main/java/io/github/sceneview/demo/demos/DebugOverlayDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/FeelDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/MeasureChrome.kt`
- `src/main/java/io/github/sceneview/demo/demos/OrbitalARDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/PointAndAskDemo.kt`
- `src/main/java/io/github/sceneview/demo/demos/RerunExportSheet.kt`
- `src/main/java/io/github/sceneview/demo/demos/RerunShareSheet.kt`
- `src/main/java/io/github/sceneview/demo/demos/SpatialAnswerDemo.kt`
- `src/main/java/io/github/sceneview/demo/feedback/BugReportSheet.kt`
- `src/main/java/io/github/sceneview/demo/support/SupportSheet.kt`
- `src/main/java/io/github/sceneview/demo/telemetry/ConsentSheet.kt`
- `src/main/java/io/github/sceneview/demo/telemetry/PushPrompt.kt`
- `src/main/java/io/github/sceneview/demo/theme/Atelier.kt`
- `src/main/java/io/github/sceneview/demo/theme/DesignTokens.kt`
- `src/main/java/io/github/sceneview/demo/theme/SceneViewTokens.kt`
- `src/main/java/io/github/sceneview/demo/theme/Theme.kt`
- `src/main/java/io/github/sceneview/demo/theme/Type.kt`
- `src/main/java/io/github/sceneview/demo/ui/ArViewTab.kt`
- `src/main/java/io/github/sceneview/demo/ui/CreditsSheet.kt`
- `src/main/java/io/github/sceneview/demo/ui/explore/ExploreTabScreen.kt`
- `src/main/java/io/github/sceneview/demo/ui/explore/GalleryModelViewerScreen.kt`
- `src/main/java/io/github/sceneview/demo/ui/explore/components/FeaturedModelCard.kt`
- `src/main/java/io/github/sceneview/demo/ui/explore/components/SpatialHero.kt`
- `src/main/java/io/github/sceneview/demo/ui/home/DemoMediaCard.kt`
- `src/main/java/io/github/sceneview/demo/ui/home/HomeFeatured.kt`
- `src/main/java/io/github/sceneview/demo/ui/home/HomeListRow.kt`
- `src/main/java/io/github/sceneview/demo/ui/home/HomeScreen.kt`
- `src/main/java/io/github/sceneview/demo/ui/viewer/ModelPickerSheet.kt`
- `src/main/java/io/github/sceneview/demo/whatsnew/WhatsNewFeatureCard.kt`
- `src/main/java/io/github/sceneview/demo/whatsnew/WhatsNewSinceSheet.kt`
- `src/main/java/io/github/sceneview/demo/whatsnew/WhatsNewUi.kt`
- `src/main/res/values/font_certs.xml`
- `src/test/java/io/github/sceneview/demo/TypographyCoherenceTest.kt`
- `whatsnew/unreleased/en-US.txt`

Required repository release fragment: `changelog.d/20261203-demo-typography.md`.

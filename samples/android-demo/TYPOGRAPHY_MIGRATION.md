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
| Mode tabs | 13 / 500 or 700, 1 sp tracking | caption (13 / 500), generated tracking |
| Context chip | 14 / 600 | label (14 / 600) |
| Measurement count | 16 / 700 | headline (17 / 600) |
| List title | 20 / 600 | title (22 / 600) |
| Empty-list body | 15 / 400 | body (16 / 400) |
| Row index | 14 / 700 | label (14 / 600) |
| Row kind | 13 / 500 | caption (13 / 500) |
| Row details | 13 / 400 | figure (13 / 500) |
| Row value | 22 / 700 | title (22 / 600) |
| Unit switch | 14 / 600 | label (14 / 600) |
| Confirmation action | 16 / 600 | headline (17 / 600) |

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
secondary line uses body. Selected tabs/materials/placement values use the shared role
without a separate font weight. Caption subtitles use the common caption weight.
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
- Final-source compilation and targeted JVM tests are pending the shared build lock.

No device actions: no install, uninstall, launch, start or stop on any device or emulator.

Git staging is blocked by this session's filesystem restrictions:
`fatal: Unable to create '.../.git/worktrees/codex-coherence-demo-typo/index.lock': Operation not permitted`.
No commit was created. The parent must commit the listed files on `codex/coherence-demo-typo`
with the supplied generated DesignTokens included. Suggested commit message:
`fix(android-demo): unify typography on the system type scale`. No push or PR was attempted.

## Files changed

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

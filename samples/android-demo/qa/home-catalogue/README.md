# Home catalogue migration evidence

Scope: `samples/android-demo` only. No SDK, version, store, notification, hero/carousel,
`SupportPrompt`, or team-card implementation changes.

## Acceptance criteria

| Criterion | Implementation |
| --- | --- |
| 1. Hero, then Featured | `HomeScreen.kt` removes the pre-Featured Support and What's new items. Only the existing conditional team card can intervene. Browse remains directly after the Featured shelf. Section-jump item counts are adjusted. |
| 2. Support | The existing About support entry and menu action remain. `HomeSupportEntry` now sits after the final catalogue demo, outside search, and reuses the outlined About action row. `SupportPrompt` is untouched. |
| 3. What's new | The home header action is removed. `RootScreen.kt` puts the existing Material badge on About using the same `hasUnseen` state. The new About row opens the existing since sheet when pending, otherwise the existing release sheet. Opening acknowledges the pending build; saved entry ids preserve the opened list after visiting a demo or restoring the host. First-install baseline logic and push behavior are unchanged. Early taps wait for the assets. |
| 4. One card surface | `HomeListRow.kt`, `DemoMediaCard.kt` (also used by AR and the online gallery's sample cards), and `WhatsNewFeatureCard.kt` use `MaterialTheme.colorScheme.surfaceContainer`. Images still dissolve into it. Image-derived ambient tinting and frosted image copies under captions are removed. |
| 5. No freshness decoration | `FreshnessChip` and every card freshness parameter/call are removed. `DemoFreshness` remains for news selection. Status warnings such as In review remain. See the glyph inventory below. |
| 6. One utility-row anatomy | Browse, catalogue-tail Support and About What's new all call the existing `AboutActionRow`, with title, subtitle, chevron, no leading icon, no fill, and the same thin outline. |
| 7. Copy and reachability | Existing titles/subtitles stay unchanged. One English format resource is added: `about_whats_new_version` (no translated value sets exist in this app). Three decorative literal glyph prefixes are removed without changing their wording. Catalogue, search and section chips retain all demos. |

The team card can now be the only card between hero and Featured when its existing policy shows it.
It was deliberately left in place, as instructed.

## Sparkle inventory

| Site | Decision and reason |
| --- | --- |
| `ui/home/HomeScreen.kt` | Removed header `AutoAwesome` and its badge wrapper; entry moved to About. |
| `ui/home/DemoMediaCard.kt` | Removed `FreshnessChip`, including its `AutoAwesome` and all callers in 3D/AR. |
| `whatsnew/WhatsNewUi.kt` | Removed decorative `AutoAwesome` block from the legacy news card. |
| `demos/ModelViewerDemo.kt`, `ui/explore/GalleryModelViewerScreen.kt` | Removed unused `AutoAwesome` imports; neither rendered a glyph. |
| `res/values/strings_demo_point_and_ask.xml` | Removed three literal `✦` prefixes from Gemini status/source labels; their wording is unchanged. |
| `fragments/CosmosFragment.kt:24` | Kept: functional registry identity of the cosmic particle demo, unrelated to freshness. |
| `demos/RollingBallsDemo.kt:530` | Kept: Burst command spawns a group of balls. |
| `ui/explore/ExploreTabScreen.kt:798` | Kept: Animated filter. |
| `ui/explore/components/FeaturedModelCard.kt:81` | Kept: identifies a model with animation, not a recently updated model. |
| `ui/home/HomeFeatured.kt:319` | Untouched explicit exception: the hero/carousel's What's new page is excluded from this migration. |

## Verification

- Targeted app unit task, with all What's new and returning-sheet suites: **115 tests, 0 failures, 0 errors, 19 classes**.
- Real Gradle output: `BUILD SUCCESSFUL in 1m 5s`; `106 actionable tasks: 7 executed, 99 up-to-date`.
- All Gradle commands used `/usr/bin/lockf -k /tmp/mac-build.lock`, `--no-daemon`, and the targeted `:samples:android-demo:testDebugUnitTest` task.
- The disk gate reported 13 GiB before each invocation (minimum required: 12).
- The sandbox refused Gradle's deletion of its binary-results directory under this `.claude` worktree. A temporary init script redirected only those results to `/private/tmp/sceneview-home-coherence-results/binary`. Repository build configuration is unchanged.
- Source-contract and all 72 string-resource XML checks: `PASS: source contracts and all 72 string-resource XML files`.
- `git diff --check`: no output, exit 0.

Tests added: `HomeCatalogueContractTest`, `DemoCardSurfaceTest`, `CatalogueScreensTest`,
and `UtilityRowsTest`. The utility rows also assert at least 3:1 outline/page contrast. Pixel checks cover row, banner, AR-grid and news cards with full images,
cutouts and missing media, in both themes. Render tests also cover phone/tablet and large text.

Tests adapted: `SupportEntryTest` scrolls to the catalogue tail and checks ordering;
`MissingDemoMediaTest` drops only the retired news-row case;
`HomeFreshnessPinTest` keeps the sheet/hero freshness selection test;
`WhatsNewSinceTest` adds first-launch and acknowledged-list restoration cases.
`HomeListRowTest` keeps column arithmetic. Its obsolete image-tint math tests were replaced by
surface-contract/pixel tests after deleting the now-unused `HomeAmbient` implementation.
`WhatsNewRowTest` was replaced by the six-theme/size/font cases in `UtilityRowsTest` because the
illustrated news row no longer exists. No current Roborazzi goldens or suites were removed.
The existing freshness, chip navigation, news parsing, copy, asset, target and return-state suites passed.

## Independent visual review

A second agent inspected all 12 component PNGs without first reading the implementation.
It found one P2: the new utility outlines used the low-contrast `outlineVariant` role.
The shared row now uses the existing `outline` role, preserving its 1 dp width.
The regenerated Browse, tail Support and About What's new captures measure **3.05:1 light**
and **6.86:1 dark** in raw PNG samples. The second review confirmed **no remaining P1/P2**
within the authorized migration. Omitted system/navigation bars and device runtime remain unverified.

## Captures

`before/` contains the six supplied device captures. `after/` contains native Robolectric
**component renders**, not device captures: phone 411×891 dp, light/dark, no system or bottom
navigation bars, with the live Filament sky disabled. Visible AR previews are decoded before capture.
These renders verify the migrated content and layout; they do not prove camera rendering or
navigation-badge behavior on a running device.

| Screen/state | Light render | Dark render |
| --- | --- | --- |
| Home hero → Featured → Browse | [Light](after/home-light.png) | [Dark](after/home-dark.png) |
| 3D catalogue, Models & cameras | [Light](after/catalogue-light.png) | [Dark](after/catalogue-dark.png) |
| Catalogue tail, Support after last demo | [Light](after/catalogue-support-light.png) | [Dark](after/catalogue-support-dark.png) |
| About, new update entry and existing Support | [Light](after/about-light.png) | [Dark](after/about-dark.png) |
| AR launcher and demo cards | [Light](after/ar-light.png) | [Dark](after/ar-dark.png) |
| Optional team card, unchanged position | [Light](after/home-team-light.png) | [Dark](after/home-team-dark.png) |

Before references: [dark home](before/dark-01-accueil.webp), [light home](before/light-01-accueil.webp),
[dark catalogue](before/dark-03-defile.webp), [light shelf/Browse](before/light-03-defile.webp).
No supplied before capture covers About or AR.

Remaining device/CI capture matrix, **both light and dark**: all six states above, plus the full
bottom bar on a fresh install (no dot), on an update with unseen entries (About dot only), after
opening the sheet (dot gone), and after opening a sample from the sheet and returning (same list).
Capture the news-sheet sample cards and the online gallery's sample cards as well, since they
share the migrated surface. Additional before-device captures were not taken.

Device actions: **none**. No install/uninstall/launch/start/stop, no adb/server/emulator commands.
The parent script owns pushing the committed agent branch and creating the PR.

## Commit handoff

The local commit was attempted on `codex/coherence-demo-accueil`, but the sandbox rejected
creation of `.git/worktrees/codex-coherence-demo-accueil/index.lock` with `Operation not permitted`.
The changes remain **unstaged and uncommitted** in this worktree. No push or PR was attempted.
The parent script must first commit, then perform its normal push/PR workflow:

```sh
git add -- samples/android-demo/src/main samples/android-demo/src/test samples/android-demo/qa/home-catalogue
git -c user.email=thomas.gorisse@gmail.com commit -F samples/android-demo/qa/home-catalogue/commit-message.txt
```

A complete binary patch (including new tests and capture evidence) is also saved at
`/private/tmp/sceneview-home-migration.patch` as a handoff backup. The worktree already contains
all these changes; do not apply that patch on top of it.

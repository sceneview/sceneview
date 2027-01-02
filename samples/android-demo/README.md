# SceneView Android Demo

Play Store-ready showcase app demonstrating SceneView's full feature set.

## Features

- **3-tab Material 3 Expressive UI** — Home · Samples · About
- **Home**: the model viewer itself, with a rail of demos above the tabs
- **Samples**: search, type filters and one row per demo (one generated light/dark
  preview image each); "Browse online models" opens the online gallery (Sketchfab /
  Icosa Gallery / Poly Haven)
- **Shared demo chrome** — The scene fills the window behind the glass controls.
  Below 480 dp in height and from 600 dp in width, the controls and dock share a
  scrollable column on the right (left in RTL). Settings and Model Viewer’s Lighting
  panel replace the controls there. In taller or narrower windows the dock stays
  at the bottom.
- **45 interactive demos** in six catalogue sections (43 listed on a phone)
- 3D model viewer with fitted framing, orbit camera, HDR environments, animation
  controls and an AR handoff
- AR tap-to-place with plane detection
- Geometry nodes, animations, physics, dynamic sky
- Dark mode support

## Preview on GitHub Actions

Run `preview.yml` with `screen=landscape` for 952 × 426 dp or `screen=portrait`
for 426 × 952 dp. Each run captures light and dark screenshots. Add `gestures=auto`
to film interactions instead. Set `before=true` to capture the parent commit’s
Android demo sources at the same size.

### Film Canyon Flight

Run `gh workflow run film.yml --ref <branch>` on a branch that includes the workflow.
Download **canyon-flight** from the run or use `gh run download <run-id> -n canyon-flight`.
The ZIP contains a silent 1080 × 1350, 60 fps H.264 film (`canyon-flight.mp4`), separate day
and dusk loops, a PNG poster for each look and asset credits for sharing. The cut between
looks falls on the flight's loop seam.

`DemoFilmTest` opens the real `CameraPathDemo` in QA mode. After the sky, terrain and drone
are ready, it seeks the paused player to each frame number divided by 60. A second surface
receives only the 3D view, with the lens projected for the new aspect ratio. Each emulator
waits for one image before requesting the next. [The encoder](../../tools/demo-film/film.py)
joins the parts in order and checks every timestamp and the motion in the decoded film.

For another demo with a camera path, follow the `LocalDemoFilm` call in `CameraPathDemo.kt`.
Supply the same function that updates the scene when paused, mount the new screen in
`DemoFilmTest` and choose its poster time and credits.

## Run

```bash
./gradlew :samples:android-demo:assembleDebug
```

Install the APK on a connected device:

```bash
adb install -r samples/android-demo/build/outputs/apk/debug/android-demo-debug.apk
```

…and launch it:

```bash
adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity
```

For a clean home-scene poster capture on a debug build:

```bash
adb shell am start -S -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --ez qa_clean_home_frame true --es telemetry_consent denied
```

`qa_clean_home_frame` hides Samples, overflow, the gesture hint and the entire home dock
without changing their measured camera clearances or the 3D viewport bounds. The status bar
and root tabs stay visible. The poster stays until the textured scene has actually been
presented, then disappears immediately. This extra is independent of `qa_mode`, is ignored
in release builds, and resets to false on the next intent that omits it. Use the installed
debug package id if it was built with a custom `demoApplicationIdSuffix`.

Adaptive quality is off in the published demo and on normal debug launches. Lighting keeps
`Cinematic`. In a 4.89 debug build, pass `--es quality default` or `--es quality adaptive` to
compare the same starting settings, including in Lighting. A launch without the extra clears it.
To hold a single change under the finger, pass `67` or `50` (resolution in percent, 25–100),
`shadows` (PCF), `ssao` (off) or `aa` (FXAA or the stage's MSAA off). Combine with `+`.
Use the same model for three short drags. Leave the scene open between drags and release
between them. In Lighting, changing an SSAO or antialiasing switch ends the comparison.
Use a scene without a large adaptive scan. Such a scan controls detail even during a comparison.

```bash
adb shell am start -S -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --es demo rolling-balls --es quality 67+shadows+ssao
```

A debug build is a **separate app** that installs next to the Play Store one instead of
replacing it: application id `io.github.sceneview.demo.qa`, version `<version>-qa`,
launcher label **SV QA** and an icon with an amber **QA** badge (themed icon included). Uninstall it with
`adb uninstall io.github.sceneview.demo.qa`; the store install is untouched. Only the
application id changes — classes keep the `io.github.sceneview.demo` namespace, so an
activity is always spelled in full after the `/` (`<id>/.MainActivity` would look for
`io.github.sceneview.demo.qa.MainActivity`). Two consequences of the distinct id: the
verified `https://sceneview.dev/open` App Link stays bound to the store app (the
`sceneview://demo` scheme reaches both, through the chooser), and a cloud API key
restricted to the store package and signing certificate does not cover the QA build
(add `io.github.sceneview.demo.qa` + your debug SHA-1, see
[ARCORE_CLOUD_SETUP.md](ARCORE_CLOUD_SETUP.md)).

`-PdemoPlainDebug=true` builds the debug variant as the plain public demo instead —
`io.github.sceneview.demo`, label "SceneView", store icon.

The APK attached to GitHub Releases (what `tools/try-demo.sh --download` and the
[Try page](../../docs/docs/try.md) install) is a release build: `release.yml` runs
`assembleRelease -PdemoGithubApk=true`.

> ⚠️ **Not `android run`.** Google's `android` CLI has a measured install
> no-op: it prints `App loaded:` / `Debuggable: true`, then rejects an activity
> the platform resolves fine, **and exits 0 having installed nothing** — leaving
> the previous build on the device. Seen three times in this repo (#2796, #2854,
> #2990). Use `adb install -r` and check the install actually landed:
> `adb shell dumpsys package io.github.sceneview.demo.qa | grep lastUpdateTime`.

## QA

`--ez qa_mode true` freezes auto-orbit and animations for deterministic screenshots. On
the ARCore emulator, which has no camera, AR demos render on a black surface; debug builds
can draw a blurred room photo beneath the AR scene instead:

```bash
adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --es demo ar-placement --ez qa_mode true --ez qa_backdrop true
```

`qa_backdrop` follows `qa_mode` when omitted; it only kicks in if no camera frame arrives
within 1.5 s, and switches itself off as soon as one does. The photos are generated by
`python3 tools/demo-previews/backdrops.py` into `src/debug/res/drawable-nodpi/` and are
never shipped in release builds.

A backdrop gives an AR demo a background; it cannot give it a *state*. Demos whose
interesting states need something the emulator does not have (a live Cloud Anchors project
and a second phone, AICore) can be pinned to one named state with `--es qa_state <id>`,
which is **ignored unless `qa_mode` is on** (`DeepLinkRouter.resolveQaState`,
`DemoSettings.qaDemoState`). One extra, one vocabulary per demo — an id a demo does not
know leaves it in its real state:

```bash
adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --es demo ar-cloud-anchor --ez qa_mode true --es qa_state hosted
adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --es demo point-and-ask --ez qa_mode true --es qa_state streaming
```

| Demo | `qa_state` ids | Resolver |
|---|---|---|
| `ar-cloud-anchor` | `placing` `mapping` `ready_to_host` `hosting` `hosted` `host_failed` `resolve_empty` `resolve_ready` `resolving` `resolved` `resolve_not_found` `api_key_missing` `api_key_rejected` `no_network` (case- and separator-insensitive) | `cloudAnchorScenarioOf` |
| `point-and-ask` | `checking` `downloadable` `downloading` `unsupported` `ready` `capturing` `thinking` `streaming` `answered` `failed` `failed-persistent` | `askStepForQaOverride` (`ASK_QA_STATE_IDS`) |

## Requirements

- Android device or emulator (API 28+) — this is the demo app's `minSdk`; the SceneView library itself supports API 24+
- For AR features: ARCore-compatible device

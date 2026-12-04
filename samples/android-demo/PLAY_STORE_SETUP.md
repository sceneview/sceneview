# Google Play Store Setup — SceneView

Step-by-step guide to publish the SceneView app on Google Play.

---

## 1. Prerequisites

- [ ] Google Play Developer account ($25 one-time fee) → [Register here](https://play.google.com/console/signup)
- [ ] Access to the SceneView GitHub repository with admin rights (for secrets)

---

## 2. Create the App on Google Play Console

1. Go to [Google Play Console](https://play.google.com/console)
2. Click **"Create app"**
3. Fill in:
   - **App name:** `SceneView Demo: 3D & AR SDK` (the listing sync keeps it
     in step with `title.txt`)
   - **Default language:** English (United States) — `en-US`, the one locale
     this repo maintains and the only one the listing-sync job targets
     (`distribution/play-store/en-US/`). The listing was consolidated to a
     single source-of-truth directory in #1710 and moved from `en-GB` to
     `en-US` in #3658, which also added the opt-in flags that set the store's
     default language and prune every other locale.
   - **App or game:** App
   - **Free or paid:** Free
4. Accept declarations and click **Create app**

---

## 3. Complete the Store Listing

The Play Store listing is pre-configured in `distribution/play-store/` — the
single source of truth consumed by the `play-store.yml` listing-sync job
(text **and** graphics):

```
distribution/play-store/
└── en-US/
    ├── title.txt
    ├── short_description.txt
    ├── full_description.txt
    └── graphics/
        ├── feature-graphic.png            (1024×500)
        ├── icon-512.png                   (512×512)
        ├── phone-screenshot-{1..3}.png    (1080×2304)
        ├── tablet7-screenshot-{1..3}.png  (1200×N, portrait)
        └── tablet10-screenshot-{1..3}.png (1600×N, portrait)
```

**All three classes are on set v2, with three slots each.** Phone ships
`model-viewer · dynamic-sky · multi-model`, judged on the captured mosaic
(#2854/#2855). Both tablet classes were re-shot onto v2 in #2907 but held only
the first two for one release, because `multi-model` was dropped from tablet
runs at the time over a framing defect — #2913 fixed that defect and #3106
re-captured both classes, so they now carry the same three demos in the same
order. `model-viewer` is framed at 4.0 m on the tablet classes against 4.5 m on
phone; see the note below.

Several ids stay out of every class: `materials` was not reproducible launch to
launch, and its demo side is fixed as of #2874 — eligible again, but nobody has
captured it and judged the frame yet; `geometry` no
longer clips (fixed in #2873) but its 2 × 2 cluster leaves the frame centre
empty, which the capture script's centre-patch variance guard reads as blank;
`double-pendulum` renders as a tiny linkage in a mostly-black frame. The
canonical list — and the reason behind each id — lives next to `DEMOS_DEFAULT`
in `.claude/scripts/capture-play-store-screenshots.sh` and is mirrored in
[`distribution/play-store/en-US/graphics/README.md`](distribution/play-store/en-US/graphics/README.md).

The tablet sets mirror phone again as of #3106: `multi-model` had been dropped from
tablet runs because at a tablet's wider aspect (0.625 w/h on both QA AVDs,
against the phone's ~0.47)
the capture landed on a support post rather than foliage. That was a framing
defect at every aspect — the tablet frame merely exposed it — and it is fixed:
the scene derives its camera distance from the live viewport aspect (#2913), so
the script shoots all three slots on every class. Tablets keep their native
post-crop height rather than being padded to the phone ratio.

On every `vX.Y.0` tag release, the `sync-listing` job in
`.github/workflows/play-store.yml` PATCHes the listing text and uploads the
graphics above via the Play `edits.images` API — no manual Play Console
upload is needed. Refresh the screenshots with
`.claude/scripts/capture-play-store-screenshots.sh`, which writes into the
same `graphics/` directory. Pass `--form-factor tablet7` / `tablet10` for the
tablet slots (#2796); the default is `phone`.

Tablet screenshots (`tablet7-screenshot-*.png` / `tablet10-screenshot-*.png`)
**are** in the repo and the listing-sync job uploads them automatically —
`play_listing.py` maps them onto Play's `sevenInchScreenshots` /
`tenInchScreenshots` image types.

⚠️ Export a **Sketchfab API key** before capturing a set that contains
`multi-model` (`SKETCHFAB_API_KEY`, or `sketchfab.api.key` in `local.properties`).
Without one that demo silently renders bundled fallback models instead of the
streamed `park` scene — a different picture that every automated guard in the
capture path accepts. The script warns; it cannot detect the swap in the frame.
That demo also frames itself from the live viewport aspect, so it needs no
per-class `camera_distance` value (#2913). See the
[graphics README](distribution/play-store/en-US/graphics/README.md) for both.

Optional extras still not in the repo:
- **Promo video:** YouTube link — set manually in the Play Console.

### Content Rating

1. Go to **Policy → App content → Content rating**
2. Start questionnaire → Category: **Utility / Productivity**
3. No violence or mature content. If the questionnaire asks whether the app
   collects user data, the answer is **Yes** since the Firebase release
   (analytics, crash reports, push token — see *Data safety* below).
4. Apply rating

### Data safety

Since the Firebase release the app collects usage analytics, crash reports and a
push token, and ARCore's cloud demos send camera and location data to Google. The
exact answers are in
[`distribution/play-store/DATA_SAFETY.md`](distribution/play-store/DATA_SAFETY.md),
with the importable CSV next to it.

### Privacy Policy

Use the published policy at <https://sceneview.github.io/privacy.html> (source:
[`website-static/privacy.html`](../../website-static/privacy.html) — the only copy
to edit).

---

## 4. Generate a Signing Keystore

```bash
keytool -genkeypair \
  -alias sceneview-demo \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -keystore sceneview-demo.keystore \
  -storepass YOUR_STORE_PASSWORD \
  -keypass YOUR_KEY_PASSWORD \
  -dname "CN=SceneView, O=SceneView, L=Paris, C=FR"
```

**Important:** Keep this keystore file secure. You'll need it for every future release.

---

## 5. Configure Google Play App Signing

1. In Play Console → **Setup → App signing**
2. Choose **"Use Google-generated key"** (recommended)
3. Upload your keystore's **upload key certificate** when prompted

---

## 6. Set up a Service Account for CI/CD

1. Go to [Google Cloud Console](https://console.cloud.google.com)
2. Create or select a project linked to your Play Console
3. Navigate to **IAM & Admin → Service Accounts**
4. Click **Create Service Account**:
   - Name: `sceneview-play-publisher`
   - Role: none (we'll grant Play Console access instead)
5. Create a JSON key → Download it
6. In **Google Play Console → Setup → API access**:
   - Link the Google Cloud project
   - Grant the service account access with **"Release manager"** permission

---

## 7. Configure GitHub Secrets

Go to your GitHub repo → **Settings → Secrets and variables → Actions** and add:

| Secret | Value |
|--------|-------|
| `DEMO_KEYSTORE_BASE64` | Base64-encoded keystore: `base64 -i sceneview-demo.keystore` |
| `DEMO_KEYSTORE_PASSWORD` | Your keystore password |
| `DEMO_KEY_ALIAS` | `sceneview-demo` |
| `DEMO_KEY_PASSWORD` | Your key password |
| `PLAY_STORE_SERVICE_ACCOUNT_JSON` | Full content of the service account JSON key file |
| `DEMO_GOOGLE_SERVICES_JSON_BASE64` | Base64-encoded Firebase config listing both app ids: `base64 -i google-services.json` (section 7a) |

### 7a. Firebase (Analytics, Crashlytics, Cloud Messaging)

The demo app, and only the demo app, reports usage through Firebase. The
SceneView libraries ship no telemetry and never depend on Firebase.

`google-services.json` is **never committed** (`.gitignore` blocks every copy).
The build reads its location from `GOOGLE_SERVICES_JSON`, an environment
variable or a `local.properties` key, and copies the file into the module:

```properties
# local.properties (not committed)
GOOGLE_SERVICES_JSON=/absolute/path/to/google-services.json
```

The config must list both application ids: `io.github.sceneview.demo`
(release) and `io.github.sceneview.demo.qa` (debug).

The `com.google.gms.google-services` and `com.google.firebase.crashlytics`
plugins are applied **only when the file exists**. Without it, every build —
local, CI, release — compiles and runs as before: Firebase never initializes,
the analytics façade is a no-op, and the *About → Privacy & notifications* switches
are hidden.

For a release that reports, `main-internal-deploy.yml` and `play-store.yml`
decode the `DEMO_GOOGLE_SERVICES_JSON_BASE64` secret to
`samples/android-demo/google-services.json` just before the Gradle build (the
secret goes through `env:`, never interpolated into `run:`), and delete it with
the keystore at the end of the job. When the secret is empty the step emits a
`::warning::` and the release builds without Firebase, collecting nothing.

Every other workflow (`ci`, `build-apks`, `device-qa`, `preview`,
`render-tests`) builds **without** the config on purpose: they are the
standing proof that the no-config path compiles and runs.

Readable crash reports need two kinds of symbols, sent to both consoles:

- **R8 mapping** (Java/Kotlin frames). Play reads it from the bundle
  (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`), and
  the Crashlytics plugin uploads it during the build, right after R8.
- **Native symbols** (Filament, ARCore, MediaPipe frames). The release build
  type sets `ndk.debugSymbolLevel = "FULL"`, so Play gets them from the bundle
  too (`BUNDLE-METADATA/com.android.tools.build.debugsymbols/`). They never
  reach devices, and extracting them needs the NDK, which CI runners have.
  Crashlytics gets them only from an explicit
  `./gradlew :samples:android-demo:uploadCrashlyticsSymbolFileRelease`, a
  best-effort step of both deploy workflows. The app depends on
  `firebase-crashlytics-ndk`, without which native crashes never reach
  Crashlytics at all.

Most of the native libraries ship pre-stripped (only their exported symbols are
left), so their internal frames stay as offsets whatever the build does.

Push campaigns go to the FCM topics `all` and `new_samples` (debug builds also
join `qa`). The data payload carries `sample`, a sample id the notification
opens, and `campaign`, reported in `push_opened`. An unknown sample id opens
Home.

Cadence: `new_samples` gets at most two pushes a month, each one announcing a
sample that shipped, and no inactivity reminders. The app holds the same line on
the device: a third broadcast within 30 days posts nothing
(`telemetry/PushPostGate.kt`), nor does a push while the `whats_new` channel is
off in system settings. `python3 tools/send-demo-push.py` sends one data-only
message through FCM HTTP v1 (dry run by default; the service-account key comes
from `SCENEVIEW_FCM_SERVICE_ACCOUNT_JSON` or the Keychain, never from a file in
the repo). To see the notification without FCM, a debug build takes
`adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.MainActivity --es push_qa <sample-id>`.

To check events live on a debug build:
`adb shell setprop debug.firebase.analytics.app io.github.sceneview.demo.qa`,
then Firebase console → DebugView.

---

## 8. First Release (Manual)

The first release **must** be uploaded manually:

1. Build the release AAB locally:
   ```bash
   export SCENEVIEW_DEMO_KEYSTORE_FILE=path/to/sceneview-demo.keystore
   export SCENEVIEW_DEMO_KEYSTORE_PASSWORD=YOUR_STORE_PASSWORD
   export SCENEVIEW_DEMO_KEY_ALIAS=sceneview-demo
   export SCENEVIEW_DEMO_KEY_PASSWORD=YOUR_KEY_PASSWORD
   ./gradlew :samples:android-demo:bundleRelease
   ```
2. Find the AAB at `samples/android-demo/build/outputs/bundle/release/`
3. In Play Console → **Production → Create new release**
4. Upload the AAB
5. Add release notes
6. **Review and roll out** → Start with internal testing first

---

## 9. Automated Releases (After First)

Once the first release is live, automated deployment works via GitHub Actions:

### Tag-based release

Pushing a `vX.Y.Z` tag builds one AAB, uploads it to `internal`, and promotes
that versionCode to `production`. The existing tag path retains its direct
upload fallback if the internal upload fails.

### Weekly release from main (review, then promote)

1. Once a week, run **Actions → Deploy Demo to Play Store → Run workflow** on
   **main**, with `track=internal` and `version_name=4.79.0.1` (three or four
   numeric parts only). Choose the current SDK version plus a weekly counter;
   leave `promote_version_code` empty and `listing_only` false. This override
   never syncs the store listing, even when it ends in `.0`. No version-file
   edits or library release are needed.
2. Download `sceneview-demo-4.79.0.1` from that run's artifacts and extract the
   AAB. Record the run, commit, versionName and versionCode from **Calculate
   version**. Keep this AAB for review; do not rebuild it from source.
3. Use bundletool to produce a universal APK from the downloaded bundle:

   ```bash
   java -jar /path/to/bundletool.jar build-apks \
     --bundle=/path/to/android-demo-release.aab \
     --output=/tmp/sceneview-weekly.apks --mode=universal
   unzip -p /tmp/sceneview-weekly.apks universal.apk > /tmp/sceneview-weekly.apk
   ```

   Bundletool uses the local debug key by default; this signs the review APK
   without changing the AAB uploaded to Play. Use an authorized bench device
   and uninstall the existing `io.github.sceneview.demo` first for a fresh
   install (this deletes its local data), then install the universal APK.
   Set the device to an EU locale, **fr-FR** or **de-DE**, and launch from the
   launcher with **no intent extras**. Film the first minute, including the
   first-run experience.
4. A reviewer who did not work on the change watches the recording and ranks
   what they see. Record the ranking and the ship/hold decision against the
   run and versionCode. Resolve any hold with a new internal build and review.
5. Only after approval, dispatch **the same workflow on main** with
   `promote_version_code=<reviewed versionCode>`, the same `version_name` and
   `listing_only=false`. `track` is ignored in this mode: it always targets
   **production**. There is no build, artifact download or upload; the checked
   AAB already on Play is the one submitted for production review. A later
   demo merge to main replaces it on `internal`; it is then promoted from the
   app's bundle library. A versionCode Play never received fails.

## 10. Version Management and Release Notes

Builds calculate versionCode from epoch-minutes, shared with the main internal
workflow. A manual `version_name` overrides the computed tag/snapshot name;
only digits and dots in three or four parts are accepted.

For a four-part name such as `4.79.0.1`, notes are searched in this order:

1. `samples/android-demo/whatsnew/4.79.0.1/en-US.txt`
2. `samples/android-demo/whatsnew/unreleased/en-US.txt`
3. `samples/android-demo/whatsnew/4.79.0/en-US.txt`
4. The exact `## v4.79.0` section in `CHANGELOG.md`

The first existing curated file wins, including an intentionally empty file.
Payloads are capped at 500 UTF-16 code units. Three-part tagged releases keep
their existing versioned-file/changelog lookup; snapshots prefer `unreleased`.
Promotion copies the release name and notes attached to the internal release.
If that release has already been replaced, the name is `version_name` and the
notes are looked up again, as above, in the branch the promotion runs from.

---

## Troubleshooting

| Issue | Solution |
|-------|----------|
| "Package name not found" | First release must be done manually |
| "APK/AAB not signed correctly" | Check keystore env vars and signing config |
| "Service account unauthorized" | Verify Play Console API access + permissions |
| "Version code already used" | Increment `versionCode` in build.gradle |
| Upload action fails with 403 | Service account needs "Release manager" role |

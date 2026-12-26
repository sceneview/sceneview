#!/usr/bin/env bash
# Builds the demo, signed, once.
#
#   app.sh aab <folder>   sceneview-android-demo.aab, for Google Play
#   app.sh apk <folder>   sceneview-android-demo.apk and sceneview-android-tv-demo.apk, for the GitHub Release
#
# VERSION_CODE is the version code, and VERSION_SUFFIX (nightly) follows the version name. The keys
# come from the environment, base64 for the files. The release (PUBLISH set) stops without them;
# anything else falls back to the debug key.
source "$(dirname "$0")/../checks/lib.sh"
kind="$1"
mkdir -p "$2"
out="$(cd "$2" && pwd)"
version="$(sed -n 's/^VERSION_NAME=//p' gradle.properties)${VERSION_SUFFIX:-}"
keys="$(mktemp -d)"
trap 'rm -rf "$keys" samples/android-demo/google-services.json' EXIT
unset SCENEVIEW_DEMO_KEYSTORE_FILE SCENEVIEW_GITHUB_KEYSTORE_FILE
[ -n "${ARCORE_API_KEY:-}" ] || [ -n "${PUBLISH:-}" ] || export SV_ALLOW_MISSING_SECRETS=1
if [ -n "${PUBLISH:-}" ]; then
  : "${ARCORE_API_KEY:?is missing}"
  if [ "$kind" = aab ]; then : "${GOOGLE_SERVICES_BASE64:?is missing}" "${UPLOAD_KEYSTORE_BASE64:?is missing}"
  else : "${SCENEVIEW_GITHUB_KEYSTORE_BASE64:?is missing}"; fi
fi

if [ "$kind" = aab ]; then
  if [ -n "${UPLOAD_KEYSTORE_BASE64:-}" ]; then
    base64 -d <<<"$UPLOAD_KEYSTORE_BASE64" > "$keys/upload.jks"
    export SCENEVIEW_DEMO_KEYSTORE_FILE="$keys/upload.jks"
  fi
  if [ -n "${GOOGLE_SERVICES_BASE64:-}" ]; then
    base64 -d <<<"$GOOGLE_SERVICES_BASE64" > samples/android-demo/google-services.json
  fi
  options=(-PversionCode="$VERSION_CODE" -PversionName="$version")
  gradle :samples:android-demo:bundleRelease "${options[@]}"
  cp samples/android-demo/build/outputs/bundle/release/*.aab "$out/sceneview-android-demo.aab"
  unzip -tq "$out/sceneview-android-demo.aab"
  # Crash reports of the native code are readable only with these symbols.
  if [ "${PUBLISH:-}" = true ] && [ -f samples/android-demo/google-services.json ]; then
    timeout 900 ./gradlew :samples:android-demo:uploadCrashlyticsSymbolFileRelease "${options[@]}" \
      || echo "::warning::The native symbols did not reach Crashlytics: native crashes of $version stay unreadable."
  fi
else
  if [ -n "${SCENEVIEW_GITHUB_KEYSTORE_BASE64:-}" ]; then
    base64 -d <<<"$SCENEVIEW_GITHUB_KEYSTORE_BASE64" > "$keys/github.jks"
    export SCENEVIEW_GITHUB_KEYSTORE_FILE="$keys/github.jks"
  fi
  gradle :samples:android-demo:assembleRelease :samples:android-tv-demo:assembleDebug \
    -PdemoGithubApk=true -PversionCode="$VERSION_CODE"
  cp samples/android-demo/build/outputs/apk/release/*.apk "$out/sceneview-android-demo.apk"
  cp samples/android-tv-demo/build/outputs/apk/debug/*.apk "$out/sceneview-android-tv-demo.apk"
  badging="$("$(find "$ANDROID_HOME/build-tools" -name aapt2 | sort -V | tail -1)" dump badging "$out/sceneview-android-demo.apk")"
  grep -E '^(package|native-code):' <<<"$badging"
  grep -q "^package: name='io.github.sceneview.demo' versionCode='$VERSION_CODE' versionName='$version'" <<<"$badging" \
    || { echo "::error::Not the package, version code or version name of this release."; exit 1; }
  if grep -q '^application-debuggable' <<<"$badging"; then echo "::error::The public APK is debuggable."; exit 1; fi
fi
ls -l "$out"

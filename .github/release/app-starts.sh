#!/usr/bin/env bash
# Installs each file on the running emulator, starts it, and fails when it crashes or draws nothing.
# A bundle becomes the universal APK that bundletool makes of it. With DEMOS (ids, comma-separated),
# it then opens each of these demos.
#
#   app-starts.sh <captures folder> <file.aab|file.apk>...
source "$(dirname "$0")/../checks/lib.sh"
out="$1"
shift
mkdir -p "$out"
package=io.github.sceneview.demo
work="$(mktemp -d)"
alive() { adb shell pidof "$package" >/dev/null; }

for file in "$@"; do
  name="$(basename "$file" | tr . -)"
  apk="$file"
  if [ "${file##*.}" = aab ]; then
    jar="$work/bundletool.jar"
    curl -fsSL --retry 3 -o "$jar" https://github.com/google/bundletool/releases/download/1.18.3/bundletool-all-1.18.3.jar
    echo "a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29  $jar" | sha256sum -c -
    keytool -genkeypair -keystore "$work/key.jks" -storepass android -keypass android -alias key \
      -dname CN=ci -keyalg RSA -validity 2 2>/dev/null
    java -jar "$jar" build-apks --bundle="$file" --output="$work/app.apks" --mode=universal \
      --ks="$work/key.jks" --ks-pass=pass:android --ks-key-alias=key --key-pass=pass:android
    unzip -oq "$work/app.apks" universal.apk -d "$work"
    apk="$work/universal.apk"
  fi
  adb uninstall "$package" >/dev/null 2>&1 || true
  adb install -g "$apk"
  adb logcat -c || true
  adb shell am start -W -n "$package/.MainActivity" --es telemetry_consent denied
  for _ in $(seq 1 12); do
    sleep 5
    alive || break
  done
  adb exec-out screencap -p > "$out/$name.png" || true
  adb logcat -d > "$out/$name.txt" || true
  if ! alive || grep -E "FATAL EXCEPTION|ANR in $package|>>> $package <<<" "$out/$name.txt"; then
    echo "::error::$name does not stay open for a minute. The log is in the captures artifact."
    exit 1
  fi
  # A screen of one colour compresses to a few kilobytes.
  [ "$(stat -c %s "$out/$name.png")" -gt 30000 ] || { echo "::error::$name drew nothing."; exit 1; }
  echo "$name starts and stays open."

  closed=()
  for demo in $(tr , ' ' <<<"${DEMOS:-}"); do
    adb logcat -c || true
    adb shell am start -W -a android.intent.action.VIEW -d "sceneview://demo/$demo" "$package" >/dev/null
    sleep 12
    if alive; then echo "$demo opens."; else
      closed+=("$demo")
      adb logcat -d > "$out/$demo.txt" || true
    fi
  done
  [ "${#closed[@]}" = 0 ] || { echo "::error::These demos close the app: ${closed[*]}"; exit 1; }
done

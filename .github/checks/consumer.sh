#!/usr/bin/env bash
# New Android projects, outside this repository, build with the libraries we publish.
#
#   consumer.sh            builds this branch's publications first
#   consumer.sh <folder>   takes a folder made by .github/release/maven-bundle.sh
#
# At night, the minified app then runs on an emulator (.github/checks/minified.sh).
source "$(dirname "$0")/lib.sh"
work="$(mktemp -d)"
if [ $# = 0 ]; then
  bash .github/release/maven-bundle.sh "$work/maven"
  set -- "$work/maven"
fi
MAVEN_BUNDLE="$(cd "$1" && pwd)"
export MAVEN_BUNDLE
version="$(sed -n 's/^VERSION_NAME=//p' gradle.properties)"
echo "SceneView $version from $MAVEN_BUNDLE"

python3 tools/consumer-floor/check-poms.py "$version" "$MAVEN_BUNDLE"

consumer() { # <folder> <task and options>...
  local dir="$1"
  shift
  bash .github/scripts/retry-on-429.sh ./gradlew -p "$dir" --init-script "$PWD/.github/release/staged.init.gradle" \
    --no-configuration-cache --stacktrace "$@"
}

# The top row of the compatibility matrix (README.md), then the same row on JVM 11.
floor=(-Pandroid.builtInKotlin=false -Pandroid.newDsl=false -Psv="$version")
# The same app through R8, with the rules our libraries carry and none of its own.
consumer tools/consumer-floor :app:assembleRelease :app:assembleDebug "${floor[@]}"
apks=tools/consumer-floor/app/build/outputs/apk
minified="$apks/release/app-release.apk"
python3 tools/consumer-floor/check-native-names.py "$minified" "$apks/debug/app-debug.apk"
unzip -lv "$minified" | awk '/classes[0-9]*[.]dex$/ { size += $1 } END { print "Minified app: " size " bytes of DEX" }'
consumer tools/consumer-floor :app:assembleDebug :app:checkDependencyMetadata "${floor[@]}"
consumer tools/consumer-floor :app:assembleDebug "${floor[@]}" -Pjvm=11
# The API reference inside the AARs stays out of the app.
if unzip -l tools/consumer-floor/app/build/outputs/apk/debug/app-debug.apk | grep llms.txt; then
  echo "::error::The app ships llms.txt"
  exit 1
fi

# The projects that the MCP server's get_setup tool answers with.
(cd mcp && npm ci --no-audit --no-fund && npm run build)
for type in 3d ar; do
  node mcp/scripts/write-android-starter.js "$type" "$work/$type"
  consumer "$work/$type" :app:assembleDebug
done

# Unpack the Android Studio download just as a reader would. Check the tray inside it.
python3 samples/android-starter/print-in-ar/package.py "$work/print-in-ar.zip"
unzip -q "$work/print-in-ar.zip" -d "$work"
consumer "$work/PrintInAR" :app:assembleDebug :app:testDebugUnitTest
ran_tests "$work/PrintInAR/app/build/test-results/testDebugUnitTest"

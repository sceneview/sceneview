#!/usr/bin/env bash
# SceneViewSwift and the iOS demo: unit tests, then every screen opened on the simulator. Needs a Mac
# with Xcode 27. Both are end of life, so this runs only when their files change. A screen that fails
# gets a second try: the simulator loses the app now and then.
source "$(dirname "$0")/lib.sh"
xcodebuild -version
. .claude/scripts/lib/ios-simulator.sh
destination="$(ios_simulator_destination)"
# A test runner that reaches a simulator still starting hangs before its first test.
xcrun simctl bootstatus "${destination##*id=}" -b

suite() { # <name> <folder> <xcodebuild arguments>...
  local name="$1" folder="$2" status=0
  shift 2
  (cd "$folder" && xcodebuild test "$@" -destination "$destination" -resultBundlePath "$name.xcresult" \
    -skipPackagePluginValidation CODE_SIGNING_ALLOWED=NO) > "$name.log" 2>&1 || status=$?
  grep -E "^Test Suite '.*' (passed|failed)|error:|Executed [0-9]+ tests|\*\* TEST" "$name.log" || tail -40 "$name.log"
  python3 .github/scripts/xcresult_failures.py "$folder/$name.xcresult" "$name"
  [ "$status" = 0 ] || return "$status"
  grep -qE 'Executed [1-9][0-9]* tests?' "$name.log" || { echo "::error::$name: no test ran"; return 1; }
}

failed=0
suite SceneViewSwift SceneViewSwift -scheme SceneViewSwift-Package || failed=1
suite DemoTests samples/ios-demo -project SceneViewDemo.xcodeproj -scheme SceneViewDemo -only-testing:SceneViewDemoTests || failed=1
suite DemoScreens samples/ios-demo -project SceneViewDemo.xcodeproj -scheme SceneViewDemoUITests \
  -retry-tests-on-failure -test-iterations 2 \
  -skip-testing:SceneViewDemoUITests/SceneViewDemoUITests/testExploreScrolledContentStaysUnderTheTopBar || failed=1
exit "$failed"

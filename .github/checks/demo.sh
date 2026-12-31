#!/usr/bin/env bash
# Unit tests and detekt of the Android demo, one part of them when SHARD says so (1/2). The release
# variant runs at night (demo-release).
source "$(dirname "$0")/lib.sh"
gradle :samples:android-demo:testDebugUnitTest :samples:android-demo:detekt -PtestForks=3 ${SHARD:+-PtestShard="$SHARD"}
ran_tests samples/android-demo/build/test-results/testDebugUnitTest

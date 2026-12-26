#!/usr/bin/env bash
# The demo's unit tests on the release variant.
source "$(dirname "$0")/lib.sh"
gradle :samples:android-demo:testReleaseUnitTest -PtestForks=3
ran_tests samples/android-demo/build/test-results/testReleaseUnitTest

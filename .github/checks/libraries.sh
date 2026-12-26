#!/usr/bin/env bash
# Unit tests of the published Android libraries, the shared samples code and the TV demo.
source "$(dirname "$0")/lib.sh"
gradle :sceneview:testDebugUnitTest :arsceneview:testDebugUnitTest :sceneview-core:androidTest \
  :samples:common:testDebugUnitTest :samples:android-tv-demo:testDebugUnitTest
ran_tests sceneview/build/test-results arsceneview/build/test-results sceneview-core/build/test-results \
  samples/common/build/test-results samples/android-tv-demo/build/test-results

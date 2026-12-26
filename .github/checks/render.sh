#!/usr/bin/env bash
# The library's rendering tests, on a device: the pixels that Filament really draws.
source "$(dirname "$0")/lib.sh"
gradle :sceneview:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.gpuReadback=true
ran_tests sceneview/build/outputs/androidTest-results

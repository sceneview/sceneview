#!/usr/bin/env bash
# Android host tests, desktop tests and the desktop demo.
source "$(dirname "$0")/lib.sh"
gradle :sceneview-compose:testAndroidHostTest :sceneview-compose:desktopTest :samples:desktop-demo:compileKotlinDesktop
ran_tests sceneview-compose/build/test-results/testAndroidHostTest sceneview-compose/build/test-results/desktopTest

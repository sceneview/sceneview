#!/usr/bin/env bash
# sceneview-compose on the desktop, and the desktop demo.
source "$(dirname "$0")/lib.sh"
gradle :sceneview-compose:desktopTest :samples:desktop-demo:compileKotlinDesktop
ran_tests sceneview-compose/build/test-results/desktopTest

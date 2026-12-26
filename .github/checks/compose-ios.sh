#!/usr/bin/env bash
# sceneview-compose on the iOS simulator. Needs a Mac.
source "$(dirname "$0")/lib.sh"
gradle -Dorg.gradle.jvmargs="-Xmx8g -XX:+UseParallelGC -XX:MaxMetaspaceSize=768m" :sceneview-compose:iosSimulatorArm64Test
ran_tests sceneview-compose/build/test-results/iosSimulatorArm64Test

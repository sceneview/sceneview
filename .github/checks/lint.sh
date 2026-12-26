#!/usr/bin/env bash
# Android lint on the demo and every library it depends on.
source "$(dirname "$0")/lib.sh"
gradle :samples:android-demo:lintDebug

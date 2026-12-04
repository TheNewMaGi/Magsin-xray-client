#!/usr/bin/env bash
# Builds the Android app with a toolchain that lives entirely on drive L:.
# C: has ~3 GB free, so ANDROID_HOME and GRADLE_USER_HOME are both redirected
# away from the default C:\Users\...\ locations.
#
# Usage:
#   bash tools/build-android.sh              # assembleDebug
#   bash tools/build-android.sh clean assembleDebug
#   bash tools/build-android.sh -PmagsinBaseUrl=https://api.awdns.ir/ -PmagsinUseFakeData=false assembleDebug
set -uo pipefail

export JAVA_HOME="/c/Program Files/RedHat/java-21-openjdk-21.0.5.0.11-1"
export ANDROID_HOME=/l/tools/android-sdk
export ANDROID_SDK_ROOT=/l/tools/android-sdk
export GRADLE_USER_HOME=/l/tools/gradle-home
export PATH="$JAVA_HOME/bin:$PATH"

# Release signing material lives outside the repo; source it when present so
# `assembleRelease` produces an installable, update-compatible APK.
if [ -f /l/keys/magsin-keys.env ]; then
  # shellcheck disable=SC1091
  . /l/keys/magsin-keys.env
fi

cd "$(dirname "$0")/../android" || exit 1

if [ "$#" -eq 0 ]; then
  set -- assembleDebug
fi

echo "JAVA_HOME=$JAVA_HOME"
echo "ANDROID_HOME=$ANDROID_HOME"
echo "GRADLE_USER_HOME=$GRADLE_USER_HOME"
echo "tasks: $*"
echo

/l/tools/gradle-8.9/bin/gradle "$@"

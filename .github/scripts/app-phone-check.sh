#!/usr/bin/env bash
# opens: the finished, shrunk app starts and stays open. box: the device checks run in the debug build.
# Pictures come back as text in the log.
set -uo pipefail
out=app/build/outputs/apk
if [ "$1" = opens ]; then bash .github/scripts/smoke-launch.sh "$(ls $out/release/*.apk | head -1)"; exit; fi
adb install -r "$(ls $out/debug/*.apk | head -1)" && adb install -r "$(ls $out/androidTest/debug/*.apk | head -1)" || exit 1
adb logcat -G 16M; adb logcat -c
for s in window_animation transition_animation animator_duration; do adb shell settings put global ${s}_scale 1; done # movements are part of what is tried
adb shell am instrument -w -e package com.folenzo.app.communities com.folenzo.app.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
adb logcat -d -s DEVICESHOT:I -v raw
grep -q "^OK (" result.txt

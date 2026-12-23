#!/usr/bin/env bash
# The finished app opens and stays open; then the device checks run in the debug build. Pictures come back as text.
set -uo pipefail
out=app/build/outputs/apk
bash .github/scripts/smoke-launch.sh "$(ls $out/release/*.apk | head -1)" || exit 1
adb uninstall app.smartconvo >/dev/null
adb install -r "$(ls $out/debug/*.apk | head -1)" && adb install -r "$(ls $out/androidTest/debug/*.apk | head -1)" || exit 1
adb logcat -G 16M; adb logcat -c
adb shell am instrument -w -e package app.smartconvo.communities app.smartconvo.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
adb logcat -d -s DEVICESHOT:I -v raw
grep -q "^OK (" result.txt

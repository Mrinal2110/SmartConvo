#!/usr/bin/env bash
# Installs the test app on the connected phone or emulator, runs its checks and brings back the pictures.
mkdir -p shots
adb install -r phonetest/app/build/outputs/apk/debug/app-debug.apk
adb install -r phonetest/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w app.dory.phonetest.test/androidx.test.runner.AndroidJUnitRunner | tee shots/result.txt
adb logcat -d -s PHONETEST:I | tee shots/log.txt
adb logcat -d -b crash > shots/crash.txt
adb exec-out run-as app.dory.phonetest tar c -C files shots | tar x --strip-components=1 -C shots
grep -q "^OK (" shots/result.txt

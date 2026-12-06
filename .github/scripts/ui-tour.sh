#!/usr/bin/env bash
# Installs the app and its instrumentation test, runs the screenshot tour on the
# running emulator, and pulls the screenshots into ./screenshots.
set -euo pipefail
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
out=$(adb shell am instrument -w -e class app.smartconvo.ScreenshotTourTest app.smartconvo.test/androidx.test.runner.AndroidJUnitRunner || true)
echo "$out"
mkdir -p screenshots
for f in $(adb shell run-as app.smartconvo ls files/shots 2>/dev/null | tr -d '\r'); do
  adb exec-out run-as app.smartconvo cat "files/shots/$f" > "screenshots/$f"
done
ls -la screenshots
# Also print each screenshot as base64 so they can be read from the job log.
for f in screenshots/*.png; do
  [ -e "$f" ] || continue
  echo "=====BEGIN $(basename "$f")====="
  base64 -w 0 "$f"; echo
  echo "=====END $(basename "$f")====="
done
echo "$out" | grep -q "^OK (" || { echo "Screenshot tour failed"; exit 1; }

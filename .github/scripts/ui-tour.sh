#!/usr/bin/env bash
# Installs the app and its instrumentation test, runs one screenshot test class (default: the UI tour)
# on the running emulator, and pulls what it saved in files/shots into ./screenshots.
set -euo pipefail
class=${1:-com.folenzo.app.ReadingTourTest}
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
out=$(adb shell am instrument -w -e class "$class" com.folenzo.app.test/androidx.test.runner.AndroidJUnitRunner || true)
echo "$out"
mkdir -p screenshots
for f in $(adb shell run-as com.folenzo.app ls files/shots 2>/dev/null | tr -d '\r'); do
  adb exec-out run-as com.folenzo.app cat "files/shots/$f" > "screenshots/$f"
done
ls -la screenshots
[ -e screenshots/results.tsv ] && cat screenshots/results.tsv
# Also print each screenshot as base64 so they can be read from the job log.
for f in screenshots/*.png screenshots/*.jpg; do
  [ -e "$f" ] || continue
  echo "=====BEGIN $(basename "$f")====="
  base64 -w 0 "$f"; echo
  echo "=====END $(basename "$f")====="
done
echo "$out" | grep -q "^OK (" || { echo "Screenshot test failed"; exit 1; }

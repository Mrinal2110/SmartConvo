#!/usr/bin/env bash
# Installs the test app on the connected phone or emulator, runs its checks and brings back the pictures.
mkdir -p shots
adb install -r phonetest/app/build/outputs/apk/debug/app-debug.apk
adb install -r phonetest/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Watches, from outside the phone, every address the phone looks up. A hostile page may not cause a single one.
sudo tcpdump -i any -l -n "port 53 or port 853" > shots/lookups.txt 2>/dev/null &
sleep 1
adb shell am instrument -w app.dory.phonetest.test/androidx.test.runner.AndroidJUnitRunner | tee shots/result.txt
adb logcat -d -s PHONETEST:I | tee shots/log.txt
adb logcat -d -b crash | tee shots/crash.txt
adb exec-out run-as app.dory.phonetest tar c -C files shots | tar x --strip-components=1 -C shots
# The pictures and the app, as text in the log, for when the files themselves can't be fetched.
for f in shots/*.png; do convert "$f" -resize 360x "${f%.png}.jpg"; done
tar cz -C shots $(cd shots && ls *.jpg) | base64 -w 0 | sed 's/^/=====SHOTS /'; echo
[ -n "$PRINT_APP" ] && base64 -w 0 phonetest/app/build/outputs/apk/debug/app-debug.apk | sed 's/^/=====APP /'; echo
sudo pkill tcpdump
echo "Look-ups seen: $(grep -o 'dory-[a-z0-9-]*.example.com' shots/lookups.txt | sort | uniq -c | tr '\n' ';')"
fail=0
grep -q "^OK (" shots/result.txt || fail=1
if grep -q "Attacks:" shots/log.txt; then
  grep -q "dory-control" shots/lookups.txt || { echo "The watcher saw nothing at all, so it proves nothing."; fail=1; }
  ! grep -q "dory-leak" shots/lookups.txt || { echo "A hostile page caused a look-up."; fail=1; }
fi
exit $fail

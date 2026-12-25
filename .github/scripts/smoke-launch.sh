#!/usr/bin/env bash
# Installs one APK on the running emulator, opens folenzo, waits 30 s and fails if the app crashed or quit.
# Catches what a shrunk (R8) release build can break at start-up: missing classes, stripped resources.
set -uo pipefail
apk=${1:?apk path}
pkg=com.folenzo.app
adb install -r "$apk" || exit 1
adb logcat -c
adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 30
adb exec-out screencap -p > smoke.png || true
pid=$(adb shell pidof "$pkg" | tr -d '\r')
crash=$(adb logcat -d -b crash 2>/dev/null; adb logcat -d AndroidRuntime:E '*:S' 2>/dev/null)
echo "$crash" | tail -60
echo "=====BEGIN smoke.png====="; base64 -w 0 smoke.png; echo; echo "=====END smoke.png====="
# Only folenzo's own crashes count: the emulator's Google apps (Gmail, Play services) sometimes crash on their own.
if echo "$crash" | grep -A2 "FATAL EXCEPTION" | grep -q "Process: $pkg"; then echo "::error::folenzo crashed on the emulator"; exit 1; fi
if echo "$crash" | grep -q "FATAL EXCEPTION"; then echo "::warning::another app on the emulator crashed (not folenzo)"; fi
if [ -z "$pid" ]; then echo "::error::folenzo is not running 30 s after opening"; exit 1; fi
echo "folenzo opened and is still running (pid $pid)."

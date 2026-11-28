#!/usr/bin/env bash
set -euo pipefail
trap 'adb logcat -b crash -d -t 300 || true' ERR
pkg=de.alilinex.dotsrelay
apk="$(find dots-relay-watch/build/outputs/apk/debug -maxdepth 1 -name '*.apk' -print -quit)"
test -n "$apk"
adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$pkg/$pkg.MainActivity"
sleep 5
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
adb shell uiautomator dump /sdcard/dots-relay.xml >/dev/null
adb shell cat /sdcard/dots-relay.xml | grep -F "Mit VPS koppeln"
if adb logcat -b crash -d | grep -F "$pkg"; then exit 1; fi
echo "Native pairing UI startup passed (phone emulator, not physical watch/audio)."

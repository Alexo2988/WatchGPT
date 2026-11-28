#!/usr/bin/env bash
set -euo pipefail
trap 'adb logcat -b crash -d -t 500 || true; adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" || true' ERR
pkg=dev.watch8lab.browser
apk="$(find watch8-lab/build/outputs/apk/debug -maxdepth 1 -name '*.apk' -print -quit)"
test -n "$apk"
adb install -r "$apk"
adb logcat -c
adb shell am start -W -a dev.watch8lab.browser.call.SHOW -n "$pkg/dev.watch8lab.browser.BrowserActivity"
sleep 8
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
if adb logcat -b crash -d | grep -F "$pkg"; then exit 1; fi
echo "Native startup passed: $pkg (Android 15 phone emulator, not a physical watch)"

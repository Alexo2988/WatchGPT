#!/usr/bin/env bash
set -euo pipefail
pkg=dev.watch8lab.browser.phone
apk="$(find watch8-lab/build/outputs/apk/debug -maxdepth 1 -name '*.apk' -print -quit)"
test -n "$apk"
adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$pkg/dev.watch8lab.browser.BrowserActivity"
sleep 12
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
if adb logcat -b crash -d | grep -F "$pkg"; then
  echo 'App crash detected during startup' >&2
  exit 1
fi
echo 'Startup smoke test: app remains foreground on clean emulator launch.'

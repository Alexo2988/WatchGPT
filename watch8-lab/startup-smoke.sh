#!/usr/bin/env bash
set -euo pipefail
pkg=dev.watch8lab.browser.phone
apk="$(find watch8-lab/build/outputs/apk/debug -maxdepth 1 -name '*.apk' -print -quit)"
diagnostics() {
  echo "===== process ====="
  adb shell pidof "$pkg" || true
  echo "===== resumed activity ====="
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true
  echo "===== crash buffer ====="
  adb logcat -b crash -d -t 500 || true
  echo "===== application startup logs ====="
  adb logcat -d -t 2000 AndroidRuntime:E Gecko:E GeckoView:E GeckoConsole:E DotLab:V ActivityManager:I ActivityTaskManager:I '*:S' || true
}
trap diagnostics ERR
test -n "$apk"
adb install -r "$apk"
adb logcat -c
# Isolate the native UI: the SHOW entry must never auto-start a call or Gecko.
adb shell am start -W -a dev.watch8lab.browser.phone.call.SHOW -n "$pkg/dev.watch8lab.browser.BrowserActivity"
sleep 5
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
echo "Native UI launch passed."
adb shell am force-stop "$pkg"
adb logcat -c
adb shell am start -W -n "$pkg/dev.watch8lab.browser.BrowserActivity"
sleep 15
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
if adb logcat -b crash -d | grep -F "$pkg"; then
  diagnostics
  exit 1
fi
echo 'Startup smoke test: native UI and normal launch remain foreground on clean emulator.'

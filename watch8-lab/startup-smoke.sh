#!/usr/bin/env bash
set -euo pipefail
trap 'adb logcat -b crash -d -t 500 || true; adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" || true' ERR
adb shell input keyevent KEYCODE_WAKEUP
adb shell input keyevent 82
for module in watch8-lab watch8-samsung; do
  apk="$(find "$module/build/outputs/apk/debug" -maxdepth 1 -name '*.apk' -print -quit)"
  test -n "$apk"
  adb install -r "$apk"
  if [ "$module" = watch8-lab ]; then
    pkg=dev.watch8lab.browser
    cls=dev.watch8lab.browser.BrowserActivity
    action=dev.watch8lab.browser.call.SHOW
  else
    pkg=dev.watch8lab.samsung
    cls=dev.watch8lab.samsung.SamsungDotActivity
    action=android.intent.action.MAIN
  fi
  adb logcat -c
  adb shell am start -W -a "$action" -n "$pkg/$cls"
  sleep 8
  adb shell pidof "$pkg"
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
  if adb logcat -b crash -d | grep -F "$pkg"; then exit 1; fi
  echo "Native startup passed: $pkg"
  adb shell am force-stop "$pkg"
done

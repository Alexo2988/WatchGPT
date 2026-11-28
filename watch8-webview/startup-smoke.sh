#!/usr/bin/env bash
set -euo pipefail
pkg=dev.watch8lab.webview
apk="$(find watch8-webview/build/outputs/apk/debug -maxdepth 1 -name '*.apk' -print -quit)"
trap 'adb logcat -b crash -d -t 500 || true; adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" || true' ERR
test -n "$apk"
adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$pkg/dev.watch8lab.webview.BrowserActivity"
sleep 8
adb shell pidof "$pkg"
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
if adb logcat -b crash -d | grep -F "$pkg"; then exit 1; fi
adb shell dumpsys webviewupdate | head -30 || true
echo "Native UI manual-only startup passed on Android 15 emulator."

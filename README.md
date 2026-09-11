# WatchGPT

A standalone Wear OS client for ChatGPT voice, with a large animated orb, a clock, an ambient display, and an optional assistant shortcut. Sign in to your own ChatGPT account on the watch. No phone companion or OpenAI API key is required.

This is an independent, unofficial preview. It is not affiliated with or endorsed by OpenAI. Voice access depends on your account and ChatGPT's current website behavior.

<img src="docs/watchgpt.png" alt="WatchGPT orb, clock, and tap-to-talk control" width="300">

## Download

**[Download the latest APK](https://github.com/m0nkeypantz/WatchGPT/releases/latest)** — expand **Assets** on the release page.

| File ending | Use |
| --- | --- |
| `armeabi-v7a.apk` | Watches running 32-bit ARM Android, including the tested architecture configuration for Galaxy Watch FE SM-L315U |
| `arm64-v8a.apk` | Watches running 64-bit ARM Android |
| `x86_64.apk` | Wear OS emulators |

Use the watch's Android ABI, which may differ from the hardware CPU capability. With ADB connected, run `adb shell getprop ro.product.cpu.abilist` to check. Wear OS 3 / Android 11 (API 30) or newer is required. APKs are large because they include the GeckoView browser engine.

## Install and use

1. Enable developer options and wireless debugging on the watch, then pair/connect ADB using the watch's displayed addresses and ports.
2. Download the APK matching the watch ABI and sideload it: `adb install -r WatchGPT-0.0.13-armeabi-v7a.apk` (substitute your downloaded filename).
3. Open **WatchGPT**, sign in through the ChatGPT website, and allow microphone access when requested.
4. Tap the orb to start or stop voice. Hold the orb to open settings, manage the account, or check for updates.
5. Optionally choose **Set as assistant** and configure the watch's assistant button. Enable Always On Display in system settings if desired.

The clock and orb switch to a dim, mostly black ambient display. The watch OS controls when it returns to the watch face; OEM assistant-button behavior varies.

## Updates and privacy

The public build checks a [public GitHub manifest](release-manifest.json) and downloads updates from this repository's GitHub releases. It has no dependency on a private update server and contains no update-feed credential. Before installation it checks the APK hash, byte size, app ID, version, ABI, and signing certificate. Android may require install permission or confirmation.

ChatGPT sign-in and voice connect directly through the embedded browser. Account cookies stay in the app's private browser profile; Android backup is disabled. The native voice observer receives connection/status information and optional audio-level measurements, not account tokens or conversation text. Authentication pages do not receive microphone permission. This is not an offline application.

The published APK uses the existing developer certificate for upgrade compatibility. The signing key is not included. Locally built APKs use your own Android debug certificate and cannot replace an official download unless signed with the same key; keep a separate test device/profile or package ID for development.

## Build

Requirements: JDK 17 or newer (Android Studio's bundled JDK works), Android SDK with API 37 installed, and internet access for Gradle dependencies. Point `ANDROID_HOME` at the SDK or create an ignored `local.properties` containing `sdk.dir=...`.

```sh
./gradlew :wear:assembleRelease -PellaAbi=armeabi-v7a
# Windows: .\gradlew.bat :wear:assembleRelease -PellaAbi=armeabi-v7a
```

Output: `wear/build/outputs/apk/release/wear-release.apk`. Use `arm64-v8a` or `x86_64` for other architectures. Internal `ella` package/property names are retained for compatibility. The only application module is `wear`.

```sh
./gradlew :wear:testDebugUnitTest :wear:lintRelease
node scripts/test-watch-session.cjs
node scripts/test-watch-extension.cjs
node scripts/test-watch-rtc-observer.cjs
```

Instrumentation tests are under `wear/src/androidTest`. Debug-only localhost media fixtures are excluded from release APKs. See [validation notes](docs/VALIDATION.md) for coverage and limits.

## Third-party materials

See [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) for GeckoView, AndroidX, and the original OpenAI orb artwork. Third-party software and artwork retain their respective rights; this repository does not grant a license to OpenAI's artwork or branding.

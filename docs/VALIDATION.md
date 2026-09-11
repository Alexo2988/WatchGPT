# Public release validation

Version **0.0.13**, version code **13**.

- Built separate release APKs for `armeabi-v7a`, `arm64-v8a`, and `x86_64`.
- Verified each APK's package ID, WatchGPT label, version, sole native ABI, non-debuggable manifest, and matching signing certificate.
- Passed 25 Java unit tests covering flow, voice presentation, connection state, navigation/capture policy, and GitHub update URL validation.
- Passed all three JavaScript fixture suites covering account state, extension privacy boundaries, and RTC status/heartbeat behavior.
- Installed the exact x86_64 release over the existing watch app and passed nine instrumentation tests: browser startup, orb interaction, voice states, authentication UI, update parser/registration, and assistant/ambient behavior.
- Read the installed APK back over ADB and confirmed its SHA-256 and size exactly match the release asset. On-watch **Check for updates** successfully fetched the public GitHub feed and displayed **You're up to date** for 0.0.13.
- Android release lint: **0 errors, 20 warnings** (including dependency freshness, UI localization/style, and existing implementation advisories).
- Scanned publishable source and all 867 decompressed APK ZIP entries for the removed private feed credential and server references; none were found. Also checked source and APK code/assets for common credential/private-key patterns. This is a scoped audit, not a guarantee against every possible secret format.
- Release APKs exclude debug-only localhost media fixtures. No browser profile, account session, signing keystore, local SDK configuration, or private diagnostic artifacts are published.

The public update feed is hosted in this GitHub repository and APK downloads are GitHub release assets. SHA-256 checksums accompany the release.

## Limits

The x86_64 release was exercised on a Wear OS emulator. Physical ARM-watch installation, OEM assistant-button mapping, extended battery behavior, and independent remote spoken-response verification remain unverified for this public release. The original orb image is reused; its motion is independently recreated. ChatGPT website changes may affect login and voice controls.

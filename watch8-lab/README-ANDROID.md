# Dots Lab Android 0.6.2

One iteration: white minimal interface, multicolor procedural orb, system/IME safe-area insets, 62dp separated call and hang-up controls, home-screen widget and foreground call service. Same app ID and private preferences as 0.5.0. Android 11+. No ordinary ChatGPT voice mode.

## Call lifecycle

A process-scoped controller owns GeckoSession and the existing, working Dot web bridge. Activity attaches a GeckoView while visible and releases it on stop without closing an active call. The service retains the controller, uses microphone/mediaPlayback foreground types, disables Gecko media suspension on inactive sessions and keeps an ongoing call notification with hang-up and reopen actions. No background initiation, no automatic redial after hang-up/process death. Widget starts a foreground Activity and requests one call. A visible Activity, microphone permission and enabled call notifications are required to start. No microphone permission is granted to login pages or other Dot routes. Explicit hang-up, remote end, load failure and service destruction close capture and remove the notification. A partial wake lock is held only while the call service runs. Opening notification must not start a new call. Web login/diagnostic access remains in the menu.

## Device acceptance test

1. Install ARM64 APK on phone. Allow microphone and notifications; sign into ChatGPT and select a Dot.
2. Check menu and both buttons clear status/navigation bars (gesture and three-button navigation), including keyboard during login.
3. Start call; call button disabled, hang-up enabled; listen and speak. Verify the ongoing notification shows the call.
4. Press Home, use another app, lock the screen; confirm both directions of audio and no reconnection. Return via notification and confirm original session still present.
5. Hang up via notification while backgrounded: audio stops, notification disappears; reopen UI, idle state. Repeat via in-app red button. Tap widget while call already active: no second call.
6. Deny/revoke permissions or disable notification channel: no hidden call should start. Check expired login, remote hang-up, cancellation during connection, and activity recreation.
7. OEM process killers, GeckoView/site lifecycle and physical-device audio behavior are not guaranteed by compilation; these tests are mandatory. The UI animation reflects call state, not measured speech amplitude.

No personal Dot URL, cookies, tokens, or chat messages in source or diagnostics. Not an official OpenAI app. Debug APK signing may differ between CI builds; an uninstall/reinstall may lose local session and settings. Compressed APK packaging is retained to reduce download size.

## Startup hotfix 0.6.1

The exact physical-device startup crash has not been diagnosed from logcat. Native UI is rendered before Gecko initialization; GeckoView is created lazily, and recoverable initialization failures return to the orb. The first automatic call is delayed until the UI is displayed. The app checks recent OS-recorded main-process crashes and skips automatic calls on the next launch, with a redacted local Startdiagnose dialog in the menu. Orb drawing avoids forced software layers and clipping. The primary compatibility APK restores the uncompressed native/dex packaging used in 0.5.0; a smaller compact build is available for comparison. CI adds a clean Android 15 x86_64 emulator launch smoke test, distinct from unit tests. ARM64 hardware and real Dot calls remain to be tested.

## 0.6.2 verified crash cause
The Android 15 emulator reproduced a main-thread NullPointerException at PhoneWindow.getInsetsController from BrowserActivity.onCreate, before the decor view existed. System-bar appearance is now applied to the attached root view after setContentView. The independent clean-launch regression test remains mandatory; successful compilation alone is not evidence that startup succeeds. Real-device call/background behavior still requires testing.

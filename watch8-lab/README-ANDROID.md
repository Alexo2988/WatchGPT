# Dots Lab Android 0.5.0

Android-only Dot voice client. Package dev.watch8lab.browser.phone, Android 11+. Same GeckoView dependency and Dot call selectors as the previous smartphone test. The normal ChatGPT voice controller and all mode-switch controls have been removed from the Android branch.

## Use
- First launch without saved Dot: the official ChatGPT login opens. Sign in, then choose your personal Dot on the website, or use the three-dot menu to enter its link. A uniquely recognized call control on the selected Dot page completes setup and returns to the native orb. Login detection is based on normal navigation and labelled controls, not on private session APIs; use "Zur Kugel" if login completion is not recognized.
- Subsequent fresh launch: the saved Dot opens under the native orb, with automatic call enabled by default. Android microphone permission is required and the app must be in the foreground. Disable auto-call in the menu if desired.
- Use the separate green Anrufen and red Auflegen controls. The animation is not clickable. A completed call never auto-redials. Leaving the app closes an active session and releases microphone access.
- If the account needs to sign in again, the browser becomes visible. After the official login and detection of the saved Dot's call control, the app returns to the orb. Login, Dot URL, auto-call, browser diagnostics, and manual testing are accessible in the three-dot menu.
- No personal link is embedded in the code. No API keys, no native private API, no ordinary ChatGPT voice mode, no background calling. The Dot webpage still supplies the official web call implementation.

A successful compilation does not verify login flow or real audio transport. Debug signing keys may vary between CI builds; a signature conflict may require uninstalling the previous test app and signing in again. Official ChatGPT and Wear OS builds are separate and unchanged.

## Home-screen widget (0.5.0)
Add the static Dot anrufen bubble through the app menu → Widget zum Startbildschirm, or long press the Android home screen → Widgets → Dots Lab. One tap opens the foreground app and explicitly requests a call even if auto-call is disabled. A tap during an existing request or call does not hang up or redial. The in-app orb is animation only; Anrufen is disabled whenever a call is starting, active, ending, or requesting microphone permission; Auflegen cancels a call or its pending start, and is disabled while idle. No background microphone permission or hidden background call is introduced. Widget placement, login and audio are still device-test requirements.

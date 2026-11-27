# Dots Lab Android 0.3.1
This is the separate smartphone test variant of Watch8 Lab 0.3.0.
Package: dev.watch8lab.browser.phone. Requires Android 11 (API 30) or newer. No watch hardware requirement. The Wear OS branch is unchanged.
The native orb and existing opt-in Dot call bridge use the same GeckoView version as the watch. Phone mode adds readable diagnostic status, larger controls and a visible login shortcut. Desktop wide is the default for Dots; alternatives remain available in the menu.
Install the APK matching your phone's Android ABI (arm64-v8a for most modern Samsung smartphones). Open the app, sign in through the original website, return to the orb, paste the personal Dot URL, save it and tap again to attempt a call. If the labelled call control is not recognized or web activation is denied, use Web and manually start a call after enabling the microphone. No personal Dot URL is embedded in the code.
This is a debug prototype, not an official OpenAI app. Native browser-free Dot calls, actual audio transport, and authenticated page compatibility remain unverified. The private local browser profile is separate from the official ChatGPT app and Samsung Internet.

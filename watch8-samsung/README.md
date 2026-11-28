# Watch8 Dots – Gecko 0.7.0 und Samsung Internet 0.1.0

Zwei separat installierbare, eigenständige Watch-Apps, ohne Smartphone-Backend. Smartphone-Branch bleibt unverändert.

## A: Dots Gecko
Paket dev.watch8lab.browser, Port der am Smartphone getesteten 0.6.2. Rundes Display, helle animierte Kugel, zentrales Menü, Anruf/Ende getrennt. Login im eigenen Gecko-Profil, persönlicher Dot-Link lokal, automatischer Dot-Anruf nach Berechtigungen. Foreground Service und Wear OngoingActivity mit Rückkehr und Auflegen. Kompakte APKs getrennt für ARM32/ARM64. Keine normale ChatGPT-Sprachfunktion. Native UI-Starttest im Emulator geplant; echte Dot-/Mikrofon-/Lautsprecher-/Ambient-Tests nur auf der Uhr. Kacheln und Zifferblatt-Komplikationen sind in dieser ersten Testiteration nicht enthalten; der Launcher und die laufende Aktivitätsanzeige dienen als Einstieg.

## B: Dots Samsung
Paket dev.watch8lab.samsung. Native, kleine, ABI-unabhängige Starter-App ohne Gecko, WebView, INTERNET- oder Mikrofonberechtigung. Expliziter HTTPS ACTION_VIEW-Intent ausschließlich an com.sec.android.app.sbrowser. Erster Start: Dot öffnen oder ⋮ → persönlichen Dot-Link speichern. Bei gespeichertem Link automatischer Browserstart (abschaltbar). Ohne Link öffnet die App die Dot-Übersicht. Samsung Internet muss auf der Uhr installiert sein, nicht nur auf dem Smartphone. Login, Anrufen, Auflegen, Medien und Hintergrundverhalten liegen vollständig im Browser; keine Steuerung fremder UI, kein erfundener Anrufstatus. Browser-Handoff und Dot-Audio werden auf der physischen Uhr getestet. Kein Custom-Tab-Versprechen. Samsung-APK ersetzt nicht den Speicherverbrauch des bereits installierten Samsung-Browsers.

## Tests
1. GeminiMan-Shell: getprop ro.product.cpu.abilist. Installiere genau die passende Gecko-ABI und die universelle Samsung-APK. Alte Watch8-Lab-Debug-App ggf. deinstallieren, wenn die Signatur nicht passt; dann gehen lokale Login-Daten verloren.
2. Gecko: Mikrofon + Benachrichtigungen erlauben. Anmelden, Dot auswählen, Anruf testen. Home/Zifferblatt, Display aus, Rückkehr aus OngoingActivity und Auflegen. Prüfen, ob Audio in beide Richtungen erhalten bleibt. Test auch ohne verbundene Telefon-App über WLAN/LTE.
3. Samsung: Browser installieren und persönlich anmelden. Dot öffnen, originalen Anrufbutton drücken. Teste Mikrofon, Lautsprecher und ob das Gespräch beim Wechsel zum Zifferblatt anhält. Falls Browser den HTTPS-Intent nicht akzeptiert, App meldet das; kein stiller Start eines anderen Browsers.
4. Debug-Modus: Startdiagnose und Browser / Diagnose in Gecko-Menü. Keine privaten Dot-URLs oder Tokens im Repository. Beide Varianten sind unabhängige Testclients, keine offiziellen OpenAI-Apps.

## Bauen
bash ./gradlew -p watch8-lab testDebugUnitTest assembleDebug -PwatchAbi=armeabi-v7a -PcompactApk=true
bash ./gradlew -p watch8-samsung testDebugUnitTest assembleDebug

## 0.1.1 private provisioning
An optional assets/personal-dot.txt contains a canonical personal Dot URL. It overrides preferences and enables automatic browser handoff on each fresh launch. Generic public builds contain no personal link. Personalized APKs are provisioned and signed locally, never committed to GitHub. Samsung Internet remains responsible for login and voice; after initial login redirects, reopen the launcher. New local signing key means an existing differently signed test app must be uninstalled before installation.

## 0.1.2 manual-only browser handoff
The launcher always starts on its own orb screen. No lifecycle callback, delayed runnable, saved link, or legacy autoOpen preference may launch Samsung Internet. Only explicit Dot öffnen/menu selection calls launchBrowser. The Activity is not finished on browser handoff, so returning to it does not automatically reopen Samsung Internet. The private provisioning asset remains supported. Browser operation and call controls remain Samsung Internet's responsibility.

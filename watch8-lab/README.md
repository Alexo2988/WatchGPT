# Watch8 Dots Lab 0.3.0

Experimenteller Browser-Testclient für Samsung Galaxy Watch 8. Eigenständiges Modul im WatchGPT-Fork: kein ursprünglicher App-Quellcode, kein übernommenes Orb-Bild und kein Original-Updater im APK. Die unveränderte Upstream-App bleibt separat installierbar.

## Ziel

Originale ChatGPT-Webseite im sichtbaren GeckoView-Browser testen, ohne API-Key, ohne Phone-Backend und ohne den 20-Sekunden-Reset der alten Voice-Automatisierung. Der Dots-Button öffnet https://chatgpt.com/dots mit GeckoViews echtem Desktop-Modus. Kein Chrome-Spoofing, keine Umgehung serverseitiger Kontofreischaltungen. Dots im mobilen Browser wird offiziell nicht unterstützt; Desktop-Kompatibilität auf Wear OS ist unbewiesen. Informationen: https://help.openai.com/en/articles/20001530-getting-started-with-your-dot.

## Lokal bauen

JDK 17 oder neuer, Android SDK 37 und Netzwerk für Gradle-Abhängigkeiten. Vom Repository-Root aus:

    ./gradlew -p watch8-lab testDebugUnitTest assembleDebug -PwatchAbi=armeabi-v7a

Für ARM64 stattdessen -PwatchAbi=arm64-v8a. APK: watch8-lab/build/outputs/apk/debug/watch8-lab-debug.apk (tatsächlichen APK-Dateinamen im Verzeichnis prüfen).

## Watch 8 testen

1. In GeminiMan Shell ausführen: getprop ro.product.cpu.abilist
2. Passende APK installieren. App-Name: Watch8 Lab. Paket: dev.watch8lab.browser.
3. Chat öffnen und direkt auf der OpenAI-Webseite anmelden. Die Lab-App hat ein eigenes Browserprofil.
4. Dots antippen. Desktopmodus wird aktiviert. Bei berechtigtem Konto prüfen, ob der Dot erscheint und einen Textauftrag annimmt.
5. Für Voice: Chat öffnen, Menü → Mikrofon erlauben, Voice auf der Webseite manuell starten.
6. Bei Fehler: Logcat nach Watch8Lab filtern. Statusmeldungen enthalten keine Tokens, Cookies, vollständigen URLs oder Chattexte. Die Browser-App führt keine interne ChatGPT-API aus.
7. App verlassen oder Mikrofon ausschalten beendet Capture (Session wird geschlossen). Keine dauerhafte Hintergrundaufnahme.

## Akzeptanzkriterien

- APK auf physischer Galaxy Watch 8 installieren und neben WatchGPT 0.0.13 starten.
- Login, Chat, Navigation und Tastatur auf rundem Display prüfen.
- Dots mit bereits berechtigtem Konto testen; nicht mit VPN oder Zugangsbeschränkungsumgehung.
- Voice in direktem WLAN testen; bei Verbindungsfehler Status aufnehmen, ohne personenbezogene Logs.
- Mikrofonfreigabe nur auf chatgpt.com nach expliziter Aktivierung; Auth-Seiten und unbekannte Hosts ablehnen.
- Kein appseitiger 20-Sekunden-Reset.

Status: experimenteller Quellcode, weder erfolgreicher APK-Build noch Hardware-Kompatibilität vorab bestätigt. Voice-Orb, WebRTC-Statistik, native Dots-Telefonie und CSS-Optimierung sind noch nicht implementiert.

## Version 0.2.0

- Unabhängig gezeichnete native Kugel, Startbildschirm, Wischwechsel zwischen ChatGPT und Dot, Menü per langem Drücken.
- ChatGPT: Antippen löst nach Mikrofonfreigabe genau eine eindeutig erkannte Voice-Schaltfläche auf der offiziellen Webseite aus. Bei fehlendem Control oder fehlendem User-Activation-Signal im sichtbaren Browser manuell starten.
- Die Kugel meldet "WebRTC verbunden" ausschließlich, wenn eine Voice-End-Schaltfläche und ein beobachteter verbundener WebRTC-Peer gleichzeitig vorliegen. Dies bestätigt nicht, dass Audio tatsächlich übertragen wird. Keine erfundenen Audiopegel, keine automatischen Neustarts bei Timeout.
- Dots: Antippen öffnet die offizielle Webseite. Kompakter Desktop-Modus als Standard, breiter Desktop- und Mobilmodus als Vergleich. Dots-Live-Telefonie nicht implementiert.
- Diagnose: Browserinhalte vorhanden/nicht vorhanden, aggregierte JavaScript-Fehlerzahl und Viewportbreite; keine Chattexte, Cookies, Tokens oder vollständigen URLs in Logs. Ein leerer Textbereich ist lediglich ein Indiz, kein sicherer Beweis für einen JavaScript-Fehler.
- Debug-APK: Bei abweichendem Signaturzertifikat gegenüber dem vorherigen CI-Build ist eine Neuinstallation erforderlich (lokales Browserprofil geht verloren).
- Hardwaretest, Dots-Zugang und Sprachübertragung weiterhin ausstehend.

## Version 0.3.0 – Direct Dot Call (experimentell)

- Persönlichen Dot-Link in der App eingeben oder den aktuell geöffneten Dot im Webmodus über das Menü speichern. Er bleibt in lokalen App-Einstellungen, ohne Backup, ohne Query/Fragment und ohne Übertragung an GitHub.
- Der Startbildschirm bevorzugt Dots. Bei gespeichertem Dot wird keine ChatGPT-Homepage beim App-Start geladen. Antippen lädt bei Bedarf ausschließlich die gespeicherte Dot-Route im normalen GeckoView-Webkontext unter der Kugel. Dazu gehören weiterhin die von der offiziellen Seite benötigten Ressourcen.
- Ein expliziter Tap startet nach eindeutiger Erkennung einer sichtbaren, aktivierten Anruftaste und Mikrofonberechtigung den normalen Web-Anruf. Nur genau eine passende Schaltfläche auf der gespeicherten Dot-Route wird betätigt. Unbekannte oder mehrdeutige Steuerelemente führen zur Diagnose; kein Blindklick.
- Die tatsächlichen HTML-Labels der persönlichen Seite sind noch nicht verifiziert. Deutsche und englische erwartete Anruf-Labels sind experimentelle Selektoren. Wenn nicht erkannt, Webmodus verwenden und die originale Anruftaste selbst betätigen; nach lokaler Mikrofonfreigabe kann die App einen erkannten offenen Anruf übernehmen.
- Verbindungsstatus: eindeutiger Auflegen-Control plus WebRTC-Peer oder fortschreitender Timer in der Nähe des Controls. Der Timer ist nur ein Hinweis auf den Anrufzustand, nicht auf funktionierenden Audiotransport.
- Antippen während eines Anrufs versucht aufzulegen und schließt lokal die Session, um das Mikrofon sicher freizugeben; keine automatische Wiederwahl. Hintergrundwechsel beendet aktive Aufnahme.
- Keine privaten API-Endpunkte, kein Token-Export, keine Netzwerkprotokoll-Rekonstruktion. Die Seite bleibt für den Web-Anruf technisch erforderlich. Browserfreie native Dot-Anrufe sind mangels bestätigter öffentlicher Anruf-API nicht umgesetzt.
- Noch kein Test auf physischer Watch 8. Der Anruf ist auf einem angemeldeten Smartphone-Browser beobachtet, nicht in GeckoView auf Wear OS bestätigt.

# ChatGPT Dots Relay 0.1.0 — VPS + Galaxy Watch
Private, experimentelle Einzelbenutzerlösung. Die Uhr enthält keinen Browser. Ein dauerhaft gestarteter Chromium-Browser auf deinem Linux-VPS öffnet den tatsächlichen persönlichen ChatGPT Dot. Keine OpenAI API, kein nachgebauter Assistent. Die Anrufsteuerung nutzt die sichtbaren offiziellen, eindeutig beschrifteten Anruf-/Auflege-Elemente. Live-Kompatibilität mit ChatGPT, Mikrofon und Uhr muss vor Nutzung auf deinem VPS getestet werden.

## Voraussetzungen
Linux-Desktop unter einem normalen Benutzer (nicht root), X11/Wayland-Desktop muss verfügbar bleiben, Python 3.10+, PulseAudio-Programm und Werkzeuge (pactl/pacat), Chromium-Abhängigkeiten, HTTPS-Reverse-Proxy. Der Relay startet einen eigenen PulseAudio-Prozess mit zwei virtuellen Sinks und virtueller Mikrofonquelle. Keine Änderung der System-Audiogeräte, keine Übertragung fremder Desktop-Töne über diese Pulse-Verbindung. Chromium läuft mit Sandbox und getrenntem Profil; bestehender Firefox bleibt unverändert. Kein Browser-Fernsteuerungsport wird veröffentlicht.

## 1. Installation im VPS-Desktop-Terminal
Repository klonen (oder Server-ZIP entpacken):
  git clone --single-branch --branch dots-relay-v1 https://github.com/Alexo2988/WatchGPT.git ~/dots-relay-project
  cd ~/dots-relay-project/dots-relay-server

Für Debian/Ubuntu zunächst prüfen, NICHT blind Systemaudio ersetzen:
  cat /etc/os-release
  command -v pulseaudio pactl pacat python3
  sudo apt-get -s install python3-venv pulseaudio pulseaudio-utils
Falls Simulation keine unerwünschten Paketentfernungen (insbesondere PipeWire) zeigt:
  sudo apt-get install python3-venv pulseaudio pulseaudio-utils
Sonst STOP: vorhandenen Audio-Stack prüfen; keine erzwungene Umstellung.
  bash install.sh
Bei fehlenden Chromium-Linux-Bibliotheken:
  .venv/bin/python -m playwright install-deps chromium
(ggf. sudo-Berechtigung erforderlich; die Browser-/Relay-Prozesse selbst nie als root starten.)
Beim init den echten Dot-Link im verdeckten Prompt eingeben. Er bleibt nur in ~/.local/share/chatgpt-dots-relay/config.json (0600).
  .venv/bin/python relay.py serve
In dem neuen sichtbaren Chromium-Fenster einmal regulär bei ChatGPT anmelden und danach exakt deinen persönlichen Dot öffnen. Browser offen lassen. Bestehende Firefox-Sitzung nicht kopieren oder schließen. Kein Login- oder CAPTCHA-Bypass. Wenn Chromium-Sandbox auf dem VPS nicht funktioniert, Ursache beheben, nicht einfach --no-sandbox nutzen.
  curl http://127.0.0.1:8765/healthz

## 2. Sicheren Zugang einrichten
Empfohlen: eigene Subdomain dots-relay.alilinex.de (Beispiel, DNS noch nicht geprüft oder angelegt). A/AAAA entsprechend deinem VPS, gültiges TLS-Zertifikat, vorhandenen Reverse-Proxy ergänzen. nginx-example.conf ist ein separates VHost-Beispiel; NICHT die existierende Website ersetzen. Bei Caddy/Traefik den äquivalenten HTTPS-Reverse-Proxy auf 127.0.0.1:8765 konfigurieren, WebSocket-Upgrades zulassen. Backend-Port 8765, PulseAudio-Socket und Browsersteuerung bleiben privat, kein öffentlicher Debug-Port. HTTP nur HTTPS-Weiterleitung, niemals den Relay unverschlüsselt veröffentlichen. Vor Reload nginx -t; Zertifikat z.B. mit bestehendem Certbot/ACME-Setup.
  curl https://dots-relay.alilinex.de/healthz
Erwartet: {"service":"chatgpt-dots-relay","protocol":1}
Nicht den öffentlichen Port 8765 öffnen. Alternativ privates VPN mit gültigem HTTPS-Zertifikat. Die App akzeptiert keine HTTP-URL oder ungültigen Zertifikate.

## 3. Watch koppeln
Zweites Terminal im gleichen Serverordner, gleicher Linux-Benutzer:
  .venv/bin/python relay.py pair
8-stelliger Code, 5 Minuten gültig, einmal verwendbar, höchstens 5 Fehlversuche.
In der neuen App ⋮ -> Kopplung: vollständige HTTPS-Adresse und Code eingeben. Nur die Uhr erhält das Relay-Token. Kein ChatGPT-Passwort und kein Dot-Link auf der Watch. Anschließend Anrufen drücken. Einmalig Android Mikrofon und Benachrichtigung zulassen. Nur während des explizit gestarteten Anrufs fließt Audio. Auflegen beendet die Audio-Pipes und schließt das Anrufdokument. Die Seite wird neu vorbereitet, der Browser bleibt warm. Kein automatischer Anruf/Neustart. Bei Netzverlust beendet der Relay die Sitzung nach Timeout. Ein Anruf gleichzeitig.
Token widerrufen: Relay stoppen, relay.py rotate-token, Relay starten, Uhr neu koppeln.

## 4. Prüfen
Zunächst Browser im VPS sichtbar beobachten. Bei Anruf sollte die richtige Dot-Seite den Anruf anzeigen, Uhr sollte den Ton hören, Dot sollte die Uhr hören. Danach Ende drücken, Browser soll wieder bereit sein, Uhr-Mikrofonindikator erlischt. Bei Abbruch der Watch-Verbindung ebenfalls Auflegen prüfen. Falls Dot nicht bereit: den exakten Dot im dedizierten Chromium öffnen und Anmeldung prüfen. Wenn Anruf sichtbar, aber kein Ton: Test der virtuellen Quellen und Chromium-Medienberechtigungen nötig. Die App meldet nur Anrufoberfläche, keine bestätigte bidirektionale Audioqualität. Bluetooth/WLAN/LTE auf der Watch beeinflussen die Latenz.
Der separate Audio-Server hat keine physischen Geräte. Dennoch muss Browserkompatibilität und tatsächliches Routing vor produktiver Nutzung validiert werden. Unkomprimiertes 16 kHz Mono PCM, 20-ms-Frames, verschlüsselter WSS-Transport, keine Aufzeichnung. Kein Opus/Jitterbuffer außer kleiner begrenzter Watch-Warteschlange; TCP kann bei Verlust ruckeln. Keine Garantie für Sekundenwerte.
Keine automatische Dauer-Aufzeichnung, kein Hintergrundstart ohne Nutzeraktion. VPS-Vertrauensgrenze: Browserprofil enthält deine Sitzung, Besitzer/root des VPS kann darauf zugreifen; nutze einen vertrauenswürdigen, abgesicherten Server.
Optional: Nach erfolgreichem Test als systemd-User-Dienst starten (grafische Sitzung und DISPLAY/XAUTHORITY müssen verfügbar sein). Erst manuell testen, nicht blind in Autostart übernehmen. Bei VPS-Neustart ggf. Desktop-Session und Relay neu starten.

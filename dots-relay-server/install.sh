#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ "$(id -u)" -eq 0 ]; then echo "Run as your normal Linux desktop user, not root."; exit 1; fi
for bin in python3 pulseaudio pactl pacat; do command -v "$bin" >/dev/null || { echo "Missing: $bin. Read README-DE.md before installing packages."; exit 1; }; done
python3 -m venv .venv
.venv/bin/python -m pip install -r requirements.txt
.venv/bin/python -m playwright install chromium
.venv/bin/python -m unittest -v test_relay
.venv/bin/python relay.py init
echo "Start with .venv/bin/python relay.py serve in your graphical VPS terminal."

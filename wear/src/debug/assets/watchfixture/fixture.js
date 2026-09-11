/* ISOLATED debug fixture bridge. Page code lives in fixture-page.js so CSP never requires eval. */
(() => {
  "use strict";
  if (top !== self || location.hostname !== "127.0.0.1") return;
  const nonce = Array.from(crypto.getRandomValues(new Uint32Array(4)), n => n.toString(36)).join("");
  const marker = "ella-watch-fixture-v3", rtcMarker = "ella-watch-fixture-rtc-v3";
  const port = browser.runtime.connectNative("ellaWatchFixture");
  const count = value => Number.isFinite(Number(value)) ? Math.max(0, Math.floor(Number(value))) : 0;
  const level = value => typeof value === "number" && Number.isFinite(value) && value >= 0 && value <= 1 ? value : null;
  const send = value => port.postMessage(value);
  send({ state: "READY", visible: document.visibilityState === "visible", capture: false, connected: false, sent: 0, received: 0 });
  window.addEventListener("message", event => { const value = event.data;
    if (event.source !== window || event.origin !== location.origin || !value || value.nonce !== nonce) return;
    if (value.marker === rtcMarker && value.kind === "rtc") send({ state: "METER", connected: value.connected === true, sent: count(value.sent), received: count(value.received), inputLevel: level(value.inputLevel), outputLevel: level(value.outputLevel) });
    if (value.marker === marker && value.kind === "state") send({ state: value.state, visible: value.visible === true, capture: value.capture === true, connected: value.connected === true, sent: count(value.sent), received: count(value.received) });
  });
  window.postMessage({ kind: "rtc-subscribe", marker: rtcMarker, nonce }, location.origin);
  window.postMessage({ kind: "fixture-subscribe", marker, nonce }, location.origin);
  port.onMessage.addListener(message => { if (!message || !["start", "startTone", "toneHigh", "silence", "closePeers"].includes(message.action)) return; window.postMessage({ kind: "fixture-command", marker, nonce, action: message.action }, location.origin); });
})();

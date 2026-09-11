/* ISOLATED-world nonce bridge for bounded MAIN-world RTC telemetry. */
(() => {
  "use strict";
  if (top !== self || location.origin !== "https://chatgpt.com") return;
  const nonce = Array.from(crypto.getRandomValues(new Uint32Array(4)), n => n.toString(36)).join("");
  const marker = "ella-watch-voice-v3";
  const blank = () => ({ connected: false, peerState: "UNAVAILABLE", sent: 0, received: 0, inputLevel: null, outputLevel: null, sampledAt: 0, transportHeartbeatAt: 0 });
  let latest = blank(), receivedAt = 0, powerSaving = false;
  const startedAt = Date.now();
  const count = value => Number.isFinite(Number(value)) ? Math.max(0, Math.floor(Number(value))) : 0;
  const level = value => value === null || value === undefined ? null : Number.isFinite(Number(value)) ? Math.max(0, Math.min(1, Number(value))) : null;
  const peerState = value => ["UNAVAILABLE", "NEW", "CONNECTING", "CONNECTED", "DISCONNECTED", "FAILED", "CLOSED"].includes(value) ? value : "UNAVAILABLE";
  window.addEventListener("message", event => { const value = event.data;
    if (event.source !== window || event.origin !== location.origin || !value || value.marker !== marker || value.nonce !== nonce || value.kind !== "rtc") return;
    latest = { connected: value.connected === true, peerState: peerState(value.peerState), sent: count(value.sent), received: count(value.received), inputLevel: level(value.inputLevel), outputLevel: level(value.outputLevel), sampledAt: count(value.sampledAt), transportHeartbeatAt: count(value.transportHeartbeatAt) }; receivedAt = Date.now();
  }, false);
  window.postMessage({ kind: "rtc-subscribe", marker, nonce }, location.origin);
  globalThis.__ellaWatchVoiceObserver = { get ready() { return receivedAt > 0; }, setPowerSaving(enabled) { powerSaving = enabled === true; window.postMessage({ kind: "rtc-power", marker, nonce, ambient: powerSaving }, location.origin); }, snapshot() { const now = Date.now(), heartbeatWindow = powerSaving ? 6000 : 1000, receiveWindow = powerSaving ? 6500 : 1250; if (!receivedAt) return { ...blank(), observerStatus: now - startedAt > 1500 ? "UNAVAILABLE" : "INITIALIZING" }; const fresh = latest.transportHeartbeatAt > 0 && now - latest.transportHeartbeatAt <= heartbeatWindow && now - receivedAt <= receiveWindow; if (!fresh) return { ...latest, connected: false, inputLevel: null, outputLevel: null, observerStatus: "STALE" }; return { ...latest, observerStatus: "READY" }; } };
})();

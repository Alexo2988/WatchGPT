/* MAIN-world RTC observer. It exposes only bounded transport and audio telemetry by nonce subscription. */
(() => {
  "use strict";
  const allowedOrigin = origin => /^https:\/\/chatgpt\.com$|^http:\/\/127\.0\.0\.1:\d+$/.test(origin || "");
  globalThis.__ellaInstallRtcObserver = function (legacyNonce, legacyMarker, expectedOrigin) {
    const origin = expectedOrigin || location.origin;
    if (window.top !== window || location.origin !== origin || !allowedOrigin(origin)) return;
    if (window.__ellaWatchRtcObserverV2) {
      const existing = window.__ellaWatchRtcObserverV2;
      if (legacyNonce && legacyMarker) existing.subscribe(legacyNonce, legacyMarker, origin);
      existing.resume(); return existing;
    }
    const observer = { peers: [], subscriptions: new Map(), connected: false, peerState: "UNAVAILABLE", sent: 0, received: 0,
      inputLevel: null, outputLevel: null, sampledAt: 0, transportHeartbeatAt: 0, timer: null, generation: 0, busy: false,
      disposed: false, powerSaving: false, caches: new WeakMap() };
    Object.defineProperty(window, "__ellaWatchRtcObserverV2", { value: observer, configurable: false });
    const visible = () => !observer.disposed && document.visibilityState === "visible" && location.origin === origin;
    const level = value => typeof value === "number" && Number.isFinite(value) ? Math.max(0, Math.min(1, value)) : null;
    const count = value => typeof value === "number" && Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0;
    const stateFor = () => { const states = observer.peers.map(peer => { const connection = String(peer && peer.connectionState || "").toLowerCase(); if (connection) return connection; const ice = String(peer && peer.iceConnectionState || "new").toLowerCase(); return ice === "completed" ? "connected" : ice; });
      if (!states.length) return "UNAVAILABLE"; if (states.includes("connected") || states.includes("completed")) return "CONNECTED";
      if (states.includes("failed")) return "FAILED"; if (states.includes("disconnected")) return "DISCONNECTED";
      if (states.every(state => state === "closed")) return "CLOSED";
      return states.includes("connecting") ? "CONNECTING" : "NEW"; };
    const publish = () => { if (!visible()) return; const value = { kind: "rtc", connected: observer.connected, peerState: observer.peerState, sent: observer.sent, received: observer.received, inputLevel: observer.inputLevel, outputLevel: observer.outputLevel, sampledAt: observer.sampledAt, transportHeartbeatAt: observer.transportHeartbeatAt };
      observer.subscriptions.forEach(({ nonce, marker, subscriptionOrigin }) => { if (subscriptionOrigin === location.origin) window.postMessage({ ...value, marker, nonce }, subscriptionOrigin); }); };
    const resetMedia = () => { observer.sent = 0; observer.received = 0; observer.inputLevel = null; observer.outputLevel = null; observer.sampledAt = 0; };
    const cadence = connected => observer.powerSaving ? (connected ? 1000 : 5000) : (connected ? 100 : 500);
    const schedule = delay => { if (observer.timer !== null) window.clearTimeout(observer.timer); observer.timer = visible() ? window.setTimeout(refresh, delay) : null; };
    const max = (current, candidate) => candidate === null ? current : current === null ? candidate : Math.max(current, candidate);
    const cacheFor = peer => { let cache = observer.caches.get(peer); if (!cache) { cache = new Map(); observer.caches.set(peer, cache); } return cache; };
    const energyLevel = (stat, cache, key) => { const energy = Number(stat.totalAudioEnergy), duration = Number(stat.totalSamplesDuration), previous = cache.get(key); cache.set(key, { energy, duration });
      if (!previous || !Number.isFinite(energy) || !Number.isFinite(duration) || energy < previous.energy || duration <= previous.duration) return null;
      return level(Math.sqrt(Math.max(0, (energy - previous.energy) / (duration - previous.duration)))); };
    const refresh = () => { observer.timer = null; if (!visible()) return;
      observer.peerState = stateFor(); observer.transportHeartbeatAt = Date.now(); const peers = observer.peers.filter(peer => { if (!peer) return false; const connection = String(peer.connectionState || "").toLowerCase(); if (["disconnected", "failed", "closed"].includes(connection)) return false; if (connection === "connected") return true; const ice = String(peer.iceConnectionState || "").toLowerCase(); return ice === "connected" || ice === "completed"; }); observer.connected = peers.length > 0;
      if (!observer.connected) { resetMedia(); publish(); schedule(cadence(false)); return; }
      if (observer.busy) { publish(); schedule(cadence(true)); return; }
      observer.peerState = "CONNECTED"; observer.transportHeartbeatAt = Date.now(); const generation = ++observer.generation, statsRequestedAt = Date.now(); observer.busy = true; schedule(cadence(true));
      Promise.all(peers.map(peer => peer.getStats().then(report => ({ peer, report })).catch(() => null))).then(reports => { if (!visible() || observer.disposed || generation !== observer.generation || !observer.connected) return;
        let sent = 0, received = 0, input = null, output = null, hadAudio = false;
        reports.forEach(item => { if (!item) return; const cache = cacheFor(item.peer), byId = new Map(); item.report.forEach(stat => byId.set(stat.id, stat)); item.report.forEach(stat => { if ((stat.kind || stat.mediaType) !== "audio") return; const key = String(stat.id || stat.ssrc || stat.type);
          if (stat.type === "inbound-rtp") { received += count(stat.packetsReceived); hadAudio = true; output = max(output, level(stat.audioLevel) ?? energyLevel(stat, cache, "in:" + key)); }
          if (stat.type === "outbound-rtp") { sent += count(stat.packetsSent); hadAudio = true; const source = byId.get(stat.mediaSourceId || stat.trackId); input = max(input, source ? (level(source.audioLevel) ?? energyLevel(source, cache, "source:" + String(source.id || stat.mediaSourceId))) : (level(stat.audioLevel) ?? energyLevel(stat, cache, "out:" + key))); }
        }); }); observer.sent = sent; observer.received = received; observer.inputLevel = input; observer.outputLevel = output; observer.sampledAt = hadAudio ? statsRequestedAt : 0; publish();
      }).finally(() => { if (generation === observer.generation) observer.busy = false; if (visible() && !observer.disposed && generation === observer.generation) schedule(cadence(observer.connected)); }); };
    const pause = () => { ++observer.generation; observer.busy = false; if (observer.timer !== null) window.clearTimeout(observer.timer); observer.timer = null; observer.connected = false; observer.transportHeartbeatAt = 0; resetMedia(); };
    observer.subscribe = (nonce, marker, subscriptionOrigin) => { if (typeof nonce !== "string" || nonce.length < 4 || nonce.length > 128 || typeof marker !== "string" || marker.length < 8 || marker.length > 128 || subscriptionOrigin !== location.origin) return false; observer.subscriptions.set(marker, { nonce, marker, subscriptionOrigin }); publish(); return true; };
    observer.setPowerSaving = enabled => { observer.powerSaving = enabled === true; observer.resume(); };
    observer.resume = () => { if (!visible() || observer.busy) return; ++observer.generation; schedule(0); };
    observer.dispose = () => { observer.disposed = true; pause(); observer.peers = []; observer.subscriptions.clear(); };
    const Original = window.RTCPeerConnection;
    if (typeof Original === "function") window.RTCPeerConnection = new Proxy(Original, { construct(target, args, newTarget) { const peer = Reflect.construct(target, args, newTarget); observer.peers.push(peer); ["connectionstatechange", "iceconnectionstatechange"].forEach(event => peer.addEventListener && peer.addEventListener(event, observer.resume)); return peer; } });
    window.addEventListener("message", event => { const value = event.data; if (event.source !== window || event.origin !== location.origin || !value) return; if (value.kind === "rtc-subscribe") { observer.subscribe(value.nonce, value.marker, event.origin); return; } if (value.kind === "rtc-power") { const subscription = observer.subscriptions.get(value.marker); if (subscription && subscription.nonce === value.nonce && subscription.subscriptionOrigin === event.origin && typeof value.ambient === "boolean") observer.setPowerSaving(value.ambient); } });
    document.addEventListener("visibilitychange", () => { if (document.visibilityState === "visible") observer.resume(); else pause(); }); window.addEventListener("pagehide", pause, { once: false }); window.addEventListener("pageshow", observer.resume, { once: false });
    if (legacyNonce && legacyMarker) observer.subscribe(legacyNonce, legacyMarker, origin); observer.resume(); return observer;
  };
})();

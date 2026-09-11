const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const source = fs.readFileSync("wear/src/main/assets/watchvoice/rtc-observer-core.js", "utf8");

function deferred() { let resolve; const promise = new Promise(done => { resolve = done; }); return { promise, resolve }; }
async function fixture({ stats = [], pending = false, createPeer = true, clock = { value: Date.now() } } = {}) {
  const messages = [], listeners = {}, timers = [];
  let resolveStats;
  class Peer {
    constructor() { this.connectionState = "connected"; this.stats = stats; }
    getStats() { return pending ? new Promise(resolve => { resolveStats = resolve; }) : Promise.resolve(new Map(this.stats.map((stat, index) => [String(index), stat]))); }
  }
  const window = { top: null, RTCPeerConnection: Peer, postMessage(message, origin) { messages.push({ message, origin }); },
    setTimeout(fn, ms) { timers.push({ fn, ms }); return timers.length; }, clearTimeout() {}, addEventListener(type, fn) { listeners[type] = fn; } };
  window.top = window;
  const documentListeners = {}; const document = { visibilityState: "visible", addEventListener(type, fn) { documentListeners[type] = fn; } };
  const context = { window, top: window, self: window, document, location: { origin: "https://chatgpt.com" }, globalThis: null,
    Proxy, Reflect, Promise, Number, Math, String, Object, Map, Date: { now() { return clock.value; } }, RegExp, WeakMap }; context.globalThis = context;
  vm.runInNewContext(source, context, { filename: "rtc-observer-core.js" });
  const observer = context.__ellaInstallRtcObserver("nonce-1234", "marker-1234", "https://chatgpt.com");
  const peer = createPeer ? new window.RTCPeerConnection() : null; timers.find(timer => timer.ms === 0).fn(); for (let index = 0; index < 6; index += 1) await Promise.resolve();
  return { window, observer, peer, messages, timers, listeners, document, documentListeners, resolveStats, installer: context.__ellaInstallRtcObserver, clock };
}

(async () => {
  { const app = await fixture({ stats: [
      { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 7, audioLevel: .7 },
      { id: "out", type: "outbound-rtp", kind: "audio", packetsSent: 5, audioLevel: .2 }
    ] }); const value = app.messages.at(-1).message;
    assert.equal(value.marker, "marker-1234"); assert.equal(value.nonce, "nonce-1234"); assert.equal(value.connected, true); assert.equal(value.peerState, "CONNECTED"); assert.equal(value.sent, 5); assert.equal(value.received, 7); assert.equal(value.inputLevel, .2); assert.equal(value.outputLevel, .7);
    assert.ok(value.sampledAt > 0); }
  { const app = await fixture(); const value = app.messages.at(-1).message;
    assert.equal(value.connected, true); assert.equal(value.peerState, "CONNECTED"); assert.equal(value.sampledAt, 0); assert.ok(value.transportHeartbeatAt > 0); }
  { const app = await fixture({ createPeer: false }); const value = app.messages.at(-1).message;
    assert.equal(value.connected, false); assert.equal(value.peerState, "UNAVAILABLE"); assert.ok(value.transportHeartbeatAt > 0); }
  { const app = await fixture(); app.listeners.message({ source: app.window, origin: "https://chatgpt.com", data: { kind: "rtc-power", marker: "marker-1234", nonce: "wrong", ambient: true } });
    assert.equal(app.observer.powerSaving, false); app.listeners.message({ source: app.window, origin: "https://chatgpt.com", data: { kind: "rtc-power", marker: "marker-1234", nonce: "nonce-1234", ambient: true } });
    app.timers.at(-1).fn(); for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.observer.powerSaving, true); assert.ok(app.timers.some(timer => timer.ms === 1000)); }
  { const app = await fixture({ createPeer: false }); app.listeners.message({ source: app.window, origin: "https://chatgpt.com", data: { kind: "rtc-power", marker: "marker-1234", nonce: "nonce-1234", ambient: true } }); app.timers.at(-1).fn();
    assert.ok(app.timers.some(timer => timer.ms === 5000)); }
  { const app = await fixture({ stats: [
      { id: "out", type: "outbound-rtp", kind: "audio", packetsSent: 1, mediaSourceId: "mic" },
      { id: "mic", type: "media-source", kind: "audio", audioLevel: .6 }
    ] }); assert.equal(app.messages.at(-1).message.inputLevel, .6); }
  { const app = await fixture({ stats: [
      { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 1, audioLevel: Infinity },
      { id: "out", type: "outbound-rtp", kind: "audio", packetsSent: 1, audioLevel: -5 }
    ] }); const value = app.messages.at(-1).message; assert.equal(value.inputLevel, 0); assert.equal(value.outputLevel, null); }
  { const stats = [{ id: "out", type: "outbound-rtp", kind: "audio", packetsSent: 1, totalAudioEnergy: 2, totalSamplesDuration: 2 }];
    const app = await fixture({ stats }); stats[0].totalAudioEnergy = 2.25; stats[0].totalSamplesDuration = 3; app.timers.find(timer => timer.ms === 100).fn();
    for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.messages.at(-1).message.inputLevel, .5); }
  { const app = await fixture({ stats: [{ id: "out", type: "outbound-rtp", kind: "audio", packetsSent: 1, audioLevel: .1 }] });
    app.peer.connectionState = "closed"; app.timers.find(timer => timer.ms === 100).fn(); const value = app.messages.at(-1).message;
    assert.equal(value.connected, false); assert.equal(value.inputLevel, null); assert.equal(value.outputLevel, null); }
  { const app = await fixture(); app.peer.connectionState = undefined; app.peer.iceConnectionState = "completed"; app.timers.find(timer => timer.ms === 100).fn(); for (let index = 0; index < 6; index += 1) await Promise.resolve();
    assert.equal(app.messages.at(-1).message.peerState, "CONNECTED"); assert.equal(app.messages.at(-1).message.connected, true); }
  { const app = await fixture(); app.listeners.pagehide();
    assert.equal(app.observer.connected, false); assert.equal(app.observer.inputLevel, null); assert.equal(app.observer.outputLevel, null); }
  { const app = await fixture(); app.peer.connectionState = "disconnected"; app.peer.iceConnectionState = "connected"; app.timers.find(timer => timer.ms === 100).fn();
    const value = app.messages.at(-1).message; assert.equal(value.connected, false); assert.equal(value.peerState, "DISCONNECTED"); assert.ok(value.transportHeartbeatAt > 0); }
  { const app = await fixture(); app.document.visibilityState = "hidden"; app.documentListeners.visibilitychange();
    assert.equal(app.observer.connected, false); const before = app.messages.length; app.document.visibilityState = "visible"; app.documentListeners.visibilitychange();
    assert.ok(app.timers.some(timer => timer.ms === 0)); assert.equal(app.messages.length, before); }
  { const app = await fixture({ pending: true, stats: [{ id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }] });
    assert.equal(app.observer.busy, true); assert.equal(app.installer("nonce-1234", "marker-1234", "https://chatgpt.com"), app.observer);
    app.resolveStats(new Map([["in", { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }]]));
    for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.observer.busy, false); assert.equal(app.messages.at(-1).message.outputLevel, .4); assert.ok(app.timers.some(timer => timer.ms === 100)); }
  { const clock = { value: 1000 }, app = await fixture({ pending: true, clock, stats: [{ id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }] }); clock.value += 1000;
    app.resolveStats(new Map([["in", { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }]])); for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.messages.at(-1).message.sampledAt, 1000); }
  { const app = await fixture({ pending: true, stats: [{ id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }] }); const before = app.messages.length; app.listeners.pagehide();
    app.resolveStats(new Map([["in", { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }]])); for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.messages.length, before); assert.equal(app.observer.outputLevel, null); }
  { const app = await fixture({ pending: true, stats: [{ id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }] });
    const before = app.messages.length; app.timers.find(timer => timer.ms === 100).fn(); assert.ok(app.messages.length > before); assert.equal(app.messages.at(-1).message.connected, true); assert.ok(app.messages.at(-1).message.transportHeartbeatAt > 0);
    app.peer.connectionState = "disconnected"; app.timers.filter(timer => timer.ms === 100).at(-1).fn(); assert.equal(app.messages.at(-1).message.connected, false); assert.equal(app.messages.at(-1).message.inputLevel, null);
    app.resolveStats(new Map([["in", { id: "in", type: "inbound-rtp", kind: "audio", packetsReceived: 2, audioLevel: .4 }]])); for (let index = 0; index < 6; index += 1) await Promise.resolve(); assert.equal(app.messages.at(-1).message.outputLevel, null); }
  { const window = { top: null }; window.top = window;
    const context = { window, top: window, self: window, location: { origin: "https://evil.example" }, globalThis: null }; context.globalThis = context;
    vm.runInNewContext(source, context); assert.equal(context.__ellaInstallRtcObserver("n", "m", "https://evil.example"), undefined); }
  console.log("watch rtc observer fixtures passed");
})().catch(error => { console.error(error); process.exitCode = 1; });

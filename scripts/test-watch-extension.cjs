/* Minimal VM fixtures for the bundled watch extension's click and privacy boundary. */
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const root = "wear/src/main/assets/watchvoice/";

function button(label, { hidden = false } = {}) {
  return {
    disabled: false, clicks: 0, textContent: label,
    getAttribute(name) { return name === "aria-label" ? label : null; },
    getClientRects() { return hidden ? [] : [{}]; },
    closest() { return null; }, click() { this.clicks += 1; }
  };
}
function status(label, attributes = {}, { hidden = false } = {}) {
  return {
    disabled: false, textContent: label,
    getAttribute(name) { return attributes[name] ?? null; },
    hasAttribute(name) { return Object.hasOwn(attributes, name); },
    getClientRects() { return hidden ? [] : [{}]; }, closest() { return null; }
  };
}

function voiceFixture({ controls = [], challenge = false, title = "", connectThrows = false, account, observer } = {}) {
  const posts = [], events = {}, listeners = {}, timers = [], portListeners = {};
  const document = {
    title, visibilityState: "visible", addEventListener(name, fn) { events[name] = fn; }, querySelectorAll() { return controls; },
    querySelector() { return challenge ? {} : null; }
  };
  const port = {
    postMessage(value) { posts.push(value); },
    onMessage: { addListener(fn) { portListeners.message = fn; } },
    onDisconnect: { addListener(fn) { portListeners.disconnect = fn; } }
  };
  const window = { addEventListener(name, fn) { events[name] = fn; }, setInterval(fn, ms) { timers.push({ fn, ms, cancelled: false }); return timers.length; }, setTimeout(fn, ms) { timers.push({ fn, ms, cancelled: false }); return timers.length; }, clearTimeout(id) { if (timers[id - 1]) timers[id - 1].cancelled = true; } };
  const session = account || { authState: "SIGNED_IN", authExpiresAt: Date.now() + 60000, checkNow() {} };
  const context = { window, top: window, self: window, location: { origin: "https://chatgpt.com" }, document,
    navigator: { mediaDevices: { getUserMedia() {} } }, getComputedStyle() { return { visibility: "visible" }; },
    browser: { runtime: { connectNative() { if (connectThrows) throw new Error("closed"); return port; } } },
    Set, Array, String, Number, Object, RegExp, JSON, Date, __ellaWatchAccountSession: session, __ellaWatchVoiceObserver: observer, globalThis: null };
  context.globalThis = context;
  vm.runInNewContext(fs.readFileSync(root + "voice.js", "utf8"), context, { filename: "voice.js" });
  const initial = timers.find(timer => timer.ms === 0); if (initial) { initial.cancelled = true; initial.fn(); }
  return { posts, portListeners, timers, controls, events, document };
}

{ const hidden = button("Start voice mode", { hidden: true }), shown = button("Start voice mode");
  const app = voiceFixture({ controls: [hidden, shown] }); app.portListeners.message({ action: "start" });
  assert.equal(hidden.clicks, 0); assert.equal(shown.clicks, 1); }
{ const first = button("Start voice mode"), second = button("Start voice mode");
  const app = voiceFixture({ controls: [first, second] }); app.portListeners.message({ action: "start" });
  assert.equal(first.clicks + second.clicks, 0); }
{ const start = button("Start voice mode"); const app = voiceFixture({ controls: [start], challenge: true, title: "Just a moment" });
  app.portListeners.message({ action: "start" }); assert.equal(start.clicks, 0); assert.equal(app.posts.at(-1).state, "VERIFICATION"); }
{ const start = button("Start voice mode"), secret = button("private chat transcript"); const app = voiceFixture({ controls: [start, secret] });
  const before = app.posts.length; app.portListeners.message({ action: "deleteEverything" });
  assert.equal(app.posts.length, before); assert.deepEqual([...app.posts[0].controls], ["start voice mode"]); }
{ const app = voiceFixture({ connectThrows: true }); assert.ok(app.timers.some(timer => timer.ms === 250)); }
{ const start = button("Start voice mode"); const app = voiceFixture({ controls: [start] }); app.portListeners.message({ action: "power", ambient: true });
  assert.equal(start.clicks, 0); }
{ const app = voiceFixture({ controls: [button("End voice"), button("Mute")] }); const audio = app.timers.find(timer => timer.ms === 100 && !timer.cancelled);
  app.document.visibilityState = "hidden"; app.events.visibilitychange(); assert.equal(audio.cancelled, true);
  app.document.visibilityState = "visible"; app.events.visibilitychange(); assert.equal(app.timers.filter(timer => timer.ms === 0 && !timer.cancelled).length, 1); }
{ const closed = voiceFixture(); assert.equal(closed.timers.some(timer => timer.ms === 100 && !timer.cancelled), false); }
{ const app = voiceFixture({ controls: [button("End voice"), button("Mute")] }); app.portListeners.message({ action: "power", ambient: true });
  assert.equal(app.timers.some(timer => timer.ms === 100 && !timer.cancelled), false); app.portListeners.message({ action: "power", ambient: false }); app.timers.filter(timer => timer.ms === 0 && !timer.cancelled).at(-1).fn(); assert.ok(app.timers.some(timer => timer.ms === 100 && !timer.cancelled)); }
{ const start = button("Start voice mode"), mute = button("Mute"), end = button("End voice");
  const app = voiceFixture({ controls: [start, mute, end], account: { authState: "SIGNED_OUT", authExpiresAt: 0, checkNow() {} } });
  app.portListeners.message({ action: "start" }); assert.equal(start.clicks, 0); assert.equal(app.posts.at(-1).authState, "SIGNED_OUT");
  app.portListeners.message({ action: "mute" }); assert.equal(mute.clicks, 1);
  app.portListeners.message({ action: "end" }); assert.equal(end.clicks, 1); }
{ let checks = 0; const app = voiceFixture({ account: { authState: "CHECKING", authExpiresAt: 0, checkNow() { checks += 1; } } });
  app.portListeners.message({ action: "checkAccount" }); assert.equal(checks, 1); assert.equal(app.posts.at(-1).clicked, false); }
{ const secret = "do-not-send-token-or-user"; const app = voiceFixture({ account: { authState: "SIGNED_IN", authExpiresAt: 42, accessToken: secret, user: { id: secret }, checkNow() {} } });
  assert.equal(JSON.stringify(app.posts[0]).includes(secret), false); }
{ const thinking = status("Thinking", { role: "status" }); const app = voiceFixture({ controls: [button("End voice"), button("Mute"), thinking] });
  assert.equal(app.posts[0].webActivity, "THINKING"); assert.equal(app.posts[0].activitySource, "ROLE_STATUS"); }
{ const searching = status("Searching the web…", { "aria-live": "polite" }); const app = voiceFixture({ controls: [button("End voice"), button("Mute"), searching] });
  assert.equal(app.posts[0].webActivity, "SEARCHING"); }
{ const thinking = status("Thinking", { "aria-live": "off" }); const app = voiceFixture({ controls: [button("End voice"), button("Mute"), thinking] });
  assert.equal(app.posts[0].webActivity, "NONE"); }
{ const thinking = status("Thinking", { "aria-live": "polite" }), searching = status("Searching", { "aria-live": "polite" });
  const app = voiceFixture({ controls: [button("End voice"), button("Mute"), thinking, searching] }); assert.equal(app.posts[0].webActivity, "NONE"); assert.equal("activitySource" in app.posts[0], false); }
{ const first = status("Thinking", { role: "status" }), second = status("Thinking", { role: "status" });
  const app = voiceFixture({ controls: [button("End voice"), button("Mute"), first, second] }); assert.equal(app.posts[0].webActivity, "THINKING"); }
{ const hidden = status("Searching", { role: "status" }, { hidden: true });
  const app = voiceFixture({ controls: [button("End voice"), button("Mute"), hidden] }); assert.equal(app.posts[0].webActivity, "NONE"); }
{ const thinking = status("Thinking", { role: "status" }); const app = voiceFixture({ controls: [button("End voice"), button("Mute"), thinking], challenge: true, title: "Just a moment" });
  assert.equal(app.posts[0].webActivity, "NONE"); }
{ const observer = { ready: true, snapshot() { return { connected: true, sent: 3, received: 4, inputLevel: .25, outputLevel: .75, sampledAt: Date.now() }; } };
  const app = voiceFixture({ observer, controls: [button("End voice"), button("Mute")] }); app.timers.find(timer => timer.ms === 100).fn(); const meter = app.posts.at(-1);
  assert.deepEqual({ ...meter }, { kind: "audio", inputLevel: .25, outputLevel: .75, meterAgeMs: meter.meterAgeMs }); assert.ok(meter.meterAgeMs >= 0); }
{ const observer = { ready: true, snapshot() { return { connected: true, inputLevel: Infinity, outputLevel: -1, sampledAt: Date.now() - 2000 }; } };
  const app = voiceFixture({ observer, controls: [button("End voice"), button("Mute")] }); app.timers.find(timer => timer.ms === 100).fn(); const meter = app.posts.at(-1);
  assert.equal(app.posts.some(post => post.kind === "audio"), false); }
{ let connected = true; const observer = { ready: true, snapshot() { return { connected, inputLevel: .1, outputLevel: .9, sampledAt: Date.now() }; } };
  const app = voiceFixture({ observer, controls: [button("End voice"), button("Mute")] }); const tick = app.timers.find(timer => timer.ms === 100).fn; tick(); connected = false; tick(); tick();
  assert.equal(app.posts.filter(post => post.kind === "audio").length, 2); assert.equal(app.posts.at(-1).inputLevel, null); assert.equal(app.posts.at(-1).outputLevel, null); }
{ const sampledAt = Date.now(); const observer = { ready: true, snapshot() { return { connected: true, inputLevel: .3, outputLevel: .4, sampledAt }; } };
  const app = voiceFixture({ observer, controls: [button("End voice"), button("Mute")] }); const tick = app.timers.find(timer => timer.ms === 100).fn; tick(); tick(); assert.equal(app.posts.filter(post => post.kind === "audio").length, 1); }
{ const observer = { ready: true, snapshot() { return { connected: false, peerState: "CONNECTED", observerStatus: "STALE", sent: 0, received: 0, inputLevel: null, outputLevel: null, sampledAt: 0, transportHeartbeatAt: Date.now() - 5000 }; } };
  const app = voiceFixture({ controls: [button("End voice"), button("Mute")], observer }); assert.equal(app.posts[0].connected, false); assert.equal(app.posts[0].peerState, "CONNECTED"); assert.equal(app.posts[0].observerStatus, "STALE"); }

{ let clock = 0; const callbacks = {}, pagePosts = []; const page = { top: null, RTCPeerConnection: undefined, setInterval() {}, postMessage(value, origin) { pagePosts.push({ value, origin }); }, addEventListener() {} }; page.top = page;
  const window = { ...page, addEventListener(type, fn) { callbacks[type] = fn; } };
  const context = { window, top: window, self: window, location: { origin: "https://chatgpt.com" }, crypto: { getRandomValues(values) { return values.fill(1); } },
    Uint32Array, Array, Number, Object, Proxy, Reflect, Promise, JSON, Date: { now() { return clock; } }, globalThis: null }; context.globalThis = context;
  vm.runInNewContext(fs.readFileSync(root + "observer.js", "utf8"), context, { filename: "observer.js" });
  assert.equal(pagePosts[0].value.kind, "rtc-subscribe"); assert.equal(pagePosts[0].origin, "https://chatgpt.com");
  assert.equal(context.__ellaWatchVoiceObserver.snapshot().observerStatus, "INITIALIZING"); clock = 1501;
  assert.equal(context.__ellaWatchVoiceObserver.snapshot().observerStatus, "UNAVAILABLE");
  callbacks.message({ source: {}, origin: "https://chatgpt.com", data: { kind: "rtc", marker: "ella-watch-voice-v3", nonce: "1111", connected: true } });
  assert.equal(context.__ellaWatchVoiceObserver.ready, false); // wrong window cannot spoof telemetry
  callbacks.message({ source: window, origin: "https://evil.example", data: { kind: "rtc", marker: "ella-watch-voice-v3", nonce: "1111", connected: true } });
  assert.equal(context.__ellaWatchVoiceObserver.ready, false); // wrong origin cannot spoof telemetry
  callbacks.message({ source: window, origin: "https://chatgpt.com", data: { kind: "rtc", marker: "ella-watch-voice-v3", nonce: "wrong", connected: true } });
  assert.equal(context.__ellaWatchVoiceObserver.ready, false); // wrong nonce cannot spoof telemetry
  callbacks.message({ source: window, origin: "https://chatgpt.com", data: { kind: "rtc", marker: "ella-watch-voice-v3", nonce: "1111", connected: true, peerState: "CONNECTED", sent: 1, received: 2, inputLevel: null, outputLevel: null, sampledAt: 0, transportHeartbeatAt: clock } });
  assert.equal(context.__ellaWatchVoiceObserver.snapshot().observerStatus, "READY"); context.__ellaWatchVoiceObserver.setPowerSaving(true); clock += 5000;
  assert.equal(context.__ellaWatchVoiceObserver.snapshot().observerStatus, "READY"); clock += 1101; assert.equal(context.__ellaWatchVoiceObserver.snapshot().observerStatus, "STALE"); }

console.log("watch extension fixtures passed");

/* VM tests for the local-only auth session classifier; no network request leaves this process. */
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const source = fs.readFileSync("wear/src/main/assets/watchvoice/session.js", "utf8");
const encoder = new TextEncoder();

function response(status, value, { declared } = {}) {
  const bytes = encoder.encode(typeof value === "string" ? value : JSON.stringify(value)); let sent = false;
  return { status, headers: { get(name) { return name === "content-length" && declared !== undefined ? String(declared) : null; } },
    body: { getReader() { return { async read() { if (sent) return { done: true }; sent = true; return { done: false, value: bytes }; }, async cancel() {} }; } } };
}
function begin(result) {
  const events = {}, timers = []; let fetchCalls = 0;
  const document = { visibilityState: "visible", addEventListener(name, fn) { events[name] = fn; } };
  const window = { addEventListener(name, fn) { events[name] = fn; }, setTimeout(fn, ms) { timers.push({ fn, ms }); return timers.length; }, clearTimeout() {} };
  const fetchImpl = (...args) => { fetchCalls += 1; return typeof result === "function" ? result(...args) : Promise.resolve(result); };
  const context = { window, document, top: window, self: window, location: { origin: "https://chatgpt.com" }, AbortController, TextDecoder, TextEncoder, Uint8Array,
    Date, Number, Math, JSON, Object, Array, Promise, Error, globalThis: null,
    content: { fetch: fetchImpl }, fetch: fetchImpl };
  context.globalThis = context;
  vm.runInNewContext(source, context, { filename: "session.js" });
  return { account: context.__ellaWatchAccountSession, events, timers, document, get fetchCalls() { return fetchCalls; } };
}
async function fixture(result) {
  const app = begin(result);
  await app.account.checkNow();
  return app;
}

(async () => {
  const future = new Date(Date.now() + 3600000).toISOString();
  assert.equal((await fixture(response(200, {}))).account.authState, "SIGNED_OUT");
  assert.equal((await fixture(response(200, { WARNING_BANNER: "Session information is private." }))).account.authState, "SIGNED_OUT");
  assert.equal((await fixture(response(200, { WARNING_BANNER: null, unknown: true }))).account.authState, "UNAVAILABLE");
  { const app = await fixture(response(200, { user: { id: "u" }, accessToken: "secret", expires: future }));
    assert.equal(app.account.authState, "SIGNED_IN"); assert.ok(app.account.authExpiresAt > Date.now());
    assert.equal(JSON.stringify({ authState: app.account.authState, authExpiresAt: app.account.authExpiresAt }).includes("secret"), false); }
  assert.equal((await fixture(response(200, { user: {}, accessToken: "x", expires: new Date(Date.now() - 1).toISOString() }))).account.authState, "SIGNED_OUT");
  assert.equal((await fixture(response(401, {}))).account.authState, "SIGNED_OUT");
  assert.equal((await fixture(response(403, {}))).account.authState, "VERIFICATION");
  assert.equal((await fixture(response(500, {}))).account.authState, "UNAVAILABLE");
  assert.equal((await fixture(response(200, "not-json"))).account.authState, "UNAVAILABLE");
  assert.equal((await fixture(response(200, { user: {}, accessToken: "x", expires: future }, { declared: 131073 }))).account.authState, "UNAVAILABLE");
  assert.equal((await fixture(response(200, "x".repeat(131073)))).account.authState, "UNAVAILABLE");
  assert.equal((await fixture(() => Promise.reject(new Error("network secret")))).account.authState, "UNAVAILABLE");
  { let resolve; const app = begin(() => new Promise(done => { resolve = done; }));
    app.events.pagehide(); resolve(response(200, { user: {}, accessToken: "secret", expires: future }));
    await Promise.resolve(); await Promise.resolve(); assert.equal(app.account.authState, "UNAVAILABLE");
    assert.equal(JSON.stringify({ authState: app.account.authState, authExpiresAt: app.account.authExpiresAt }).includes("secret"), false); }
  { const app = await fixture(response(200, { user: {}, accessToken: "x", expires: future }));
    assert.ok(app.timers.some(timer => timer.ms === 60000)); }
  { const app = await fixture(response(200, { user: {}, accessToken: "x", expires: future }));
    const before = app.fetchCalls; app.events.visibilitychange(); // still visible: starts a refresh
    assert.equal(app.account.authState, "SIGNED_IN"); assert.ok(app.fetchCalls > before); }
  { const queued = []; const app = begin((_, options) => new Promise(resolve => queued.push({ resolve, signal: options.signal })));
    await Promise.resolve(); assert.equal(queued.length, 1);
    app.document.visibilityState = "hidden"; app.events.visibilitychange(); assert.equal(queued[0].signal.aborted, true);
    app.document.visibilityState = "visible"; app.events.visibilitychange(); await Promise.resolve(); assert.equal(queued.length, 2);
    assert.equal(queued[1].signal.aborted, false); queued[0].resolve(response(200, { user: {}, accessToken: "stale", expires: future }));
    await Promise.resolve(); await Promise.resolve(); assert.equal(app.account.authState, "CHECKING");
    queued[1].resolve(response(200, { user: {}, accessToken: "fresh", expires: future })); await app.account.checkNow();
    assert.equal(app.account.authState, "SIGNED_IN"); }
  console.log("watch session fixtures passed");
})().catch(error => { console.error(error); process.exitCode = 1; });

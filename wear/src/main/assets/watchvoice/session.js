/* Local account-session gate. It never sends account data, credentials, or response content to native code. */
(() => {
  "use strict";
  if (top !== self || location.origin !== "https://chatgpt.com") return;
  const endpoint = "https://chatgpt.com/api/auth/session", maxBytes = 128 * 1024;
  // Firefox MV2 exposes content.fetch for requests with the page's cookie semantics without page-world evaluation.
  const pageFetch = typeof content !== "undefined" && typeof content.fetch === "function" ? content.fetch.bind(content) : null;
  let authState = "CHECKING", authExpiresAt = 0, generation = 0, active = true, pending = null, timer = null, failures = 0;
  let controller = null;
  const visible = () => active && document.visibilityState === "visible" && location.origin === "https://chatgpt.com";
  const publish = (state, expiresAt = 0) => { authState = state; authExpiresAt = expiresAt; };
  const clearTimer = () => { if (timer !== null) { window.clearTimeout(timer); timer = null; } };
  const schedule = delay => {
    clearTimer();
    if (!visible()) return;
    timer = window.setTimeout(() => { timer = null; checkNow(); }, Math.max(delay, 0));
  };
  const readBounded = async response => {
    const declared = Number(response.headers.get("content-length"));
    if (Number.isFinite(declared) && declared > maxBytes) throw new Error("oversized");
    if (!response.body || !response.body.getReader) throw new Error("missing_body");
    const reader = response.body.getReader(), parts = []; let total = 0;
    for (;;) {
      const next = await reader.read();
      if (next.done) break;
      total += next.value.byteLength;
      if (total > maxBytes) { try { await reader.cancel(); } catch (_) {} throw new Error("oversized"); }
      parts.push(next.value);
    }
    const all = new Uint8Array(total); let offset = 0;
    for (const part of parts) { all.set(part, offset); offset += part.byteLength; }
    return new TextDecoder().decode(all);
  };
  const classify = async response => {
    if (response.status === 401) return ["SIGNED_OUT", 0];
    if (response.status === 403) return ["VERIFICATION", 0];
    if (response.status < 200 || response.status >= 300) return ["UNAVAILABLE", 0];
    const text = await readBounded(response); let session;
    try { session = JSON.parse(text); } catch (_) { return ["UNAVAILABLE", 0]; }
    if (session && typeof session === "object" && !Array.isArray(session)) {
      const keys = Object.keys(session);
      // The live guest response includes presentation metadata, which carries no account identity.
      if (keys.length === 0 || (keys.length === 1 && keys[0] === "WARNING_BANNER")) return ["SIGNED_OUT", 0];
    }
    const expiry = session && typeof session.expires === "string" ? Date.parse(session.expires) : NaN;
    const valid = session && typeof session.user === "object" && session.user !== null && !Array.isArray(session.user) &&
      typeof session.accessToken === "string" && session.accessToken.length > 0 && session.accessToken.length <= 8192 &&
      Number.isFinite(expiry) && expiry > Date.now();
    return valid ? ["SIGNED_IN", expiry] : Number.isFinite(expiry) && expiry <= Date.now() ? ["SIGNED_OUT", 0] : ["UNAVAILABLE", 0];
  };
  const finish = (state, expiresAt) => {
    publish(state, expiresAt);
    if (state === "SIGNED_IN") { failures = 0; schedule(Math.min(60000, Math.max(1000, expiresAt - Date.now() - 60000))); return; }
    failures = state === "SIGNED_OUT" ? 0 : Math.min(failures + 1, 4);
    schedule(state === "SIGNED_OUT" ? 3000 : Math.min(3000 * (2 ** (failures - 1)), 30000));
  };
  const checkNow = () => {
    if (pending) return pending;
    if (!visible()) return Promise.resolve();
    const checkGeneration = ++generation, checkController = new AbortController(); controller = checkController;
    if (!(authState === "SIGNED_IN" && authExpiresAt > Date.now())) publish("CHECKING", 0);
    const task = (async () => {
      let result = ["UNAVAILABLE", 0];
      try {
        if (!pageFetch) throw new Error("page_fetch_unavailable");
        const timeout = window.setTimeout(() => checkController.abort(), 8000);
        try { result = await classify(await pageFetch(endpoint, { credentials: "include", cache: "no-store", redirect: "error", signal: checkController.signal })); }
        finally { window.clearTimeout(timeout); }
      } catch (_) {}
      if (active && visible() && checkGeneration === generation) finish(result[0], result[1]);
    })().finally(() => { if (pending === task) { pending = null; if (controller === checkController) controller = null; } });
    pending = task;
    return task;
  };
  const invalidate = () => { active = false; ++generation; const oldController = controller; controller = null; pending = null; if (oldController) oldController.abort(); clearTimer(); publish("UNAVAILABLE", 0); };
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") { active = true; checkNow(); } else invalidate();
  });
  window.addEventListener("pagehide", invalidate, { once: false });
  globalThis.__ellaWatchAccountSession = { get authState() { return authState; }, get authExpiresAt() { return authExpiresAt; }, checkNow };
  checkNow();
})();

/* Narrow ChatGPT voice-mode adapter: only exact visible controls and non-content diagnostics leave the page. */
(() => {
  "use strict";
  if (top !== self || location.origin !== "https://chatgpt.com") return;

  const nativeApp = "ellaWatchVoice";
  const actions = new Set(["inspect", "checkAccount", "start", "mute", "unmute", "end", "power"]);
  const labels = {
    start: ["start voice mode", "use voice mode", "use voice", "start voice", "start voice chat", "voice mode"],
    end: ["end voice", "end voice mode", "end voice chat", "exit voice mode", "end conversation", "stop voice"],
    mute: ["turn off microphone", "mute microphone", "mute mic", "mute"],
    unmute: ["turn on microphone", "unmute microphone", "unmute mic", "unmute"],
    login: ["log in", "sign in"]
  };
  const normalize = value => String(value || "").trim().replace(/\s+/g, " ").toLowerCase();
  const isShown = node => node.getClientRects().length > 0 && getComputedStyle(node).visibility !== "hidden" &&
    !node.closest("[inert],[aria-hidden='true']");
  const nameOf = node => normalize(node.getAttribute("aria-label") || node.getAttribute("title") || node.textContent);
  const enabled = node => !node.disabled && node.getAttribute("aria-disabled") !== "true";
  const buttons = () => Array.from(document.querySelectorAll("button,[role='button']")).filter(node => isShown(node));
  const find = wanted => buttons().filter(node => enabled(node) && wanted.includes(nameOf(node)));
  const verification = () => !!document.querySelector("iframe[src*='challenges.cloudflare.com'],input[name='cf-turnstile-response'],[data-testid='challenge-running']") ||
    /just a moment|security verification/i.test(document.title || "");
  const activitySelectors = ["[role='status']", "[aria-live]", "[data-testid='voice-status']", "[data-testid='voice-mode-status']", "[data-testid='voice-status-indicator']", "[data-testid*='voice'] [role='status']"];
  const activity = allowed => {
    if (!allowed) return { value: "NONE" };
    const matched = new Set(); let source = null;
    for (const node of Array.from(document.querySelectorAll(activitySelectors.join(","))).slice(0, 100)) {
      if (!isShown(node) || node.getAttribute("aria-live") === "off") continue;
      const label = normalize(node.getAttribute("aria-label") || node.getAttribute("title") || node.textContent);
      if (["thinking", "thinking...", "thinking…", "searching", "searching...", "searching…", "searching the web...", "searching the web…"].includes(label)) { matched.add(label.startsWith("thinking") ? "THINKING" : "SEARCHING"); source ||= node.getAttribute("role") === "status" ? "ROLE_STATUS" : node.hasAttribute("aria-live") ? "ARIA_LIVE" : "VOICE_SCOPE"; }
    }
    if (matched.size !== 1) return { value: "NONE" };
    return { value: [...matched][0], source };
  };
  let port = null;
  let lastClicked = false;
  let reconnectDelayMs = 250;
  let reconnectTimer = null;
  let audioWasActive = false;
  let lastSentSampleAt = 0;
  let powerSaving = false, voiceOpen = false, snapshotTimer = null, audioTimer = null;

  const snapshot = action => {
    const start = find(labels.start), end = find(labels.end), mute = find(labels.mute), unmute = find(labels.unmute), login = find(labels.login);
    const account = globalThis.__ellaWatchAccountSession;
    const authState = account ? account.authState : "UNAVAILABLE";
    const authExpiresAt = account && Number.isFinite(account.authExpiresAt) ? account.authExpiresAt : 0;
    const challenged = verification() || authState === "VERIFICATION";
    const requiresSignedIn = action === "start" || action === "unmute";
    if (!challenged && action !== "inspect" && action !== "checkAccount" && (!requiresSignedIn || authState === "SIGNED_IN")) {
      const choices = action === "start" ? start : action === "end" ? end : action === "mute" ? mute : unmute;
      lastClicked = choices.length === 1;
      if (lastClicked) choices[0].click();
    } else lastClicked = false;
    const active = end.length === 1 && (mute.length === 1 || unmute.length === 1);
    const state = challenged ? "VERIFICATION" : authState === "SIGNED_OUT" ? "SIGN_IN" : active ? (unmute.length === 1 ? "MUTED" : "VOICE_OPEN") :
      login.length > 0 ? "SIGN_IN" : start.length === 1 ? "READY" : "SETUP";
    voiceOpen = active;
    const webActivity = activity(!challenged && document.visibilityState === "visible" && authState === "SIGNED_IN" && active);
    const rtc = globalThis.__ellaWatchVoiceObserver;
    const rtcData = rtc ? rtc.snapshot() : { connected: false, sent: 0, received: 0, peerState: "UNAVAILABLE", observerStatus: "UNAVAILABLE" };
    const controls = buttons().map(nameOf).filter(name =>
      labels.start.includes(name) || labels.end.includes(name) || labels.mute.includes(name) || labels.unmute.includes(name)
    ).filter((name, index, all) => all.indexOf(name) === index).slice(0, 12);
    return { state, clicked: lastClicked, visible: document.visibilityState === "visible", media: !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia),
      connected: rtc && rtc.ready === true && rtcData.connected === true, sent: rtcData.sent, received: rtcData.received,
      observerReady: !!(rtc && rtc.ready), observerStatus: rtcData.observerStatus || "UNAVAILABLE", peerState: rtcData.peerState || "UNAVAILABLE", controls, authState, authExpiresAt: authExpiresAt || null,
      webActivity: webActivity.value, ...(webActivity.source ? { activitySource: webActivity.source } : {}) };
  };
  const finiteLevel = value => Number.isFinite(value) ? Math.max(0, Math.min(1, value)) : null;
  const sendAudio = clear => {
    if (!port) return;
    const rtc = globalThis.__ellaWatchVoiceObserver;
    const data = rtc && rtc.ready ? rtc.snapshot() : null;
    const now = Date.now(), sampledAt = data && Number.isFinite(data.sampledAt) ? Math.max(0, data.sampledAt) : 0;
    const meterAgeMs = sampledAt ? Math.max(0, now - sampledAt) : 0;
    const usable = !clear && document.visibilityState === "visible" && sampledAt > 0 && data && data.connected === true && meterAgeMs <= 500;
    if (!usable && !audioWasActive) return;
    if (usable && sampledAt === lastSentSampleAt) return;
    audioWasActive = usable;
    if (usable) lastSentSampleAt = sampledAt; else lastSentSampleAt = 0;
    try { port.postMessage({ kind: "audio", inputLevel: usable ? finiteLevel(data.inputLevel) : null, outputLevel: usable ? finiteLevel(data.outputLevel) : null, meterAgeMs }); }
    catch (_) { port = null; scheduleReconnect(); }
  };
  const scheduleReconnect = () => {
    if (port || reconnectTimer !== null || document.visibilityState === "prerender") return;
    const delay = reconnectDelayMs;
    reconnectDelayMs = Math.min(reconnectDelayMs * 2, 5000);
    reconnectTimer = window.setTimeout(() => { reconnectTimer = null; connect(); }, delay);
  };
  const cancelTimers = () => { if (snapshotTimer !== null) window.clearTimeout(snapshotTimer); if (audioTimer !== null) window.clearTimeout(audioTimer); snapshotTimer = audioTimer = null; };
  const scheduleSnapshot = immediate => { if (snapshotTimer !== null) window.clearTimeout(snapshotTimer); if (document.visibilityState !== "visible") { snapshotTimer = null; return; } snapshotTimer = window.setTimeout(() => { snapshotTimer = null; send("inspect"); scheduleAudio(); scheduleSnapshot(false); }, immediate ? 0 : (powerSaving ? 1000 : 750)); };
  const scheduleAudio = () => { if (audioTimer !== null) window.clearTimeout(audioTimer); if (powerSaving || document.visibilityState !== "visible" || !voiceOpen) { audioTimer = null; return; } audioTimer = window.setTimeout(() => { audioTimer = null; sendAudio(false); scheduleAudio(); }, 100); };
  const send = action => { if (port) { try { port.postMessage(snapshot(action)); } catch (_) { port = null; scheduleReconnect(); } } };
  const connect = () => {
    try {
      port = browser.runtime.connectNative(nativeApp);
      reconnectDelayMs = 250;
      port.onMessage.addListener(message => {
        if (!message || !actions.has(message.action)) return;
        if (message.action === "power") {
          powerSaving = message.ambient === true;
          const rtc = globalThis.__ellaWatchVoiceObserver;
          if (rtc && typeof rtc.setPowerSaving === "function") rtc.setPowerSaving(powerSaving);
          if (powerSaving) sendAudio(true);
          scheduleSnapshot(true); scheduleAudio();
        } else if (message.action === "checkAccount") {
          const account = globalThis.__ellaWatchAccountSession;
          if (account) account.checkNow();
          send("inspect");
        } else { send(message.action); scheduleAudio(); }
      });
      port.onDisconnect.addListener(() => { port = null; scheduleReconnect(); });
      send("inspect");
    } catch (_) { port = null; scheduleReconnect(); }
  };
  connect();
  scheduleSnapshot(true);
  document.addEventListener("visibilitychange", () => { if (document.visibilityState !== "visible") { sendAudio(true); cancelTimers(); } else { scheduleSnapshot(true); scheduleAudio(); } });
  window.addEventListener("pagehide", () => { sendAudio(true); cancelTimers(); }, { once: true });
})();

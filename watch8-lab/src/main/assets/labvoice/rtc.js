// Only aggregate connection state crosses into the isolated script. No audio, text or credentials.
(() => {
  "use strict";
  if (self !== top || location.origin !== "https://chatgpt.com") return;
  const peers = new Set();
  let errors = 0;
  addEventListener("error", () => { errors = Math.min(999,errors+1); });
  addEventListener("unhandledrejection", () => { errors = Math.min(999,errors+1); });
  let available = false;
  try {
    const original = window.RTCPeerConnection;
    if (typeof original === "function") {
      window.RTCPeerConnection = new Proxy(original, {
        construct(target, args, newTarget) {
          const pc = Reflect.construct(target,args,newTarget);
          peers.add(pc);
          pc.addEventListener("connectionstatechange",() => {
            if (pc.connectionState === "closed") peers.delete(pc);
          });
          return pc;
        }
      });
      available = true;
    }
  } catch (_) {}
  setInterval(() => {
    const states = [...peers].map(p => p.connectionState || p.iceConnectionState || "new");
    const connected = states.some(s => s === "connected" || s === "completed");
    const connecting = states.some(s => s === "connecting" || s === "checking");
    const failed = states.some(s => s === "failed" || s === "disconnected");
    window.postMessage({marker:"watch8-lab-rtc-v1",available,connected,connecting,failed,errors},location.origin);
  },750);
})();

// User-initiated activation only; never read account tokens or transmit page content.
(() => {
  "use strict";
  if (self !== top || location.origin !== "https://chatgpt.com") return;
  const norm = s => String(s || "").trim().toLowerCase().replace(/\s+/g," ");
  const START = new Set(["start voice mode","use voice mode","use voice","start voice","start voice chat","voice mode","sprachmodus starten","sprachmodus verwenden","sprachmodus","voice-modus starten","sprachchat starten"]);
  const END = new Set(["end voice","end voice mode","end voice chat","exit voice mode","end conversation","stop voice","sprachmodus beenden","sprachchat beenden","gespräch beenden","sprachmodus verlassen"]);
  const LOGIN = new Set(["log in","sign in","anmelden","einloggen"]);
  const visible = el => {
    const r=el.getBoundingClientRect(), s=getComputedStyle(el);
    return r.width>0 && r.height>0 && s.display!=="none" && s.visibility!=="hidden";
  };
  const buttons = labels => [...document.querySelectorAll("button,[role=button],a")]
    .filter(b => visible(b) && !b.disabled && b.getAttribute("aria-disabled")!=="true" &&
      labels.has(norm(b.getAttribute("aria-label") || b.getAttribute("title") || b.textContent)));
  let port=null, rtc={}, observedAt=0, stopped=false;
  addEventListener("message",e => {
    if(e.source!==window || e.origin!==location.origin || !e.data || e.data.marker!=="watch8-lab-rtc-v1")return;
    rtc={available:e.data.available===true,connected:e.data.connected===true,connecting:e.data.connecting===true,failed:e.data.failed===true,errors:Math.max(0,Math.min(999,Number(e.data.errors)||0))};
    observedAt=Date.now();
  });
  const snapshot = (result="") => {
    let count=0;
    try { count=document.body && document.body.innerText.trim().length>0 ? 1:0; }catch(_){}
    const fresh=Date.now()-observedAt<3500;
    return {kind:"snapshot",result,ready:document.readyState!=="loading",content:count===1,
      voiceReady:buttons(START).length===1,voiceOpen:buttons(END).length===1,login:buttons(LOGIN).length>0,
      rtcAvailable:fresh && rtc.available,connected:fresh && rtc.connected,connecting:fresh && rtc.connecting,failed:fresh && rtc.failed,
      errors:fresh?rtc.errors:0,width:Math.max(0,Math.min(4096,innerWidth||0))};
  };
  const send = result => { if(port)try{port.postMessage(snapshot(result));}catch(_){port=null;} };
  const connect = () => {
    if(stopped||port)return;
    try {
      port=browser.runtime.connectNative("watch8LabVoice");
      port.onMessage.addListener(msg => {
        if(!msg || !["inspect","start","end"].includes(msg.action))return;
        if(msg.action==="inspect"){send("");return;}
        const choices=buttons(msg.action==="start"?START:END);
        // No guessed generic microphone or send button.
        if(choices.length!==1){send("CONTROL_MISSING");return;}
        choices[0].click(); send("CLICKED");
      });
      port.onDisconnect.addListener(()=>{port=null;});
      send("");
    }catch(_){port=null;}
  };
  addEventListener("pagehide",()=>{stopped=true;if(port)try{port.disconnect();}catch(_){}port=null;});
  addEventListener("pageshow",()=>{stopped=false;connect();});
  setInterval(()=>{connect();send("");},1000);
  connect();
})();

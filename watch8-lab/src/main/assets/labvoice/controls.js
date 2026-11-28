// User-initiated activation only; never read account tokens or transmit page content.
(() => {
  "use strict";
  if (self !== top || location.origin !== "https://chatgpt.com") return;
  const norm = s => String(s || "").trim().toLowerCase().replace(/\s+/g," ");
  const DOT_START = new Set(["call","start call","start a call","call dot","call your dot","start voice call","voice call","anrufen","anruf starten","sprachanruf starten","dot anrufen"]);
  const DOT_END = new Set(["end call","hang up","hangup","leave call","stop call","disconnect call","auflegen","anruf beenden","sprachanruf beenden"]);
  // Exact labels, not arbitrary icons or generic microphone/send controls.
  const isDot = () => /^\/dots\/[A-Za-z0-9._~-]{1,256}\/?$/.test(location.pathname);
  const LOGIN = new Set(["log in","sign in","anmelden","einloggen"]);
  const visible = el => {
    const r=el.getBoundingClientRect(), s=getComputedStyle(el);
    return r.width>0 && r.height>0 && s.display!=="none" && s.visibility!=="hidden";
  };
  const buttons = labels => [...document.querySelectorAll("button,[role=button],a")]
    .filter(b => !b.disabled && b.getAttribute("aria-disabled")!=="true" &&
      labels.has(norm(b.getAttribute("aria-label") || b.getAttribute("title") || b.textContent)) && visible(b));
  // Detect a changing elapsed timer close to the unique hang-up control.
  // This is a UI signal, not proof of successful audio transport.
  let lastSeconds=-1, timerAdvancedAt=0, timerScope=null;
  const callTimer = end => {
    if(end.length!==1){lastSeconds=-1;timerAdvancedAt=0;timerScope=null;return false;}
    let scope=end[0].parentElement, timer=null, owner=null;
    for(let depth=0;scope && depth<4 && scope!==document.body;depth++,scope=scope.parentElement){
      const matches=[...scope.querySelectorAll("span,div,time")]
        .filter(el=>el.childElementCount===0&&visible(el)&&/^\d{1,2}:\d{2}(?::\d{2})?$/.test((el.textContent||"").trim()));
      if(matches.length===1){timer=matches[0];owner=scope;break;}
      if(matches.length>1)break;
    }
    if(!timer){lastSeconds=-1;timerAdvancedAt=0;timerScope=null;return false;}
    const seconds=timer.textContent.trim().split(":").reduce((n,x)=>n*60+Number(x),0);
    if(owner!==timerScope||seconds<lastSeconds){timerScope=owner;lastSeconds=-1;timerAdvancedAt=0;}
    if(lastSeconds>=0 && seconds>lastSeconds && seconds-lastSeconds<=5)timerAdvancedAt=Date.now();
    lastSeconds=seconds;
    return timerAdvancedAt>0 && Date.now()-timerAdvancedAt<3500;
  };
  let port=null, rtc={}, observedAt=0, stopped=false, observer=null, queued=null, signature="";
  addEventListener("message",e => {
    if(e.source!==window || e.origin!==location.origin || !e.data || e.data.marker!=="watch8-lab-rtc-v1")return;
    rtc={available:e.data.available===true,connected:e.data.connected===true,connecting:e.data.connecting===true,failed:e.data.failed===true,errors:Math.max(0,Math.min(999,Number(e.data.errors)||0))};
    observedAt=Date.now();
  });
  const snapshot = (result="") => {
    const fresh=Date.now()-observedAt<3500;
    const dot=isDot(),dotStart=[],dotEnd=[],login=[];
    for(const b of document.querySelectorAll("button,[role=button],a")){
      if(b.disabled||b.getAttribute("aria-disabled")==="true")continue;
      const label=norm(b.getAttribute("aria-label")||b.getAttribute("title")||b.textContent);
      const target=dot&&DOT_START.has(label)?dotStart:dot&&DOT_END.has(label)?dotEnd:LOGIN.has(label)?login:null;
      if(target&&visible(b))target.push(b);
    }
    let count=dotStart.length+dotEnd.length+login.length>0?1:0;
    if(!count)try{count=document.body&&document.body.textContent.trim().length>0?1:0}catch(_){};
    return {kind:"snapshot",result,ready:document.readyState!=="loading",content:count===1,
      dotPage:dot,dotReady:dotStart.length===1&&dotEnd.length===0,dotOpen:dotEnd.length===1,
      dotTimer:callTimer(dotEnd),dotStartCount:Math.min(9,dotStart.length),dotEndCount:Math.min(9,dotEnd.length),
      login:login.length>0,
      rtcAvailable:fresh && rtc.available,connected:fresh && rtc.connected,connecting:fresh && rtc.connecting,failed:fresh && rtc.failed,
      errors:fresh?rtc.errors:0,width:Math.max(0,Math.min(4096,innerWidth||0))};
  };
  const send=(result="",changesOnly=false)=>{
    if(!port||stopped)return;
    try{
      const data=snapshot(result),s=JSON.stringify({...data,result:""});
      if(!changesOnly||s!==signature){signature=s;port.postMessage(data);}
    }catch(_){port=null;signature="";}
  };
  function schedule(){
    if(stopped||queued!==null)return;
    queued=setTimeout(()=>{queued=null;if(!stopped){connect();send("",true);}},180);
  }
  function observe(){
    if(observer)return;
    observer=new MutationObserver(schedule);
    observer.observe(document,{subtree:true,childList:true,attributes:true,characterData:true,
      attributeFilter:["aria-label","aria-disabled","title","disabled","hidden","class","style"]});
  }
  const connect = () => {
    if(stopped||port)return;
    try {
      port=browser.runtime.connectNative("watch8LabVoice");
      port.onMessage.addListener(msg => {
        if(!msg || !["inspect","dotStart","dotEnd"].includes(msg.action))return;
        if(msg.action==="inspect"){send("");return;}
        if(!isDot()||typeof msg.dotPath!=="string"||location.pathname.replace(/\/$/,"")!==msg.dotPath){send("WRONG_PAGE");return;}
        if(msg.action==="dotStart" && buttons(DOT_END).length!==0){send("ALREADY_OPEN");return;}
        const labels=msg.action==="dotStart"?DOT_START:DOT_END;
        const choices=buttons(labels);
        // Only a unique, enabled, labelled control on the current official page.
        if(choices.length!==1){send("CONTROL_MISSING");return;}
        choices[0].click(); send("CLICKED");
      });
      port.onDisconnect.addListener(()=>{port=null;signature="";});
      send("");
    }catch(_){port=null;}
  };
  addEventListener("pagehide",()=>{stopped=true;if(queued!==null){clearTimeout(queued);queued=null;}if(observer){observer.disconnect();observer=null;}if(port)try{port.disconnect();}catch(_){}port=null;signature="";});
  addEventListener("pageshow",()=>{stopped=false;observe();connect();});
  setInterval(()=>{if(!stopped){connect();send("");}},1000);
  observe();connect();
})();

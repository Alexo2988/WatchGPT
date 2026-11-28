(function(action,dotPath){
  "use strict";
  if(self!==top||location.origin!=="https://chatgpt.com")return null;
  const norm=s=>String(s||"").trim().toLowerCase().replace(/\s+/g," ");
  const start=new Set(["call","start call","start a call","call dot","call your dot","start voice call","voice call","anrufen","anruf starten","sprachanruf starten","dot anrufen"]);
  const end=new Set(["end call","hang up","hangup","leave call","stop call","disconnect call","auflegen","anruf beenden","sprachanruf beenden"]);
  const login=new Set(["log in","sign in","anmelden","einloggen"]);
  const isDot=/^\/dots\/[A-Za-z0-9._~-]{1,256}\/?$/.test(location.pathname);
  const same=isDot&&location.pathname.replace(/\/$/,"")===dotPath;
  const visible=e=>{const r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.display!=="none"&&s.visibility!=="hidden"};
  const buttons=labels=>[...document.querySelectorAll("button,[role=button],a")].filter(b=>visible(b)&&!b.disabled&&b.getAttribute("aria-disabled")!=="true"&&labels.has(norm(b.getAttribute("aria-label")||b.getAttribute("title")||b.textContent)));
  let result="";
  if(action!=="inspect"){
    if(!same)result="WRONG_PAGE";
    else if(action==="dotStart"&&buttons(end).length===1)result="ALREADY_OPEN";
    else if(action==="dotStart"||action==="dotEnd"){
      const choices=buttons(action==="dotStart"?start:end);
      if(choices.length===1){choices[0].click();result="CLICKED"}else result="CONTROL_MISSING";
    }
  }
  const starts=isDot?buttons(start):[],ends=isDot?buttons(end):[];
  let seconds=-1;
  if(ends.length===1){
    let scope=ends[0].parentElement;
    for(let i=0;scope&&i<4&&scope!==document.body;i++,scope=scope.parentElement){
      const timers=[...scope.querySelectorAll("span,div,time")].filter(e=>e.childElementCount===0&&visible(e)&&/^\d{1,2}:\d{2}(?::\d{2})?$/.test((e.textContent||"").trim()));
      if(timers.length===1){seconds=timers[0].textContent.trim().split(":").reduce((n,x)=>n*60+Number(x),0);break}
      if(timers.length>1)break;
    }
  }
  return {kind:"snapshot",result,dotReady:starts.length===1&&ends.length===0,dotOpen:ends.length===1,login:buttons(login).length>0,timerSeconds:seconds};
})

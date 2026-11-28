// Discard presentation resources on only the selected top-level Dot page.
(() => {
  "use strict";
  let port=null,enabled=false,dotPath="",revision=-1,images=0,fonts=0,dirty=false,registered=false;
  const pathOk=p=>typeof p==="string"&&/^\/dots\/[A-Za-z0-9._~-]{1,256}$/.test(p)&&!p.endsWith("/.")&&!p.endsWith("/..");
  const matches=d=>{
    if(!enabled||!d||d.frameId!==0||!(d.type==="image"||d.type==="font"))return false;
    try{
      const doc=new URL(d.documentUrl),resource=new URL(d.url);
      if(doc.origin!=="https://chatgpt.com"||doc.pathname.replace(/\/$/,"")!==dotPath||resource.protocol!=="https:")return false;
      const host=resource.hostname;
      if(host==="oaistatic.com"||host.endsWith(".oaistatic.com")||host==="oaiusercontent.com"||host.endsWith(".oaiusercontent.com"))return true;
      return host==="chatgpt.com"&&/^\/(?:assets\/|_next\/static\/|favicon\.ico$)/.test(resource.pathname);
    }catch(_){return false;}
  };
  try{
    browser.webRequest.onBeforeRequest.addListener(d=>{
      if(!matches(d))return {};
      if(d.type==="image")images++;else fonts++;
      dirty=true;return {cancel:true};
    },{urls:["https://chatgpt.com/*","https://*.oaistatic.com/*","https://*.oaiusercontent.com/*"],types:["image","font"]},["blocking"]);
    registered=true;
  }catch(_){}
  const send=m=>{if(port)try{port.postMessage(m)}catch(_){port=null;enabled=false}};
  const connect=()=>{
    if(port)return;
    try{
      const p=browser.runtime.connectNative("watch8CallOnly");port=p;
      p.onMessage.addListener(m=>{
        if(p!==port||!m||m.kind!=="configure"||!Number.isInteger(m.revision)||m.revision<revision)return;
        revision=m.revision;enabled=registered&&m.enabled===true&&pathOk(m.dotPath);
        dotPath=enabled?m.dotPath:"";images=0;fonts=0;dirty=false;
        send({kind:"configured",revision,enabled,registered});
      });
      p.onDisconnect.addListener(()=>{if(port===p){port=null;enabled=false;dotPath="";}});
      send({kind:"hello",registered});
    }catch(_){port=null;enabled=false;}
  };
  connect();
  setInterval(()=>{connect();if(dirty&&port){dirty=false;send({kind:"counts",revision,images,fonts});}},1000);
})();

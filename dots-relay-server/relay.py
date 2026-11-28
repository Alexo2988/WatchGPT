#!/usr/bin/env python3
"""Private single-user Dot relay. Only the official web UI is driven; no OpenAI tokens
are read. PCM is transient, never written to disk."""
import argparse
import asyncio
import contextlib
import fcntl
import getpass
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import signal
import sys
import time
from urllib.parse import urlsplit

STATE = Path(os.environ.get("DOTS_RELAY_STATE", str(Path.home()/".local/share/chatgpt-dots-relay"))).expanduser().resolve()
CONFIG = STATE/"config.json"
PAIR = STATE/"pair.json"
RATE, FRAME = 16000, 640
SINK_IN, SINK_OUT, SOURCE = "dots_mic_bus", "dots_speaker_bus", "dots_virtual_mic"
MAX_CALL_SECONDS = 7200
DOT_PATTERN = re.compile(r"/dots/[A-Za-z0-9._~-]{1,256}/?")
START_LABELS = ["call","start call","start a call","call dot","call your dot","start voice call","voice call","anrufen","anruf starten","sprachanruf starten","dot anrufen"]
END_LABELS = ["end call","hang up","hangup","leave call","stop call","disconnect call","auflegen","anruf beenden","sprachanruf beenden"]

def ensure_state():
    os.umask(0o077)
    STATE.mkdir(mode=0o700,parents=True,exist_ok=True)
    STATE.chmod(0o700)
    if os.geteuid()==0:
        raise RuntimeError("Run as your unprivileged graphical desktop user, never root.")
    if any(ch.isspace() for ch in str(STATE)):
        raise RuntimeError("Choose a DOTS_RELAY_STATE path without whitespace.")

def canonical_dot(raw):
    try:
        p=urlsplit(raw.strip())
        if p.scheme!="https" or p.netloc!="chatgpt.com" or not DOT_PATTERN.fullmatch(p.path):
            return ""
        path=p.path.rstrip("/")
        if path.endswith(("/.","/..")):
            return ""
        return "https://chatgpt.com"+path
    except ValueError:
        return ""

def atomic_json(path, data):
    tmp=path.with_name(path.name+".tmp")
    with tmp.open("w",encoding="utf-8") as f:
        json.dump(data,f)
    tmp.chmod(0o600)
    tmp.replace(path)

def config():
    c=json.loads(CONFIG.read_text())
    if not canonical_dot(c.get("dot","")) or not re.fullmatch(r"[A-Za-z0-9_-]{43}", c.get("token","")):
        raise RuntimeError("Invalid local configuration")
    return c

@contextlib.contextmanager
def pair_lock():
    with (STATE/"pair.lock").open("a+") as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        try:
            yield
        finally:
            fcntl.flock(f,fcntl.LOCK_UN)

def code_hash(token,code):
    return hmac.new(token.encode(),code.encode(),hashlib.sha256).hexdigest()

def issue_pair(c):
    code=f"{secrets.randbelow(100_000_000):08d}"
    with pair_lock():
        atomic_json(PAIR,{"digest":code_hash(c["token"],code),"expires":time.time()+300,"attempts":0})
    return code

def consume_pair(c,code):
    if not isinstance(code,str) or not re.fullmatch(r"\d{8}",code):
        return False
    with pair_lock():
        try:
            p=json.loads(PAIR.read_text())
        except (OSError,ValueError):
            return False
        if p["expires"]<=time.time() or p["attempts"]>=5:
            PAIR.unlink(missing_ok=True)
            return False
        if hmac.compare_digest(p["digest"],code_hash(c["token"],code)):
            PAIR.unlink(missing_ok=True)
            return True
        p["attempts"]+=1
        atomic_json(PAIR,p)
        return False

def authorized(c,header):
    return isinstance(header,str) and hmac.compare_digest(header,"Bearer "+c["token"])

# Recheck exact origin, path, visible enabled unique controls immediately before each click.
DOM = """({path,action,start,end})=>{
  if(location.origin!=="https://chatgpt.com"||location.pathname.replace(/\\/$/,"")!==path)
    return {start:0,end:0,clicked:false,correct:false};
  const norm=s=>String(s||"").trim().toLowerCase().replace(/\\s+/g," ");
  const a=[],b=[];
  for(const el of document.querySelectorAll("button,[role=button],a")){
    if(el.disabled||el.getAttribute("aria-disabled")==="true")continue;
    const label=norm(el.getAttribute("aria-label")||el.getAttribute("title")||el.textContent);
    const list=start.includes(label)?a:end.includes(label)?b:null;
    if(!list)continue;
    const r=el.getBoundingClientRect(),s=getComputedStyle(el);
    if(r.width>0&&r.height>0&&s.display!=="none"&&s.visibility!=="hidden")list.push(el);
  }
  let clicked=false;
  if(action==="start"&&a.length===1&&b.length===0){a[0].click();clicked=true;}
  if(action==="end"&&b.length===1){b[0].click();clicked=true;}
  return {start:a.length,end:b.length,clicked,correct:true};
}"""

def can_start(status):
    return status.get("correct") is True and status.get("start")==1 and status.get("end")==0

async def terminate(p):
    if p and p.returncode is None:
        with contextlib.suppress(ProcessLookupError):
            p.terminate()
        try:
            await asyncio.wait_for(p.wait(),3)
        except asyncio.TimeoutError:
            with contextlib.suppress(ProcessLookupError):
                p.kill()
            await p.wait()

class PrivateAudio:
    """A distinct PulseAudio daemon, private Unix socket, no physical audio modules.
    Never changes the existing desktop's default sink/source."""
    def __init__(self):
        self.pulse=None
        self.env=None
    async def open(self):
        run=STATE/"audio"
        run.mkdir(mode=0o700,exist_ok=True)
        run.chmod(0o700)
        sock=run/"native"
        if len(os.fsencode(sock))>=104:
            raise RuntimeError("Pulse socket path too long")
        # A server lock prevents two Relay instances from sharing the socket.
        sock.unlink(missing_ok=True)
        env=dict(os.environ,PULSE_RUNTIME_PATH=str(run),PULSE_SERVER="unix:"+str(sock),
                 PULSE_SINK=SINK_OUT,PULSE_SOURCE=SOURCE)
        conf=run/"private.pa"
        conf.write_text(
            "load-module module-native-protocol-unix socket="+str(sock)+" auth-anonymous=1\n"
            "load-module module-null-sink sink_name="+SINK_IN+" rate=48000 channels=1 channel_map=mono\n"
            "load-module module-null-sink sink_name="+SINK_OUT+" rate=48000 channels=1 channel_map=mono\n"
            "load-module module-remap-source master="+SINK_IN+".monitor source_name="+SOURCE+" channels=1 master_channel_map=mono channel_map=mono\n"
            "set-default-sink "+SINK_OUT+"\nset-default-source "+SOURCE+"\n")
        conf.chmod(0o600)
        # Keep browser/audio under the non-root desktop user and no TCP Pulse socket.
        with (run/"pulse.log").open("w") as log:
            self.pulse=await asyncio.create_subprocess_exec("pulseaudio","-n","-F",str(conf),
                "--daemonize=no","--use-pid-file=no","--exit-idle-time=-1","--log-target=stderr",
                env=env,stdout=asyncio.subprocess.DEVNULL,stderr=log)
        self.env=env
        for _ in range(50):
            if self.pulse.returncode is not None:
                break
            if sock.exists():
                try:
                    p=await asyncio.create_subprocess_exec("pactl","get-default-source",env=env,
                        stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.DEVNULL)
                    out,_=await asyncio.wait_for(p.communicate(),2)
                    if p.returncode==0 and out.decode().strip()==SOURCE:
                        return
                except (OSError,asyncio.TimeoutError):
                    pass
            await asyncio.sleep(.2)
        raise RuntimeError("Private PulseAudio failed; check packages, local permissions and audio environment.")
    async def streams(self):
        args=["pacat","--raw","--format=s16le","--rate="+str(RATE),"--channels=1","--latency-msec=40","--process-time-msec=20"]
        up=await asyncio.create_subprocess_exec(*args,"--playback","--device="+SINK_IN,
            env=self.env,stdin=asyncio.subprocess.PIPE,stdout=asyncio.subprocess.DEVNULL,stderr=asyncio.subprocess.DEVNULL)
        try:
            down=await asyncio.create_subprocess_exec(*args,"--record","--device="+SINK_OUT+".monitor",
                env=self.env,stdin=asyncio.subprocess.DEVNULL,stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.DEVNULL)
        except BaseException:
            await terminate(up)
            raise
        return up,down
    async def close(self):
        await terminate(self.pulse)

class Relay:
    def __init__(self,c,audio):
        self.c=c;self.audio=audio;self.context=None;self.page=None
        self.active=False;self.browser_lock=asyncio.Lock()
        self.path=urlsplit(c["dot"]).path
    async def open(self,pw):
        # Dedicated profile; never attach to or copy the existing Firefox profile.
        self.context=await pw.chromium.launch_persistent_context(
            str(STATE/"browser"),headless=False,chromium_sandbox=True,env=self.audio.env,
            accept_downloads=False)
        self.page=self.context.pages[0] if self.context.pages else await self.context.new_page()
        await self.context.clear_permissions()
        await self.open_dot()
    async def open_dot(self):
        if not self.page or self.page.is_closed():
            self.page=await self.context.new_page()
        try:
            await self.page.goto(self.c["dot"],wait_until="domcontentloaded",timeout=30000)
        except Exception:
            # Leave visible login/error state intact for manual recovery.
            print("Dot page not ready yet; inspect the dedicated browser.",flush=True)
    async def controls(self,action="inspect"):
        if not self.page or self.page.is_closed():
            return {"correct":False,"start":0,"end":0,"clicked":False}
        try:
            return await asyncio.wait_for(self.page.evaluate(DOM,{"path":self.path,"action":action,"start":START_LABELS,"end":END_LABELS}),3)
        except Exception:
            return {"correct":False,"start":0,"end":0,"clicked":False}
    async def reset_call(self):
        # Always destroy the call document even if the UI hang-up is missing.
        # The browser process and persistent profile remain warm.
        async with self.browser_lock:
            try:
                await self.controls("end")
            finally:
                with contextlib.suppress(Exception):
                    await self.context.clear_permissions()
                old=self.page
                # Preserve the browser process by opening its replacement before closing its last tab.
                self.page=await self.context.new_page()
                if old and not old.is_closed():
                    with contextlib.suppress(Exception):
                        await asyncio.wait_for(old.close(),5)
                if old and not old.is_closed():
                    await self.context.close()
                    raise RuntimeError("Call document could not be closed")
                await self.open_dot()

async def serve(c,port):
    from aiohttp import web,WSMsgType
    from playwright.async_api import async_playwright
    audio=PrivateAudio()
    runner=None
    try:
        await audio.open()
        async with async_playwright() as pw:
            relay=Relay(c,audio)
            await relay.open(pw)
            async def health(_):
                return web.json_response({"service":"chatgpt-dots-relay","protocol":1})
            async def pair(req):
                try:
                    body=await req.json()
                    good=consume_pair(c,body.get("code")) if isinstance(body,dict) else False
                except Exception:
                    good=False
                if not good:
                    return web.json_response({"error":"Pairing invalid or expired"},status=403)
                return web.json_response({"token":c["token"],"protocol":1},headers={"Cache-Control":"no-store"})
            async def status(req):
                if not authorized(c,req.headers.get("Authorization")):
                    raise web.HTTPUnauthorized()
                if relay.active:
                    return web.json_response({"state":"busy"})
                s=await relay.controls()
                return web.json_response({"state":"ready" if can_start(s) else "not_ready"})
            async def call(req):
                if not authorized(c,req.headers.get("Authorization")):
                    raise web.HTTPUnauthorized()
                if relay.active:
                    raise web.HTTPConflict(text="Relay busy")
                relay.active=True
                ws=web.WebSocketResponse(heartbeat=5,receive_timeout=12,max_msg_size=2048,compress=False)
                up=down=None;attempted=False;tasks=[]
                async def state(name,reason=None):
                    payload={"state":name}
                    if reason:payload["reason"]=reason
                    if not ws.closed:
                        await asyncio.wait_for(ws.send_json(payload),2)
                try:
                    await ws.prepare(req)
                    first=await ws.receive(timeout=5)
                    if first.type!=WSMsgType.TEXT or first.data!="start":
                        await state("error","invalid_start")
                        return ws
                    if not can_start(await relay.controls()):
                        await state("error","dot_not_ready")
                        return ws
                    await state("connecting")
                    # Abort if the client disconnected during the browser readiness check.
                    if ws.closed:return ws
                    up,down=await relay.audio.streams()
                    up.stdin.transport.set_write_buffer_limits(high=FRAME*8,low=FRAME*2)
                    attempted=True
                    await relay.context.grant_permissions(["microphone"],origin="https://chatgpt.com")
                    if not (await relay.controls("start")).get("clicked"):
                        await state("error","call_control_missing")
                        return ws
                    await state("media")
                    async def receive():
                        async for msg in ws:
                            if msg.type==WSMsgType.TEXT and msg.data=="end":
                                return
                            if msg.type!=WSMsgType.BINARY or len(msg.data)!=FRAME:
                                raise RuntimeError("invalid_audio_frame")
                            up.stdin.write(msg.data)
                            await asyncio.wait_for(up.stdin.drain(),1)
                    async def send():
                        while True:
                            frame=await down.stdout.readexactly(FRAME)
                            await asyncio.wait_for(ws.send_bytes(frame),1)
                    async def monitor():
                        start=time.monotonic();seen=False;missing=0
                        while time.monotonic()-start<MAX_CALL_SECONDS:
                            if up.returncode is not None or down.returncode is not None:
                                raise RuntimeError("audio_device_failed")
                            s=await relay.controls()
                            if not s.get("correct"):
                                raise RuntimeError("dot_page_changed")
                            if s.get("end")==1:
                                missing=0
                                if not seen:
                                    seen=True
                                    await state("active")
                            elif seen:
                                missing+=1
                                if missing>=3:
                                    return
                            elif time.monotonic()-start>30:
                                raise RuntimeError("call_not_confirmed")
                            await asyncio.sleep(.5)
                    tasks=[asyncio.create_task(f()) for f in (receive,send,monitor)]
                    done,_=await asyncio.wait(tasks,return_when=asyncio.FIRST_COMPLETED)
                    for t in done:
                        if not t.cancelled() and t.exception():
                            raise t.exception()
                    await state("ended")
                except asyncio.CancelledError:
                    raise
                except Exception as e:
                    # Do not log request/Playwright error details (could include private URI).
                    print("Call stopped:",type(e).__name__,flush=True)
                    with contextlib.suppress(Exception):
                        await state("error","relay_or_audio_failure")
                finally:
                    for t in tasks:t.cancel()
                    if tasks:await asyncio.gather(*tasks,return_exceptions=True)
                    await terminate(up)
                    await terminate(down)
                    if attempted:
                        try:
                            await relay.reset_call()
                        except Exception:
                            print("Browser reset failed; restart relay before next call.",flush=True)
                            with contextlib.suppress(Exception):await relay.context.close()
                    relay.active=False
                    with contextlib.suppress(Exception):
                        await ws.close()
                return ws
            app=web.Application(client_max_size=1024)
            app.add_routes([web.get("/healthz",health),web.post("/v1/pair",pair),web.get("/v1/status",status),web.get("/v1/call",call)])
            runner=web.AppRunner(app,access_log=None,shutdown_timeout=8)
            await runner.setup()
            site=web.TCPSite(runner,"127.0.0.1",port)
            await site.start()
            print(f"Relay listening only on 127.0.0.1:{port}. Sign in to the dedicated browser and open your Dot.",flush=True)
            stop=asyncio.Event()
            loop=asyncio.get_running_loop()
            for s in (signal.SIGTERM,signal.SIGINT):
                loop.add_signal_handler(s,stop.set)
            await stop.wait()
            await runner.cleanup()
            runner=None
            with contextlib.suppress(Exception):
                await relay.context.close()
    finally:
        if runner is not None:await runner.cleanup()
        await audio.close()

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("command",choices=["init","pair","serve","rotate-token"])
    parser.add_argument("--port",type=int,default=8765)
    a=parser.parse_args()
    ensure_state()
    if a.command=="init":
        if CONFIG.exists():
            print("Config exists. No changes.")
            return
        dot=canonical_dot(getpass.getpass("Personal ChatGPT Dot URL (hidden): "))
        if not dot:raise SystemExit("Expected https://chatgpt.com/dots/<id>")
        atomic_json(CONFIG,{"dot":dot,"token":secrets.token_urlsafe(32)})
        print("Private config created. Dot link is never printed.")
    elif a.command=="pair":
        print("One-time pairing code (5 min, 5 attempts):",issue_pair(config()))
    elif a.command=="rotate-token":
        c=config();c["token"]=secrets.token_urlsafe(32)
        with pair_lock():
            atomic_json(CONFIG,c);PAIR.unlink(missing_ok=True)
        print("Token rotated. Restart relay to revoke old token, then pair watch again.")
    else:
        if not 1024<=a.port<=65535:raise SystemExit("Invalid port")
        with (STATE/"server.lock").open("a+") as lock:
            try:fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
            except BlockingIOError:raise SystemExit("Relay already running.")
            asyncio.run(serve(config(),a.port))
if __name__=="__main__":
    main()

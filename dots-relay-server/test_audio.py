"""Opt-in real PulseAudio routing test with synthetic audio only; no ChatGPT."""
import asyncio,contextlib,math,struct,tempfile
from pathlib import Path
import relay

async def main():
    with tempfile.TemporaryDirectory(prefix="dots-") as directory:
        relay.STATE=Path(directory)
        audio=relay.PrivateAudio()
        processes=[]
        try:
            await audio.open()
            args=["pacat","--raw","--format=s16le","--rate=16000","--channels=1","--latency-msec=40","--process-time-msec=20"]
            async def sink(name):
                p=await asyncio.create_subprocess_exec(*args,"--playback","--device="+name,env=audio.env,
                    stdin=asyncio.subprocess.PIPE,stdout=asyncio.subprocess.DEVNULL,stderr=asyncio.subprocess.DEVNULL)
                processes.append(p);return p
            async def source(name):
                p=await asyncio.create_subprocess_exec(*args,"--record","--device="+name,env=audio.env,
                    stdout=asyncio.subprocess.PIPE,stderr=asyncio.subprocess.DEVNULL)
                processes.append(p);return p
            tone=struct.pack("<320h",*[int(12000*math.sin(2*math.pi*400*i/16000)) for i in range(320)])
            for a,b in [(relay.SINK_IN,relay.SOURCE),(relay.SINK_OUT,relay.SINK_OUT+".monitor")]:
                out=await sink(a);inp=await source(b)
                async def write():
                    for _ in range(100):
                        out.stdin.write(tone);await out.stdin.drain();await asyncio.sleep(.02)
                async def read():
                    for _ in range(150):
                        data=await inp.stdout.readexactly(relay.FRAME)
                        if max(abs(x) for x in struct.unpack("<320h",data))>3000:return True
                    return False
                task=asyncio.create_task(write())
                try:
                    assert await asyncio.wait_for(read(),5),f"No tone on {b}"
                    print("Verified isolated PCM route:",a,"->",b)
                finally:
                    task.cancel();await asyncio.gather(task,return_exceptions=True)
                    await relay.terminate(out);await relay.terminate(inp)
        except Exception:
            log=relay.STATE/"audio/pulse.log"
            if log.exists():print(log.read_text()[-4000:])
            raise
        finally:
            for p in processes:await relay.terminate(p)
            await audio.close()
if __name__=="__main__":asyncio.run(main())

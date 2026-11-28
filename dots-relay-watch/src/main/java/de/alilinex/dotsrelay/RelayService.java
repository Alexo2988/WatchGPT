package de.alilinex.dotsrelay;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.*;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import okio.ByteString;
import org.json.JSONObject;

/** Single explicit foreground call. No automatic reconnect or idle microphone. */
public final class RelayService extends Service {
    static final String START="de.alilinex.dotsrelay.START",END="de.alilinex.dotsrelay.END";
    static final String CHANNEL="dots_relay_calls_v1";
    private static final int NOTICE=310;
    static final class Snapshot {
        final String phase,text;final boolean busy;
        Snapshot(String phase,String text,boolean busy){this.phase=phase;this.text=text;this.busy=busy;}
    }
    private static volatile Snapshot snapshot=new Snapshot("IDLE","Bereit",false);
    static Snapshot snapshot(){return snapshot;}
    static void idle(String text){if(!snapshot.busy)snapshot=new Snapshot("IDLE",text,false);}
    static void channel(Context c){
        NotificationChannel n=new NotificationChannel(CHANNEL,"Dot-Anrufe",NotificationManager.IMPORTANCE_LOW);
        n.setSound(null,null);n.enableVibration(false);n.setShowBadge(false);
        c.getSystemService(NotificationManager.class).createNotificationChannel(n);
    }
    static boolean canNotify(Context c){
        channel(c);NotificationManager n=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);
        return n.areNotificationsEnabled()&&ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(0,TimeUnit.MILLISECONDS).pingInterval(5,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
    private volatile WebSocket socket;
    private volatile boolean running,media;
    private volatile int generation;
    private boolean foreground;
    private PowerManager.WakeLock wake;
    private AudioRecord record;
    private AudioTrack track;
    private AcousticEchoCanceler aec;
    private NoiseSuppressor ns;
    private AudioManager manager;
    private AudioFocusRequest focus;
    private int oldMode=AudioManager.MODE_NORMAL;
    private boolean modeChanged;
    private Thread capture,playback;
    private final LinkedBlockingDeque<byte[]> incoming=new LinkedBlockingDeque<>(RelayProtocol.MAX_QUEUE);
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null){stopSelfResult(id);return START_NOT_STICKY;}
        if(END.equals(intent.getAction())){finish("IDLE","Anruf beendet");return START_NOT_STICKY;}
        if(!START.equals(intent.getAction())){if(!running)stopSelfResult(id);return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        try{
            channel(this);
            snapshot=new Snapshot("CONNECTING","Relay verbinden …",true);
            startForeground(NOTICE,notice(snapshot.text),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE|ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            foreground=true;
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!canNotify(this)){
                finish("ERROR","Mikrofon und Meldungen erlauben");return START_NOT_STICKY;
            }
            PairStore.Config config=PairStore.load(this);
            if(config==null){finish("ERROR","Zuerst koppeln");return START_NOT_STICKY;}
            running=true;final int g=++generation;
            PowerManager power=getSystemService(PowerManager.class);
            wake=power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DotsRelay:ActiveCall");
            wake.setReferenceCounted(false);wake.acquire(7_500_000L);
            Request req=new Request.Builder().url(config.base+"/v1/call")
                .header("Authorization","Bearer "+config.token).build();
            socket=client.newWebSocket(req,new WebSocketListener(){
                @Override public void onOpen(WebSocket w,Response response){
                    if(!current(g)){w.cancel();return;}
                    if(!w.send("start"))fail(g,"Verbindungsaufbau fehlgeschlagen");
                }
                @Override public void onMessage(WebSocket w,String message){
                    main.post(()->{if(current(g))stateMessage(g,message);});
                }
                @Override public void onMessage(WebSocket w,ByteString bytes){
                    if(!current(g)||!media||bytes.size()!=RelayProtocol.FRAME_BYTES)return;
                    byte[] data=bytes.toByteArray();
                    if(!incoming.offerLast(data)){incoming.pollFirst();incoming.offerLast(data);}
                }
                @Override public void onClosing(WebSocket w,int code,String reason){w.close(1000,null);fail(g,"Relay getrennt");}
                @Override public void onClosed(WebSocket w,int code,String reason){fail(g,"Relay getrennt");}
                @Override public void onFailure(WebSocket w,Throwable t,Response r){
                    String why=r!=null&&r.code()==401?"Kopplung ungültig":r!=null&&r.code()==409?"Relay ist beschäftigt":"Relay nicht erreichbar";
                    fail(g,why);
                }
            });
            main.postDelayed(()->{if(current(g)&&!"ACTIVE".equals(snapshot.phase))finish("ERROR","Anruf nicht bestätigt");},45000);
        }catch(Exception|LinkageError e){finish("ERROR","Anrufdienst nicht verfügbar");}
        return START_NOT_STICKY;
    }
    private boolean current(int g){return running&&generation==g;}
    private void fail(int g,String message){main.post(()->{if(current(g))finish("ERROR",message);});}
    private void state(String p,String t){
        if(snapshot.phase.equals(p)&&snapshot.text.equals(t))return;
        snapshot=new Snapshot(p,t,true);
        if(foreground)getSystemService(NotificationManager.class).notify(NOTICE,notice(t));
    }
    private void stateMessage(int g,String message){
        try{
            JSONObject o=new JSONObject(message);String s=o.optString("state");
            switch(s){
                case "connecting":state("CONNECTING","Dot wird angerufen …");break;
                case "media":
                    if(!media){startAudio(g);state("CONNECTING","Audio verbindet …");}
                    break;
                case "active":
                    if(media)state("ACTIVE","Anruf läuft");
                    else finish("ERROR","Audio nicht gestartet");
                    break;
                case "ended":finish("IDLE","Anruf beendet");break;
                case "error":
                    String reason=o.optString("reason");
                    finish("ERROR","dot_not_ready".equals(reason)?"Dot am VPS öffnen / anmelden":
                        "call_control_missing".equals(reason)?"Anruftaste nicht gefunden":"Relay-/Audiofehler");
                    break;
                default:break;
            }
        }catch(Exception e){finish("ERROR","Audio oder Relay-Protokoll fehlerhaft");}
    }
    private void startAudio(int g){
        manager=getSystemService(AudioManager.class);oldMode=manager.getMode();
        AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)fail(g,"Audio unterbrochen");},main).build();
        if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IllegalStateException();
        manager.setMode(AudioManager.MODE_IN_COMMUNICATION);modeChanged=true;
        if(Build.VERSION.SDK_INT>=31){
            AudioDeviceInfo selected=manager.getCommunicationDevice();
            boolean external=selected!=null&&(selected.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||selected.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET||selected.getType()==AudioDeviceInfo.TYPE_WIRED_HEADSET);
            if(!external)for(AudioDeviceInfo d:manager.getAvailableCommunicationDevices()){
                if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER){manager.setCommunicationDevice(d);break;}
            }
        }
        int rate=RelayProtocol.RATE,frame=RelayProtocol.FRAME_BYTES;
        int mic=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        int speaker=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(mic<=0||speaker<=0)throw new IllegalStateException("PCM format unavailable");
        record=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()).setBufferSizeInBytes(Math.max(mic,frame*4)).build();
        track=new AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(Math.max(speaker,frame*5))
            .setTransferMode(AudioTrack.MODE_STREAM).build();
        if(record.getState()!=AudioRecord.STATE_INITIALIZED||track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException();
        try{if(AcousticEchoCanceler.isAvailable()){aec=AcousticEchoCanceler.create(record.getAudioSessionId());if(aec!=null)aec.setEnabled(true);}}catch(RuntimeException ignored){}
        try{if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(record.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}}catch(RuntimeException ignored){}
        incoming.clear();record.startRecording();track.play();media=true;
        final AudioRecord r=record;final AudioTrack t=track;
        capture=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            byte[] buffer=new byte[frame];
            try{
                while(current(g)&&media){
                    int offset=0;
                    while(offset<frame&&current(g)&&media){
                        int n=r.read(buffer,offset,frame-offset,AudioRecord.READ_BLOCKING);
                        if(n<=0)throw new IllegalStateException();offset+=n;
                    }
                    if(offset!=frame||!current(g)||!media)break;
                    WebSocket w=socket;
                    if(w==null||w.queueSize()>frame*25||!w.send(ByteString.of(buffer)))throw new IllegalStateException();
                }
            }catch(Exception e){if(current(g))fail(g,"Mikrofon / Netzwerk unterbrochen");}
        },"dots-mic");
        playback=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            try{
                while(current(g)&&media){
                    byte[] data=incoming.poll(500,TimeUnit.MILLISECONDS);
                    if(data==null)continue;
                    int at=0;
                    while(at<data.length&&current(g)&&media){
                        int n=t.write(data,at,data.length-at,AudioTrack.WRITE_BLOCKING);
                        if(n<=0)throw new IllegalStateException();at+=n;
                    }
                }
            }catch(Exception e){if(current(g))fail(g,"Lautsprecher unterbrochen");}
        },"dots-speaker");
        capture.start();playback.start();
    }
    private void closeAudio(){
        media=false;incoming.clear();
        if(record!=null){try{record.stop();}catch(RuntimeException ignored){}}
        if(track!=null){try{track.pause();track.flush();track.stop();}catch(RuntimeException ignored){}}
        if(capture!=null)capture.interrupt();if(playback!=null)playback.interrupt();
        for(Thread t:new Thread[]{capture,playback})if(t!=null){
            try{t.join(200);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        }
        if(aec!=null){aec.release();aec=null;}if(ns!=null){ns.release();ns=null;}
        if(record!=null){record.release();record=null;}if(track!=null){track.release();track=null;}
        capture=null;playback=null;
        if(manager!=null){
            try{if(Build.VERSION.SDK_INT>=31&&modeChanged)manager.clearCommunicationDevice();if(modeChanged)manager.setMode(oldMode);if(focus!=null)manager.abandonAudioFocusRequest(focus);}catch(RuntimeException ignored){}
        }
        manager=null;focus=null;modeChanged=false;
    }
    private void finish(String p,String text){
        running=false;generation++;
        WebSocket w=socket;socket=null;
        try{closeAudio();}catch(RuntimeException ignored){}
        if(w!=null){try{w.send("end");w.close(1000,null);}catch(RuntimeException ignored){}main.postDelayed(w::cancel,2000);}
        if(wake!=null){try{if(wake.isHeld())wake.release();}catch(RuntimeException ignored){}wake=null;}
        snapshot=new Snapshot(p,text,false);
        if(foreground){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;}
        stopSelf();
    }
    private Notification notice(String text){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent end=PendingIntent.getService(this,2,new Intent(this,RelayService.class).setAction(END),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("ChatGPT Dots").setContentText(text).setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Auflegen",end).build()).build();
    }
    @Override public void onDestroy(){
        if(running||foreground)finish("IDLE","Anruf beendet");
        client.dispatcher().executorService().shutdown();client.connectionPool().evictAll();super.onDestroy();
    }
}

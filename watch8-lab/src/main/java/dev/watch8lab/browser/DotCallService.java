package dev.watch8lab.browser;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import androidx.wear.ongoing.OngoingActivity;

/** Visible, user-started foreground call. Never restarts a call on process death. */
public final class DotCallService extends Service {
    static final String START="dev.watch8lab.browser.callonly.call.START", END="dev.watch8lab.browser.callonly.call.END";
    static final String SHOW="dev.watch8lab.browser.callonly.call.SHOW", TOKEN="callToken";
    static final String CHANNEL="dot_calls_v1";
    private static final int NOTICE=601;
    private DotCallController controller;
    private long token;
    private PowerManager.WakeLock wake;
    private boolean promoted;
    private String lastText="";
    private long lastWhen;

    static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
    static void ensureChannel(Context c){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Dot-Anrufe",NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Laufende Dot-Sprachgespräche und Auflegen");
        channel.setSound(null,null);channel.enableVibration(false);channel.setShowBadge(false);
        manager(c).createNotificationChannel(channel);
    }
    static boolean canNotify(Context c){
        ensureChannel(c);NotificationManager m=manager(c);
        NotificationChannel ch=m.getNotificationChannel(CHANNEL);
        return m.areNotificationsEnabled()&&ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    @Override public void onCreate(){super.onCreate();controller=DotCallController.get(this);ensureChannel(this);}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelfResult(startId);return START_NOT_STICKY;}
        long id=intent.getLongExtra(TOKEN,0);
        if(END.equals(intent.getAction())){
            controller.hangUp(id);
            if(!promoted)stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if(!START.equals(intent.getAction())){if(!promoted)stopSelfResult(startId);return START_NOT_STICKY;}
        if(!controller.matches(id)){
            // A cancellation can race the initial service delivery. Satisfy the foreground start contract and stop.
            if(!promoted){
                try{startForeground(NOTICE,notice(id,"Anruf beendet",0),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);}
                catch(RuntimeException ignored){}
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelfResult(startId);
            }
            return START_NOT_STICKY;
        }
        token=id;
        try{
            if(!canNotify(this))throw new SecurityException("Call notification disabled");
            startForeground(NOTICE,notice(token,controller.callText(),0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE|ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            promoted=true;
            PowerManager pm=getSystemService(PowerManager.class);
            wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DotsLab:ActiveCall");
            wake.setReferenceCounted(false);wake.acquire();
            controller.serviceReady(this,token);
        }catch(RuntimeException failed){
            controller.serviceFailed(id);stopSelfResult(startId);
        }
        return START_NOT_STICKY;
    }
    private Notification notice(long id,String message,long started){
        Intent open=new Intent(this,BrowserActivity.class).setAction(SHOW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent show=PendingIntent.getActivity(this,(int)(id*2),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent end=new Intent(this,DotCallService.class).setAction(END).putExtra(TOKEN,id);
        PendingIntent hang=PendingIntent.getService(this,(int)(id*2+1),end,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b=new NotificationCompat.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_call_notification)
            .setContentTitle("Dot-Anruf").setContentText(message).setContentIntent(show).setOngoing(true)
            .setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_CALL).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setLocalOnly(true).setShowWhen(started>0).setUsesChronometer(started>0)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_call_notification,"Auflegen",hang)
            .addAction(R.drawable.ic_call_notification,"Zum Anruf",show);
        if(started>0)b.setWhen(started);
        try{
            OngoingActivity activity=new OngoingActivity.Builder(this,NOTICE,b)
                .setStaticIcon(R.drawable.ic_call_notification).setTouchIntent(show)
                .setCategory(NotificationCompat.CATEGORY_CALL).build();
            activity.apply(this);
        }catch(RuntimeException ignored){
            // Notification still works if the watch-face integration is unavailable.
        }
        return b.build();
    }
    void refresh(long id,String message,long started){
        if(!promoted||id!=token||(lastText.equals(message)&&lastWhen==started))return;
        lastText=message;lastWhen=started;
        try{manager(this).notify(NOTICE,notice(id,message,started));}catch(RuntimeException ignored){}
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        promoted=false;
        if(wake!=null&&wake.isHeld())wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        if(controller!=null)controller.serviceDestroyed(this,token);
        super.onDestroy();
    }
}

package dev.m0nkeypantz.ellawearlive.wear;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.wear.ongoing.OngoingActivity;

/** Keeps an explicitly started foreground voice task alive during wrist-down ambient mode. */
public final class WatchVoiceService extends Service {
    private static final String CHANNEL = "ella_voice", START = "dev.m0nkeypantz.ellawearlive.VOICE_ACTIVE";
    private static final int ID = 4107;
    private static volatile boolean running;
    static boolean start(Context context) {
        // Only called by the visible activity after a voice request. Starting normally then promoting in
        // onStartCommand also permits an immediate cancel before service creation without an FGS timeout.
        try { context.startService(new Intent(context, WatchVoiceService.class).setAction(START)); return true; }
        catch (RuntimeException unavailable) { return false; }
    }
    static void stop(Context context) { context.stopService(new Intent(context, WatchVoiceService.class)); }
    static boolean diagnosticRunning() { return running; }
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Voice conversation", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Return quickly to an active WatchGPT conversation"); channel.setSound(null, null); channel.enableVibration(false);
        manager.createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !START.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent touch = PendingIntent.getActivity(this, ID, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_voice).setContentTitle("WatchGPT").setContentText("Voice conversation")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(touch)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        new OngoingActivity.Builder(this, ID, notification).setStaticIcon(R.drawable.ic_voice).setTouchIntent(touch).build().apply(this);
        try {
            startForeground(ID, notification.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); running = true;
        } catch (RuntimeException unavailable) { running = false; stopSelf(); }
        return START_NOT_STICKY;
    }
    @Override public void onTaskRemoved(Intent rootIntent) { stopSelf(); }
    @Override public void onDestroy() { running = false; stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}

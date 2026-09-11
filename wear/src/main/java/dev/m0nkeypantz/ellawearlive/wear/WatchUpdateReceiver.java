package dev.m0nkeypantz.ellawearlive.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Only reached through our explicit PackageInstaller PendingIntent. */
public final class WatchUpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        PendingResult pending = goAsync();
        WatchUpdateManager.get(context).installResult(intent, pending::finish);
    }
}

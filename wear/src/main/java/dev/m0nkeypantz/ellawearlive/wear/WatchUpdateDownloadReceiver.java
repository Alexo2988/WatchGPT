package dev.m0nkeypantz.ellawearlive.wear;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** No broadcast data is trusted; completion is queried from DownloadManager. */
public final class WatchUpdateDownloadReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) WatchUpdateManager.get(context).refresh();
    }
}

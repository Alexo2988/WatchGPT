package dev.m0nkeypantz.ellawearlive.wear;

import android.content.Context;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;

/** One engine per process; its private app profile keeps the user's on-watch sign-in. */
final class WatchBrowser {
    private static GeckoRuntime runtime;
    static synchronized GeckoRuntime get(Context context) {
        if (runtime == null) runtime = GeckoRuntime.create(context.getApplicationContext(),
            new GeckoRuntimeSettings.Builder().javaScriptEnabled(true)
                .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                .remoteDebuggingEnabled(false).consoleOutput(false).build());
        return runtime;
    }
    private WatchBrowser() {}
}

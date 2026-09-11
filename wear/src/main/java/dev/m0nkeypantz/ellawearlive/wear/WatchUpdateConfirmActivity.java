package dev.m0nkeypantz.ellawearlive.wear;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/** Non-exported target of our immutable system-held confirmation PendingIntent. */
public final class WatchUpdateConfirmActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int expected = getSharedPreferences("watch_updates", MODE_PRIVATE).getInt("session_id", -1);
        if (expected >= 0 && expected == getIntent().getIntExtra("session_id", -2)) {
            Intent confirm = Build.VERSION.SDK_INT >= 33 ? getIntent().getParcelableExtra("confirmation", Intent.class) : getIntent().getParcelableExtra("confirmation");
            if (confirm != null) try { startActivity(confirm); } catch (RuntimeException unavailable) { /* The update screen retains its retry/cancel controls. */ }
        }
        finish();
    }
}

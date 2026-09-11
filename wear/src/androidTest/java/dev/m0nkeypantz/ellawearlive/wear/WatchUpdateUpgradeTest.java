package dev.m0nkeypantz.ellawearlive.wear;

import android.content.Context;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Explicit opt-in release integration. Stage on a predecessor build; install through watch UI after this test exits. */
@RunWith(AndroidJUnit4.class)
public class WatchUpdateUpgradeTest {
    @Rule public ActivityTestRule<WatchUpdatesActivity> activity = new ActivityTestRule<>(WatchUpdatesActivity.class);
    @Test public void downloadPublishedUpgradeAndPreserveCanary() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("ellaUpdateIntegration")));
        Context app = activity.getActivity(); WatchUpdateManager manager = WatchUpdateManager.get(app);
        long target = Long.parseLong(InstrumentationRegistry.getArguments().getString("targetVersion", "8"));
        assertTrue("Requires an older installed build", manager.installedCode() < target);
        app.getSharedPreferences("update_verification_canary", Context.MODE_PRIVATE).edit().putString("value", "preserve-during-upgrade").commit();
        long until = SystemClock.elapsedRealtime() + 45000;
        manager.check(true);
        while (SystemClock.elapsedRealtime() < until && !manager.snapshot().available()) SystemClock.sleep(250);
        assertTrue(manager.snapshot().message(), manager.snapshot().available()); manager.download();
        until = SystemClock.elapsedRealtime() + 10 * 60 * 1000L;
        while (SystemClock.elapsedRealtime() < until) {
            manager.refresh(); WatchUpdateManager.Snapshot s = manager.snapshot();
            // Publication of AVAILABLE can precede the check worker clearing its busy flag.
            if (s.state() == WatchUpdateManager.State.AVAILABLE) manager.download();
            if (s.state() == WatchUpdateManager.State.READY) return;
            if (s.state() == WatchUpdateManager.State.ERROR) fail(s.message());
            SystemClock.sleep(1000);
        }
        fail("Published update did not become ready: " + manager.snapshot().message());
    }
    @Test public void installedUpgradeKeepsPrivateAppData() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("ellaUpdateIntegration")));
        Context app = activity.getActivity(); WatchUpdateManager manager = WatchUpdateManager.get(app);
        assertEquals(Long.parseLong(InstrumentationRegistry.getArguments().getString("targetVersion", "8")), manager.installedCode());
        assertEquals("preserve-during-upgrade", app.getSharedPreferences("update_verification_canary", Context.MODE_PRIVATE).getString("value", ""));
    }
}

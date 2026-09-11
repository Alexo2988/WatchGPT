package dev.m0nkeypantz.ellawearlive.wear;

import android.Manifest;
import android.content.Context;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Synthetic account state, real native taps. No account or remote conversation is created. */
@RunWith(AndroidJUnit4.class)
public class WatchOrbInteractionTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    private void ui(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }

    @Test public void orbAloneStartsCancelsEndsAndOpensSettingsOnHold() throws Exception {
        MainActivity app = activity.getActivity();
        var monitor = InstrumentationRegistry.getInstrumentation().addMonitor(WatchUpdatesActivity.class.getName(), null, false);
        boolean previousHint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(app.getPackageName(), Manifest.permission.RECORD_AUDIO);
        if (android.os.Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        try {
            ui(() -> {
                try {
                    closeBrowser(app);
                    app.acceptSnapshot(state("READY", false));
                    assertTrue(app.diagnosticOrbVisible());
                    assertFalse(app.diagnosticVoiceRequested());
                    assertTrue(app.diagnosticOrb().isClickable());
                    ViewGroup screen = (ViewGroup) app.diagnosticOrb().getParent();
                    assertEquals("The main screen has clock, orb, and activity text", 3, screen.getChildCount());
                    assertTrue(screen.getChildAt(0) instanceof TextView);
                    assertFalse("Clock is populated", app.diagnosticClock().isEmpty());
                    assertSame(app.diagnosticOrb(), screen.getChildAt(1));
                    assertTrue(screen.getChildAt(2) instanceof TextView);
                    assertFalse(screen.getChildAt(2) instanceof Button);
                    assertTrue("Small activity text", ((TextView) screen.getChildAt(2)).getTextSize() / app.getResources().getDisplayMetrics().scaledDensity <= 13);
                    assertEquals("Idle orb allows the system to dim", 0, app.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                    assertTrue("First tap is handled", app.diagnosticOrb().performClick());
                    assertTrue("Tap requests a connection even while the browser is preparing", app.diagnosticVoiceRequested());
                    assertEquals("Connecting", app.diagnosticVoiceTitle());
                    assertTrue("Connecting remains tappable", app.diagnosticOrb().isClickable());
                    assertTrue("Accessibility describes the stop action", app.diagnosticOrb().getContentDescription().toString().startsWith("End voice"));
                    app.diagnosticOrb().performClick();
                    assertFalse("Second tap cancels the pending call", app.diagnosticVoiceRequested());
                    closeBrowser(app); // Cancel the normal post-call page reload before its asynchronous open.
                    app.acceptSnapshot(state("READY", false));
                    assertFalse("A later READY event cannot resurrect a cancelled request", app.diagnosticVoiceRequested());

                    app.diagnosticOrb().performClick();
                    app.acceptSnapshot(state("VOICE_OPEN", true));
                    app.acceptAudioLevels(new JSONObject().put("inputLevel", 0).put("outputLevel", .3).put("meterAgeMs", 0));
                    assertEquals("Speaking", app.diagnosticVoiceTitle());
                    app.diagnosticOrb().performClick();
                    assertFalse("Tap ends active speech", app.diagnosticVoiceRequested());
                    assertEquals("End clears output immediately", 0, app.diagnosticOutputLevel(), 0);
                    closeBrowser(app);
                    app.acceptSnapshot(state("READY", false));

                    assertTrue("Holding the orb is consumed", app.diagnosticOrb().performLongClick());
                    assertFalse("Holding does not start a call", app.diagnosticVoiceRequested());
                } catch (Exception error) { throw new AssertionError(error); }
            });
            android.app.Activity settings = monitor.waitForActivityWithTimeout(5000);
            assertNotNull("Account and updates remain accessible without a main-screen button", settings);
            ui(settings::finish);
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(monitor);
            app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", previousHint).commit();
            activity.finishActivity();
        }
    }

    private static void closeBrowser(MainActivity app) throws Exception {
        var method = MainActivity.class.getDeclaredMethod("closeBrowser"); method.setAccessible(true); method.invoke(app);
    }
    private static JSONObject state(String state, boolean connected) throws Exception {
        return new JSONObject().put("state", state).put("authState", "SIGNED_IN")
            .put("authExpiresAt", System.currentTimeMillis() + 60000).put("observerReady", true)
            .put("connected", connected).put("visible", true).put("webActivity", "NONE");
    }
}

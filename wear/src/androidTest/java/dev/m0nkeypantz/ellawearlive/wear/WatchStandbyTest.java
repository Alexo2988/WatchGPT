package dev.m0nkeypantz.ellawearlive.wear;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.WindowManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Synthetic account/ambient events only; closes the real browser before manipulating or capturing UI. */
@RunWith(AndroidJUnit4.class)
public class WatchStandbyTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    private void ui(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }
    private static void close(MainActivity app) throws Exception {
        var method = MainActivity.class.getDeclaredMethod("closeBrowser"); method.setAccessible(true); method.invoke(app);
    }
    private static JSONObject account(String auth) throws Exception {
        return new JSONObject().put("state", "SIGNED_IN".equals(auth) ? "READY" : "SIGN_IN").put("authState", auth)
            .put("authExpiresAt", "SIGNED_IN".equals(auth) ? System.currentTimeMillis() + 120000 : 0)
            .put("visible", true).put("observerReady", true).put("observerStatus", "READY").put("peerState", "UNAVAILABLE");
    }
    @Test public void ambientStopsFramesShowsClockAndRestoresTap() throws Exception {
        MainActivity app = activity.getActivity(); boolean hint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        try {
            ui(() -> { try { close(app); app.acceptSnapshot(account("SIGNED_IN")); } catch (Exception e) { throw new AssertionError(e); } });
            SystemClock.sleep(350); capture(app, "interactive-fixture.png");
            ui(() -> app.setAmbientMode(true, true, true)); SystemClock.sleep(350);
            long before = app.diagnosticOrb().diagnosticFrameCount(); SystemClock.sleep(1300);
            assertTrue("Ambient does not run an animation loop", app.diagnosticOrb().diagnosticFrameCount() - before <= 1);
            assertTrue(app.diagnosticAmbient()); assertTrue(app.diagnosticOrb().diagnosticAmbient());
            assertFalse(app.diagnosticClock().isEmpty()); assertEquals("Tap to wake", app.diagnosticVoiceTitle());
            assertFalse("Ambient touches cannot start capture", app.diagnosticOrb().isClickable());
            assertEquals(0, app.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            capture(app, "ambient-fixture.png");
            ui(() -> app.setAmbientMode(false, false, false)); SystemClock.sleep(350);
            assertFalse(app.diagnosticAmbient()); assertTrue(app.diagnosticOrb().isClickable());
            assertFalse(app.diagnosticVoiceRequested()); assertFalse(WatchVoiceService.diagnosticRunning());
        } finally {
            ui(() -> app.setAmbientMode(false, false, false)); app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", hint).commit(); activity.finishActivity();
        }
    }
    @Test public void assistantIntentWaitsForAccountAndCancelCannotResurrect() throws Exception {
        MainActivity app = activity.getActivity(); boolean hint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        var automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        automation.grantRuntimePermission(app.getPackageName(), Manifest.permission.RECORD_AUDIO);
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        try {
            ui(() -> { try {
                close(app); app.acceptSnapshot(account("SIGNED_OUT"));
                app.onNewIntent(new Intent(Intent.ACTION_ASSIST));
                assertTrue(app.diagnosticAssistantPending()); assertFalse(app.diagnosticVoiceRequested());
                app.acceptSnapshot(account("SIGNED_IN"));
                assertFalse(app.diagnosticAssistantPending()); assertTrue("Validated assistant invocation starts voice", app.diagnosticVoiceRequested());
                app.diagnosticOrb().performClick(); close(app);
                app.acceptSnapshot(account("SIGNED_IN")); assertFalse("Cancelled assistant invocation stays cancelled", app.diagnosticVoiceRequested());
                app.onNewIntent(new Intent(Intent.ACTION_MAIN)); assertFalse("Ordinary launcher doesn't start microphone", app.diagnosticVoiceRequested());
            } catch (Exception e) { throw new AssertionError(e); } });
        } finally { app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", hint).commit(); activity.finishActivity(); }
    }
    private void capture(MainActivity app, String name) throws Exception {
        var bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot(); assertNotNull(bitmap);
        File directory = app.getExternalFilesDir("standby-validation");
        try (var output = new FileOutputStream(new File(directory, name))) { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)); }
        finally { bitmap.recycle(); }
    }
}

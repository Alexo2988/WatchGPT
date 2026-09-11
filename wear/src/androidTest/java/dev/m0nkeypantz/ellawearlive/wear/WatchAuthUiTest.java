package dev.m0nkeypantz.ellawearlive.wear;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Synthetic account results test the actual native views; they do not log into an account. */
@RunWith(AndroidJUnit4.class)
public class WatchAuthUiTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    @Test public void guestVerifiedAndExpiredSessionsChooseTheRightScreenWithoutAnOrbButton() throws Exception {
        MainActivity app = activity.getActivity();
        boolean previousHint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                try {
                    // Freeze real browser callbacks; subsequent events are isolated test fixtures.
                    var close = MainActivity.class.getDeclaredMethod("closeBrowser"); close.setAccessible(true); close.invoke(app);
                    app.acceptSnapshot(snapshot("SIGNED_OUT", 0));
                    assertTrue(app.diagnosticSignInVisible()); assertFalse(app.diagnosticOrbVisible());
                    app.acceptSnapshot(snapshot("CHECKING", 0));
                    assertTrue(app.diagnosticSignInVisible());
                    app.acceptSnapshot(snapshot("SIGNED_IN", System.currentTimeMillis() + 60000));
                    assertTrue("Automatic native handoff", app.diagnosticOrbVisible());
                    assertFalse(app.diagnosticSignInVisible());
                    assertEquals(0, app.diagnosticSentPackets());
                } catch (ReflectiveOperationException | org.json.JSONException failure) { throw new AssertionError(failure); }
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            android.os.SystemClock.sleep(350);
            // Only the opaque native screen is captured, after the real browser has been closed.
            android.graphics.Bitmap preview = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            assertNotNull(preview);
            java.io.File directory = app.getExternalFilesDir("validation");
            assertNotNull(directory);
            try (var output = new java.io.FileOutputStream(new java.io.File(directory, "authenticated-handoff-fixture.png"))) {
                assertTrue(preview.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output));
            } finally { preview.recycle(); }
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                try {
                    app.acceptSnapshot(snapshot("SIGNED_OUT", 0));
                    assertTrue("Sign-out returns to visible sign-in", app.diagnosticSignInVisible());
                    assertFalse(app.diagnosticOrbVisible());
                } catch (org.json.JSONException failure) { throw new AssertionError(failure); }
            });
        } finally {
            app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", previousHint).commit();
            activity.finishActivity();
        }
    }
    private static JSONObject snapshot(String state, long expiry) throws org.json.JSONException {
        return new JSONObject().put("state", "READY").put("authState", state).put("authExpiresAt", expiry)
            .put("connected", false).put("observerReady", false).put("sent", 0).put("received", 0);
    }
}

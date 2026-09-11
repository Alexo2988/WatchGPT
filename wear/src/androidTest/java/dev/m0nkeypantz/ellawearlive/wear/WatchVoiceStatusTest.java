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

/** Reproduces working microphone/panel with unavailable telemetry; no real account or audio use. */
@RunWith(AndroidJUnit4.class)
public class WatchVoiceStatusTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    @Test public void recordingPanelLeavesConnectingEvenWithoutAudioMeters() throws Exception {
        MainActivity app = activity.getActivity();
        boolean hint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                try {
                    var close = MainActivity.class.getDeclaredMethod("closeBrowser"); close.setAccessible(true); close.invoke(app);
                    var request = MainActivity.class.getDeclaredField("requested"); request.setAccessible(true); request.setBoolean(app, true);
                    var microphone = MainActivity.class.getDeclaredField("microphoneActive"); microphone.setAccessible(true); microphone.setBoolean(app, true);
                    app.acceptSnapshot(snapshot("UNAVAILABLE", "NONE", false));
                    assertEquals("Listening", app.diagnosticVoiceTitle());
                    app.acceptAudioLevels(new JSONObject().put("inputLevel", .6).put("outputLevel", .9).put("meterAgeMs", 0));
                    assertEquals("Unavailable telemetry cannot pretend to be speech", 0, app.diagnosticOutputLevel(), 0);
                    app.acceptSnapshot(snapshot("UNAVAILABLE", "THINKING", false));
                    assertEquals("Thinking", app.diagnosticVoiceTitle());
                    app.acceptSnapshot(snapshot("UNAVAILABLE", "SEARCHING", false));
                    assertEquals("Searching", app.diagnosticVoiceTitle());
                    app.acceptSnapshot(snapshot("DISCONNECTED", "NONE", true));
                    assertEquals("Known connection failure is not hidden by microphone", "Reconnecting", app.diagnosticVoiceTitle());
                } catch (Exception failure) { throw new AssertionError(failure); }
            });
        } finally {
            app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", hint).commit();
            activity.finishActivity();
        }
    }
    private JSONObject snapshot(String peer, String activity, boolean observerReady) throws Exception {
        return new JSONObject().put("state", "VOICE_OPEN").put("authState", "SIGNED_IN")
            .put("authExpiresAt", System.currentTimeMillis() + 60000).put("visible", true)
            .put("observerReady", observerReady).put("observerStatus", observerReady ? "READY" : "UNAVAILABLE")
            .put("peerState", peer).put("connected", false).put("webActivity", activity);
    }
}

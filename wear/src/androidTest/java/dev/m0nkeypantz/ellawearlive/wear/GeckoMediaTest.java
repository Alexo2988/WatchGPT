package dev.m0nkeypantz.ellawearlive.wear;

import android.Manifest;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.ActivityTestRule;
import androidx.test.rule.GrantPermissionRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class GeckoMediaTest {
    @Rule public GrantPermissionRule mic = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);
    @Rule public ActivityTestRule<GeckoFixtureActivity> activity = new ActivityTestRule<>(GeckoFixtureActivity.class);
    private static boolean waitFor(Check check) throws Exception { long until = android.os.SystemClock.elapsedRealtime() + 60000; while (android.os.SystemClock.elapsedRealtime() < until) { if (check.ok()) return true; android.os.SystemClock.sleep(200); } return false; }
    private interface Check { boolean ok(); }

    @Test public void attachedOverlayLocalAudioRtcAndClose() throws Exception {
        GeckoFixtureActivity app = activity.getActivity();
        try {
            assertTrue("Gecko engine and native port", waitFor(app::diagnosticEngineReady));
            app.runOnUiThread(app::diagnosticUserStart);
            assertTrue("document remains visible beneath opaque native overlay", waitFor(app::diagnosticDocumentVisible));
            assertTrue("only foreground user-started microphone capture", waitFor(app::diagnosticCaptureGranted));
            assertTrue("local WebRTC peer connection", waitFor(app::diagnosticRtcConnected));
            assertTrue("outbound audio RTP", waitFor(() -> app.diagnosticSentPackets() > 0));
            assertTrue("inbound audio RTP", waitFor(() -> app.diagnosticReceivedPackets() > 0));
            assertFalse("camera is rejected", app.diagnosticCaptureAllowed(app.diagnosticLocalUri(), true));
            assertFalse("non-local capture is rejected", app.diagnosticCaptureAllowed("https://example.test/", false));
        } finally {
            activity.finishActivity();
            assertTrue("Gecko session closed", waitFor(app::diagnosticClosed));
        }
        assertFalse("background capture is rejected", app.diagnosticCaptureAllowed(app.diagnosticLocalUri(), false));
    }
}

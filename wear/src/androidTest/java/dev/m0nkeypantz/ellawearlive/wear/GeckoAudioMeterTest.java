package dev.m0nkeypantz.ellawearlive.wear;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.InputDevice;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.ActivityTestRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Generated tone crosses real local RTC peers, then the production observer measures the remote track. */
@RunWith(AndroidJUnit4.class)
public class GeckoAudioMeterTest {
    @Rule public ActivityTestRule<GeckoFixtureActivity> activity = new ActivityTestRule<>(GeckoFixtureActivity.class);
    private interface Check { boolean ok(); }
    private static boolean waitFor(Check check) {
        return waitFor(check, 20000);
    }
    private static boolean waitFor(Check check, int timeout) {
        long until = SystemClock.elapsedRealtime() + timeout;
        while (SystemClock.elapsedRealtime() < until) { if (check.ok()) return true; SystemClock.sleep(100); }
        return false;
    }
    @Test public void actualReceivedAudioTracksLoudnessSilenceAndDisconnect() {
        GeckoFixtureActivity app = activity.getActivity();
        try {
            boolean ready = waitFor(app::diagnosticEngineReady, 60000);
            assertTrue("Local engine and extension; stage=" + app.diagnosticEngineStage() + " http=" + app.diagnosticHttpStage(), ready);
            app.runOnUiThread(app::diagnosticToneStart);
            assertTrue("Visible tone button is ready", waitFor(() -> "AWAITING_TAP".equals(app.diagnosticFixtureState())));
            // A real touch on the fixture page satisfies browser user activation without relaxing autoplay policy.
            java.util.concurrent.atomic.AtomicReference<android.graphics.Rect> target = new java.util.concurrent.atomic.AtomicReference<>();
            assertTrue("Tone button is visibly laid out", waitFor(() -> {
                android.graphics.Rect bounds = visibleToneButton(); if (bounds == null) return false; target.set(bounds); return true;
            }));
            long touchTime = SystemClock.uptimeMillis();
            for (int action : new int[] { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP }) {
                MotionEvent event = MotionEvent.obtain(touchTime, SystemClock.uptimeMillis(), action, target.get().exactCenterX(), target.get().exactCenterY(), 0);
                event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                assertTrue(InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(event, true)); event.recycle();
                if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(80);
            }
            boolean connected = waitFor(app::diagnosticRtcConnected);
            assertTrue("Generated audio has a real peer connection; stage=" + app.diagnosticFixtureState(), connected);
            assertTrue("Production observer receives audio levels", waitFor(() -> app.diagnosticOutputLevel() > .015));
            assertFalse("Synthetic tone does not request microphone capture", app.diagnosticCaptureGranted());
            double quiet = app.diagnosticOutputLevel();
            app.runOnUiThread(app::diagnosticToneHigh);
            assertTrue("A louder remote signal raises the measured envelope", waitFor(() -> app.diagnosticOutputLevel() > quiet * 2));
            double loud = app.diagnosticOutputLevel();
            app.runOnUiThread(app::diagnosticToneSilence);
            assertTrue("Silence falls below the speech floor", waitFor(() -> Double.isFinite(app.diagnosticOutputLevel()) && app.diagnosticOutputLevel() < .003));
            app.runOnUiThread(app::diagnosticClosePeers);
            assertTrue("Closed peers invalidate the output meter", waitFor(() -> !app.diagnosticRtcConnected() && !Double.isFinite(app.diagnosticOutputLevel())));
            android.util.Log.i("EllaMeterTest", "remoteQuiet=" + quiet + " remoteLoud=" + loud + " samples=" + app.diagnosticMeterSamples());
        } finally { activity.finishActivity(); }
        assertTrue("Browser closes after fixture", waitFor(app::diagnosticClosed));
    }

    private static android.graphics.Rect visibleToneButton() {
        var root = InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
        if (root == null) return null;
        var nodes = new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>(); nodes.add(root);
        int visited = 0;
        while (!nodes.isEmpty() && visited++ < 200) {
            var node = nodes.removeFirst();
            if (node.isEditable() || node.isPassword()) continue;
            if (node.isVisibleToUser() && ("Start local test tone".contentEquals(node.getText() == null ? "" : node.getText())
                || "Start local test tone".contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription()))) {
                android.graphics.Rect bounds = new android.graphics.Rect(); node.getBoundsInScreen(bounds);
                if (!bounds.isEmpty()) return bounds;
            }
            for (int index = 0; index < node.getChildCount(); index++) { var child = node.getChild(index); if (child != null) nodes.add(child); }
        }
        return null;
    }
}

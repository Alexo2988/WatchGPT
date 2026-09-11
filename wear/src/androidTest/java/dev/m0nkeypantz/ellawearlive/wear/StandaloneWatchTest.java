package dev.m0nkeypantz.ellawearlive.wear;

import android.content.pm.PackageManager;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class StandaloneWatchTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    @Test public void browserBootsOnRealWearWithoutSystemWebViewOrPhoneServices() throws Exception {
        MainActivity app = activity.getActivity();
        PackageManager pm = app.getPackageManager();
        assertTrue("Run on Wear OS", pm.hasSystemFeature(PackageManager.FEATURE_WATCH));
        assertTrue(pm.getApplicationInfo(app.getPackageName(), PackageManager.GET_META_DATA).metaData.getBoolean("com.google.android.wearable.standalone"));
        var packageInfo = pm.getPackageInfo(app.getPackageName(), PackageManager.GET_SERVICES);
        if (packageInfo.services != null) for (var service : packageInfo.services)
            assertFalse("No phone bridge", service.name.contains("SessionReplyService") || service.name.contains("LiveVoiceService"));
        long deadline = SystemClock.elapsedRealtime() + 90000;
        while (SystemClock.elapsedRealtime() < deadline && !app.diagnosticEngineReady()) SystemClock.sleep(200);
        assertTrue("Bundled Gecko engine and built-in voice extension ready", app.diagnosticEngineReady());
        while (SystemClock.elapsedRealtime() < deadline && !app.diagnosticVisible()) SystemClock.sleep(500);
        assertTrue("ChatGPT content-script port attached to a visible watch document", app.diagnosticVisible());
        assertEquals("No native start means no sent audio", 0, app.diagnosticSentPackets());
        assertEquals("No native start means no received audio", 0, app.diagnosticReceivedPackets());
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            android.util.Log.i("EllaWatchTest", "state=" + app.diagnosticState() + " observer=" + app.diagnosticObserverReady());
        });
        long accountDeadline = SystemClock.elapsedRealtime() + 60000;
        while (SystemClock.elapsedRealtime() < accountDeadline && app.diagnosticAuth() == WatchFlow.Auth.CHECKING) SystemClock.sleep(250);
        android.util.Log.i("EllaWatchTest", "auth=" + app.diagnosticAuth() + " screen=" + app.diagnosticScreen());
        assertTrue("Page-context session request returns a real account result; auth=" + app.diagnosticAuth(), app.diagnosticAuth() == WatchFlow.Auth.SIGNED_IN || app.diagnosticAuth() == WatchFlow.Auth.SIGNED_OUT);
        if (app.diagnosticAuth() == WatchFlow.Auth.SIGNED_OUT) {
            assertTrue("Guest sees sign-in automatically", app.diagnosticSignInVisible());
            assertFalse("Guest cannot see the orb", app.diagnosticOrbVisible());
            long loginDeadline = SystemClock.elapsedRealtime() + 40000;
            while (SystemClock.elapsedRealtime() < loginDeadline && !publicSignInControlVisible()) SystemClock.sleep(500);
            assertTrue("Official sign-in controls are visible in the watch browser", publicSignInControlVisible());
        } else {
            assertTrue("Verified returning account sees the orb", app.diagnosticOrbVisible());
            long observerDeadline = SystemClock.elapsedRealtime() + 10000;
            while (SystemClock.elapsedRealtime() < observerDeadline && !app.diagnosticObserverReady()) SystemClock.sleep(250);
            assertTrue("Standard RTC observer is available on the conversation page", app.diagnosticObserverReady());
        }
    }

    private boolean publicSignInControlVisible() {
        var root = InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
        if (root == null) return false;
        // Gecko's virtual provider does not implement text search. Walk public controls without reading editable fields.
        java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo> nodes = new java.util.ArrayDeque<>();
        nodes.add(root); int visited = 0;
        while (!nodes.isEmpty() && visited++ < 600) {
            var node = nodes.removeFirst();
            if (node.isEditable() || node.isPassword()) continue;
            String text = String.valueOf(node.getText());
            String description = String.valueOf(node.getContentDescription());
            for (String label : new String[]{"Continue with Google", "Continue with Apple", "Email address"}) {
                if (!label.equalsIgnoreCase(text) && !label.equalsIgnoreCase(description)) continue;
                android.graphics.Rect bounds = new android.graphics.Rect(); node.getBoundsInScreen(bounds);
                if (node.isVisibleToUser() && !bounds.isEmpty()) {
                    android.util.Log.i("EllaWatchTest", "publicSignInControl=" + label + " bounds=" + bounds); return true;
                }
            }
            for (int index = 0; index < node.getChildCount(); index++) { var child = node.getChild(index); if (child != null) nodes.add(child); }
        }
        return false;
    }
}

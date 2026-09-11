package dev.m0nkeypantz.ellawearlive.wear;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.Window;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Deliberately synthetic UI scenarios. The real browser is closed before any frame is captured. */
@RunWith(AndroidJUnit4.class)
public class WatchVoicePolishTest {
    @Rule public ActivityTestRule<MainActivity> activity = new ActivityTestRule<>(MainActivity.class);
    private final ArrayList<Double> frameTimes = new ArrayList<>();
    private final ArrayList<Double> drawTimes = new ArrayList<>(), gpuTimes = new ArrayList<>(), cpuTimes = new ArrayList<>();
    private final ArrayList<Double> frameIntervals = new ArrayList<>();
    private long previousVsync;
    private volatile boolean recordingMetrics;
    private void ui(Runnable action) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action); }

    @Test public void nativeVoiceStatesReactToTheCorrectSpeakerAndRecover() throws Exception {
        MainActivity app = activity.getActivity();
        boolean previousHint = app.getPreferences(Context.MODE_PRIVATE).getBoolean("account_previously_verified", false);
        Window.OnFrameMetricsAvailableListener metrics = (window, value, dropped) -> {
            double millis = value.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000d;
            if (recordingMetrics && millis > 0) synchronized (frameTimes) {
                frameTimes.add(millis);
                long vsync = value.getMetric(FrameMetrics.VSYNC_TIMESTAMP);
                if (previousVsync > 0 && vsync > previousVsync) frameIntervals.add((vsync - previousVsync) / 1_000_000d);
                previousVsync = vsync;
                drawTimes.add(value.getMetric(FrameMetrics.DRAW_DURATION) / 1_000_000d);
                gpuTimes.add(value.getMetric(FrameMetrics.GPU_DURATION) / 1_000_000d);
                cpuTimes.add((value.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + value.getMetric(FrameMetrics.ANIMATION_DURATION)
                    + value.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) + value.getMetric(FrameMetrics.DRAW_DURATION)
                    + value.getMetric(FrameMetrics.SYNC_DURATION) + value.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)) / 1_000_000d);
            }
        };
        try {
            ui(() -> {
                try {
                    var close = MainActivity.class.getDeclaredMethod("closeBrowser"); close.setAccessible(true); close.invoke(app);
                    Field requested = MainActivity.class.getDeclaredField("requested"); requested.setAccessible(true); requested.setBoolean(app, true);
                    app.acceptSnapshot(state("VOICE_OPEN", "NONE", true));
                    app.getWindow().addOnFrameMetricsAvailableListener(metrics, new Handler(Looper.getMainLooper()));
                } catch (Exception error) { throw new AssertionError(error); }
            });
            recordingMetrics = true;
            pump(app, "VOICE_OPEN", "NONE", .35, 0, 1000);
            assertEquals("Microphone level only means listening", "Listening", app.diagnosticVoiceTitle());
            assertEquals(0, app.diagnosticOutputLevel(), 0); capture(app, "listening-fixture.png");

            pump(app, "VOICE_OPEN", "THINKING", 0, 0, 850);
            assertEquals("Thinking", app.diagnosticVoiceTitle()); capture(app, "thinking-fixture.png");
            pump(app, "VOICE_OPEN", "SEARCHING", 0, 0, 850);
            assertEquals("Searching", app.diagnosticVoiceTitle()); capture(app, "searching-fixture.png");

            pump(app, "VOICE_OPEN", "NONE", 0, .22, 1200);
            assertEquals("Received output drives the speaking state", "Speaking", app.diagnosticVoiceTitle());
            assertTrue(app.diagnosticOutputLevel() > 0); capture(app, "speaking-fixture.png");

            pump(app, "MUTED", "NONE", .7, .18, 600);
            assertEquals("Muting the microphone does not silence Ella's visualization", "Speaking", app.diagnosticVoiceTitle());
            pump(app, "MUTED", "NONE", .7, 0, 700);
            assertEquals("Mic muted", app.diagnosticVoiceTitle()); capture(app, "muted-fixture.png");

            ui(() -> { try { app.acceptSnapshot(state("VOICE_OPEN", "NONE", false)); } catch (Exception error) { throw new AssertionError(error); } });
            assertEquals("Reconnecting", app.diagnosticVoiceTitle());
            assertEquals("Disconnected audio cannot animate", 0, app.diagnosticOutputLevel(), 0);
            ui(() -> { try { app.acceptAudioLevels(new JSONObject().put("inputLevel", .8).put("outputLevel", .8).put("meterAgeMs", 0)); }
                catch (Exception error) { throw new AssertionError(error); } });
            assertEquals("Delayed audio after disconnect stays rejected", 0, app.diagnosticOutputLevel(), 0);
            assertEquals("Reconnecting", app.diagnosticVoiceTitle());
            recordingMetrics = false;
            ArrayList<Double> sorted; synchronized (frameTimes) { sorted = new ArrayList<>(frameTimes); }
            Collections.sort(sorted); assertTrue("Animated native frames observed", sorted.size() >= 30);
            JSONObject summary = new JSONObject().put("scenario", "synthetic native UI; real browser closed")
                .put("sampleCount", sorted.size()).put("medianTotalFrameMs", sorted.get(sorted.size() / 2))
                .put("p95TotalFrameMs", sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * .95))));
            synchronized (frameTimes) {
                summary.put("p95DrawMs", percentile(drawTimes)).put("p95GpuMs", percentile(gpuTimes)).put("p95CpuMs", percentile(cpuTimes));
                summary.put("p95FrameIntervalMs", percentile(frameIntervals)).put("medianFrameIntervalMs", frameIntervals.get(frameIntervals.size() / 2));
            }
            try (var output = new FileOutputStream(new File(app.getExternalFilesDir("polish-validation"), "native-frame-timing.json"))) {
                output.write(summary.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            android.util.Log.i("EllaPolishTest", summary.toString());
        } finally {
            recordingMetrics = false;
            ui(() -> app.getWindow().removeOnFrameMetricsAvailableListener(metrics));
            app.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("account_previously_verified", previousHint).commit();
            activity.finishActivity();
        }
    }

    private static double percentile(ArrayList<Double> values) {
        Collections.sort(values); return values.get(Math.min(values.size() - 1, (int) (values.size() * .95)));
    }

    private void pump(MainActivity app, String state, String activity, double input, double output, int duration) {
        long start = SystemClock.elapsedRealtime();
        ui(() -> { try { app.acceptSnapshot(state(state, activity, true)); } catch (Exception error) { throw new AssertionError(error); } });
        while (SystemClock.elapsedRealtime() - start < duration) {
            double envelope = output == 0 ? 0 : output * (.68 + .32 * Math.sin((SystemClock.elapsedRealtime() - start) * .015));
            ui(() -> { try { app.acceptAudioLevels(new JSONObject().put("kind", "audio").put("inputLevel", input).put("outputLevel", envelope).put("meterAgeMs", 0)); }
                catch (Exception error) { throw new AssertionError(error); } });
            SystemClock.sleep(50);
        }
    }
    private void capture(MainActivity app, String name) throws Exception {
        recordingMetrics = false;
        synchronized (frameTimes) { previousVsync = 0; }
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot(); assertNotNull(bitmap);
        File directory = app.getExternalFilesDir("polish-validation"); assertNotNull(directory);
        try (var output = new FileOutputStream(new File(directory, name))) { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)); }
        finally { bitmap.recycle(); recordingMetrics = true; }
    }
    private static JSONObject state(String state, String activity, boolean connected) throws Exception {
        return new JSONObject().put("state", state).put("webActivity", activity).put("authState", "SIGNED_IN")
            .put("authExpiresAt", System.currentTimeMillis() + 60000).put("observerReady", true).put("connected", connected)
            .put("visible", true).put("sent", 0).put("received", 0);
    }
}

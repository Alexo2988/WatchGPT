package dev.m0nkeypantz.ellawearlive.wear;

import android.content.Context;
import android.os.Build;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class WatchUpdateTest {
    @Rule public ActivityTestRule<WatchUpdatesActivity> activity = new ActivityTestRule<>(WatchUpdatesActivity.class);
    @Test public void validatesRealManifestParserAndOnlyCompatibleArchitecture() throws Exception {
        WatchUpdateManager manager = WatchUpdateManager.get(activity.getActivity());
        String abi = WatchUpdatePolicy.selectAbi(Build.SUPPORTED_ABIS, android.os.Process.is64Bit());
        JSONObject good = manifest(abi);
        assertEquals(abi, manager.parse(good.toString()).abi());
        JSONObject wrong = new JSONObject(good.toString()).put("appId", "other.app");
        assertThrows(Exception.class, () -> manager.parse(wrong.toString()));
        JSONObject otherOrigin = new JSONObject(good.toString()); otherOrigin.getJSONArray("assets").getJSONObject(0).put("url", "https://example.com/app.apk");
        assertThrows(Exception.class, () -> manager.parse(otherOrigin.toString()));
        JSONObject repeated = new JSONObject(good.toString()); repeated.getJSONArray("assets").put(good.getJSONArray("assets").getJSONObject(0));
        assertThrows(Exception.class, () -> manager.parse(repeated.toString()));
        JSONObject tooNew = new JSONObject(good.toString()).put("minSdk", 100);
        assertThrows(Exception.class, () -> manager.parse(tooNew.toString()));
    }
    @Test public void installAndBackgroundCheckAreRegistered() {
        Context app = activity.getActivity(); WatchUpdateJob.schedule(app);
        assertNotNull(((android.app.job.JobScheduler)app.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getPendingJob(8108));
        assertNotNull("Watch exposes install permission settings", WatchUpdateManager.get(app).permissionIntent().resolveActivity(app.getPackageManager()));
        assertFalse("Installer callback cannot be invoked by other apps", receiverExported(app));
    }
    private boolean receiverExported(Context app) {
        try { return app.getPackageManager().getReceiverInfo(new android.content.ComponentName(app, WatchUpdateReceiver.class), 0).exported; }
        catch (Exception error) { throw new AssertionError(error); }
    }
    private JSONObject manifest(String abi) throws Exception {
        return new JSONObject().put("schemaVersion", 1).put("appId", WatchUpdatePolicy.APP_ID).put("versionCode", 999)
            .put("versionName", "0.0.999").put("minSdk", 30).put("assets", new JSONArray().put(new JSONObject().put("abi", abi)
                .put("url", WatchUpdatePolicy.ORIGIN + "/m0nkeypantz/WatchGPT/releases/download/v0.0.999/WatchGPT-0.0.999-" + abi + ".apk").put("sizeBytes", 204000000).put("sha256", "ab".repeat(32))));
    }
}

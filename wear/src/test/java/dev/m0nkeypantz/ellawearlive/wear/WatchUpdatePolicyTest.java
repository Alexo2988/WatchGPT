package dev.m0nkeypantz.ellawearlive.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public class WatchUpdatePolicyTest {
    private static final String HASH = "ab".repeat(32);
    private void validate(String url) { WatchUpdatePolicy.validate(WatchUpdatePolicy.APP_ID, 8, "0.0.8", 30, "arm64-v8a", url, 204000000, HASH); }
    @Test public void acceptsOnlyFixedHttpsVersionAndAbi() {
        validate("https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk");
        for (String url : new String[]{"http://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk", "https://github.com.evil.test/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk",
            "https://github.com:443/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk", "https://user@github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk",
            "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.9/WatchGPT-0.0.9-arm64-v8a.apk", "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-x86_64.apk",
            "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk?token=a", "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk#x",
            "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-%61rm64-v8a.apk"}) assertThrows(url, IllegalArgumentException.class, () -> validate(url));
    }
    @Test public void selectsTheRunningProcessArchitecture() {
        assertEquals("armeabi-v7a", WatchUpdatePolicy.selectAbi(new String[]{"arm64-v8a", "armeabi-v7a"}, false));
        assertEquals("arm64-v8a", WatchUpdatePolicy.selectAbi(new String[]{"arm64-v8a", "armeabi-v7a"}, true));
        assertEquals("x86_64", WatchUpdatePolicy.selectAbi(new String[]{"x86_64", "x86"}, true));
        assertThrows(IllegalArgumentException.class, () -> WatchUpdatePolicy.selectAbi(new String[]{"x86"}, false));
    }
    @Test public void rejectsWrongAppUnboundedDownloadAndMissingHash() {
        String url = "https://github.com/m0nkeypantz/WatchGPT/releases/download/v0.0.8/WatchGPT-0.0.8-arm64-v8a.apk";
        assertThrows(IllegalArgumentException.class, () -> WatchUpdatePolicy.validate("other.app", 8, "0.0.8", 30, "arm64-v8a", url, 10, HASH));
        assertThrows(IllegalArgumentException.class, () -> WatchUpdatePolicy.validate(WatchUpdatePolicy.APP_ID, 8, "0.0.8", 30, "arm64-v8a", url, 600000001, HASH));
        assertThrows(IllegalArgumentException.class, () -> WatchUpdatePolicy.validate(WatchUpdatePolicy.APP_ID, 8, "0.0.8", 30, "arm64-v8a", url, 10, ""));
    }
    @Test public void checksAreThrottledButRecoverFromClockChanges() {
        assertTrue(WatchUpdatePolicy.checkDue(100, 0)); assertTrue(WatchUpdatePolicy.checkDue(100, 200));
        assertFalse(WatchUpdatePolicy.checkDue(10000, 100)); assertTrue(WatchUpdatePolicy.checkDue(21600100, 100));
    }
}

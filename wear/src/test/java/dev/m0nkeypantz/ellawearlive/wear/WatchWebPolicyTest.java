package dev.m0nkeypantz.ellawearlive.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public class WatchWebPolicyTest {
    @Test public void signInNavigationNeverGrantsIdentityProviderMicrophone() {
        assertTrue(WatchWebPolicy.mayNavigate("https://accounts.google.com/signin"));
        assertFalse(WatchWebPolicy.mayCapture("https://accounts.google.com/signin", true, true, true));
        assertTrue(WatchWebPolicy.mayCapture("https://chatgpt.com/", true, true, true));
    }
    @Test public void rejectsOriginConfusionAndNonHttps() {
        for (String address : new String[]{"http://chatgpt.com", "https://chatgpt.com.evil.test/", "https://chatgpt.com@evil.test/",
            "https://evil.test@chatgpt.com/", "https://chatgpt.com:8443/", "javascript:alert(1)", "file:///sdcard/test", "https://chatgpt.com\\@evil.test"}) {
            assertFalse(address, WatchWebPolicy.mayNavigate(address));
            assertFalse(address, WatchWebPolicy.mayCapture(address, true, true, true));
        }
    }
    @Test public void captureRequiresForegroundStartAndOsPermission() {
        assertFalse(WatchWebPolicy.mayCapture("https://chatgpt.com/", false, true, true));
        assertFalse(WatchWebPolicy.mayCapture("https://chatgpt.com/", true, false, true));
        assertFalse(WatchWebPolicy.mayCapture("https://chatgpt.com/", true, true, false));
    }
    @Test public void originDisplayOmitsAuthenticationParameters() {
        assertEquals("auth.openai.com", WatchWebPolicy.displayHost("https://auth.openai.com/callback?code=secret#token"));
        assertEquals("Unsupported address", WatchWebPolicy.displayHost("custom://identity?token=secret"));
    }
}

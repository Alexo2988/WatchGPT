package dev.watch8lab.browser;

import org.junit.Test;
import static org.junit.Assert.*;

public class OriginPolicyTest {
    private static final String CHAT = "https://chatgpt.com/dots";

    @Test public void allowsOnlyExpectedSecureOrigins() {
        assertTrue(OriginPolicy.navigation(CHAT));
        assertTrue(OriginPolicy.navigation("https://auth.openai.com/login"));
        assertFalse(OriginPolicy.navigation("http://chatgpt.com"));
        assertFalse(OriginPolicy.navigation("https://chatgpt.com.evil.example"));
        assertFalse(OriginPolicy.navigation("https://chatgpt.com@evil.example"));
        assertFalse(OriginPolicy.navigation("https://chatgpt.com:444/"));
        assertFalse(OriginPolicy.navigation("javascript:alert(1)"));
    }

    @Test public void personalDotUrlIsCanonicalAndLocal() {
        String sample="https://chatgpt.com/dots/sample-123~abc";
        assertEquals(sample,OriginPolicy.dotUrl(sample+"/?extra=1#fragment"));
        assertTrue(OriginPolicy.sameDot(sample+"/",sample));
        assertFalse(OriginPolicy.sameDot(sample,"https://chatgpt.com/dots/other"));
        for (String invalid : new String[]{"https://chatgpt.com/dots", "https://chatgpt.com/dots/..", "https://chatgpt.com/dots/a/b", "https://chatgpt.com/dots/%2e%2e", "https://chatgpt.com.evil.example/dots/a", "http://chatgpt.com/dots/a", "https://user@chatgpt.com/dots/a"}) assertEquals("",OriginPolicy.dotUrl(invalid));
    }

    @Test public void captureRequiresForegroundOptInAndChatOrigin() {
        assertTrue(OriginPolicy.capture(CHAT, CHAT, true, true, true));
        assertFalse(OriginPolicy.capture(CHAT, CHAT, false, true, true));
        assertFalse(OriginPolicy.capture(CHAT, CHAT, true, false, true));
        assertFalse(OriginPolicy.capture(CHAT, CHAT, true, true, false));
        assertFalse(OriginPolicy.capture(CHAT, "https://chatgpt.com/auth/login", true, true, true));
        assertFalse(OriginPolicy.capture("https://auth.openai.com/", CHAT, true, true, true));
        assertFalse(OriginPolicy.capture("https://evil.example/", CHAT, true, true, true));
    }
}

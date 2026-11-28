package dev.watch8lab.samsung;
import org.junit.Test;
import static org.junit.Assert.*;
public class DotLinkTest {
    @Test public void restrictPersonalDotLinks(){
        assertEquals("https://chatgpt.com/dots/example",DotLink.canonical("https://chatgpt.com/dots/example/?test=1#x"));
        assertEquals("",DotLink.canonical("https://chatgpt.com.evil.example/dots/example"));
        assertEquals("",DotLink.canonical("https://chatgpt.com@evil.example/dots/example"));
        assertEquals("",DotLink.canonical("https://chatgpt.com/dots/.."));
        assertEquals("",DotLink.canonical("http://chatgpt.com/dots/example"));
        assertEquals("",DotLink.canonical("https://chatgpt.com/auth/login"));
    }
}

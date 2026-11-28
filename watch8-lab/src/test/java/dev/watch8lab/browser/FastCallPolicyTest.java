package dev.watch8lab.browser;
import org.junit.Test;
import static org.junit.Assert.*;
public class FastCallPolicyTest {
    @Test public void retainsOpeningAndReadyExactTarget(){
        assertTrue(FastCallPolicy.reuse(true,false,true,false,true,false));
        assertTrue(FastCallPolicy.reuse(false,true,true,true,false,false));
        assertTrue(FastCallPolicy.reuse(false,true,true,true,false,true));
        // A manually reached exact Dot is safe to reuse, even if the original navigation was login.
        assertTrue(FastCallPolicy.reuse(false,true,false,true,false,true));
        assertTrue(FastCallPolicy.reuse(false,true,true,false,true,false));
    }
    @Test public void rejectsWrongOrFinishedUnresolvedPage(){
        assertFalse(FastCallPolicy.reuse(true,false,false,false,true,false));
        assertFalse(FastCallPolicy.reuse(false,true,true,false,false,true));
        assertFalse(FastCallPolicy.reuse(false,true,true,false,true,true));
        assertFalse(FastCallPolicy.reuse(false,false,true,false,true,false));

    }
    @Test public void timestampsAreMonotonicAndFirstSignalWins(){
        FastCallMetrics t=new FastCallMetrics();
        t.begin(1000,"Bereit");t.markReady(1000);t.markService(1100);t.markCommand(1100);
        t.markOpen(1900);t.markSignal(2200,"Timer");t.markSignal(2600,"WebRTC");
        String s=t.summary();
        assertTrue(s.contains("Seite bereit: 0,00 s"));
        assertTrue(s.contains("Anrufbefehl: 0,10 s"));
        assertTrue(s.contains("Verbindungssignal (Timer): 1,20 s"));
    }
}

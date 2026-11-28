package dev.watch8lab.webview;

import org.junit.Test;
import static org.junit.Assert.*;
public class CallAccessTest {
    @Test public void captureRequiresEveryCondition(){
        assertTrue(CallAccess.mayCapture(true,true,true,false,true));
        assertFalse(CallAccess.mayCapture(false,true,true,false,true));
        assertFalse(CallAccess.mayCapture(true,false,true,false,true));
        assertFalse(CallAccess.mayCapture(true,true,false,false,true));
        assertFalse(CallAccess.mayCapture(true,true,true,true,true));
        assertFalse(CallAccess.mayCapture(true,true,true,false,false));
    }
}

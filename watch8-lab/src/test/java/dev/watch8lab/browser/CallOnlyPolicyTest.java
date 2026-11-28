package dev.watch8lab.browser;
import org.junit.Test;
import static org.junit.Assert.*;
public class CallOnlyPolicyTest {
 @Test public void filterOnlyExactHiddenDot(){
  assertTrue(CallOnlyPolicy.filter(true,false,false,true));
  assertFalse(CallOnlyPolicy.filter(false,false,false,true));
  assertFalse(CallOnlyPolicy.filter(true,true,false,true));
  assertFalse(CallOnlyPolicy.filter(true,false,true,true));
  assertFalse(CallOnlyPolicy.filter(true,false,false,false));
 }
 @Test public void keepExactTargetOrInFlight(){
  assertTrue(CallOnlyPolicy.reuse(true,false,true,false,true,false));
  assertTrue(CallOnlyPolicy.reuse(false,true,true,false,true,false));
  assertTrue(CallOnlyPolicy.reuse(false,true,false,true,false,true));
  assertFalse(CallOnlyPolicy.reuse(true,false,false,false,true,false));
  assertFalse(CallOnlyPolicy.reuse(false,true,true,false,false,true));
  assertFalse(CallOnlyPolicy.reuse(false,true,true,false,true,true));
 }
 @Test public void traceRetainsFirstCheckpoint(){
  CallOnlyTrace t=new CallOnlyTrace();t.begin(1000);t.mark("Runtime",1300);t.mark("Runtime",1500);
  t.call(2000,"bereit");t.mark("Anrufbefehl",2100);t.mark("WebRTC",3500);
  String s=t.summary();assertTrue(s.contains("Runtime: 0,30 s / vorher"));assertTrue(s.contains("Anrufbefehl: 1,10 s / 0,10 s"));assertTrue(s.contains("WebRTC: 2,50 s / 1,50 s"));
 }
}

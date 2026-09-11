package dev.m0nkeypantz.ellawearlive.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public class WatchFlowTest {
    @Test public void firstLaunchShowsSignInThenAutomaticallyHandsOffToOrb() {
        WatchFlow flow = new WatchFlow(false);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
        flow.account(WatchFlow.Auth.CHECKING, 0, 100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
        flow.account(WatchFlow.Auth.SIGNED_OUT, 0, 100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
        flow.account(WatchFlow.Auth.SIGNED_IN, 1000, 100);
        assertEquals(WatchFlow.Screen.ORB, flow.screen());
        assertTrue(flow.signedIn(100));
    }
    @Test public void cachedAccountDoesNotUnlockTheOrbWithoutFreshConfirmation() {
        WatchFlow flow = new WatchFlow(true);
        assertEquals(WatchFlow.Screen.CHECKING, flow.screen());
        assertFalse(flow.signedIn(100));
        flow.account(WatchFlow.Auth.SIGNED_OUT, 0, 100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
    }
    @Test public void expiredSessionReturnsToSignInAndRevokesVoiceReadiness() {
        WatchFlow flow = new WatchFlow(false);
        flow.account(WatchFlow.Auth.SIGNED_IN, 1000, 100);
        assertTrue(flow.expire(1000));
        assertFalse(flow.signedIn(1000));
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
    }
    @Test public void verificationAndProviderNavigationRemainVisible() {
        WatchFlow flow = new WatchFlow(true);
        flow.account(WatchFlow.Auth.VERIFICATION, 0, 100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
        flow.authNavigation();
        flow.account(WatchFlow.Auth.CHECKING, 0, 100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
    }
    @Test public void transientFailureDoesNotPretendToSignOutAValidAccount() {
        WatchFlow flow = new WatchFlow(false);
        flow.account(WatchFlow.Auth.SIGNED_IN, 1000, 100);
        flow.account(WatchFlow.Auth.UNAVAILABLE, 0, 200);
        assertTrue(flow.signedIn(200));
        assertEquals(WatchFlow.Screen.ORB, flow.screen());
        WatchFlow starting = new WatchFlow(true);
        starting.account(WatchFlow.Auth.UNAVAILABLE, 0, 200);
        assertEquals(WatchFlow.Screen.ERROR, starting.screen());
    }
    @Test public void manualAccountPageStaysOpenButCannotBypassSignIn() {
        WatchFlow flow = new WatchFlow(false);
        flow.returnToOrb(100);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
        flow.account(WatchFlow.Auth.SIGNED_IN, 1000, 100);
        flow.openBrowser(100);
        flow.account(WatchFlow.Auth.SIGNED_IN, 1000, 200);
        assertEquals(WatchFlow.Screen.BROWSER, flow.screen());
        flow.returnToOrb(200);
        assertEquals(WatchFlow.Screen.ORB, flow.screen());
        flow.account(WatchFlow.Auth.SIGNED_OUT, 0, 300);
        flow.returnToOrb(300);
        assertEquals(WatchFlow.Screen.SIGN_IN, flow.screen());
    }
}

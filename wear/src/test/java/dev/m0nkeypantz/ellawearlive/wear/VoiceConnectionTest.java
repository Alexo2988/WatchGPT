package dev.m0nkeypantz.ellawearlive.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceConnectionTest {
    @Test public void connectedTransportDoesNotRequireAnAudioSample() {
        assertTrue(VoiceConnection.live(true, true, "CONNECTED", "READY", true, false));
    }
    @Test public void unavailableMeterCannotHideAnOpenRecordingVoiceSession() {
        assertTrue(VoiceConnection.live(true, false, "UNAVAILABLE", "UNAVAILABLE", true, true));
        assertFalse(VoiceConnection.live(true, false, "UNAVAILABLE", "UNAVAILABLE", true, false));
        assertFalse(VoiceConnection.live(true, false, "UNAVAILABLE", "UNAVAILABLE", false, true));
    }
    @Test public void actualNetworkFailureOrHiddenPageNeverUsesTheFallback() {
        for (String peer : new String[]{"NEW", "CONNECTING", "DISCONNECTED", "FAILED", "CLOSED"})
            assertFalse(peer, VoiceConnection.live(true, false, peer, "READY", true, true));
        assertFalse(VoiceConnection.live(true, false, "UNAVAILABLE", "STALE", true, true));
        assertFalse(VoiceConnection.live(false, true, "CONNECTED", "READY", true, true));
    }
}

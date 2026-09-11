package dev.m0nkeypantz.ellawearlive.wear;

/** Connection evidence and microphone readiness are separate from optional audio meters. */
final class VoiceConnection {
    static boolean live(boolean visible, boolean rtcConnected, String peerState, String observerStatus,
                        boolean voicePanelOpen, boolean microphoneActive) {
        if (!visible) return false;
        if (rtcConnected) return true;
        // Known connection failures and a stale observer must not be hidden by an open panel.
        if (!"UNAVAILABLE".equals(peerState) || "STALE".equals(observerStatus)) return false;
        // A browser-confirmed microphone plus the site's active voice controls can still show
        // Listening when optional page telemetry could not attach. It cannot animate speech.
        return voicePanelOpen && microphoneActive;
    }
    private VoiceConnection() {}
}

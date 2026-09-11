package dev.m0nkeypantz.ellawearlive.wear;

/** Bounded live signals become presentation states; silence never invents a thinking or search event. */
final class VoicePresentation {
    enum Phase { IDLE, CONNECTING, LISTENING, THINKING, SEARCHING, SPEAKING, MUTED, RECONNECTING }
    private static final long STATE_TTL_MS = 2500, AUDIO_TTL_MS = 500, SPEECH_HOLD_MS = 260, ACTIVITY_HOLD_MS = 1200;
    private static final double SPEECH_FLOOR = .009;
    private boolean requested, connected, muted, everConnected;
    private long stateAt = -1, audioAt = -1, speakingUntil = -1, activityUntil = -1;
    private float input, output;
    private boolean inputAvailable, outputAvailable;
    private String activity = "NONE";

    void updateSession(boolean requested, boolean connected, boolean muted, String activity, long now) {
        if (!requested) { reset(); return; }
        this.requested = true; this.connected = connected; this.muted = muted;
        if ("THINKING".equals(activity) || "SEARCHING".equals(activity)) {
            this.activity = activity; activityUntil = now + ACTIVITY_HOLD_MS;
        } else if (!connected || now > activityUntil) { this.activity = "NONE"; activityUntil = -1; }
        stateAt = now; everConnected |= connected;
        if (!connected) clearAudio();
    }

    void audio(double input, double output, long ageMs, long now) {
        if (!live(now) || ageMs < 0 || ageMs > AUDIO_TTL_MS) { clearAudio(); return; }
        inputAvailable = valid(input); outputAvailable = valid(output);
        this.input = inputAvailable ? (float) input : 0;
        this.output = outputAvailable ? (float) output : 0;
        audioAt = now - ageMs;
        if (outputAvailable && output > SPEECH_FLOOR) {
            speakingUntil = audioAt + SPEECH_HOLD_MS;
            activity = "NONE"; activityUntil = -1;
        }
    }

    Phase phase(long now) {
        if (!requested) return Phase.IDLE;
        if (!live(now)) return everConnected ? Phase.RECONNECTING : Phase.CONNECTING;
        if (freshAudio(now) && outputAvailable && now <= speakingUntil) return Phase.SPEAKING;
        if (now <= activityUntil && "SEARCHING".equals(activity)) return Phase.SEARCHING;
        if (now <= activityUntil && "THINKING".equals(activity)) return Phase.THINKING;
        return muted ? Phase.MUTED : Phase.LISTENING;
    }
    float input(long now) { return live(now) && freshAudio(now) && !muted && inputAvailable ? input : 0; }
    float output(long now) { return live(now) && freshAudio(now) && outputAvailable ? output : 0; }
    boolean outputAvailable(long now) { return live(now) && freshAudio(now) && outputAvailable; }
    private boolean live(long now) { return requested && connected && stateAt >= 0 && now >= stateAt && now - stateAt <= STATE_TTL_MS; }
    private boolean freshAudio(long now) { return audioAt >= 0 && now >= audioAt && now - audioAt <= AUDIO_TTL_MS; }
    private static boolean valid(double value) { return Double.isFinite(value) && value >= 0 && value <= 1; }
    void clearAudio() { input = output = 0; inputAvailable = outputAvailable = false; audioAt = speakingUntil = -1; }
    void reset() { requested = connected = muted = everConnected = false; stateAt = activityUntil = -1; activity = "NONE"; clearAudio(); }
}

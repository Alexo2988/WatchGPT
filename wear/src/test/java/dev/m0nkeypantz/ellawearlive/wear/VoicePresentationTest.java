package dev.m0nkeypantz.ellawearlive.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoicePresentationTest {
    @Test public void explicitBriefActivityRemainsReadableAndThenExpires() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "SEARCHING", 1000);
        model.updateSession(true, true, false, "NONE", 1200);
        assertEquals(VoicePresentation.Phase.SEARCHING, model.phase(1700));
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(2201));
    }
    @Test public void ReceivedSpeechConsumesAnOlderThinkingIndicator() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "THINKING", 1000);
        model.audio(0, .3, 0, 1100);
        assertEquals(VoicePresentation.Phase.SPEAKING, model.phase(1200));
        model.audio(0, 0, 0, 1450);
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(1500));
    }
    @Test public void microphoneActivityCannotPretendEllaIsSpeaking() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "NONE", 1000);
        model.audio(.8, 0, 0, 1000);
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(1000));
        assertEquals(.8f, model.input(1000), .001f); assertEquals(0, model.output(1000), 0);
        model.audio(.1, .3, 0, 1100);
        assertEquals(VoicePresentation.Phase.SPEAKING, model.phase(1100));
    }
    @Test public void briefSpeechGapsDoNotFlickerAndStaleAudioFallsQuiet() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "NONE", 1000);
        model.audio(0, .2, 0, 1000); model.audio(0, 0, 0, 1100);
        assertEquals(VoicePresentation.Phase.SPEAKING, model.phase(1200));
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(1300));
        model.audio(0, .5, 0, 1400);
        assertEquals(0, model.output(2001), 0);
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(2001));
    }
    @Test public void onlyExplicitActivityProducesThinkingOrSearching() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "NONE", 1000); model.audio(0, 0, 0, 1000);
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(1200));
        model.updateSession(true, true, false, "THINKING", 1200);
        assertEquals(VoicePresentation.Phase.THINKING, model.phase(1200));
        model.updateSession(true, true, false, "SEARCHING", 1300);
        assertEquals(VoicePresentation.Phase.SEARCHING, model.phase(1300));
        model.audio(0, .3, 0, 1300);
        assertEquals(VoicePresentation.Phase.SPEAKING, model.phase(1300));
    }
    @Test public void mutedMicrophoneDoesNotHideAssistantSpeech() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, true, "NONE", 1000); model.audio(.7, .2, 0, 1000);
        assertEquals(0, model.input(1000), 0);
        assertEquals(VoicePresentation.Phase.SPEAKING, model.phase(1000));
        model.audio(.7, 0, 0, 1300);
        assertEquals(VoicePresentation.Phase.MUTED, model.phase(1300));
    }
    @Test public void malformedOrDelayedMetersCannotAnimateSpeech() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, true, false, "NONE", 1000);
        model.audio(Double.NaN, Double.POSITIVE_INFINITY, 0, 1000);
        assertFalse(model.outputAvailable(1000));
        model.audio(1, 1, 501, 1100);
        assertEquals(0, model.output(1100), 0);
        model.audio(1, 2, 0, 1200);
        assertEquals(VoicePresentation.Phase.LISTENING, model.phase(1200));
    }
    @Test public void disconnectAndMissingStateUpdatesRevokeSpeechAndSearch() {
        VoicePresentation model = new VoicePresentation();
        model.updateSession(true, false, false, "NONE", 1000);
        assertEquals(VoicePresentation.Phase.CONNECTING, model.phase(1000));
        model.updateSession(true, true, false, "SEARCHING", 1100); model.audio(0, .5, 0, 1100);
        assertEquals(VoicePresentation.Phase.RECONNECTING, model.phase(3601));
        assertEquals(0, model.output(3601), 0);
        model.updateSession(true, false, false, "NONE", 4000);
        assertEquals(VoicePresentation.Phase.RECONNECTING, model.phase(4000));
        model.reset(); model.audio(.8, .8, 0, 4100);
        assertEquals(VoicePresentation.Phase.IDLE, model.phase(4100));
        assertEquals(0, model.output(4100), 0);
    }
}


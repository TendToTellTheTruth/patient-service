package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ServerEventTest {
    @Test
    public void parsesFinalTranscriptAndSimulationFlag() throws Exception {
        ServerEvent event = ServerEvent.parse(
                "{\"event\":\"transcript.final\",\"sequence\":3,"
                        + "\"speaker\":\"patient\",\"language\":\"zh\","
                        + "\"text\":\"右下这颗牙疼\",\"simulated\":true}"
        );

        assertEquals("transcript.final", event.name);
        assertEquals(3, event.sequence);
        assertEquals("patient", event.speaker);
        assertEquals("zh", event.language);
        assertEquals("右下这颗牙疼", event.text);
        assertTrue(event.simulated);
    }

    @Test
    public void parsesEntityLabels() throws Exception {
        ServerEvent event = ServerEvent.parse(
                "{\"event\":\"entity.detected\",\"sequence\":3,\"entities\":["
                        + "{\"type\":\"site\",\"label\":\"部位：右下\"},"
                        + "{\"type\":\"negation\",\"label\":\"否定：平时不疼\"}]}"
        );

        assertEquals(List.of("部位：右下", "否定：平时不疼"), event.entityLabels);
    }

    @Test
    public void parsesTtsMetadata() throws Exception {
        ServerEvent event = ServerEvent.parse(
                "{\"event\":\"tts.start\",\"sequence\":3,"
                        + "\"sampleRate\":16000,\"channels\":1,\"byteLength\":6400}"
        );

        assertEquals(16000, event.sampleRate);
        assertEquals(1, event.channels);
        assertEquals(6400, event.byteLength);
    }
}

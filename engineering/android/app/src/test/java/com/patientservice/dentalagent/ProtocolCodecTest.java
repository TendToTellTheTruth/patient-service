package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.Test;

public class ProtocolCodecTest {
    @Test
    public void fragmentedJsonFrameIsReassembled() {
        byte[] encoded = ProtocolCodec.encodeJson("{\"event\":\"session.start\"}");
        ProtocolCodec.Decoder decoder = new ProtocolCodec.Decoder();

        assertEquals(0, decoder.feed(slice(encoded, 0, 3)).size());
        List<ProtocolCodec.Frame> frames = decoder.feed(slice(encoded, 3, encoded.length));

        assertEquals(1, frames.size());
        assertEquals(ProtocolCodec.TYPE_JSON, frames.get(0).type);
        assertEquals("{\"event\":\"session.start\"}",
                new String(frames.get(0).payload, StandardCharsets.UTF_8));
    }

    @Test
    public void binaryFrameUsesBigEndianLengthAndPreservesPayload() {
        byte[] payload = new byte[] {1, 2, 3, 4};
        byte[] encoded = ProtocolCodec.encodeBinary(ProtocolCodec.TYPE_AUDIO_PCM, payload);

        assertArrayEquals(new byte[] {0, 0, 0, 5, 2, 1, 2, 3, 4}, encoded);
    }

    @Test
    public void decoderReturnsCoalescedFramesInOrder() {
        byte[] first = ProtocolCodec.encodeJson("{\"event\":\"one\"}");
        byte[] second = ProtocolCodec.encodeBinary(ProtocolCodec.TYPE_TTS_PCM, new byte[] {8, 9});
        ProtocolCodec.Decoder decoder = new ProtocolCodec.Decoder();

        List<ProtocolCodec.Frame> frames = decoder.feed(join(first, second));

        assertEquals(2, frames.size());
        assertEquals(ProtocolCodec.TYPE_JSON, frames.get(0).type);
        assertEquals(ProtocolCodec.TYPE_TTS_PCM, frames.get(1).type);
        assertArrayEquals(new byte[] {8, 9}, frames.get(1).payload);
    }

    @Test
    public void oversizedFrameIsRejectedBeforeAllocation() {
        byte[] header = new byte[] {0, 32, 0, 1};
        ProtocolCodec.Decoder decoder = new ProtocolCodec.Decoder();

        assertThrows(IllegalArgumentException.class, () -> decoder.feed(header));
    }

    private static byte[] slice(byte[] value, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(value, from, out, 0, out.length);
        return out;
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] out = new byte[first.length + second.length];
        System.arraycopy(first, 0, out, 0, first.length);
        System.arraycopy(second, 0, out, first.length, second.length);
        return out;
    }
}

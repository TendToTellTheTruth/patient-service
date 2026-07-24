package com.patientservice.dentalagent;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ProtocolCodec {
    public static final int TYPE_JSON = 1;
    public static final int TYPE_AUDIO_PCM = 2;
    public static final int TYPE_TTS_PCM = 3;
    public static final int MAX_FRAME_BYTES = 2 * 1024 * 1024;

    private ProtocolCodec() {}

    public static byte[] encodeJson(String json) {
        if (json == null) throw new IllegalArgumentException("json is required");
        return encode(TYPE_JSON, json.getBytes(StandardCharsets.UTF_8));
    }

    public static byte[] encodeBinary(int type, byte[] payload) {
        if (type == TYPE_JSON) throw new IllegalArgumentException("use encodeJson for JSON");
        return encode(type, payload);
    }

    private static byte[] encode(int type, byte[] payload) {
        requireSupportedType(type);
        if (payload == null) throw new IllegalArgumentException("payload is required");
        int length = payload.length + 1;
        if (length > MAX_FRAME_BYTES) throw new IllegalArgumentException("frame exceeds limit");
        ByteBuffer frame = ByteBuffer.allocate(4 + length).order(ByteOrder.BIG_ENDIAN);
        frame.putInt(length);
        frame.put((byte) type);
        frame.put(payload);
        return frame.array();
    }

    private static void requireSupportedType(int type) {
        if (type != TYPE_JSON && type != TYPE_AUDIO_PCM && type != TYPE_TTS_PCM) {
            throw new IllegalArgumentException("unsupported frame type: " + type);
        }
    }

    public static final class Frame {
        public final int type;
        public final byte[] payload;

        Frame(int type, byte[] payload) {
            this.type = type;
            this.payload = payload;
        }
    }

    public static final class Decoder {
        private byte[] pending = new byte[0];

        public List<Frame> feed(byte[] chunk) {
            if (chunk == null || chunk.length == 0) return List.of();
            ByteArrayOutputStream combined = new ByteArrayOutputStream(pending.length + chunk.length);
            combined.writeBytes(pending);
            combined.writeBytes(chunk);
            byte[] data = combined.toByteArray();
            List<Frame> frames = new ArrayList<>();
            int offset = 0;
            while (data.length - offset >= 4) {
                int length = ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).getInt();
                if (length < 1) {
                    pending = new byte[0];
                    throw new IllegalArgumentException("invalid frame length: " + length);
                }
                if (length > MAX_FRAME_BYTES) {
                    pending = new byte[0];
                    throw new IllegalArgumentException("frame exceeds limit: " + length);
                }
                if (data.length - offset < 4 + length) break;
                int type = data[offset + 4] & 0xff;
                requireSupportedType(type);
                byte[] payload = Arrays.copyOfRange(data, offset + 5, offset + 4 + length);
                frames.add(new Frame(type, payload));
                offset += 4 + length;
            }
            pending = Arrays.copyOfRange(data, offset, data.length);
            return frames;
        }
    }
}

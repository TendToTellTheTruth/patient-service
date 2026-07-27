package com.patientservice.dentalagent;

import java.io.ByteArrayOutputStream;

public final class PcmConverter {
    private static final int INPUT_CHANNELS = 8;
    private static final int BYTES_PER_SAMPLE = 2;
    private static final int INPUT_FRAME_BYTES = INPUT_CHANNELS * BYTES_PER_SAMPLE;
    private static final int DOWNSAMPLE_RATIO = 3;
    private static final int MIC_LEFT_CHANNEL = 4;
    private static final int MIC_RIGHT_CHANNEL = 5;

    private byte[] pending = new byte[0];
    private long inputFrameIndex = 0;

    public synchronized byte[] convert(byte[] chunk) {
        if (chunk == null || chunk.length == 0) return new byte[0];
        byte[] data = new byte[pending.length + chunk.length];
        System.arraycopy(pending, 0, data, 0, pending.length);
        System.arraycopy(chunk, 0, data, pending.length, chunk.length);
        int completeBytes = data.length - (data.length % INPUT_FRAME_BYTES);
        ByteArrayOutputStream output = new ByteArrayOutputStream(
                (completeBytes / INPUT_FRAME_BYTES / DOWNSAMPLE_RATIO + 1) * 2
        );
        for (int offset = 0; offset < completeBytes; offset += INPUT_FRAME_BYTES) {
            short left = readLe16(data, offset + MIC_LEFT_CHANNEL * BYTES_PER_SAMPLE);
            short right = readLe16(data, offset + MIC_RIGHT_CHANNEL * BYTES_PER_SAMPLE);
            if (inputFrameIndex % DOWNSAMPLE_RATIO == 0) {
                short mono = (short) (((int) left + (int) right) / 2);
                output.write(mono & 0xff);
                output.write((mono >> 8) & 0xff);
            }
            inputFrameIndex += 1;
        }
        int remaining = data.length - completeBytes;
        pending = new byte[remaining];
        System.arraycopy(data, completeBytes, pending, 0, remaining);
        return output.toByteArray();
    }

    public synchronized int pendingByteCount() {
        return pending.length;
    }

    public synchronized void reset() {
        pending = new byte[0];
        inputFrameIndex = 0;
    }

    private static short readLe16(byte[] bytes, int offset) {
        return (short) ((bytes[offset] & 0xff) | (bytes[offset + 1] << 8));
    }
}

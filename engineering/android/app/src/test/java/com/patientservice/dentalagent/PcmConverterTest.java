package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import org.junit.Test;

public class PcmConverterTest {
    @Test
    public void mixesCh4Ch5AndDownsamples48kEightChannelPcmTo16kMono() {
        PcmConverter converter = new PcmConverter();
        byte[] input = framesWithCh4Ch5(
                new int[][] {
                    {300, 600},
                    {600, 900},
                    {900, 1200},
                    {1200, 1800},
                    {1500, 2100},
                    {1800, 2400},
                }
        );

        byte[] output = converter.convert(input);

        assertArrayEquals(samples(450, 1500), output);
    }

    @Test
    public void incompleteEightChannelFrameIsCarriedToNextCall() {
        PcmConverter converter = new PcmConverter();
        byte[] complete = framesWithCh4Ch5(
                new int[][] {{300, 600}, {600, 900}, {900, 1200}, {1200, 1800}}
        );

        byte[] first = converter.convert(slice(complete, 0, 19));
        byte[] second = converter.convert(slice(complete, 19, complete.length));

        assertArrayEquals(samples(450), first);
        assertArrayEquals(samples(1500), second);
        assertEquals(0, converter.pendingByteCount());
    }

    private static byte[] framesWithCh4Ch5(int[][] channels) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int[] pair : channels) {
            writeLe16(out, 11_000);
            writeLe16(out, -11_000);
            writeLe16(out, 0);
            writeLe16(out, 0);
            writeLe16(out, pair[0]);
            writeLe16(out, pair[1]);
            writeLe16(out, 0);
            writeLe16(out, 0);
        }
        return out.toByteArray();
    }

    private static byte[] samples(int... values) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int value : values) writeLe16(out, value);
        return out.toByteArray();
    }

    private static void writeLe16(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >> 8) & 0xff);
    }

    private static byte[] slice(byte[] value, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(value, from, out, 0, out.length);
        return out;
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import org.json.JSONObject;
import org.junit.Test;

public final class BandEcgParserTest {
    @Test public void downsamples500HzToThe250HzOppoChartRate() throws Exception {
        float[] samples = new float[1000];
        for (int index = 0; index < samples.length; index++) samples[index] = index;
        BandEcgParser.Ecg ecg = BandEcgParser.parseRecord(
                record(1_700_000_000, 2, 500, 72, 1, samples));
        assertEquals(1_700_000_000L, ecg.startSec);
        assertEquals(2, ecg.durationSec);
        assertEquals(500, ecg.sampleRate);
        assertEquals(72, ecg.avgHeartRate);
        assertEquals("窦性心律", ecg.resultName());
        assertEquals(1_700_000_000_000L, ecg.startMs());
        assertEquals(1_700_000_002_000L, ecg.endMs());
        assertEquals(500, ecg.waveform.length);
        assertEquals(0f, ecg.waveform[0], 0f);
        assertEquals(2f, ecg.waveform[1], 0f);
        assertEquals(998f, ecg.waveform[499], 0f);
        JSONObject data = new JSONObject(ecg.data);
        String[] ecgValues = data.getString("ecg").split(",");
        assertEquals("1", ecgValues[0]);
        assertEquals("ecg", ecgValues[1]);
        assertEquals(500, ecgValues.length - 2);
        String[] heartValues = data.getString("heartRate").split(",");
        assertEquals("1", heartValues[0]);
        assertEquals("heartRate", heartValues[1]);
        assertEquals(2, heartValues.length - 2);
        assertEquals("72", heartValues[2]);
    }

    @Test public void readsTheFdsEnvelopeTheBandPushes() {
        float[] samples = new float[1000];
        for (int index = 0; index < samples.length; index++) samples[index] = index;
        byte[] raw = record(1_700_000_000, 2, 500, 72, 1, samples);
        BandEcgParser.Ecg fromFile = BandEcgParser.parseFile(fds(raw, 0x2c));
        BandEcgParser.Ecg fromRecord = BandEcgParser.parseRecord(raw);
        assertEquals(1_700_000_000L, fromFile.startSec);
        assertEquals(2, fromFile.durationSec);
        assertEquals(72, fromFile.avgHeartRate);
        assertEquals("窦性心律", fromFile.resultName());
        assertEquals(500, fromFile.waveform.length);
        assertEquals(fromRecord.data, fromFile.data);
    }

    @Test public void rejectsBadChecksumAndForeignFiles() {
        byte[] raw = record(1_700_000_000, 2, 500, 72, 1, new float[500]);
        byte[] file = fds(raw, 0x2c);
        file[file.length - 1] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> BandEcgParser.parseFile(file));
        assertThrows(IllegalArgumentException.class,
                () -> BandEcgParser.parseFile(fds(raw, 0x28)));
    }

    @Test public void keepsNative250HzSamples() {
        float[] samples = new float[500];
        for (int index = 0; index < samples.length; index++) samples[index] = index;
        BandEcgParser.Ecg ecg = BandEcgParser.parseRecord(
                record(1_700_000_000, 2, 250, 72, 0, samples));
        assertEquals(500, ecg.waveform.length);
        assertEquals(499f, ecg.waveform[499], 0f);
        assertEquals("不确定", ecg.resultName());
    }

    @Test public void extraSamplesAreCappedByTheMeasurementWindow() {
        float[] samples = new float[1100];
        for (int index = 0; index < samples.length; index++) samples[index] = index;
        BandEcgParser.Ecg ecg = BandEcgParser.parseRecord(
                record(1_700_000_000, 2, 500, 72, 1, samples));
        assertEquals(500, ecg.waveform.length);
        assertEquals(998f, ecg.waveform[499], 0f);
    }

    @Test public void malformedFilesAndHeadersAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> BandEcgParser.parseRecord(new byte[25]));
        assertThrows(IllegalArgumentException.class,
                () -> BandEcgParser.parseRecord(
                        record(0, 2, 500, 72, 1, new float[500])));
        assertThrows(IllegalArgumentException.class,
                () -> BandEcgParser.parseRecord(
                        record(1_700_000_000, 2, 500, 72, 9, new float[500])));
    }

    @Test public void resultNamesAreStable() {
        assertEquals("不确定", BandEcgParser.resultName(0));
        assertEquals("窦性心律", BandEcgParser.resultName(1));
        assertEquals("房颤", BandEcgParser.resultName(2));
        assertEquals("窦性心动过缓", BandEcgParser.resultName(3));
        assertEquals("窦性心动过速", BandEcgParser.resultName(4));
    }

    private static byte[] record(long start, int duration, int rate, int average, int result,
            float[] samples) {
        byte[] raw = new byte[22 + samples.length * 4];
        ByteBuffer buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0, (int) start);
        raw[4] = 32;
        raw[5] = 2;
        raw[6] = 0;
        raw[7] = (byte) 0xf8;
        buffer.putInt(8, (int) start);
        buffer.put(12, (byte) duration);
        buffer.putShort(13, (short) rate);
        buffer.put(15, (byte) average);
        buffer.put(16, (byte) result);
        for (int index = 0; index < samples.length; index++) {
            buffer.putFloat(22 + index * 4, samples[index]);
        }
        return raw;
    }

    private static byte[] fds(byte[] record, int descriptor) {
        int payload = record.length - 6;
        byte[] file = new byte[7 + payload + 4];
        System.arraycopy(record, 0, file, 0, 6);
        file[6] = (byte) descriptor;
        System.arraycopy(record, 6, file, 7, payload);
        CRC32 crc = new CRC32();
        crc.update(file, 0, file.length - 4);
        long value = crc.getValue();
        file[file.length - 4] = (byte) value;
        file[file.length - 3] = (byte) (value >>> 8);
        file[file.length - 2] = (byte) (value >>> 16);
        file[file.length - 1] = (byte) (value >>> 24);
        return file;
    }
}

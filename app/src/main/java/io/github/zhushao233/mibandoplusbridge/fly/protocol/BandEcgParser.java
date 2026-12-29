// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.CRC32;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Parses the ECG record the band sends after a user-started measurement. The band delivers it
 * as a daily-type 11 FDS file (version 2, fileType 0): a 7-byte file id, the record payload and
 * a trailing CRC32. The record has a 22-byte header followed by little-endian float samples.
 */
public final class BandEcgParser {
    public static final int DAILY_TYPE = 11;
    private static final int BODY = 22;
    private static final int OPPO_RATE = 250;
    private static final int MAX_FILE_BYTES = 1024 * 1024;

    private BandEcgParser() {}

    public static final class Ecg {
        public final long startSec;
        public final int durationSec;
        public final int sampleRate;
        public final int avgHeartRate;
        public final int analysisResult;
        public final float[] waveform;
        public final String data;

        Ecg(long startSec, int durationSec, int sampleRate, int avgHeartRate,
                int analysisResult, float[] waveform, String data) {
            this.startSec = startSec;
            this.durationSec = durationSec;
            this.sampleRate = sampleRate;
            this.avgHeartRate = avgHeartRate;
            this.analysisResult = analysisResult;
            this.waveform = waveform;
            this.data = data;
        }

        public long startMs() {
            return startSec * 1000L;
        }

        public long endMs() {
            return startMs() + durationSec * 1000L;
        }

        public String resultId() {
            return Integer.toString(analysisResult);
        }

        public String resultName() {
            return BandEcgParser.resultName(analysisResult);
        }
    }

    /** Parses a whole FDS file received from the band and validates its CRC and descriptor. */
    public static Ecg parseFile(byte[] file) {
        if (file == null || file.length < 12 || file.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("ECG_FILE_LENGTH");
        }
        CRC32 crc = new CRC32();
        crc.update(file, 0, file.length - 4);
        if (crc.getValue() != u32(file, file.length - 4)) {
            throw new IllegalArgumentException("ECG_FILE_CRC");
        }
        int descriptor = file[6] & 0xff;
        if (((descriptor & 0x7f) >>> 2) != DAILY_TYPE || (descriptor & 3) != 0
                || (file[5] & 0xff) != 2) {
            throw new IllegalArgumentException("ECG_FILE_TYPE");
        }
        int payload = file.length - 7 - 4;
        if (payload < 16) throw new IllegalArgumentException("ECG_FILE_LENGTH");
        byte[] raw = new byte[6 + payload];
        System.arraycopy(file, 0, raw, 0, 6);
        System.arraycopy(file, 7, raw, 6, payload);
        try {
            return parseRecord(raw);
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    /** Parses the record bytes (including the 6-byte file-id prefix) sent by the band. */
    public static Ecg parseRecord(byte[] raw) {
        if (raw == null || raw.length < BODY + 4 || (raw.length - BODY) % 4 != 0) {
            throw new IllegalArgumentException("ECG_FILE_LENGTH");
        }
        ByteBuffer buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        long rawStart = buffer.getInt(8) & 0xffff_ffffL;
        int rawDuration = raw[12] & 0xff;
        int rawRate = buffer.getShort(13) & 0xffff;
        int rawAvg = raw[15] & 0xff;
        int rawResult = raw[16] & 0xff;
        if (rawStart <= 0 || rawDuration < 1 || rawDuration > 600
                || rawRate < 100 || rawRate > 4000
                || rawAvg < 1 || rawAvg > 250
                || rawResult < 0 || rawResult > 4) {
            throw new IllegalArgumentException("ECG_HEADER_INVALID");
        }

        int sampleCount = (raw.length - BODY) / 4;
        if (sampleCount < 1) throw new IllegalArgumentException("ECG_SAMPLES_MISSING");
        long possible = (long) sampleCount * OPPO_RATE / rawRate;
        long wanted = (long) rawDuration * OPPO_RATE;
        int count = (int) Math.min(possible, wanted);
        if (count < 1) throw new IllegalArgumentException("ECG_SAMPLES_MISSING");
        float[] waveform = new float[count];
        StringBuilder ecg = new StringBuilder(count * 10 + 16);
        ecg.append("1,ecg");
        for (int index = 0; index < count; index++) {
            int source = (int) ((long) index * rawRate / OPPO_RATE);
            float value = buffer.getFloat(BODY + source * 4);
            if (!Float.isFinite(value)) throw new IllegalArgumentException("ECG_SAMPLE_INVALID");
            waveform[index] = value;
            ecg.append(',').append(Float.toString(value));
        }
        StringBuilder heart = new StringBuilder(rawDuration * 4 + 16);
        heart.append("1,heartRate");
        for (int second = 0; second < rawDuration; second++) {
            heart.append(',').append(rawAvg);
        }
        JSONObject data = new JSONObject();
        try {
            data.put("ecg", ecg.toString());
            data.put("heartRate", heart.toString());
        } catch (JSONException impossible) {
            throw new IllegalStateException("ECG_DATA_SERIALIZATION_FAILED", impossible);
        }
        return new Ecg(rawStart, rawDuration, rawRate, rawAvg, rawResult, waveform,
                data.toString());
    }

    public static String resultName(int analysisResult) {
        return switch (analysisResult) {
            case 1 -> "窦性心律";
            case 2 -> "房颤";
            case 3 -> "窦性心动过缓";
            case 4 -> "窦性心动过速";
            default -> "不确定";
        };
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException("ECG_HASH_UNAVAILABLE", impossible);
        }
    }

    private static long u32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xffL)
                | ((bytes[offset + 1] & 0xffL) << 8)
                | ((bytes[offset + 2] & 0xffL) << 16)
                | ((bytes[offset + 3] & 0xffL) << 24);
    }
}

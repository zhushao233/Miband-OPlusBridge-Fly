// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import org.json.JSONException;
import org.json.JSONObject;

/** One queued ECG record, already normalized for the OPPO Health table 1012 contract. */
public final class EcgPayload {
    public final String recordId;
    public final String deviceId;
    public final long startMs;
    public final long endMs;
    public final int avgHeartRate;
    public final String resultId;
    public final String resultName;
    public final String data;

    public EcgPayload(String recordId, String deviceId, long startMs, long endMs,
            int avgHeartRate, String resultId, String resultName, String data) {
        if (recordId == null || recordId.isBlank() || recordId.length() > 256
                || deviceId == null || deviceId.isBlank() || deviceId.length() > 128
                || startMs < 0 || endMs <= startMs || endMs - startMs > 10L * 60L * 1000L
                || avgHeartRate < 1 || avgHeartRate > 250
                || resultId == null || resultId.isBlank() || resultId.length() > 64
                || resultName == null || resultName.isBlank() || resultName.length() > 128
                || data == null || data.isBlank() || data.length() > 512 * 1024) {
            throw new IllegalArgumentException("INVALID_ECG_PAYLOAD");
        }
        this.recordId = recordId;
        this.deviceId = deviceId;
        this.startMs = startMs;
        this.endMs = endMs;
        this.avgHeartRate = avgHeartRate;
        this.resultId = resultId;
        this.resultName = resultName;
        this.data = data;
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("recordId", recordId);
            json.put("deviceId", deviceId);
            json.put("startMs", startMs);
            json.put("endMs", endMs);
            json.put("avgHeartRate", avgHeartRate);
            json.put("resultId", resultId);
            json.put("resultName", resultName);
            json.put("data", data);
        } catch (JSONException impossible) {
            throw new IllegalStateException("ECG_PAYLOAD_SERIALIZATION_FAILED", impossible);
        }
        return json;
    }

    public static EcgPayload fromJson(JSONObject json) {
        if (json == null) throw new IllegalArgumentException("INVALID_ECG_PAYLOAD");
        Object data, recordId, deviceId, startMs, endMs, avg, resultId, resultName;
        try {
            data = json.get("data");
            recordId = json.get("recordId");
            deviceId = json.get("deviceId");
            startMs = json.get("startMs");
            endMs = json.get("endMs");
            avg = json.get("avgHeartRate");
            resultId = json.get("resultId");
            resultName = json.get("resultName");
        } catch (JSONException malformed) {
            throw new IllegalArgumentException("INVALID_ECG_PAYLOAD", malformed);
        }
        if (!(recordId instanceof String) || !(deviceId instanceof String)
                || !(startMs instanceof Number) || !(endMs instanceof Number)
                || !(avg instanceof Number) || !(resultId instanceof String)
                || !(resultName instanceof String) || !(data instanceof String)
                || startMs instanceof Double || endMs instanceof Double
                || avg instanceof Double || startMs instanceof Float
                || endMs instanceof Float || avg instanceof Float) {
            throw new IllegalArgumentException("INVALID_ECG_PAYLOAD");
        }
        return new EcgPayload((String) recordId, (String) deviceId,
                ((Number) startMs).longValue(), ((Number) endMs).longValue(),
                ((Number) avg).intValue(), (String) resultId, (String) resultName, (String) data);
    }
}

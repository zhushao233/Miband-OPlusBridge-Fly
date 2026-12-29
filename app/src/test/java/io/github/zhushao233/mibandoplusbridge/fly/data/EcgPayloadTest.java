// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.json.JSONObject;
import org.junit.Test;

public final class EcgPayloadTest {
    @Test public void roundTripsTheQueuedEcgRecord() throws Exception {
        EcgPayload payload = new EcgPayload("mi-ecg-1-2", "band", 1_700_000_000_000L,
                1_700_000_032_000L, 80, "1", "窦性心律", "{\"ecg\":\"1,ecg,1\"}");
        EcgPayload parsed = EcgPayload.fromJson(new JSONObject(payload.toJson().toString()));
        assertEquals(payload.recordId, parsed.recordId);
        assertEquals(payload.deviceId, parsed.deviceId);
        assertEquals(payload.startMs, parsed.startMs);
        assertEquals(payload.endMs, parsed.endMs);
        assertEquals(payload.avgHeartRate, parsed.avgHeartRate);
        assertEquals(payload.resultId, parsed.resultId);
        assertEquals(payload.resultName, parsed.resultName);
        assertEquals(payload.data, parsed.data);
    }

    @Test public void rejectsUnusableRecords() {
        assertThrows(IllegalArgumentException.class,
                () -> new EcgPayload("", "band", 1, 2, 80, "1", "窦性心律", "{}"));
        assertThrows(IllegalArgumentException.class,
                () -> new EcgPayload("id", "band", 2, 2, 80, "1", "窦性心律", "{}"));
        assertThrows(IllegalArgumentException.class,
                () -> new EcgPayload("id", "band", 1, 2, 251, "1", "窦性心律", "{}"));
        assertThrows(IllegalArgumentException.class,
                () -> new EcgPayload("id", "band", 1, 2, 80, "1", "窦性心律",
                        "x".repeat(512 * 1024 + 1)));
        assertThrows(IllegalArgumentException.class,
                () -> EcgPayload.fromJson(new JSONObject("{\"recordId\":\"id\"}")));
    }
}

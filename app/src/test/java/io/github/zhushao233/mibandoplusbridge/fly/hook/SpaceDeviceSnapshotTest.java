// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SpaceDeviceSnapshotTest {
    @Test public void rawIdsAndUnlistedFieldsNeverLeaveTheHookProcess() throws Exception {
        String payload = SpaceDeviceSnapshot.toJson(List.of(
                new SpaceDeviceSnapshot.Device("AA:BB:CC:DD:EE:FF", "平板", "tablet", "Pad 3"),
                new SpaceDeviceSnapshot.Device("raw-device-id", "耳机", "earbuds", "Buds")));
        JSONArray array = new JSONArray(payload);
        assertEquals(2, array.length());
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.getJSONObject(index);
            assertEquals(32, item.getString("sourceId").length());
            assertFalse(item.has("rawId"));
            assertFalse(item.has("mac"));
        }
        assertFalse(payload.contains("AA:BB"));
        assertFalse(payload.contains("raw-device-id"));
    }

    @Test public void orderAndIdsAreStable() {
        var first = new SpaceDeviceSnapshot.Device("raw-b", "设备乙", "tv", "");
        var second = new SpaceDeviceSnapshot.Device("raw-a", "设备甲", "tablet", "");
        assertEquals(SpaceDeviceSnapshot.toJson(List.of(first, second)),
                SpaceDeviceSnapshot.toJson(List.of(second, first)));
        assertEquals(SpaceDeviceSnapshot.stableId("raw-a"),
                SpaceDeviceSnapshot.stableId(" raw-a "));
        assertNotEquals(SpaceDeviceSnapshot.stableId("raw-a"),
                SpaceDeviceSnapshot.stableId("raw-b"));
    }

    @Test public void blankNamesGetStableFallbackAndEmptyInputIsAnEmptyArray() throws Exception {
        String payload = SpaceDeviceSnapshot.toJson(List.of(
                new SpaceDeviceSnapshot.Device("raw", "  ", "speaker", "")));
        assertEquals("设备", new JSONArray(payload).getJSONObject(0).getString("name"));
        assertEquals("[]", SpaceDeviceSnapshot.toJson(List.of()));
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCenterJsonTest {
    @Test public void sanitizeKeepsOnlyWhitelistedFields() throws Exception {
        String raw = new JSONArray()
                .put(new JSONObject().put("sourceId", "a".repeat(100))
                        .put("name", "平板").put("type", "tablet")
                        .put("modelId", "Pad 3").put("mac", "AA:BB:CC:DD:EE:FF")
                        .put("secret", "drop-me"))
                .put(new JSONObject().put("sourceId", "").put("name", "无标识"))
                .toString();
        String sanitized = DeviceCenterJson.sanitize(raw);
        JSONArray array = new JSONArray(sanitized);
        assertEquals(1, array.length());
        JSONObject item = array.getJSONObject(0);
        assertEquals(64, item.getString("sourceId").length());
        assertFalse(item.has("mac"));
        assertFalse(item.has("secret"));
        assertEquals("平板", item.getString("name"));
    }

    @Test public void decodeMapsTypesAndDropsBandAndPhoneRows() throws Exception {
        String payload = new JSONArray()
                .put(new JSONObject().put("sourceId", "pad").put("name", "平板")
                        .put("type", "tablet").put("modelId", ""))
                .put(new JSONObject().put("sourceId", "tv").put("name", "电视")
                        .put("type", "").put("modelId", "Smart TV"))
                .put(new JSONObject().put("sourceId", "phone").put("name", "手机")
                        .put("type", "phone").put("modelId", ""))
                .put(new JSONObject().put("sourceId", "band").put("name", "手环")
                        .put("type", "wristband").put("modelId", ""))
                .toString();
        var decoded = DeviceCenterJson.decode(payload);
        assertEquals(2, decoded.size());
        assertEquals(DeviceCenterDevice.Kind.TABLET, decoded.get(0).kind());
        assertEquals("cos:pad", decoded.get(0).id());
        assertEquals(DeviceCenterDevice.Kind.TV, decoded.get(1).kind());
    }

    @Test public void localPhoneIsFirstAndNoDuplicatePhoneSurvives() {
        var devices = List.of(
                DeviceCenterDevice.simple("p", "cos:p", "旧手机", DeviceCenterDevice.Kind.PHONE),
                DeviceCenterDevice.simple("pad", "cos:pad", "平板",
                        DeviceCenterDevice.Kind.TABLET));
        var withPhone = DeviceCenterJson.withLocalPhone(devices, "android:123", "我的手机");
        assertEquals(2, withPhone.size());
        assertEquals(DeviceCenterDevice.Kind.PHONE, withPhone.get(0).kind());
        assertEquals("android:123", withPhone.get(0).id());
        assertEquals("cos:pad", withPhone.get(1).id());
    }

    @Test public void invalidPayloadNeverProducesDevices() {
        assertEquals("", DeviceCenterJson.sanitize("{"));
        assertEquals("", DeviceCenterJson.sanitize(""));
        assertTrue(DeviceCenterJson.decode("not-json").isEmpty());
    }

    @Test public void policyRequiresSwitchSessionAndRegistration() {
        assertTrue(DeviceCenterPolicy.canSend(true, true, true));
        assertFalse(DeviceCenterPolicy.canSend(false, true, true));
        assertFalse(DeviceCenterPolicy.canSend(true, false, true));
        assertFalse(DeviceCenterPolicy.canSend(true, true, false));
    }

    @Test public void stableDevicesKeepOnlyPhoneAndHeadsetTargets() {
        var devices = List.of(
                DeviceCenterDevice.simple("phone", "android:phone", "我的手机",
                        DeviceCenterDevice.Kind.PHONE),
                DeviceCenterDevice.simple("pad", "cos:pad", "平板",
                        DeviceCenterDevice.Kind.TABLET),
                DeviceCenterDevice.simple("tv", "cos:tv", "电视",
                        DeviceCenterDevice.Kind.TV),
                DeviceCenterDevice.simple("dots", "cos:dots", "耳机",
                        DeviceCenterDevice.Kind.HEADSET));
        var stable = DeviceCenterPolicy.stableDevices(devices);
        assertEquals(2, stable.size());
        assertEquals(DeviceCenterDevice.Kind.PHONE, stable.get(0).kind());
        assertEquals(DeviceCenterDevice.Kind.HEADSET, stable.get(1).kind());
        assertTrue(DeviceCenterPolicy.stableDevices(null).isEmpty());
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Sanitizes the internal device-space payload and maps it to neutral devices. */
public final class DeviceCenterJson {
    private static final int MAX_DEVICES = 32;
    private static final int MAX_NAME = 96;

    private DeviceCenterJson() {}

    public record Entry(String sourceId, String name, String type, String modelId) {}

    public static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) return "";
        try {
            JSONArray input = new JSONArray(raw);
            JSONArray output = new JSONArray();
            int count = Math.min(input.length(), MAX_DEVICES);
            for (int index = 0; index < count; index++) {
                JSONObject item = input.optJSONObject(index);
                if (item == null) continue;
                String sourceId = clip(item.optString("sourceId", ""), 64);
                String name = clip(item.optString("name", ""), MAX_NAME);
                if (sourceId.isEmpty() || name.isEmpty()) continue;
                output.put(new JSONObject()
                        .put("sourceId", sourceId)
                        .put("name", name)
                        .put("type", clip(item.optString("type", ""), 32))
                        .put("modelId", clip(item.optString("modelId", ""), 96)));
            }
            return output.toString();
        } catch (JSONException invalid) {
            return "";
        }
    }

    public static List<Entry> entries(String sanitized) {
        List<Entry> entries = new ArrayList<>();
        if (sanitized == null || sanitized.isBlank()) return entries;
        try {
            JSONArray input = new JSONArray(sanitized);
            int count = Math.min(input.length(), MAX_DEVICES);
            for (int index = 0; index < count; index++) {
                JSONObject item = input.optJSONObject(index);
                if (item == null) continue;
                String sourceId = item.optString("sourceId", "").trim();
                String name = item.optString("name", "").trim();
                if (sourceId.isEmpty() || name.isEmpty()) continue;
                entries.add(new Entry(sourceId, name,
                        item.optString("type", "").trim(), item.optString("modelId", "").trim()));
            }
        } catch (JSONException ignored) {
        }
        return entries;
    }

    public static List<DeviceCenterDevice> decode(String sanitized) {
        LinkedHashMap<String, DeviceCenterDevice> unique = new LinkedHashMap<>();
        for (Entry entry : entries(sanitized)) {
            DeviceCenterDevice.Kind kind = DeviceCenterDevice.Kind.fromColorOsType(
                    entry.type(), entry.modelId());
            if (kind == null || kind == DeviceCenterDevice.Kind.PHONE) continue;
            String id = "cos:" + entry.sourceId();
            unique.putIfAbsent(id, DeviceCenterDevice.simple(
                    entry.sourceId(), id, entry.name(), kind));
        }
        return new ArrayList<>(unique.values());
    }

    public static List<DeviceCenterDevice> withLocalPhone(
            List<DeviceCenterDevice> devices, String phoneId, String phoneName) {
        ArrayList<DeviceCenterDevice> result = new ArrayList<>();
        String cleanId = phoneId == null || phoneId.isBlank() ? "android-phone" : phoneId.trim();
        String cleanName = phoneName == null || phoneName.isBlank() ? "我的手机" : phoneName.trim();
        result.add(DeviceCenterDevice.simple("local-phone", cleanId, cleanName,
                DeviceCenterDevice.Kind.PHONE));
        if (devices != null) {
            for (DeviceCenterDevice device : devices) {
                if (device == null || device.kind() == DeviceCenterDevice.Kind.PHONE) continue;
                result.add(device);
            }
        }
        return result;
    }

    private static String clip(String value, int limit) {
        if (value == null) return "";
        String clean = value.trim().replaceAll("[\\p{Cntrl}]", "");
        if (clean.length() <= limit) return clean;
        int end = limit;
        if (end > 0 && Character.isHighSurrogate(clean.charAt(end - 1))) end--;
        return clean.substring(0, end).trim();
    }
}

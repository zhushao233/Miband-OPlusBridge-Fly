// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Builds the sanitized device-space snapshot published to the bridge process. */
final class SpaceDeviceSnapshot {
    record Device(String rawId, String name, String type, String modelId) {}

    private static final int MAX_DEVICES = 32;

    private SpaceDeviceSnapshot() {}

    static String toJson(List<Device> devices) {
        LinkedHashMap<String, JSONObject> unique = new LinkedHashMap<>();
        ArrayList<Device> ordered = new ArrayList<>();
        if (devices != null) {
            for (Device device : devices) {
                if (device == null || device.rawId() == null || device.rawId().isBlank()) continue;
                ordered.add(device);
            }
        }
        ordered.sort(Comparator.comparing(device -> stableId(device.rawId())));
        try {
            for (Device device : ordered) {
                if (unique.size() >= MAX_DEVICES) break;
                String sourceId = stableId(device.rawId());
                if (unique.containsKey(sourceId)) continue;
                String name = clip(device.name(), 96);
                if (name.isEmpty()) name = "设备";
                unique.put(sourceId, new JSONObject()
                        .put("sourceId", sourceId)
                        .put("name", name)
                        .put("type", clip(device.type(), 32))
                        .put("modelId", clip(device.modelId(), 96)));
            }
            return new JSONArray(new ArrayList<>(unique.values())).toString();
        } catch (JSONException invalid) {
            return "[]";
        }
    }

    static String stableId(String value) {
        if (value == null) return "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.trim().getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(32);
            for (int index = 0; index < 16; index++) {
                out.append(String.format(Locale.ROOT, "%02x", digest[index] & 0xff));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException unavailable) {
            return "";
        }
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

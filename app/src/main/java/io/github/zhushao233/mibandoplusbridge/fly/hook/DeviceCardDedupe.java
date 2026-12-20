// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Keeps one card for the bridged band after MyDevices has built its final device lists. */
final class DeviceCardDedupe {
    record Card(boolean bridge, String deviceId, String mac, String name, String modelId) {}

    record Band(String deviceId, String mac, String name, String modelId) {
        boolean empty() {
            return blank(deviceId) && blank(mac) && blank(name) && blank(modelId);
        }
    }

    interface Reader<T> {
        Card read(T item);
    }

    private DeviceCardDedupe() {}

    static <T> List<T> dedupe(List<T> items, Band band, Reader<T> reader) {
        if (items == null || items.isEmpty()) return items == null ? List.of() : new ArrayList<>();
        List<T> copy = new ArrayList<>(items);
        if (band == null || band.empty()) return copy;
        List<Card> cards = new ArrayList<>(items.size());
        int bridge = -1;
        int health = -1;
        for (int index = 0; index < items.size(); index++) {
            Card card = null;
            if (reader != null) {
                try {
                    card = reader.read(items.get(index));
                } catch (RuntimeException ignored) {
                }
            }
            cards.add(card);
            if (card == null) continue;
            if (card.bridge() && bridge < 0) bridge = index;
            if (!card.bridge() && health < 0 && matches(card, band)) health = index;
        }
        int keep = bridge >= 0 ? bridge : health;
        if (keep < 0) return copy;
        List<T> result = new ArrayList<>(items.size());
        for (int index = 0; index < items.size(); index++) {
            Card card = cards.get(index);
            boolean managed = card != null && (card.bridge() || matches(card, band));
            if (managed && index != keep) continue;
            result.add(items.get(index));
        }
        return result;
    }

    private static boolean matches(Card card, Band band) {
        String cardId = lower(card.deviceId());
        if (!cardId.isEmpty()) {
            if (cardId.equals(lower(band.deviceId()))) return true;
            for (String id : healthIds(band.mac())) {
                if (cardId.equals(id)) return true;
            }
        }
        String cardMac = normalizeMac(card.mac());
        String bandMac = normalizeMac(band.mac());
        if (!cardMac.isEmpty() && cardMac.equals(bandMac)) return true;
        String cardName = normalizeName(card.name());
        String bandName = normalizeName(band.name());
        if (!cardName.isEmpty() && cardName.equals(bandName)) return true;
        String cardModel = lower(card.modelId());
        String bandModel = lower(band.modelId());
        return !cardModel.isEmpty() && cardModel.equals(bandModel)
                && (cardName.isEmpty() || bandName.isEmpty());
    }

    private static List<String> healthIds(String mac) {
        if (blank(mac)) return List.of();
        String raw = mac.trim();
        String normalized = normalizeMac(raw);
        List<String> ids = new ArrayList<>(6);
        addDigest(ids, raw);
        if (!normalized.isEmpty()) {
            addDigest(ids, ":" + normalized);
            addDigest(ids, normalized);
            String canonical = canonicalMac(normalized);
            if (!canonical.isEmpty()) {
                addDigest(ids, canonical);
                addDigest(ids, canonical.toLowerCase(Locale.ROOT));
                addDigest(ids, normalized.toLowerCase(Locale.ROOT));
            }
        }
        return ids;
    }

    private static String canonicalMac(String normalized) {
        if (normalized == null || normalized.length() != 12) return "";
        for (int index = 0; index < normalized.length(); index++) {
            char value = normalized.charAt(index);
            if (!((value >= '0' && value <= '9') || (value >= 'A' && value <= 'F'))) return "";
        }
        StringBuilder out = new StringBuilder(17);
        for (int index = 0; index < 12; index += 2) {
            if (index > 0) out.append(':');
            out.append(normalized, index, index + 2);
        }
        return out.toString();
    }

    private static void addDigest(List<String> ids, String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                hex.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            }
            String id = hex.toString();
            if (!ids.contains(id)) ids.add(id);
        } catch (NoSuchAlgorithmException ignored) {
        }
    }

    private static String normalizeMac(String value) {
        if (value == null) return "";
        return value.replaceAll("[:\\-\\s]", "").toUpperCase(Locale.ROOT);
    }

    private static String normalizeName(String value) {
        if (value == null) return "";
        return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}

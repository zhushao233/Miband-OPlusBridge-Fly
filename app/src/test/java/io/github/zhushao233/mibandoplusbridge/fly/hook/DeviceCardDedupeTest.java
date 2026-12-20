// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCardDedupeTest {
    private static final String MAC = "AA:BB:CC:DD:EE:FF";

    private record Item(String key) {}

    @Test public void bridgeOnlyKeepsBridgeAndUnrelatedOrder() {
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "watch", unrelated(),
                "bridge", bridge());
        List<Item> input = List.of(new Item("watch"), new Item("bridge"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("watch", "bridge"), keys(result));
        assertNotSame(input, result);
    }

    @Test public void healthOnlyKeepsHealth() {
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health", healthByName(),
                "watch", unrelated());
        List<Item> input = List.of(new Item("health"), new Item("watch"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("health", "watch"), keys(result));
    }

    @Test public void bothCardsKeepBridgeAndRemoveHealth() {
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "watch", unrelated(),
                "health", healthByMacId(),
                "bridge", bridge(),
                "other", unrelated());
        List<Item> input = List.of(
                new Item("watch"), new Item("health"), new Item("bridge"), new Item("other"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("watch", "bridge", "other"), keys(result));
        assertEquals(listOf("watch", "health", "bridge", "other"), keys(input));
    }

    @Test public void multipleHealthCardsKeepOneWhenBridgeIsAbsent() {
        DeviceCardDedupe.Card otherHealth = new DeviceCardDedupe.Card(
                false, "health-2", "", "小米手环 9", "");
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health-1", healthByName(),
                "health-2", otherHealth,
                "watch", unrelated());
        List<Item> input = List.of(
                new Item("health-1"), new Item("health-2"), new Item("watch"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("health-1", "watch"), keys(result));
    }

    @Test public void multipleHealthCardsAllDropWhenBridgeExists() {
        DeviceCardDedupe.Card otherHealth = new DeviceCardDedupe.Card(
                false, "health-2", "", "小米手环 9", "");
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health-1", healthByName(),
                "bridge", bridge(),
                "health-2", otherHealth,
                "watch", unrelated());
        List<Item> input = List.of(
                new Item("health-1"), new Item("bridge"),
                new Item("health-2"), new Item("watch"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("bridge", "watch"), keys(result));
    }

    @Test public void multipleBridgeCardsKeepOnlyFirst() {
        DeviceCardDedupe.Card anotherBridge = new DeviceCardDedupe.Card(
                true, "device-2", "", "小米手环 9", "");
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "bridge-1", bridge(),
                "bridge-2", anotherBridge,
                "watch", unrelated());
        List<Item> input = List.of(
                new Item("bridge-1"), new Item("bridge-2"), new Item("watch"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("bridge-1", "watch"), keys(result));
    }

    @Test public void immutableInputIsNeverModified() {
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health", healthByMacId(),
                "bridge", bridge());
        List<Item> input = List.of(new Item("health"), new Item("bridge"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("health", "bridge"), keys(input));
        assertEquals(List.of("bridge"), keys(result));
        assertNotSame(input, result);
    }

    @Test public void macFormattingAndMd5DeviceIdMatchTheBand() {
        DeviceCardDedupe.Band dashBand = new DeviceCardDedupe.Band(
                "", "aa-bb-cc-dd-ee-ff", "", "");
        DeviceCardDedupe.Card healthByMd5 = new DeviceCardDedupe.Card(
                false, md5(MAC), "", "", "");
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health", healthByMd5,
                "bridge", bridge());
        List<Item> input = List.of(new Item("health"), new Item("bridge"));
        List<Item> result = DeviceCardDedupe.dedupe(input, dashBand, reader(cards));
        assertEquals(List.of("bridge"), keys(result));

        DeviceCardDedupe.Card healthByMac = new DeviceCardDedupe.Card(
                false, "opaque-id", "aa:bb:cc:dd:ee:ff", "", "");
        Map<String, DeviceCardDedupe.Card> macCards = cards(
                "health", healthByMac,
                "bridge", bridge());
        List<Item> macResult = DeviceCardDedupe.dedupe(
                List.of(new Item("health"), new Item("bridge")),
                new DeviceCardDedupe.Band("", MAC, "", ""), reader(macCards));
        assertEquals(List.of("bridge"), keys(macResult));
    }

    @Test public void nameAndModelAreFallbacksOnly() {
        DeviceCardDedupe.Card healthByName = new DeviceCardDedupe.Card(
                false, "health-id", "", " 小米手环  9 ", "");
        DeviceCardDedupe.Card healthByModel = new DeviceCardDedupe.Card(
                false, "health-model-id", "", "", "mi_band_9");
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "by-name", healthByName,
                "by-model", healthByModel,
                "bridge", bridge());
        List<Item> input = List.of(
                new Item("by-name"), new Item("by-model"), new Item("bridge"));
        List<Item> result = DeviceCardDedupe.dedupe(input, band(), reader(cards));
        assertEquals(List.of("bridge"), keys(result));

        DeviceCardDedupe.Card sameModelDifferentName = new DeviceCardDedupe.Card(
                false, "other-id", "", "OPPO Watch", "mi_band_9");
        Map<String, DeviceCardDedupe.Card> unrelatedCards = cards(
                "other", sameModelDifferentName,
                "bridge", bridge());
        List<Item> unchanged = DeviceCardDedupe.dedupe(
                List.of(new Item("other"), new Item("bridge")),
                band(), reader(unrelatedCards));
        assertEquals(List.of("other", "bridge"), keys(unchanged));
    }

    @Test public void emptyBandOrMissingReaderFailsOpenWithNewList() {
        Map<String, DeviceCardDedupe.Card> cards = cards(
                "health", healthByMacId(),
                "bridge", bridge());
        List<Item> input = List.of(new Item("health"), new Item("bridge"));

        List<Item> emptyBand = DeviceCardDedupe.dedupe(
                input, new DeviceCardDedupe.Band("", "", "", ""), reader(cards));
        assertEquals(List.of("health", "bridge"), keys(emptyBand));
        assertNotSame(input, emptyBand);

        List<Item> nullReader = DeviceCardDedupe.dedupe(input, band(), null);
        assertEquals(List.of("health", "bridge"), keys(nullReader));
        assertNotSame(input, nullReader);

        List<Item> empty = DeviceCardDedupe.dedupe(List.of(), band(), reader(cards));
        assertTrue(empty.isEmpty());
    }

    private static DeviceCardDedupe.Band band() {
        return new DeviceCardDedupe.Band("device-1", MAC, "小米手环 9", "mi_band_9");
    }

    private static DeviceCardDedupe.Card bridge() {
        return new DeviceCardDedupe.Card(
                true, "device-1", MAC, "小米手环 9", "mi_band_9");
    }

    private static DeviceCardDedupe.Card healthByMacId() {
        return new DeviceCardDedupe.Card(
                false, md5(MAC), MAC, "小米手环 9", "mi_band_9");
    }

    private static DeviceCardDedupe.Card healthByName() {
        return new DeviceCardDedupe.Card(
                false, "health-1", "", "小米手环 9", "");
    }

    private static DeviceCardDedupe.Card unrelated() {
        return new DeviceCardDedupe.Card(
                false, "watch-1", "11:22:33:44:55:66", "OPPO Watch 4", "ow4");
    }

    private static Map<String, DeviceCardDedupe.Card> cards(Object... pairs) {
        Map<String, DeviceCardDedupe.Card> cards = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            cards.put((String) pairs[index], (DeviceCardDedupe.Card) pairs[index + 1]);
        }
        return cards;
    }

    private static DeviceCardDedupe.Reader<Item> reader(
            Map<String, DeviceCardDedupe.Card> cards) {
        return item -> cards.get(item.key());
    }

    private static List<String> keys(List<Item> items) {
        List<String> keys = new ArrayList<>(items.size());
        for (Item item : items) keys.add(item.key());
        return keys;
    }

    private static List<String> listOf(String... values) {
        return List.of(values);
    }

    private static String md5(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(32);
            for (byte item : digest) out.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            return out.toString();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }
}

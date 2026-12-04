// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class ModuleReceiptStoreTest {
    private static final long NOW = 1_800_000_000_000L;

    private static ModuleReceiptStore.Receipt receipt(
            String state, String bootId, long at, String version) {
        return new ModuleReceiptStore.Receipt(
                "com.mi.health", "com.mi.health", state, version, bootId, at, "");
    }

    @Test public void freshReceiptKeepsItsState() {
        assertEquals(ModuleReceiptStore.INITIALIZED, ModuleReceiptStore.effectiveState(
                receipt(ModuleReceiptStore.INITIALIZED, "boot-4", NOW, "1.0"),
                "boot-4", "1.0", NOW));
    }

    @Test public void anotherBootMakesTheReceiptStale() {
        assertEquals(ModuleReceiptStore.STALE, ModuleReceiptStore.effectiveState(
                receipt(ModuleReceiptStore.INITIALIZED, "boot-4", NOW, "1.0"),
                "boot-5", "1.0", NOW));
    }

    @Test public void oldReceiptExpires() {
        assertEquals(ModuleReceiptStore.STALE, ModuleReceiptStore.effectiveState(
                receipt(ModuleReceiptStore.INITIALIZED, "boot-4", NOW, "1.0"),
                "boot-4", "1.0", NOW + 73L * 60L * 60L * 1000L));
    }

    @Test public void moduleUpdateMakesAnOldProcessStale() {
        assertEquals(ModuleReceiptStore.STALE, ModuleReceiptStore.effectiveState(
                receipt(ModuleReceiptStore.INITIALIZED, "boot-4", NOW, "1.0"),
                "boot-4", "1.1", NOW));
    }
}

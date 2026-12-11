// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import java.util.UUID;

/** Matches GATT write callbacks to the one operation currently submitted on the link. */
final class BleWriteTracker {
    private long lastId;
    private long activeId;
    private UUID activeUuid;

    synchronized void begin(long id, UUID uuid) {
        if (id <= 0 || uuid == null) throw new IllegalArgumentException("INVALID_BLE_WRITE");
        if (id <= lastId) throw new IllegalArgumentException("BLE_WRITE_ID_NOT_MONOTONIC");
        if (activeId != 0) throw new IllegalStateException("BLE_WRITE_IN_FLIGHT");
        lastId = id;
        activeId = id;
        activeUuid = uuid;
    }

    synchronized boolean matches(long id, UUID uuid) {
        return uuid != null && activeId == id && activeUuid.equals(uuid);
    }

    synchronized boolean complete(long id, UUID uuid) {
        if (!matches(id, uuid)) return false;
        clear();
        return true;
    }

    synchronized void abandon(long id) {
        if (activeId == id) clear();
    }

    synchronized boolean isActive(long id) {
        return activeId == id;
    }

    private void clear() {
        activeId = 0;
        activeUuid = null;
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

/** Pure caller rule for the exported device card provider. */
final class DeviceCardAccess {
    private DeviceCardAccess() {}

    /** Self, device space and Health may read the card. Root and the developer shell are not callers. */
    static boolean readerAllowed(int uid, int selfUid, int... hostUids) {
        if (uid <= 0) return false;
        if (uid == selfUid) return true;
        if (hostUids == null) return false;
        for (int hostUid : hostUids) {
            if (hostUid > 0 && uid == hostUid) return true;
        }
        return false;
    }

    /** The bridge row is published from the binding alone; legacy {@code space-card.yield} is ignored. */
    static boolean bridgeCardPublished(boolean registered, String deviceId) {
        return registered && deviceId != null && !deviceId.isBlank();
    }
}

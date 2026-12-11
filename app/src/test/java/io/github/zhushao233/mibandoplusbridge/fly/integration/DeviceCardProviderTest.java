// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCardProviderTest {
    @Test public void onlySelfAndInstalledHostsMayReadTheCard() {
        int self = 10123;
        int space = 10124;
        int health = 10125;
        assertTrue(DeviceCardAccess.readerAllowed(self, self, space, health));
        assertTrue(DeviceCardAccess.readerAllowed(space, self, space, health));
        assertTrue(DeviceCardAccess.readerAllowed(health, self, space, health));
        assertFalse(DeviceCardAccess.readerAllowed(0, self, space, health));
        assertFalse(DeviceCardAccess.readerAllowed(2000, self, space, health));
        assertFalse(DeviceCardAccess.readerAllowed(10126, self, space, health));
        assertFalse(DeviceCardAccess.readerAllowed(10126, self, -1, -1));
        assertFalse(DeviceCardAccess.readerAllowed(-1, self, -1, -1));
    }

    @Test public void yieldOnlyAppliesToMatchingNonNegativeBootCount() {
        assertTrue(DeviceCardProvider.SpaceYield.shouldYield(true, 12, 12, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(false, 12, 12, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, 11, 12, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, -1, 12, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, -1, -1, 1_000L, 2_000L, 5_000L));
    }

    @Test public void yieldNeedsALiveLease() {
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, 12, 12, 0L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, 12, 12, 3_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.shouldYield(true, 12, 12, 1_000L, 7_000L, 5_000L));
    }

    @Test public void onlyAFreshListObservationCounts() {
        assertTrue(DeviceCardProvider.SpaceYield.listPresent(true, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.listPresent(false, 1_000L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.listPresent(true, 1_000L, 7_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.listPresent(true, 0L, 2_000L, 5_000L));
        assertFalse(DeviceCardProvider.SpaceYield.listPresent(true, 3_000L, 2_000L, 5_000L));
    }

    @Test public void sessionResetOnlyDropsOlderWrites() {
        assertTrue(DeviceCardProvider.SpaceYield.writtenBefore(1_000L, 2_000L));
        assertFalse(DeviceCardProvider.SpaceYield.writtenBefore(2_000L, 2_000L));
        assertFalse(DeviceCardProvider.SpaceYield.writtenBefore(3_000L, 2_000L));
        assertFalse(DeviceCardProvider.SpaceYield.writtenBefore(0L, 2_000L));
        assertTrue(DeviceCardProvider.SpaceYield.writtenBefore(1_000L, 0L));
    }
}

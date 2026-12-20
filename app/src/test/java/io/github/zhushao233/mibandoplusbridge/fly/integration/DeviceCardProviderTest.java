// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import java.lang.reflect.Method;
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

    @Test public void bridgeCardIsPublishedFromBindingAlone() {
        assertTrue(DeviceCardAccess.bridgeCardPublished(true, "device-1"));
        assertFalse(DeviceCardAccess.bridgeCardPublished(false, "device-1"));
        assertFalse(DeviceCardAccess.bridgeCardPublished(true, ""));
        assertFalse(DeviceCardAccess.bridgeCardPublished(true, " "));
        assertFalse(DeviceCardAccess.bridgeCardPublished(true, null));
    }

    @Test public void legacySpaceYieldGateIsRemoved() {
        for (Method method : DeviceCardProvider.class.getDeclaredMethods()) {
            assertNotEquals("spaceYielded", method.getName());
        }
    }
}

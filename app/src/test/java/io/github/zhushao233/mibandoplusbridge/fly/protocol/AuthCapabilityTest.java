// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import io.github.zhushao233.mibandoplusbridge.fly.data.TransportObservation;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class AuthCapabilityTest {
    @Test public void defaultAuthenticationKeepsOfficialCapabilityAndAddsDnd() {
        int capability = SppDiagnosticClient.authCapability(
                TransportObservation.APP_CAPABILITY, true, false);
        assertEquals(0x19016E6, capability);
        assertEquals(0, capability & TransportObservation.MILINK);
    }

    @Test public void enabledDebugDeviceCenterAdvertisesMilinkInAuthDeviceInfo() {
        int capability = SppDiagnosticClient.authCapability(
                TransportObservation.APP_CAPABILITY, true, true);
        assertEquals(0x19016F6, capability);
        var info = SppDiagnosticClient.authDeviceInfo(36, "test-phone", "CN", capability);
        assertEquals(capability, info.getUnknown3());
        assertEquals(36f, info.getPhoneApiLevel(), 0f);
        assertEquals("test-phone", info.getPhoneName());
        assertEquals("CN", info.getRegion());
    }

    @Test public void releaseBuildNeverAdvertisesMilink() {
        int capability = SppDiagnosticClient.authCapability(
                TransportObservation.APP_CAPABILITY, false, true);
        assertEquals(0x19016E6, capability);
        assertEquals(0, capability & TransportObservation.MILINK);
    }
}

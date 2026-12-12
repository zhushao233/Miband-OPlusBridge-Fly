// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HealthConnectPolicyTest {
    @Test public void oldHostsKeepTheUserSwitch() {
        assertFalse(HealthConnectPolicy.officialHealthConnectAvailable(6_093_700L, false));
        assertTrue(HealthConnectPolicy.officialHealthConnectAvailable(6_093_700L, true));
        assertTrue(HealthConnectPolicy.shouldMirror(true, false, false));
    }

    @Test public void officialHealthConnectStopsAutomaticMirroring() {
        assertTrue(HealthConnectPolicy.officialHealthConnectAvailable(6_111_100L, false));
        assertFalse(HealthConnectPolicy.shouldMirror(true, true, false));
        assertTrue(HealthConnectPolicy.shouldMirror(true, true, true));
    }

    @Test public void aDisabledUserSwitchAlwaysWins() {
        assertFalse(HealthConnectPolicy.shouldMirror(false, false, false));
        assertFalse(HealthConnectPolicy.shouldMirror(false, true, true));
    }

    @Test public void migrationRunsOnceAndOnlyAfterOfficialTakeover() {
        assertFalse(HealthConnectPolicy.shouldMigrate(false, false));
        assertTrue(HealthConnectPolicy.shouldMigrate(true, false));
        assertFalse(HealthConnectPolicy.shouldMigrate(true, true));
        assertFalse(HealthConnectPolicy.shouldMigrate(false, true));
    }
}

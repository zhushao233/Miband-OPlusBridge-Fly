// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class BetaPolicyTest {
    @Test public void deadlineBoundary() {
        long deadline = 1_796_513_400_000L;
        assertFalse(BetaPolicy.expired(deadline, deadline - 1L));
        assertTrue(BetaPolicy.expired(deadline, deadline));
        assertTrue(BetaPolicy.expired(deadline, deadline + 1L));
    }

    @Test public void zeroDeadlineNeverExpires() {
        assertFalse(BetaPolicy.expired(0L, Long.MAX_VALUE));
    }

    @Test public void configuredPublicBetaCarriesExpectedDeadline() {
        if (!BetaPolicy.hasDeadline()) return;
        assertEquals(1_796_513_400_000L, BetaPolicy.EXPIRES_AT_MS);
        assertEquals("2026-12-06 07:30", BetaPolicy.EXPIRES_TEXT);
    }
}

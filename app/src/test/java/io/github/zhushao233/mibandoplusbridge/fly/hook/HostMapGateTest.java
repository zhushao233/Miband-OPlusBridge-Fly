// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HostMapGateTest {
    @Test public void hostMapHasFindRowRole() {
        assertEquals(25, HostAnchorResolver.roleNames().size());
        assertTrue(HostAnchorResolver.roleNames().contains(HostAnchorResolver.FIND_ROW));
    }

    @Test public void unknownAllowsOnlyReadPaths() {
        assertTrue(HostMap.allowed(null, false));
        assertFalse(HostMap.allowed(null, true));
    }

    @Test public void unresolvedAnchorsNeverInstall() {
        assertFalse(HostMap.allowed(anchor("deviceCard", HostAnchorResolver.State.MISSING,
                "none"), false));
        assertFalse(HostMap.allowed(anchor("deviceRow", HostAnchorResolver.State.AMBIGUOUS,
                "signature"), true));
        assertFalse(HostMap.allowed(anchor(HostAnchorResolver.FIND_ROW,
                HostAnchorResolver.State.AMBIGUOUS, "signature"), false));
    }

    @Test public void writePathsRejectGenericFallback() {
        assertTrue(HostMap.allowed(anchor("loginDebug", HostAnchorResolver.State.RESOLVED,
                "fallback"), false));
        assertFalse(HostMap.allowed(anchor("loginDebug", HostAnchorResolver.State.RESOLVED,
                "fallback"), true));
    }

    @Test public void dndUsesItsModuleFallbackForWrite() {
        assertTrue(HostMap.allowed(anchor(HostAnchorResolver.DND,
                HostAnchorResolver.State.RESOLVED, "fallback"), true));
    }

    @Test public void findRowNeverPassesTheWriteGate() {
        assertTrue(HostMap.allowed(anchor(HostAnchorResolver.FIND_ROW,
                HostAnchorResolver.State.RESOLVED, "exact"), false));
        assertFalse(HostMap.allowed(anchor(HostAnchorResolver.FIND_ROW,
                HostAnchorResolver.State.RESOLVED, "exact"), true));
    }

    private static HostAnchorResolver.Anchor anchor(String role,
            HostAnchorResolver.State state, String confidence) {
        return new HostAnchorResolver.Anchor(role, state, confidence, "", "", "", 0);
    }
}

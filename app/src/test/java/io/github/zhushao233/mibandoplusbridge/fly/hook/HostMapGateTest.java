// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HostMapGateTest {
    @Test public void unknownAllowsOnlyReadPaths() {
        assertTrue(HostMap.allowed(null, false));
        assertFalse(HostMap.allowed(null, true));
    }

    @Test public void unresolvedAnchorsNeverInstall() {
        assertFalse(HostMap.allowed(anchor("deviceCard", HostAnchorResolver.State.MISSING,
                "none"), false));
        assertFalse(HostMap.allowed(anchor("deviceRow", HostAnchorResolver.State.AMBIGUOUS,
                "signature"), true));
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

    private static HostAnchorResolver.Anchor anchor(String role,
            HostAnchorResolver.State state, String confidence) {
        return new HostAnchorResolver.Anchor(role, state, confidence, "", "", "", 0);
    }
}

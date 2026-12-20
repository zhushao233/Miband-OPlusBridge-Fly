// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.ArrayList;
import java.util.List;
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

    @Test public void ambiguousAnchorLogsBoundedCandidateDetails() {
        HostAnchorResolver.Anchor anchor = new HostAnchorResolver.Anchor(
                HostAnchorResolver.DEVICE_ROW, HostAnchorResolver.State.AMBIGUOUS,
                "signature", null, "wearable-row", "wearable-classes=2", 2,
                List.of("a.Row", "b.Row"));
        assertTrue(anchor.logLine().contains("candidates=2"));
        assertTrue(anchor.logLine().contains("details=[a.Row,b.Row]"));
    }

    @Test public void ambiguousAnchorCapsLargeCandidateLog() {
        List<String> candidates = new ArrayList<>();
        for (int i = 0; i < 40; i++) candidates.add("candidate.Row" + i);
        HostAnchorResolver.Anchor anchor = new HostAnchorResolver.Anchor(
                HostAnchorResolver.DEVICE_ROW, HostAnchorResolver.State.AMBIGUOUS,
                "signature", null, "wearable-row", "wearable-classes=40", 40, candidates);
        String line = anchor.logLine();
        assertTrue(line.contains("candidates=40"));
        assertTrue(line.contains("candidate.Row7"));
        assertFalse(line.contains("candidate.Row8"));
        assertTrue(line.contains(",...]"));
    }

    private static HostAnchorResolver.Anchor anchor(String role,
            HostAnchorResolver.State state, String confidence) {
        return new HostAnchorResolver.Anchor(role, state, confidence, "", "", "", 0);
    }
}

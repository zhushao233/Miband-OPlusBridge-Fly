// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class HostAnchorResolverTest {
    @Test public void exactClassesResolveAndUnknownRolesStayMissing() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/device/tab/controller/DeviceTabAdapterController;"));
        Map<String, HostAnchorResolver.Anchor> anchors = HostAnchorResolver.resolve(index);

        assertEquals(HostAnchorResolver.State.RESOLVED,
                anchors.get(HostAnchorResolver.DEVICE_CARD).state());
        assertEquals(HostAnchorResolver.State.MISSING,
                anchors.get(HostAnchorResolver.MUSIC).state());
        assertEquals(HostAnchorResolver.State.RESOLVED,
                anchors.get(HostAnchorResolver.LOGIN_DEBUG).state());
        assertEquals(HostAnchorResolver.roleNames().size(), anchors.size());
    }

    @Test public void multipleWearableRowsAreAmbiguous() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/a;",
                "Lcom/heytap/health/device/tab/itemview/wearable/b;"));
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(index)
                .get(HostAnchorResolver.DEVICE_ROW);

        assertEquals(HostAnchorResolver.State.AMBIGUOUS, row.state());
        assertEquals(2, row.candidates());
    }

    @Test public void oneWearableRowResolvesBySignature() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/a;"));
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(index)
                .get(HostAnchorResolver.DEVICE_ROW);

        assertEquals(HostAnchorResolver.State.RESOLVED, row.state());
        assertEquals("signature", row.confidence());
        assertNotNull(row.className());
    }

    @Test public void removedPanelFunctionIsMissingInsteadOfAmbiguous() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/linkage/ui/DeviceDetailsPanelActivity;"));
        HostAnchorResolver.Anchor function = HostAnchorResolver.resolve(index)
                .get(HostAnchorResolver.PANEL_FUNCTION);

        assertEquals(HostAnchorResolver.State.MISSING, function.state());
        assertTrue(function.evidence(), function.evidence().contains("legacy-method-removed"));
    }

    @Test public void removedWatchFaceRowStaysMissing() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/device/tab/watchface/WatchFaceAdapter;"));
        HostAnchorResolver.Anchor face = HostAnchorResolver.resolve(index)
                .get(HostAnchorResolver.WATCH_FACE);

        assertEquals(HostAnchorResolver.State.MISSING, face.state());
        assertTrue(face.evidence().contains("adapter=true"));
    }

    @Test public void legacySleepCardStillResolvesAndModernClassesStayMissing() throws Exception {
        HostDexIndex legacy = index(TestDex.dex(
                "Lcom/heytap/health/main/card/SleepCard;"));
        assertEquals(HostAnchorResolver.State.RESOLVED, HostAnchorResolver.resolve(legacy)
                .get(HostAnchorResolver.SLEEP_HOME).state());

        HostDexIndex modern = index(TestDex.dex(
                "Lcom/heytap/health/sleep/service/homecard/SleepCardServiceImpl;",
                "Lcom/heytap/health/sleep/service/homecard/SleepTimeHomeCard;"));
        HostAnchorResolver.Anchor home = HostAnchorResolver.resolve(modern)
                .get(HostAnchorResolver.SLEEP_HOME);
        assertEquals(HostAnchorResolver.State.MISSING, home.state());
        assertTrue(home.evidence().contains("service=true"));
        assertTrue(home.evidence().contains("card=true"));
    }

    private static HostDexIndex index(byte[] dex) throws Exception {
        Path file = Files.createTempFile("host-anchor", ".apk");
        TestDex.writeApk(file, List.of(dex));
        return HostDexIndex.read(List.of(file.toString()));
    }
}

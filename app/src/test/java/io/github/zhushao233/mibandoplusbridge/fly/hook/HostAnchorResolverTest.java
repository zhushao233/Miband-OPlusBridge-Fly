// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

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

    private static HostDexIndex index(byte[] dex) throws Exception {
        Path file = Files.createTempFile("host-anchor", ".apk");
        TestDex.writeApk(file, List.of(dex));
        return HostDexIndex.read(List.of(file.toString()));
    }
}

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
        assertTrue(row.candidateDetails().contains(
                "com.heytap.health.device.tab.itemview.wearable.a"));
        assertTrue(row.logLine().contains("details=["));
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

    @Test public void modernPanelStateResolvesPanelInit() {
        HostAnchorResolver.Anchor init = HostAnchorResolver.resolve(indexWithMethod(
                "com.heytap.health.linkage.ui.DeviceDetailsViewModel", "s",
                "(Ljava/lang/String;ZZ)Landroidx/lifecycle/MutableLiveData;"))
                .get(HostAnchorResolver.PANEL_INIT);

        assertEquals(HostAnchorResolver.State.RESOLVED, init.state());
        assertEquals("s(String,boolean,boolean)", init.member());
        assertTrue(init.evidence().contains("modern-panel-state-row"));
    }

    @Test public void notificationAccess6132Resolves() throws Exception {
        HostAnchorResolver.Anchor access = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/watch/notification/x0;")))
                .get(HostAnchorResolver.NOTIFICATION_ACCESS);

        assertEquals(HostAnchorResolver.State.RESOLVED, access.state());
        assertEquals("com.heytap.health.watch.notification.x0", access.className());
    }

    @Test public void removedWatchFaceRowStaysMissing() throws Exception {
        HostDexIndex index = index(TestDex.dex(
                "Lcom/heytap/health/device/tab/watchface/WatchFaceAdapter;"));
        HostAnchorResolver.Anchor face = HostAnchorResolver.resolve(index)
                .get(HostAnchorResolver.WATCH_FACE);

        assertEquals(HostAnchorResolver.State.MISSING, face.state());
        assertTrue(face.evidence().contains("adapter=true"));
    }

    @Test public void modernWatchFaceAdapterResolves() throws Exception {
        HostAnchorResolver.Anchor face = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/linkage/ui/DeviceWatchFaceAdapter;")))
                .get(HostAnchorResolver.WATCH_FACE);

        assertEquals(HostAnchorResolver.State.RESOLVED, face.state());
        assertTrue(face.evidence().contains("modern-watch-face-adapter"));
    }

    @Test public void legacyFindRowsResolveBeforeDynamicScan() throws Exception {
        HostAnchorResolver.Anchor legacy = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/MenuFindDeviceItem;")))
                .get(HostAnchorResolver.FIND_ROW);
        assertEquals(HostAnchorResolver.State.RESOLVED, legacy.state());
        assertEquals("itemClick", legacy.member());

        HostAnchorResolver.Anchor renamed = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/f0;")))
                .get(HostAnchorResolver.FIND_ROW);
        assertEquals(HostAnchorResolver.State.RESOLVED, renamed.state());
        assertEquals("J", renamed.member());
    }

    @Test public void uniqueFindWearableRowWithoutClickStaysMissing() throws Exception {
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/WearableFindDeviceItem;")))
                .get(HostAnchorResolver.FIND_ROW);

        assertEquals(HostAnchorResolver.State.MISSING, row.state());
        assertTrue(row.evidence().contains("without-click"));
    }

    @Test public void uniqueFindWearableRowWithClickResolves() {
        String className = "com.heytap.health.device.tab.itemview.wearable.WearableFindDeviceItem";
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(indexWithMethod(
                className, "itemClick")).get(HostAnchorResolver.FIND_ROW);

        assertEquals(HostAnchorResolver.State.RESOLVED, row.state());
        assertEquals(className, row.className());
        assertEquals("itemClick", row.member());
    }

    @Test public void uniqueWearableClickRowResolvesWithoutFindName() {
        String className = "com.heytap.health.device.tab.itemview.wearable.WearableLocateItem";
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(indexWithMethod(
                className, "J")).get(HostAnchorResolver.FIND_ROW);

        assertEquals(HostAnchorResolver.State.RESOLVED, row.state());
        assertEquals(className, row.className());
        assertEquals("J", row.member());
        assertTrue(row.evidence().contains("unique-click-row"));
    }

    @Test public void multipleFindWearableRowsAreAmbiguous() throws Exception {
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/WearableFindDeviceItem;",
                "Lcom/heytap/health/device/tab/itemview/wearable/WearableFindDeviceGuide;")))
                .get(HostAnchorResolver.FIND_ROW);

        assertEquals(HostAnchorResolver.State.AMBIGUOUS, row.state());
        assertEquals(2, row.candidates());
    }

    @Test public void missingFindWearableRowStaysMissing() throws Exception {
        HostAnchorResolver.Anchor row = HostAnchorResolver.resolve(index(TestDex.dex(
                "Lcom/heytap/health/device/tab/itemview/wearable/MenuHeartRateItem;")))
                .get(HostAnchorResolver.FIND_ROW);

        assertEquals(HostAnchorResolver.State.MISSING, row.state());
    }

    @Test public void legacySleepCardStillResolves() throws Exception {
        HostDexIndex legacy = index(TestDex.dex(
                "Lcom/heytap/health/main/card/SleepCard;"));
        assertEquals(HostAnchorResolver.State.RESOLVED, HostAnchorResolver.resolve(legacy)
                .get(HostAnchorResolver.SLEEP_HOME).state());
    }

    @Test public void modernSleepHomeCardResolves() throws Exception {
        HostDexIndex modern = index(TestDex.dex(
                "Lcom/heytap/health/sleep/service/homecard/SleepCardServiceImpl;",
                "Lcom/heytap/health/sleep/service/homecard/SleepTimeHomeCard;"));
        HostAnchorResolver.Anchor home = HostAnchorResolver.resolve(modern)
                .get(HostAnchorResolver.SLEEP_HOME);
        assertEquals(HostAnchorResolver.State.RESOLVED, home.state());
        assertEquals("com.heytap.health.sleep.service.homecard.SleepTimeHomeCard",
                home.className());
        assertTrue(home.evidence().contains("modern-home-card"));
    }

    @Test public void modernSleepScoreCardFallbackResolves() throws Exception {
        HostDexIndex modern = index(TestDex.dex(
                "Lcom/heytap/health/sleep/service/homecard/SleepScoreHomeCard;"));
        HostAnchorResolver.Anchor home = HostAnchorResolver.resolve(modern)
                .get(HostAnchorResolver.SLEEP_HOME);
        assertEquals(HostAnchorResolver.State.RESOLVED, home.state());
        assertEquals("com.heytap.health.sleep.service.homecard.SleepScoreHomeCard",
                home.className());
    }

    private static HostDexIndex index(byte[] dex) throws Exception {
        Path file = Files.createTempFile("host-anchor", ".apk");
        TestDex.writeApk(file, List.of(dex));
        return HostDexIndex.read(List.of(file.toString()));
    }

    private static HostDexIndex indexWithMethod(String className, String methodName) {
        return indexWithMethod(className, methodName, "()V");
    }

    private static HostDexIndex indexWithMethod(String className, String methodName,
            String descriptor) {
        HostDexIndex index = new HostDexIndex();
        index.classNames.add(className);
        HostDexIndex.HostClass row = new HostDexIndex.HostClass(className);
        row.methods.add(new HostDexIndex.MethodSig(methodName, descriptor));
        index.classes.put(className, row);
        return index;
    }
}

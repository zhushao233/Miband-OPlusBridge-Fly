// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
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
        String className = "com.heytap.health.watch.notification.x0";
        HostAnchorResolver.Anchor access = HostAnchorResolver.resolve(
                lookupWithMethods(Map.of(className, listenerMethods())))
                .get(HostAnchorResolver.NOTIFICATION_ACCESS);

        assertEquals(HostAnchorResolver.State.RESOLVED, access.state());
        assertEquals(className, access.className());
        assertEquals("signature", access.confidence());
    }

    @Test public void notificationAccess6133SkipsMovedConstantClass() {
        String x0 = "com.heytap.health.watch.notification.x0";
        String y0 = "com.heytap.health.watch.notification.y0";
        String w0 = "com.heytap.health.watch.notification.w0";
        Map<String, List<String>> classes = new LinkedHashMap<>();
        classes.put(x0, List.of());
        classes.put(y0, listenerMethods());
        classes.put(w0, List.of());
        HostAnchorResolver.Anchor access = HostAnchorResolver.resolve(lookupWithMethods(classes))
                .get(HostAnchorResolver.NOTIFICATION_ACCESS);

        assertEquals(HostAnchorResolver.State.RESOLVED, access.state());
        assertEquals(y0, access.className());
        assertEquals("signature", access.confidence());
    }

    @Test public void music6132ResolvesStructuredManager() {
        String r = "com.heytap.health.watch.music.control.r";
        String s = "com.heytap.health.watch.music.control.s";
        Map<String, String> classes = new LinkedHashMap<>();
        classes.put(r, "manager");
        classes.put(s, "empty");
        HostAnchorResolver.Anchor music = HostAnchorResolver.resolve(lookupWithMusic(classes))
                .get(HostAnchorResolver.MUSIC);

        assertEquals(HostAnchorResolver.State.RESOLVED, music.state());
        assertEquals(r, music.className());
        assertEquals("signature", music.confidence());
        assertTrue(music.evidence().contains("music-manager-contract"));
    }

    @Test public void music6133SkipsEmptyMovedClassAndResolvesManager() {
        String r = "com.heytap.health.watch.music.control.r";
        String s = "com.heytap.health.watch.music.control.s";
        Map<String, String> classes = new LinkedHashMap<>();
        classes.put(r, "empty");
        classes.put(s, "manager");
        HostAnchorResolver.Anchor music = HostAnchorResolver.resolve(lookupWithMusic(classes))
                .get(HostAnchorResolver.MUSIC);

        assertEquals(HostAnchorResolver.State.RESOLVED, music.state());
        assertEquals(s, music.className());
        assertEquals("signature", music.confidence());
        assertTrue(music.evidence().contains("music-manager-contract"));
    }

    @Test public void duplicateMusicManagersStayAmbiguous() {
        String r = "com.heytap.health.watch.music.control.r";
        String s = "com.heytap.health.watch.music.control.s";
        Map<String, String> classes = new LinkedHashMap<>();
        classes.put(r, "manager");
        classes.put(s, "manager");
        HostAnchorResolver.Anchor music = HostAnchorResolver.resolve(lookupWithMusic(classes))
                .get(HostAnchorResolver.MUSIC);

        assertEquals(HostAnchorResolver.State.AMBIGUOUS, music.state());
        assertEquals(2, music.candidates());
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

    @Test public void accountRestore6133ResolvesRenamedDirectAccount() {
        Map<String, List<String>> classes = new LinkedHashMap<>();
        classes.put("com.heytap.health.account.impl.manager.o",
                List.of("getSsoid()Ljava/lang/String;"));
        classes.put("qg.a", List.of("h()Lcom/heytap/health/account/IAccount;"));
        HostAnchorResolver.Anchor account = HostAnchorResolver.resolve(
                lookupWithMethods(classes)).get(HostAnchorResolver.ACCOUNT_RESTORE);

        assertEquals(HostAnchorResolver.State.RESOLVED, account.state());
        assertEquals("qg.a", account.className());
        assertEquals("h()", account.member());
        assertEquals("signature", account.confidence());
        assertTrue(account.evidence().contains("direct-account-6133"));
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

    private static List<String> listenerMethods() {
        return List.of("b(Landroid/content/Context;)Z", "f(Landroid/content/Context;)V",
                "g(Landroid/content/Context;)V");
    }

    private static HostDexLookup lookupWithMethods(Map<String, List<String>> classes) {
        return new HostDexLookup() {
            @Override public boolean hasClass(String name) {
                return classes.containsKey(name);
            }

            @Override public boolean hasMethod(String owner, String name, String descriptor) {
                List<String> methods = classes.get(owner);
                return methods != null && methods.contains(name + descriptor);
            }

            @Override public boolean hasField(String owner, String name, String type) {
                return false;
            }

            @Override public boolean hasLiteral(String literal) {
                return false;
            }

            @Override public HostDexIndex.HostClass hostClass(String name) {
                return null;
            }

            @Override public List<String> wearableClasses() {
                return List.of();
            }

            @Override public int dexCount() {
                return 0;
            }

            @Override public int classCount() {
                return classes.size();
            }

            @Override public int methodCount() {
                return 0;
            }

            @Override public int literalCount() {
                return 0;
            }
        };
    }

    private static HostDexLookup lookupWithMusic(Map<String, String> classes) {
        return new HostDexLookup() {
            @Override public boolean hasClass(String name) {
                return classes.containsKey(name);
            }

            @Override public boolean hasMethod(String owner, String name, String descriptor) {
                return "manager".equals(classes.get(owner))
                        && "getInterestingStatus".equals(name)
                        && "(Landroid/util/ArraySet;)V".equals(descriptor);
            }

            @Override public boolean hasField(String owner, String name, String type) {
                return "manager".equals(classes.get(owner))
                        && "INSTANCE".equals(name)
                        && ("L" + owner.replace('.', '/') + ";").equals(type);
            }

            @Override public boolean hasLiteral(String literal) {
                return false;
            }

            @Override public HostDexIndex.HostClass hostClass(String name) {
                return null;
            }

            @Override public List<String> wearableClasses() {
                return List.of();
            }

            @Override public int dexCount() {
                return 0;
            }

            @Override public int classCount() {
                return classes.size();
            }

            @Override public int methodCount() {
                return 0;
            }

            @Override public int literalCount() {
                return 0;
            }
        };
    }
}

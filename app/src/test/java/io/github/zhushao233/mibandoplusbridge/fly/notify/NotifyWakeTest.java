// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;

public final class NotifyWakeTest {
    @After public void tearDown() {
        NotifyWake.resetForTesting();
    }

    @Test public void holdCoversCoalescingAndSendMargin() {
        assertEquals(NotifyCoalescer.MAX_HOLD_MS + NotifyCoalescer.POST_SPACING_MS + 1_650L,
                NotifyWake.holdMs());
        assertTrue("hold must exceed the longest queued relay",
                NotifyWake.holdMs() > NotifyCoalescer.MAX_HOLD_MS + NotifyCoalescer.POST_SPACING_MS);
    }

    @Test public void nullContextDoesNotThrow() {
        NotifyWake.hold(null);
    }

    @Test public void everyHoldRestartsTheTimeoutWithoutReleasing() {
        List<Long> requests = new ArrayList<>();
        NotifyWake.installForTesting(requests::add, message -> { });
        NotifyWake.holdLock();
        NotifyWake.holdLock();
        assertEquals(List.of(NotifyWake.HOLD_MS, NotifyWake.HOLD_MS), requests);
    }

    @Test public void refusedLockIsLoggedAndDoesNotBreakRelay() {
        List<String> logs = new ArrayList<>();
        NotifyWake.installForTesting(timeout -> {
            throw new SecurityException("denied");
        }, logs::add);
        NotifyWake.holdLock();
        assertEquals(List.of("NOTIFY_WAKE_REFUSED SecurityException"), logs);
    }

    @Test public void healthForwardPathHoldsWakeLock() throws IOException {
        String source = source("integration", "HostNotifyProvider.java");
        int forwardCheck = source.indexOf("if (!\"forward\".equals(method)");
        int identity = source.indexOf("long identity = Binder.clearCallingIdentity();", forwardCheck);
        int hold = source.indexOf("NotifyWake.hold(getContext());", identity);
        int relay = source.indexOf(
                "BandLiveService.forwardHostNotification(getContext(), command)", hold);
        assertTrue("forward validation found", forwardCheck >= 0);
        assertTrue("forward clears calling identity first", identity > forwardCheck);
        assertTrue("forward holds a wake lock after clearing identity", hold > identity);
        assertTrue("wake lock covers the coalesced band relay", relay > hold);
    }

    @Test public void localListenerPathHoldsWakeLockBeforeRelay() throws IOException {
        String source = source("notify", "BandNotificationListener.java");
        int hold = source.indexOf("NotifyWake.hold(this);");
        int relay = source.indexOf("relay.posted(event);", hold);
        assertTrue("listener holds a wake lock", hold >= 0);
        assertTrue("wake lock precedes relay.posted", relay > hold);
    }

    @Test public void manifestDeclaresWakeLockPermission() throws IOException {
        Path path = Path.of("src/main/AndroidManifest.xml");
        if (!Files.isRegularFile(path)) path = Path.of("app", path.toString());
        assertTrue("manifest at " + path.toAbsolutePath(), Files.isRegularFile(path));
        assertTrue(Files.readString(path, StandardCharsets.UTF_8)
                .contains("android.permission.WAKE_LOCK"));
    }

    private static String source(String packageName, String file) throws IOException {
        Path path = Path.of("src/main/java/io/github/zhushao233/mibandoplusbridge/fly",
                packageName, file);
        if (!Files.isRegularFile(path)) path = Path.of("app", path.toString());
        assertTrue("source at " + path.toAbsolutePath(), Files.isRegularFile(path));
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}

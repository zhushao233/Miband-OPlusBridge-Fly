// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class HostKeepAliveTest {
    @Test public void rootStartListsOnlyTheTwoHosts() {
        assertEquals("am start-foreground-service --user 0 -n "
                        + "io.github.zhushao233.mibandoplusbridge.fly/io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService",
                OwnershipController.rootStartCommand("io.github.zhushao233.mibandoplusbridge.fly",
                        "io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService", true));
        assertEquals("am start-service --user 0 -n "
                        + "com.heytap.health/com.heytap.health.rpc.host.HealthRpcMsgService",
                OwnershipController.rootStartCommand("com.heytap.health",
                        "com.heytap.health.rpc.host.HealthRpcMsgService", false));
        assertNull(OwnershipController.rootStartCommand("com.heytap.health",
                "com.heytap.health.rpc.host.HealthRpcMsgService", true));
        assertNull(OwnershipController.rootStartCommand("io.github.zhushao233.mibandoplusbridge.fly",
                "io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService", false));
        assertNull(OwnershipController.rootStartCommand("com.example", "com.example.Evil", true));
    }

    @Test public void rootWakeClaimsOncePerGap() {
        AtomicLong last = new AtomicLong();
        assertTrue(HostKeepAlive.claim(last, 1_000, HostKeepAlive.ROOT_GAP_MS));
        assertFalse(HostKeepAlive.claim(last, 1_000 + HostKeepAlive.ROOT_GAP_MS - 1, HostKeepAlive.ROOT_GAP_MS));
        assertTrue(HostKeepAlive.claim(last, 1_000 + HostKeepAlive.ROOT_GAP_MS, HostKeepAlive.ROOT_GAP_MS));
    }

    @Test public void queuedTaskClaimsOnlyWhenItRuns() {
        AtomicLong last = new AtomicLong();
        AtomicInteger runs = new AtomicInteger();
        assertEquals(0, last.get());
        assertTrue(HostKeepAlive.runIfClaimed(last, 5_000, HostKeepAlive.ROOT_GAP_MS,
                runs::incrementAndGet));
        assertEquals(5_000, last.get());
        assertEquals(1, runs.get());
        assertFalse(HostKeepAlive.runIfClaimed(last, 5_000, HostKeepAlive.ROOT_GAP_MS,
                runs::incrementAndGet));
        assertEquals(1, runs.get());
        assertTrue(HostKeepAlive.runIfClaimed(last,
                5_000 + HostKeepAlive.ROOT_GAP_MS, HostKeepAlive.ROOT_GAP_MS,
                runs::incrementAndGet));
        assertEquals(2, runs.get());
    }
}

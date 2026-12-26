// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCenterStateTest {
    @Test public void snapshotAddsUpdatesRemovesAndRejectsStaleWrites() {
        DeviceCenterState state = new DeviceCenterState();
        assertTrue(state.openSession(10));
        DeviceCenterDevice pad = device("pad", "平板");
        DeviceCenterDevice tv = device("tv", "电视");
        assertTrue(state.applySnapshot(10, 100, List.of(pad, tv)));
        assertEquals(2, state.snapshot().size());
        assertFalse(state.applySnapshot(10, 100, List.of(pad)));

        DeviceCenterDevice changed = DeviceCenterDevice.simple("pad", "cos:pad", "平板 2",
                DeviceCenterDevice.Kind.TABLET);
        assertTrue(state.applyUpdate(10, 101, changed));
        assertEquals("平板 2", state.find("cos:pad").orElseThrow().name());
        assertFalse(state.applyUpdate(10, 102, changed));
        assertFalse(state.applyUpdate(10, 101, device("pad", "旧状态")));
        assertFalse(state.applyUpdate(10, 103, device("unknown", "迟到")));

        assertTrue(state.applySnapshot(10, 200, List.of(tv)));
        assertTrue(state.find("cos:pad").isEmpty());
        assertFalse(state.applyUpdate(10, 150, device("pad", "移除后迟到")));
        assertFalse(state.applyUpdate(10, 199, device("tv", "旧快照更新")));
        assertFalse(state.applySnapshot(10, 199, List.of(pad, tv)));
        assertEquals(1, state.snapshot().size());
    }

    @Test public void reintroducedDeviceAcceptsOnlyNewerUpdates() {
        DeviceCenterState state = new DeviceCenterState();
        state.openSession(1);
        DeviceCenterDevice pad = device("pad", "平板");
        state.applySnapshot(1, 10, List.of(pad));
        state.applySnapshot(1, 20, List.of());
        assertFalse(state.applyUpdate(1, 15, device("pad", "旧更新")));
        assertTrue(state.applySnapshot(1, 30, List.of(pad)));
        assertFalse(state.applyUpdate(1, 25, device("pad", "旧更新")));
        assertTrue(state.applyUpdate(1, 31, device("pad", "新更新")));
        assertEquals("新更新", state.find("cos:pad").orElseThrow().name());
    }

    @Test public void sessionSwitchAndCloseDiscardOldEpoch() {
        DeviceCenterState state = new DeviceCenterState();
        assertTrue(state.openSession(10));
        state.applySnapshot(10, 100, List.of(device("pad", "平板")));
        assertTrue(state.closeSession(10));
        assertFalse(state.applyUpdate(10, 101, device("pad", "迟到")));
        assertFalse(state.applySnapshot(10, 102, List.of()));
        assertTrue(state.openSession(11));
        assertTrue(state.snapshot().isEmpty());
        assertFalse(state.applySnapshot(10, 103, List.of(device("pad", "旧会话"))));
        assertTrue(state.applySnapshot(11, 0, List.of(device("tv", "电视"))));
        assertEquals(1, state.snapshot().size());
        assertFalse(state.openSession(11));
    }

    @Test public void outOfOrderConcurrentUpdatesConvergeOnHighestRevision() throws Exception {
        DeviceCenterState state = new DeviceCenterState();
        state.openSession(1);
        state.applySnapshot(1, 0, List.of(device("pad", "v0")));
        int threads = 16;
        var pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        for (int index = 0; index < threads; index++) {
            int revision = index + 1;
            pool.execute(() -> {
                ready.countDown();
                try {
                    go.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                state.applyUpdate(1, revision, device("pad", "v" + revision));
            });
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals("v16", state.find("cos:pad").orElseThrow().name());
    }

    private static DeviceCenterDevice device(String key, String name) {
        return DeviceCenterDevice.simple(key, "cos:" + key, name,
                DeviceCenterDevice.Kind.TABLET);
    }
}

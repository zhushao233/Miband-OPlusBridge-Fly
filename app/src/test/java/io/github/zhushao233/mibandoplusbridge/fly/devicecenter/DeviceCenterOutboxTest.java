// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCenterOutboxTest {
    @Test public void repeatedSameDeviceUpdatesCoalesceToFinalOne() {
        DeviceCenterOutbox outbox = new DeviceCenterOutbox();
        outbox.offerUpdate("cos:pad");
        outbox.offerUpdate("cos:tv");
        outbox.offerUpdate("cos:pad");
        var batch = outbox.drain();
        assertFalse(batch.snapshot());
        assertEquals(List.of("cos:pad", "cos:tv"), batch.updateIds());
        assertTrue(outbox.drain().empty());
    }

    @Test public void snapshotSupersedesPendingUpdates() {
        DeviceCenterOutbox outbox = new DeviceCenterOutbox();
        outbox.offerUpdate("cos:pad");
        outbox.offerSnapshot();
        outbox.offerUpdate("cos:tv");
        var batch = outbox.drain();
        assertTrue(batch.snapshot());
        assertTrue(batch.updateIds().isEmpty());
    }

    @Test public void concurrentOffersAreNotLost() throws Exception {
        DeviceCenterOutbox outbox = new DeviceCenterOutbox();
        var pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        for (int index = 0; index < 64; index++) {
            String id = "cos:" + index;
            pool.execute(() -> {
                try {
                    start.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                outbox.offerUpdate(id);
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(64, outbox.drain().updateIds().size());
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class BleWriteTrackerTest {
    private static final UUID WRITE = UUID.fromString("00000052-0000-1000-8000-00805f9b34fb");
    private static final UUID UPLOAD = UUID.fromString("00000055-0000-1000-8000-00805f9b34fb");

    @Test public void normalCallbackCompletesItsOwnWrite() {
        BleWriteTracker tracker = new BleWriteTracker();
        tracker.begin(1, WRITE);
        assertTrue(tracker.matches(1, WRITE));
        assertTrue(tracker.complete(1, WRITE));
        assertFalse(tracker.isActive(1));
    }

    @Test public void callbackWithAnotherCharacteristicIsIgnored() {
        BleWriteTracker tracker = new BleWriteTracker();
        tracker.begin(1, WRITE);
        assertFalse(tracker.matches(1, UPLOAD));
        assertFalse(tracker.complete(1, UPLOAD));
        assertTrue(tracker.isActive(1));
    }

    @Test public void lateCallbackCannotCompleteTheNextWrite() {
        BleWriteTracker tracker = new BleWriteTracker();
        tracker.begin(1, WRITE);
        tracker.abandon(1);
        tracker.begin(2, WRITE);
        assertFalse(tracker.complete(1, WRITE));
        assertTrue(tracker.isActive(2));
        assertTrue(tracker.complete(2, WRITE));
    }

    @Test public void duplicateCallbackCannotCompleteAnything() {
        BleWriteTracker tracker = new BleWriteTracker();
        tracker.begin(1, WRITE);
        assertTrue(tracker.complete(1, WRITE));
        assertFalse(tracker.complete(1, WRITE));
    }

    @Test public void secondOutstandingWriteIsRejected() {
        BleWriteTracker tracker = new BleWriteTracker();
        tracker.begin(1, WRITE);
        assertThrows(IllegalStateException.class, () -> tracker.begin(2, WRITE));
        assertThrows(IllegalArgumentException.class, () -> tracker.begin(1, UPLOAD));
    }
}

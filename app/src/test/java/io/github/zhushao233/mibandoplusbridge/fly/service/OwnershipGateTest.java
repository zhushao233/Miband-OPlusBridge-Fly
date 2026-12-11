// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public final class OwnershipGateTest {
    @Test public void takeoverDoesNotWaitForeverWhileAReaderIsActive() throws Exception {
        OwnershipGate gate = new OwnershipGate();
        gate.beginRead();
        try {
            assertFalse(gate.tryWrite(50));
        } finally {
            gate.endRead();
        }
        assertTrue(gate.tryWrite(1_000));
        gate.endWrite();
    }

    @Test public void writeSnapshotReleasesTheReadLockBeforeIo() throws Exception {
        OwnershipGate gate = new OwnershipGate();
        gate.beginRead();
        long generation = gate.snapshot();
        gate.endRead();
        assertTrue(gate.tryWrite(1_000));
        gate.endWrite();
        assertEquals(generation, gate.generation());
    }

    @Test public void ownershipChangeInvalidatesTheOldGeneration() throws Exception {
        OwnershipGate gate = new OwnershipGate();
        long before = gate.snapshot();
        assertTrue(gate.tryWrite(1_000));
        gate.invalidate();
        gate.endWrite();
        assertNotEquals(before, gate.snapshot());
    }
}

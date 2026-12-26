// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Coalesces consecutive same-device updates and lets a full snapshot supersede them. */
public final class DeviceCenterOutbox {
    public record Batch(boolean snapshot, List<String> updateIds) {
        public static final Batch EMPTY = new Batch(false, List.of());

        public boolean empty() {
            return !snapshot && updateIds.isEmpty();
        }
    }

    private final Object lock = new Object();
    private final LinkedHashSet<String> updates = new LinkedHashSet<>();
    private boolean snapshot;

    public void offerSnapshot() {
        synchronized (lock) {
            snapshot = true;
            updates.clear();
        }
    }

    public void offerUpdate(String id) {
        if (id == null || id.isBlank()) return;
        synchronized (lock) {
            if (snapshot) return;
            updates.add(id);
        }
    }

    public Batch drain() {
        synchronized (lock) {
            if (!snapshot && updates.isEmpty()) return Batch.EMPTY;
            Batch batch = new Batch(snapshot, List.copyOf(new ArrayList<>(updates)));
            snapshot = false;
            updates.clear();
            return batch;
        }
    }

    public void clear() {
        synchronized (lock) {
            snapshot = false;
            updates.clear();
        }
    }
}

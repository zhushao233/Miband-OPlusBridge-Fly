// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Session-scoped shared-device snapshot. Full snapshots are authoritative; updates only
 * touch a device that already exists and must be newer than the last snapshot or update.
 */
public final class DeviceCenterState {
    private final Object lock = new Object();
    private final LinkedHashMap<String, DeviceCenterDevice> devices = new LinkedHashMap<>();
    private final Map<String, Long> updatedAt = new HashMap<>();
    private final Map<String, Long> removedAt = new HashMap<>();
    private long highestEpoch;
    private long activeEpoch;
    private long lastSnapshotRevision = Long.MIN_VALUE;
    private long revision;

    public boolean openSession(long epoch) {
        synchronized (lock) {
            if (epoch <= 0 || epoch <= highestEpoch) return false;
            highestEpoch = epoch;
            activeEpoch = epoch;
            devices.clear();
            updatedAt.clear();
            removedAt.clear();
            lastSnapshotRevision = Long.MIN_VALUE;
            revision++;
            return true;
        }
    }

    public boolean closeSession(long epoch) {
        synchronized (lock) {
            if (epoch <= 0 || epoch != activeEpoch) return false;
            activeEpoch = 0;
            devices.clear();
            updatedAt.clear();
            removedAt.clear();
            lastSnapshotRevision = Long.MIN_VALUE;
            revision++;
            return true;
        }
    }

    public boolean applySnapshot(long epoch, long sourceRevision, List<DeviceCenterDevice> snapshot) {
        synchronized (lock) {
            if (epoch <= 0 || epoch != activeEpoch || snapshot == null) return false;
            if (sourceRevision <= lastSnapshotRevision) return false;
            LinkedHashMap<String, DeviceCenterDevice> next = new LinkedHashMap<>();
            for (DeviceCenterDevice device : snapshot) {
                if (device == null || next.putIfAbsent(device.id(), device) != null) continue;
                updatedAt.put(device.id(), sourceRevision);
                removedAt.remove(device.id());
            }
            for (String previous : new ArrayList<>(devices.keySet())) {
                if (next.containsKey(previous)) continue;
                removedAt.put(previous, sourceRevision);
                updatedAt.remove(previous);
            }
            boolean changed = !devices.equals(next);
            devices.clear();
            devices.putAll(next);
            lastSnapshotRevision = sourceRevision;
            if (changed) revision++;
            return changed;
        }
    }

    /** A single-device update is accepted only for a device present in the current session. */
    public boolean applyUpdate(long epoch, long sourceRevision, DeviceCenterDevice device) {
        synchronized (lock) {
            if (epoch <= 0 || epoch != activeEpoch || device == null) return false;
            DeviceCenterDevice current = devices.get(device.id());
            if (current == null) return false;
            if (sourceRevision <= lastSnapshotRevision) return false;
            long accepted = Math.max(updatedAt.getOrDefault(device.id(), Long.MIN_VALUE),
                    removedAt.getOrDefault(device.id(), Long.MIN_VALUE));
            if (sourceRevision <= accepted) return false;
            updatedAt.put(device.id(), sourceRevision);
            if (current.equals(device)) return false;
            devices.put(device.id(), device);
            revision++;
            return true;
        }
    }

    public List<DeviceCenterDevice> snapshot() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(devices.values()));
        }
    }

    public Optional<DeviceCenterDevice> find(String id) {
        synchronized (lock) {
            return Optional.ofNullable(devices.get(id));
        }
    }

    public boolean active(long epoch) {
        synchronized (lock) {
            return epoch > 0 && epoch == activeEpoch;
        }
    }

    public long activeEpoch() {
        synchronized (lock) {
            return activeEpoch;
        }
    }

    public long revision() {
        synchronized (lock) {
            return revision;
        }
    }
}

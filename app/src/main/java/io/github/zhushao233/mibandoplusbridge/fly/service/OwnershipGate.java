// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** Serializes ownership changes without holding a read lock across a blocking socket write. */
final class OwnershipGate {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private volatile long generation;

    void beginRead() {
        lock.readLock().lock();
    }

    void endRead() {
        lock.readLock().unlock();
    }

    long snapshot() {
        lock.readLock().lock();
        try {
            return generation;
        } finally {
            lock.readLock().unlock();
        }
    }

    boolean tryWrite(long waitMs) throws InterruptedException {
        return lock.writeLock().tryLock(waitMs, TimeUnit.MILLISECONDS);
    }

    void endWrite() {
        lock.writeLock().unlock();
    }

    void invalidate() {
        generation++;
    }

    long generation() {
        return generation;
    }
}

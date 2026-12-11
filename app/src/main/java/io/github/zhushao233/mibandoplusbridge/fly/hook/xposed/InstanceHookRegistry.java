// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook.xposed;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tracks hook targets weakly and remembers which classes already have an interceptor installed.
 * A host may rebuild a ViewModel many times; the class is hooked once, while each tracked instance
 * is discarded with its owner.
 */
public final class InstanceHookRegistry {
    private final Map<Class<?>, Boolean> hookedClasses = new HashMap<>();
    private final WeakHashMap<Object, Boolean> instances = new WeakHashMap<>();

    /** Records the instance and returns true the first time it is seen. */
    public synchronized boolean track(Object instance, boolean beanCarrier) {
        if (instance == null) return false;
        boolean known = instances.containsKey(instance);
        instances.put(instance, beanCarrier);
        return !known;
    }

    /** Claims the one interceptor for this class. Returns false when another instance already did. */
    public synchronized boolean beginHook(Class<?> type) {
        if (type == null) return false;
        return hookedClasses.put(type, Boolean.TRUE) == null;
    }

    /** Allows a later instance to retry after the interceptor could not be installed. */
    public synchronized void hookFailed(Class<?> type) {
        if (type != null) hookedClasses.remove(type);
    }

    /** The instance's bean-carrier flag, or null when it was never tracked or has been collected. */
    public synchronized Boolean beanCarrier(Object instance) {
        return instance == null ? null : instances.get(instance);
    }

    /** Number of live tracked instances; stale weak entries are purged on access. */
    public synchronized int trackedCount() {
        return instances.size();
    }
}

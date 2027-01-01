// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import android.os.PowerManager;
import android.util.Log;

/**
 * Keeps the CPU awake for the short window between a phone notification and its band relay.
 *
 * <p>The lock uses a timeout rather than an explicit release: posts can overlap, and releasing the
 * first one would cut off a queued notification still waiting in the coalescer.</p>
 */
public final class NotifyWake {
    /** Longest coalesced hold plus post spacing, with room for the actual band send. */
    static final long HOLD_MS = NotifyCoalescer.MAX_HOLD_MS
            + NotifyCoalescer.POST_SPACING_MS + 1_650L;
    static final String REFUSED_EVENT = "NOTIFY_WAKE_REFUSED";
    private static final String TAG = "MibandBridge:notify";
    private static final String LOG_TAG = "OplusBandBridge";

    /** The subset of WakeLock used here, replaceable in local unit tests. */
    interface Lock {
        void acquire(long timeoutMs);
    }

    interface Logger {
        void warn(String message);
    }

    private static Lock lock;
    private static Logger logger = message -> Log.w(LOG_TAG, message);

    private NotifyWake() {}

    /** Starts or restarts the timeout. A host that refuses the lock keeps the old timing. */
    public static synchronized void hold(Context context) {
        if (context == null) return;
        if (lock == null && !createLock(context)) return;
        holdLock();
    }

    private static boolean createLock(Context context) {
        try {
            PowerManager power = context.getSystemService(PowerManager.class);
            if (power == null) return false;
            PowerManager.WakeLock wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
            wakeLock.setReferenceCounted(false);
            lock = wakeLock::acquire;
            return true;
        } catch (RuntimeException refused) {
            logRefused(refused);
            return false;
        }
    }

    static void holdLock() {
        if (lock == null) return;
        try {
            lock.acquire(HOLD_MS);
        } catch (RuntimeException refused) {
            logRefused(refused);
        }
    }

    private static void logRefused(RuntimeException refused) {
        logger.warn(REFUSED_EVENT + " " + refused.getClass().getSimpleName());
    }

    static long holdMs() {
        return HOLD_MS;
    }

    static synchronized void installForTesting(Lock testLock, Logger testLogger) {
        lock = testLock;
        logger = testLogger == null ? message -> Log.w(LOG_TAG, message) : testLogger;
    }

    static synchronized void resetForTesting() {
        lock = null;
        logger = message -> Log.w(LOG_TAG, message);
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import android.os.PowerManager;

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
    private static final String TAG = "MibandBridge:notify";
    private static PowerManager.WakeLock lock;

    private NotifyWake() {}

    /** Starts or restarts the timeout. A host that refuses the lock keeps the old timing. */
    public static synchronized void hold(Context context) {
        if (context == null) return;
        try {
            if (lock == null) {
                PowerManager power = context.getSystemService(PowerManager.class);
                if (power == null) return;
                lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
                lock.setReferenceCounted(false);
            }
            lock.acquire(HOLD_MS);
        } catch (RuntimeException refused) {
            // A denied lock leaves the existing relay timing unchanged.
        }
    }

    static long holdMs() {
        return HOLD_MS;
    }

    static synchronized void resetForTesting() {
        lock = null;
    }
}

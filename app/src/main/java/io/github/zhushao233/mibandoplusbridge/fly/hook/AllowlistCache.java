// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Snapshot of the Health notification allowlist pushed from the policy store. The notification path
 * reads this immutable snapshot only, so a Room query never blocks a host thread.
 */
final class AllowlistCache {
    static final long TTL_MS = 10 * 60_000L;
    static final String MAIN_BLOCK = "main_switch value=false";
    static final String PACKAGE_BLOCK = "package value=false";

    final boolean mainSwitch;
    final boolean screenOnPush;
    final Set<String> open;
    final Set<String> closed;
    final long capturedAtMs;

    AllowlistCache(boolean mainSwitch, boolean screenOnPush, Collection<String> open,
                   Collection<String> closed, long capturedAtMs) {
        this.mainSwitch = mainSwitch;
        this.screenOnPush = screenOnPush;
        this.open = new HashSet<>(open);
        this.closed = new HashSet<>(closed);
        this.capturedAtMs = capturedAtMs;
    }

    static final class Decision {
        final String block;
        final boolean refresh;

        Decision(String block, boolean refresh) {
            this.block = block;
            this.refresh = refresh;
        }
    }

    @FunctionalInterface
    interface Push {
        void run() throws Throwable;
    }

    /**
     * Installs the snapshot first, then pushes it to the bridge. A bridge failure returns the
     * exception but leaves the local snapshot usable for notification filtering.
     */
    static Throwable installThenPush(AllowlistCache cache, Consumer<AllowlistCache> install,
            Runnable installed, Push push) {
        install.accept(cache);
        installed.run();
        try {
            push.run();
            return null;
        } catch (Throwable failure) {
            return failure;
        }
    }

    /** A missing or expired snapshot admits the notification and asks for an async refresh. */
    static Decision evaluate(AllowlistCache cache, String pkg, long nowMs) {
        if (cache == null) return new Decision(null, true);
        if (cache.capturedAtMs <= 0 || nowMs < cache.capturedAtMs
                || nowMs - cache.capturedAtMs > TTL_MS) {
            return new Decision(null, true);
        }
        if (!cache.mainSwitch) return new Decision(MAIN_BLOCK, false);
        if (pkg != null && cache.closed.contains(pkg)) return new Decision(PACKAGE_BLOCK, false);
        // An open package and a package absent from both lists are admitted by default.
        return new Decision(null, false);
    }
}

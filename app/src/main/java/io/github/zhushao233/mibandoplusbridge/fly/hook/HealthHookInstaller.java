// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Installs each host write hook group at most once, retrying groups deferred by host-map timing. */
final class HealthHookInstaller {
    enum Group {
        HEALTH_IMPORT(HostAnchorResolver.HEALTH_IMPORT),
        SLEEP_DELETE(HostAnchorResolver.SLEEP_DELETE),
        SLEEP_STAT_REPLACE(HostAnchorResolver.SLEEP_STAT_REPLACE),
        STEP_AGGREGATE(HostAnchorResolver.STEP_AGGREGATE),
        DND(HostAnchorResolver.DND);

        final String role;

        Group(String role) {
            this.role = role;
        }
    }

    record Result(int installed, int failed, List<Group> deferred) {
        boolean incomplete() {
            return failed > 0 || !deferred.isEmpty();
        }
    }

    @FunctionalInterface
    interface Gate {
        boolean allowWrite(String role);
    }

    @FunctionalInterface
    interface Action {
        void install(Group group) throws Throwable;
    }

    private final Map<Group, AtomicBoolean> claimed = new EnumMap<>(Group.class);

    HealthHookInstaller() {
        for (Group group : Group.values()) claimed.put(group, new AtomicBoolean());
    }

    synchronized Result install(boolean main, boolean sportDaemon, boolean transport,
            Gate gate, Action action) {
        int installed = 0;
        int failed = 0;
        List<Group> deferred = new ArrayList<>();
        for (Group group : Group.values()) {
            if (!appliesTo(group, main, sportDaemon, transport)) continue;
            AtomicBoolean state = claimed.get(group);
            if (state.get()) continue;
            if (!gate.allowWrite(group.role)) {
                deferred.add(group);
                continue;
            }
            if (!state.compareAndSet(false, true)) continue;
            try {
                action.install(group);
                installed++;
            } catch (Throwable ignored) {
                state.set(false);
                failed++;
            }
        }
        return new Result(installed, failed, List.copyOf(deferred));
    }

    private static boolean appliesTo(Group group, boolean main, boolean sportDaemon,
            boolean transport) {
        return switch (group) {
            case HEALTH_IMPORT -> main;
            case SLEEP_DELETE, SLEEP_STAT_REPLACE, STEP_AGGREGATE -> sportDaemon;
            case DND -> main || transport;
        };
    }
}

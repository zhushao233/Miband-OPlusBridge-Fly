// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HealthHookInstallerTest {
    @Test public void installsEachGroupAtMostOnce() {
        HealthHookInstaller installer = new HealthHookInstaller();
        List<HealthHookInstaller.Group> installed = new ArrayList<>();

        HealthHookInstaller.Result first = installer.install(true, true, false,
                role -> true, installed::add);
        HealthHookInstaller.Result second = installer.install(true, true, false,
                role -> true, installed::add);

        assertEquals(5, first.installed());
        assertEquals(0, second.installed());
        assertEquals(5, installed.size());
        assertEquals(5, new HashSet<>(installed).size());
    }

    @Test public void retryInstallsOnlyGroupsDeferredByGate() {
        HealthHookInstaller installer = new HealthHookInstaller();
        Set<String> allowed = new HashSet<>();
        allowed.add(HostAnchorResolver.DND);
        List<HealthHookInstaller.Group> installed = new ArrayList<>();

        HealthHookInstaller.Result first = installer.install(true, false, false,
                allowed::contains, installed::add);
        allowed.add(HostAnchorResolver.HEALTH_IMPORT);
        HealthHookInstaller.Result retry = installer.install(true, false, false,
                allowed::contains, installed::add);

        assertEquals(1, first.installed());
        assertEquals(List.of(HealthHookInstaller.Group.HEALTH_IMPORT), first.deferred());
        assertEquals(1, retry.installed());
        assertEquals(Set.of(HealthHookInstaller.Group.DND,
                HealthHookInstaller.Group.HEALTH_IMPORT), new HashSet<>(installed));
    }

    @Test public void failedGroupCanRetryWithoutDuplicatingSuccess() {
        HealthHookInstaller installer = new HealthHookInstaller();
        List<HealthHookInstaller.Group> attempted = new ArrayList<>();

        HealthHookInstaller.Result first = installer.install(true, false, false,
                role -> true, group -> {
                    attempted.add(group);
                    if (group == HealthHookInstaller.Group.HEALTH_IMPORT) {
                        throw new IllegalStateException("incompatible");
                    }
                });
        HealthHookInstaller.Result second = installer.install(true, false, false,
                role -> true, attempted::add);

        assertEquals(1, first.installed());
        assertEquals(1, first.failed());
        assertEquals(1, second.installed());
        assertEquals(0, second.failed());
        assertTrue(attempted.stream().filter(HealthHookInstaller.Group.HEALTH_IMPORT::equals)
                .count() == 2);
        assertTrue(attempted.stream().filter(HealthHookInstaller.Group.DND::equals)
                .count() == 1);
    }

    @Test public void incompleteTracksDeferredAndFailedGroups() {
        assertTrue(new HealthHookInstaller.Result(1, 0,
                List.of(HealthHookInstaller.Group.SLEEP_DELETE)).incomplete());
        assertTrue(new HealthHookInstaller.Result(1, 1, List.of()).incomplete());
        assertFalse(new HealthHookInstaller.Result(1, 0, List.of()).incomplete());
    }
}

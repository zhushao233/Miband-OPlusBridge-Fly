// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import io.github.zhushao233.mibandoplusbridge.fly.data.ModuleReceiptStore;

public final class LsposedEnvironmentTest {
    private static LsposedEnvironment.ProcessStatus process(String state) {
        return new LsposedEnvironment.ProcessStatus(
                "com.heytap.health", state, "", "1.0", 1L);
    }

    @Test public void requiredTargetsAreTheThreeBridgeHosts() {
        assertEquals(3, EnvironmentTargets.REQUIRED.size());
        assertTrue(EnvironmentTargets.isKnown("com.mi.health"));
        assertTrue(EnvironmentTargets.isKnown("com.heytap.health"));
        assertTrue(EnvironmentTargets.isKnown("com.heytap.mydevices"));
    }

    @Test public void clockStaysOptional() {
        assertTrue(EnvironmentTargets.isKnown("com.coloros.alarmclock"));
        assertFalse(EnvironmentTargets.find("com.coloros.alarmclock").required());
    }

    @Test public void systemUiIsAnOptionalScopeThatNeverBlocksOnboarding() {
        assertTrue(EnvironmentTargets.isKnown("com.android.systemui"));
        assertFalse(EnvironmentTargets.find("com.android.systemui").required());
        assertFalse(EnvironmentTargets.REQUIRED.contains(EnvironmentTargets.SYSTEM_UI));
        assertTrue(EnvironmentTargets.ALL.contains(EnvironmentTargets.SYSTEM_UI));
    }

    @Test public void aRenamedSystemUiStillResolvesToTheOneTarget() {
        assertTrue(EnvironmentTargets.isKnown("com.oplus.systemui"));
        assertEquals(EnvironmentTargets.SYSTEM_UI,
                EnvironmentTargets.find("com.oplus.systemui"));
        assertEquals("com.android.systemui",
                EnvironmentTargets.canonical("com.oplus.systemui"));
        assertEquals("com.android.systemui",
                EnvironmentTargets.canonical("com.android.systemui"));
        assertEquals("com.mi.health", EnvironmentTargets.canonical("com.mi.health"));
        assertEquals(2, EnvironmentTargets.namesOf(EnvironmentTargets.SYSTEM_UI).size());
        assertEquals(1, EnvironmentTargets.namesOf(EnvironmentTargets.MI).size());
    }

    @Test public void summaryDistinguishesEveryLoadState() {
        assertEquals("NOT_INSTALLED", LsposedEnvironment.summaryState(false, List.of()));
        assertEquals(ModuleReceiptStore.NOT_SEEN,
                LsposedEnvironment.summaryState(true, List.of()));
        assertEquals(ModuleReceiptStore.LOADED,
                LsposedEnvironment.summaryState(true, List.of(process(ModuleReceiptStore.LOADED))));
        assertEquals(ModuleReceiptStore.INITIALIZED,
                LsposedEnvironment.summaryState(true,
                        List.of(process(ModuleReceiptStore.INITIALIZED))));
        assertEquals("PARTIAL", LsposedEnvironment.summaryState(true, List.of(
                process(ModuleReceiptStore.INITIALIZED),
                process(ModuleReceiptStore.INIT_FAILED))));
        assertEquals(ModuleReceiptStore.STALE,
                LsposedEnvironment.summaryState(true, List.of(process(ModuleReceiptStore.STALE))));
    }

    @Test public void runtimeReceiptWinsOverProviderDisabled() {
        assertEquals(LsposedEnvironment.ModuleState.ACTIVE,
                LsposedEnvironment.resolveModuleState(true, true, false, true));
    }

    @Test public void providerDisabledMapsToManagerDisabled() {
        assertEquals(LsposedEnvironment.ModuleState.MANAGER_DISABLED,
                LsposedEnvironment.resolveModuleState(false, true, false, true));
    }

    @Test public void providerEnabledWithoutReceiptWaitsForLoad() {
        assertEquals(LsposedEnvironment.ModuleState.MANAGER_ENABLED_BUT_NOT_LOADED,
                LsposedEnvironment.resolveModuleState(false, true, true, true));
    }

    @Test public void missingManagerAndRuntimeMapsToNoXposedEnvironment() {
        assertEquals(LsposedEnvironment.ModuleState.NO_XPOSED_ENV,
                LsposedEnvironment.resolveModuleState(false, false, null, false));
    }

    @Test public void unknownProviderResultStaysUnknown() {
        assertEquals(LsposedEnvironment.ModuleState.UNKNOWN,
                LsposedEnvironment.resolveModuleState(false, true, null, true));
    }

    @Test public void missingXposedRuntimeIsUnsupported() {
        assertEquals(LsposedEnvironment.FrameworkState.UNSUPPORTED,
                LsposedEnvironment.resolveFrameworkState(false, false));
        assertEquals(LsposedEnvironment.FrameworkState.UNSUPPORTED,
                LsposedEnvironment.resolveFrameworkState(true, false));
    }

    @Test public void visibleXposedRuntimeReflectsManagerPresence() {
        assertEquals(LsposedEnvironment.FrameworkState.CONNECTED,
                LsposedEnvironment.resolveFrameworkState(true, true));
        assertEquals(LsposedEnvironment.FrameworkState.UNKNOWN,
                LsposedEnvironment.resolveFrameworkState(false, true));
    }

    @Test public void activeReceiptShowsActivatedWithoutClaimingTheManagerSwitch() {
        LsposedEnvironment.Status status = new LsposedEnvironment.Status(
                true, LsposedEnvironment.InstallState.INSTALLED,
                LsposedEnvironment.FrameworkState.UNSUPPORTED, List.of(), "1.0",
                LsposedEnvironment.ModuleState.ACTIVE, false);
        assertEquals("已激活", status.moduleStateTitle());
        assertTrue(status.moduleActive());
        assertFalse(status.moduleError());
    }

    @Test public void enabledButNotLoadedDoesNotClaimActivation() {
        LsposedEnvironment.Status status = new LsposedEnvironment.Status(
                true, LsposedEnvironment.InstallState.INSTALLED,
                LsposedEnvironment.FrameworkState.UNSUPPORTED, List.of(), "1.0",
                LsposedEnvironment.ModuleState.MANAGER_ENABLED_BUT_NOT_LOADED, false);
        assertEquals("已启用 · 待加载", status.moduleStateTitle());
        assertFalse(status.moduleActive());
        assertFalse(status.moduleError());
    }
}

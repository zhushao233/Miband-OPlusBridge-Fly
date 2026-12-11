// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook.xposed;

import java.lang.ref.WeakReference;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class InstanceHookRegistryTest {
    @Test public void anInstanceIsTrackedOnceAndKeepsItsFlag() {
        InstanceHookRegistry registry = new InstanceHookRegistry();
        Object live = new Object();
        assertTrue(registry.track(live, true));
        assertFalse(registry.track(live, true));
        assertEquals(Boolean.TRUE, registry.beanCarrier(live));
        assertEquals(1, registry.trackedCount());
        assertNull(registry.beanCarrier(null));
        assertNull(registry.beanCarrier(new Object()));
    }

    @Test public void aClassIsHookedOnlyOnceAndDifferentClassesSeparately() {
        InstanceHookRegistry registry = new InstanceHookRegistry();
        assertTrue(registry.beginHook(String.class));
        assertFalse(registry.beginHook(String.class));
        assertTrue(registry.beginHook(Integer.class));
        registry.hookFailed(Integer.class);
        assertTrue(registry.beginHook(Integer.class));
        assertFalse(registry.beginHook(null));
    }

    @Test public void aCollectedInstanceIsNoLongerHandled() throws Exception {
        InstanceHookRegistry registry = new InstanceHookRegistry();
        WeakReference<Object> ref = trackedThenDropped(registry);
        for (int i = 0; i < 50 && ref.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull(ref.get());
        assertEquals(0, registry.trackedCount());
    }

    private static WeakReference<Object> trackedThenDropped(InstanceHookRegistry registry) {
        Object live = new Object();
        registry.track(live, false);
        return new WeakReference<>(live);
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class OHealthAccountInitHookTest {
    @Test public void onlyUnattachedContextUsesApplication() {
        assertTrue(OHealthAccountInitHook.shouldReplaceContext(false, true));
        assertFalse(OHealthAccountInitHook.shouldReplaceContext(false, false));
        assertFalse(OHealthAccountInitHook.shouldReplaceContext(true, true));
        assertFalse(OHealthAccountInitHook.shouldReplaceContext(true, false));
    }

    @Test public void failedInitNeverMarksReady() {
        assertFalse(OHealthAccountInitHook.initSucceeded(true, true));
        assertFalse(OHealthAccountInitHook.initSucceeded(true, false));
        assertFalse(OHealthAccountInitHook.initSucceeded(false, false));
        assertTrue(OHealthAccountInitHook.initSucceeded(false, true));
    }

    @Test public void wrapperFlagsRequireVerifiedInitAndWrapper() {
        assertTrue(OHealthAccountInitHook.markEligible(true, true, true));
        assertFalse(OHealthAccountInitHook.markEligible(false, true, true));
        assertFalse(OHealthAccountInitHook.markEligible(true, false, true));
        assertFalse(OHealthAccountInitHook.markEligible(true, true, false));
        assertFalse(OHealthAccountInitHook.markEligible(true, false, false));
    }

    @Test public void wrapperShapeRequiresAtomicFlagsAndSingleton() {
        assertTrue(OHealthAccountInitHook.wrapperShape(true, true));
        assertFalse(OHealthAccountInitHook.wrapperShape(true, false));
        assertFalse(OHealthAccountInitHook.wrapperShape(false, true));
    }

    @Test public void renamedWrapperMarksInitializedAfterVerifiedInit() {
        FakeWrapper.a.set(true);
        FakeWrapper.b.set(false);

        assertTrue(OHealthAccountInitHook.markWrapper(FakeWrapper.class, true));
        assertFalse(FakeWrapper.a.get());
        assertTrue(FakeWrapper.b.get());
    }

    @Test public void unverifiedInitDoesNotTouchRenamedWrapper() {
        FakeWrapper.a.set(true);
        FakeWrapper.b.set(false);

        assertFalse(OHealthAccountInitHook.markWrapper(FakeWrapper.class, false));
        assertTrue(FakeWrapper.a.get());
        assertFalse(FakeWrapper.b.get());
    }

    public static final class FakeWrapper {
        public static final AtomicBoolean a = new AtomicBoolean();
        public static final AtomicBoolean b = new AtomicBoolean();
        public static final FakeWrapper INSTANCE = new FakeWrapper();
    }
}

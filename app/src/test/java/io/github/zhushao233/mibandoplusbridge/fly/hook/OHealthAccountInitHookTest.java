// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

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
}

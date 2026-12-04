// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class OnboardingStateTest {
    @Test public void completionMarkerIsTheOnlySkipReason() {
        assertTrue(OnboardingState.shouldShow(false));
        assertFalse(OnboardingState.shouldShow(true));
    }
}

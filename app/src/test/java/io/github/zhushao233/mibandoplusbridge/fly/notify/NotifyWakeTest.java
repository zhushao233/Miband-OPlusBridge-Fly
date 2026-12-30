// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class NotifyWakeTest {
    @Test public void holdCoversCoalescingAndSendMargin() {
        assertEquals(NotifyCoalescer.MAX_HOLD_MS + NotifyCoalescer.POST_SPACING_MS + 1_650L,
                NotifyWake.holdMs());
    }

    @Test public void nullContextDoesNotThrow() {
        NotifyWake.hold(null);
        NotifyWake.resetForTesting();
    }
}

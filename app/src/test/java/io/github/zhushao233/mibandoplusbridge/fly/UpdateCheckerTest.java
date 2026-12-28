// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class UpdateCheckerTest {
    @Test public void parseLsposedTag() {
        UpdateChecker.Parsed parsed = UpdateChecker.parseTag("2-0.2.0", "ignored");
        assertEquals(2, parsed.code());
        assertEquals("0.2.0", parsed.name());
    }

    @Test public void parseVPrefix() {
        UpdateChecker.Parsed parsed = UpdateChecker.parseTag("v0.2.0", "fallback");
        assertEquals(0, parsed.code());
        assertEquals("0.2.0", parsed.name());
    }

    @Test public void onlyRateLimitStatusesAreReportedAsRateLimit() {
        assertTrue(UpdateChecker.isRateLimitResponse(403));
        assertTrue(UpdateChecker.isRateLimitResponse(429));
        assertFalse(UpdateChecker.isRateLimitResponse(404));
        assertFalse(UpdateChecker.isRateLimitResponse(500));
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class OHealthLegacyTokenTest {

    @Test public void eligibilityRequiresEverySafeCondition() {
        assertTrue(OHealthLegacyToken.eligible(true, true, false, 0, true, true));
        assertTrue(OHealthLegacyToken.eligible(true, true, false, 1, true, true));
        assertTrue(OHealthLegacyToken.eligible(true, true, false, -1, true, true));
        assertFalse(OHealthLegacyToken.eligible(true, true, false, 2, true, true));
        assertFalse(OHealthLegacyToken.eligible(true, true, true, 0, true, true));
        assertFalse(OHealthLegacyToken.eligible(false, true, false, 0, true, true));
        assertFalse(OHealthLegacyToken.eligible(true, false, false, 0, true, true));
        assertFalse(OHealthLegacyToken.eligible(true, true, false, 0, false, true));
        assertFalse(OHealthLegacyToken.eligible(true, true, false, 0, true, false));
    }

    @Test public void legacyAccountMustMatchExactly() {
        assertTrue(OHealthLegacyToken.sameAccount("account-a", "account-a"));
        assertFalse(OHealthLegacyToken.sameAccount("account-a", "account-b"));
        assertFalse(OHealthLegacyToken.sameAccount("account-a", null));
        assertFalse(OHealthLegacyToken.sameAccount(null, "account-a"));
        assertFalse(OHealthLegacyToken.sameAccount("", ""));
    }

    @Test public void originalAndStoredTokensKeepPrecedence() {
        assertEquals("original", OHealthLegacyToken.choose(
                "original", "stored", "legacy", true));
        assertEquals("stored", OHealthLegacyToken.choose(
                "", "stored", "legacy", true));
        assertEquals("legacy", OHealthLegacyToken.choose(
                null, "", "legacy", true));
        assertEquals(null, OHealthLegacyToken.choose(
                null, "", "legacy", false));
        assertEquals("", OHealthLegacyToken.choose(
                "", "", null, true));
        assertNull(OHealthLegacyToken.choose(
                null, null, null, true));
        assertNull(OHealthLegacyToken.choose(
                null, null, "", true));
    }

    @Test public void missingLegacyAgentSkipsSafely() {
        OHealthLegacyToken token = OHealthLegacyToken.resolve(getClass().getClassLoader());
        assertFalse(token.available());
        assertNull(token.snapshot(null, "account-a"));
        token.invalidate();
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class OHealthLockCardHookTest {
    @Test public void heartPayloadMatchesTheLockScreenCard() {
        assertEquals("{\"value\":87,\"timeStamp\":1791773400000}",
                OHealthLockCardHook.heartPayload(87, 1_791_773_400_000L));
    }

    @Test public void aNewerBandSampleReplacesAnEmptyOrOlderRow() {
        assertTrue(OHealthLockCardHook.newerHeart("", 10));
        assertTrue(OHealthLockCardHook.newerHeart("{\"value\":60,\"timeStamp\":9}", 10));
        assertFalse(OHealthLockCardHook.newerHeart("{\"value\":60,\"timeStamp\":10}", 10));
        assertFalse(OHealthLockCardHook.newerHeart("{\"value\":60,\"timeStamp\":11}", 10));
        assertTrue(OHealthLockCardHook.newerHeart("not-json", 10));
    }

    /**
     * The band owns the count. A lower band reading still wins, because the provider's larger number
     * is the phone's aggregate, not a better band measurement.
     */
    @Test public void theBandTotalReplacesTheProviderAggregate() {
        assertEquals(21, OHealthLockCardHook.stepToShow(43, 21));
        assertEquals(8000, OHealthLockCardHook.stepToShow(43, 8000));
        assertEquals(43, OHealthLockCardHook.stepToShow(43, -1));
        assertEquals(43, OHealthLockCardHook.stepToShow(43, 0));
        assertEquals(43, OHealthLockCardHook.stepToShow(43, 200_001L));
    }

    /**
     * The home card's Bundle carries the phone's aggregate. Today's band total replaces it, and a
     * leftover from yesterday leaves the Bundle alone.
     */
    @Test public void theHomeBundleCarriesTodaysBandTotal() {
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Shanghai");
        long now = java.time.LocalDate.of(2026, 12, 7).atTime(18, 0).atZone(zone).toInstant().toEpochMilli();
        long earlierToday = now - 3_600_000L;
        long yesterday = now - 30 * 3_600_000L;
        assertEquals(3311, OHealthLockCardHook.sportStep(3437, 3311, earlierToday, now, zone));
        assertEquals(-1, OHealthLockCardHook.sportStep(3311, 3311, earlierToday, now, zone));
        assertEquals(-1, OHealthLockCardHook.sportStep(3437, 3311, yesterday, now, zone));
        assertEquals(-1, OHealthLockCardHook.sportStep(3437, 0, earlierToday, now, zone));
        assertEquals(-1, OHealthLockCardHook.sportStep(3437, 3311, 0, now, zone));
    }

    @Test public void fallbackBandCacheHonorsFiveSecondCooldown() {
        assertEquals(5_000L, OHealthLockCardHook.FALLBACK_CACHE_MS);
        OHealthLockCardHook.FallbackCache miss = new OHealthLockCardHook.FallbackCache(null, 1_000L);
        assertTrue(miss.fresh(1_000L, OHealthLockCardHook.FALLBACK_CACHE_MS));
        assertTrue(miss.fresh(5_999L, OHealthLockCardHook.FALLBACK_CACHE_MS));
        assertFalse(miss.fresh(6_000L, OHealthLockCardHook.FALLBACK_CACHE_MS));
        assertFalse(miss.fresh(999L, OHealthLockCardHook.FALLBACK_CACHE_MS));

        OHealthLockCardHook.FallbackCache uninitialized = new OHealthLockCardHook.FallbackCache(null, -1L);
        assertFalse(uninitialized.fresh(0L, OHealthLockCardHook.FALLBACK_CACHE_MS));
        OHealthLockCardHook.notifyCards(null);
    }
}

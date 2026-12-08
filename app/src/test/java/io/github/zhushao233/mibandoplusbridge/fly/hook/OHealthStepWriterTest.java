// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecord;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class OHealthStepWriterTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test public void minuteBarsKeepStepsAndMarkAWorkoutMinute() {
        long day = LocalDate.of(2026, 9, 30).atStartOfDay(ZONE).toInstant().toEpochMilli();
        OHealthStepWriter.MinuteBar[] bars = OHealthStepWriter.MinuteBar.day(List.of(
                minute(day, 0, 4, 1, 12),
                minute(day, 1, 6, 2, 8),
                minute(day, 60, 9, null, null),
                minute(day, 1_440, 3, 1, 1),
                minute(day, 1, 5, 1, 1, "+05:30")), day, "Asia/Shanghai");
        assertEquals(4, bars[0].steps);
        assertEquals(1, bars[0].calories);
        assertEquals(12, bars[0].distance);
        assertEquals(1, bars[0].workout);
        assertEquals(6, bars[1].steps);
        assertEquals(1, bars[1].workout);
        assertEquals(9, bars[60].steps);
        assertEquals(1, bars[60].workout);
        assertEquals(0, bars[60].calories);
        assertNull(bars[2]);
        int filled = 0;
        for (OHealthStepWriter.MinuteBar bar : bars) if (bar != null) filled++;
        assertEquals(3, filled);
    }

    @Test public void watchWalkMinutesLeaveThePhoneWalkBucket() {
        assertEquals("Band", OHealthStepWriter.deviceCategory("miwear.watch.q66cn"));
        assertEquals("Band", OHealthStepWriter.deviceCategory("lchz.watch.m67"));
        assertEquals("Band", OHealthStepWriter.deviceCategory("miwear.watch.n66gl"));
        assertEquals("Watch", OHealthStepWriter.deviceCategory("mijia.watch.o62"));
        assertEquals("Watch", OHealthStepWriter.deviceCategory("miwear.watch.q65acn"));
        assertEquals("Watch", OHealthStepWriter.deviceCategory("hqbd3.watch.l67"));
        assertEquals(1, OHealthStepWriter.minuteSportMode(false));
        assertEquals(-1, OHealthStepWriter.minuteSportMode(true));
        assertEquals(1, OHealthStepWriter.groupSportType(2));
        assertEquals(0, OHealthStepWriter.groupSportType(3));
    }

    /**
     * The band owns the day's total, so a lower reading still replaces the cached number. Zero and
     * negative readings are not measurements and must not blank the home card.
     */
    @Test public void theBandTotalReplacesTheCachedAggregate() {
        assertTrue(OHealthStepWriter.publishSteps(0, 100));
        assertTrue(OHealthStepWriter.publishSteps(200, 100));
        assertTrue(OHealthStepWriter.publishSteps(100, 100));
        assertFalse(OHealthStepWriter.publishSteps(0, 0));
        assertFalse(OHealthStepWriter.publishSteps(200, -1));
    }

    /** Yesterday's leftover must not replace a fresh total before the band reports in. */
    @Test public void onlyTodaysBandSampleIsPublished() {
        long now = LocalDate.of(2026, 12, 7).atTime(10, 0).atZone(ZONE).toInstant().toEpochMilli();
        long yesterday = LocalDate.of(2026, 12, 6).atTime(23, 0).atZone(ZONE).toInstant().toEpochMilli();
        long earlierToday = LocalDate.of(2026, 12, 7).atTime(7, 30).atZone(ZONE).toInstant().toEpochMilli();
        assertTrue(OHealthStepWriter.sameLocalDay(earlierToday, now, ZONE));
        assertFalse(OHealthStepWriter.sameLocalDay(yesterday, now, ZONE));
        assertFalse(OHealthStepWriter.sameLocalDay(0, now, ZONE));
        assertFalse(OHealthStepWriter.sameLocalDay(-1, now, ZONE));
    }

    @Test public void ambiguousTimezoneDateLeavesOtherHistoricalDatesEligible() {
        long day = LocalDate.of(2026, 11, 1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        var days = io.github.zhushao233.mibandoplusbridge.fly.protocol.BandHistoryParser.stepDays(List.of(
                minute(day, 1, 221, 60, 117, "+08:00"),
                minute(day, 1, 221, 60, 117, "Asia/Shanghai"),
                minute(day - 86_400_000L, 1, 120, 10, 60)));
        assertEquals(3, days.size());
        var requests = OHealthStepWriter.aggregateAuditRequests("account", "device", "MAC", "Band", days,
                day + 2 * 86_400_000L);
        assertEquals(1, requests.size());
        assertEquals(20261031, requests.get(0).date());
    }

    @Test public void aggregateRequestsIncludeCachedHistoryAndKeepRecentBoundedWindow() {
        long today = LocalDate.of(2026, 11, 3).atStartOfDay(ZONE).toInstant().toEpochMilli();
        var records = new java.util.ArrayList<HealthRecord>();
        for (int days = -1; days <= 40; days++) records.add(minute(today - days * 86_400_000L, 1, 221, 60, 117));
        var requests = OHealthStepWriter.aggregateAuditRequests("account", "device", "MAC", "Watch",
                io.github.zhushao233.mibandoplusbridge.fly.protocol.BandHistoryParser.stepDays(records), today);
        assertEquals(31, requests.size());
        assertEquals(20261102, requests.get(0).date());
        for (var request : requests) {
            assertEquals(-1, request.minuteMode());
            assertTrue(request.startMs() <= today - 86_400_000L);
            assertTrue(request.startMs() >= today - 32 * 86_400_000L);
        }
    }

    /**
     * Today's history row already holds the larger of the history sum and the live sample, so it is
     * the only write for that day. Writing the live sample afterwards would shrink it.
     */
    @Test public void todaysRowSkipsTheLiveSampleRewrite() {
        long day = LocalDate.of(2026, 12, 7).atStartOfDay(ZONE).toInstant().toEpochMilli();
        long now = day + 10 * 3_600_000L;
        var today = io.github.zhushao233.mibandoplusbridge.fly.protocol.BandHistoryParser.stepDays(List.of(
                minute(day, 1, 400, 10, 300),
                minute(day, 2, 300, 8, 200)));
        assertTrue(OHealthStepWriter.hasTodaysRow(today, now));
        var yesterday = io.github.zhushao233.mibandoplusbridge.fly.protocol.BandHistoryParser.stepDays(List.of(
                minute(day - 86_400_000L, 1, 400, 10, 300)));
        assertFalse(OHealthStepWriter.hasTodaysRow(yesterday, now));
        assertFalse(OHealthStepWriter.hasTodaysRow(List.of(), now));
        assertFalse(OHealthStepWriter.hasTodaysRow(null, now));
    }

    private static HealthRecord minute(long dayStart, int index, int steps, Integer calories, Integer distance) {
        return minute(dayStart, index, steps, calories, distance, "Asia/Shanghai");
    }

    private static HealthRecord minute(long dayStart, int index, int steps, Integer calories, Integer distance,
            String zone) {
        long start = dayStart + index * 60_000L;
        return new HealthRecord("m-" + index + zone, "device", "steps_interval", start, start + 60_000L,
                steps, null, 1, zone, "continuous", false, calories, distance, null);
    }
}

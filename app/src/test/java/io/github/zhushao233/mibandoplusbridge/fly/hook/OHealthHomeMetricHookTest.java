// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.lang.reflect.Field;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class OHealthHomeMetricHookTest {
    private static final java.time.ZoneId ZONE = java.time.ZoneId.of("Asia/Shanghai");
    private static final long NOW =
            java.time.LocalDate.of(2026, 12, 7).atTime(18, 0).atZone(ZONE).toInstant().toEpochMilli();
    private static final long EARLIER_TODAY = NOW - 3_600_000L;
    private static final long YESTERDAY = NOW - 30 * 3_600_000L;

    /**
     * The live value is what the host published, which for the step card is the phone's aggregate.
     * The band's total replaces it, so the card cannot show the band plus the phone's own minutes.
     */
    @Test public void thePublishedTotalBecomesTheBandTotal() {
        assertEquals(5423, OHealthHomeMetricHook.stepTotal(5551L, 5423, EARLIER_TODAY, NOW, ZONE));
        // Already the band's number: nothing to publish, so the host value stands untouched.
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(5423L, 5423, EARLIER_TODAY, NOW, ZONE));
    }

    /** A leftover sample from yesterday, a zero reading or a missing sample leaves the host value. */
    @Test public void anUnusableBandReadingLeavesTheHostValue() {
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(5551L, 5423, YESTERDAY, NOW, ZONE));
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(5551L, 0, EARLIER_TODAY, NOW, ZONE));
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(5551L, 5423, 0, NOW, ZONE));
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(5551L, 200_001L, EARLIER_TODAY, NOW, ZONE));
    }

    /** The LiveData is untyped, and a card that publishes nothing must not be given a number. */
    @Test public void aValueThatIsNotANumberIsLeftAlone() {
        assertEquals(-1, OHealthHomeMetricHook.stepTotal(null, 5423, EARLIER_TODAY, NOW, ZONE));
        assertEquals(-1, OHealthHomeMetricHook.stepTotal("5423", 5423, EARLIER_TODAY, NOW, ZONE));
    }

    /**
     * The shipped Health build renamed {@code m}/{@code j} to {@code todayDbStep}/{@code data}.
     * Prefer the current names but keep the old fields as a fallback for older hosts.
     */
    @Test public void theCurrentStepFieldWinsAndTheLegacyFieldStillFallsBack() {
        Field current = OHealthHomeMetricHook.findField(CurrentStepViewModel.class, "todayDbStep", "m");
        assertEquals("todayDbStep", current.getName());
        Field legacy = OHealthHomeMetricHook.findField(LegacyStepViewModel.class, "todayDbStep", "m");
        assertEquals("m", legacy.getName());
        assertNull(OHealthHomeMetricHook.findField(NoStepField.class, "todayDbStep", "m"));
    }

    /**
     * The ring card publishes a bean holding the step total next to the calorie, active-minute and
     * goal values from the same read. The copy must carry all of them, so replacing the step cannot
     * wipe the other three rings.
     */
    @Test public void theRingBeanCopyKeepsEveryOtherValue() {
        Bean original = new Bean();
        original.step = 5583;
        original.calorie = 338;
        original.active = 77;
        original.count = 13;
        original.targetStep = 8000;

        Bean copy = (Bean) OHealthHomeMetricHook.copyBean(original);
        assertEquals(5583, copy.step);
        assertEquals(338, copy.calorie);
        assertEquals(77, copy.active);
        assertEquals(13, copy.count);
        assertEquals(8000, copy.targetStep);

        // Changing the copy must not reach the bean the host still holds.
        copy.step = 5479;
        assertEquals(5583, original.step);
        assertEquals(5479, copy.step);
    }

    /** A bean with no usable constructor leaves the host value alone instead of throwing. */
    @Test public void anUncopyableBeanIsLeftAlone() {
        assertEquals(null, OHealthHomeMetricHook.copyBean(null));
        assertEquals(null, OHealthHomeMetricHook.copyBean(new NoDefaultConstructor(1)));
    }

    static final class Bean {
        int step;
        int calorie;
        int active;
        int count;
        int targetStep;
    }

    static final class NoDefaultConstructor {
        NoDefaultConstructor(int ignored) { }
    }

    static final class CurrentStepViewModel {
        Object todayDbStep;
        Object m;
    }

    static final class LegacyStepViewModel {
        Object m;
    }

    static final class NoStepField {
        Object other;
    }
}

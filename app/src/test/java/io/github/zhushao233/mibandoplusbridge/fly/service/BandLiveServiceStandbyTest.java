// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import io.github.zhushao233.mibandoplusbridge.fly.notify.NotifyReplay;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandNotificationCommand;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.Delayed;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class BandLiveServiceStandbyTest {
    private static final Instant WHEN = Instant.parse("2026-10-01T00:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test public void heldExpiryDoesNotScheduleWhileEmpty() {
        FakeScheduler scheduler = new FakeScheduler();
        NotifyReplay replay = new NotifyReplay();
        AtomicInteger runs = new AtomicInteger();
        var expiry = new BandLiveService.HeldExpiryScheduler(
                scheduler, replay::size, runs::incrementAndGet, BandLiveService.HELD_EXPIRE_INTERVAL_MS);

        expiry.sync();
        assertFalse(expiry.isScheduled());
        assertEquals(0, scheduler.scheduledCount);
        assertEquals(0, runs.get());
    }

    @Test public void heldExpiryRunsOnDemandUntilNotifyReplayDrainsAndStops() {
        FakeScheduler scheduler = new FakeScheduler();
        NotifyReplay replay = new NotifyReplay();
        AtomicLong clock = new AtomicLong(1_000L);
        AtomicInteger runs = new AtomicInteger();
        var expiry = new BandLiveService.HeldExpiryScheduler(
                scheduler, replay::size, () -> {
                    runs.incrementAndGet();
                    replay.expire(clock.get());
                }, BandLiveService.HELD_EXPIRE_INTERVAL_MS);

        var call = replay.add(BandNotificationCommand.incomingCall("Ada", WHEN, ZONE), clock.get());
        expiry.sync();
        assertTrue(expiry.isScheduled());
        assertEquals(1, scheduler.scheduledCount);
        assertEquals(BandLiveService.HELD_EXPIRE_INTERVAL_MS, scheduler.lastDelayMs);

        // Second notification while timer is armed does not duplicate or reset the one-shot timer.
        var note = replay.add(BandNotificationCommand.post(
                "com.example", "Example", "k1", 1, "Hi", "Body", WHEN, ZONE), clock.get() + 1_000L);
        expiry.sync();
        assertEquals(1, scheduler.scheduledCount);

        // Advance to 15s: call expires, ordinary notification still pending -> reschedules.
        clock.set(1_000L + NotifyReplay.CALL_MS);
        scheduler.runNext();
        assertTrue(call.isCompletedExceptionally());
        assertFalse(note.isDone());
        assertEquals(1, replay.size());
        assertTrue(expiry.isScheduled());
        assertEquals(2, scheduler.scheduledCount);

        // Advance past ordinary notification TTL: queue empties -> no further wakeups scheduled.
        clock.set(1_000L + 1_000L + NotifyReplay.NOTIFICATION_MS);
        scheduler.runNext();
        assertTrue(note.isCompletedExceptionally());
        assertEquals(0, replay.size());
        assertFalse(expiry.isScheduled());
        assertEquals(2, scheduler.scheduledCount);
        assertEquals(2, runs.get());
    }

    @Test public void heldExpiryCancelsWhenReplayDrainsOrDismissClearsLastItem() {
        FakeScheduler scheduler = new FakeScheduler();
        NotifyReplay replay = new NotifyReplay();
        var expiry = new BandLiveService.HeldExpiryScheduler(
                scheduler, replay::size, () -> replay.expire(0L), BandLiveService.HELD_EXPIRE_INTERVAL_MS);

        replay.add(BandNotificationCommand.post(
                "com.example", "Example", "k1", 1, "Hi", "Body", WHEN, ZONE), 0L);
        expiry.sync();
        assertTrue(expiry.isScheduled());
        FakeScheduledFuture first = scheduler.tasks.get(0);

        // Dismiss clears the only held notification -> timer cancels immediately.
        replay.add(BandNotificationCommand.dismiss("com.example", "k1", 1), 100L);
        expiry.sync();
        assertFalse(expiry.isScheduled());
        assertTrue(first.cancelled);

        // Re-enqueue then simulate replayHeld() polling all items -> timer cancels immediately.
        replay.add(BandNotificationCommand.post(
                "com.example", "Example", "k2", 2, "Hi", "Two", WHEN, ZONE), 200L);
        expiry.sync();
        assertTrue(expiry.isScheduled());
        FakeScheduledFuture second = scheduler.tasks.get(1);
        assertEquals(1, replay.poll(200L).size());
        expiry.sync();
        assertFalse(expiry.isScheduled());
        assertTrue(second.cancelled);
    }

    @Test public void heldExpiryStopPreventsSchedulingAndStaleTasksAreIgnored() {
        FakeScheduler scheduler = new FakeScheduler();
        NotifyReplay replay = new NotifyReplay();
        AtomicInteger runs = new AtomicInteger();
        var expiry = new BandLiveService.HeldExpiryScheduler(
                scheduler, replay::size, runs::incrementAndGet, BandLiveService.HELD_EXPIRE_INTERVAL_MS);

        replay.add(BandNotificationCommand.post(
                "com.example", "Example", "k1", 1, "Hi", "Body", WHEN, ZONE), 0L);
        expiry.sync();
        FakeScheduledFuture stale = scheduler.tasks.get(0);
        assertTrue(expiry.isScheduled());

        expiry.stop();
        assertTrue(stale.cancelled);
        assertFalse(expiry.isScheduled());

        // sync() while stopped must not arm a timer even if items exist.
        expiry.sync();
        assertFalse(expiry.isScheduled());
        assertEquals(1, scheduler.scheduledCount);

        // Resume arms a fresh task; if the stale task still somehow runs, it must be ignored.
        expiry.resume();
        assertTrue(expiry.isScheduled());
        assertEquals(2, scheduler.scheduledCount);
        stale.action.run();
        assertEquals(0, runs.get());
        assertTrue(expiry.isScheduled());
    }

    @Test public void noticeStateDedupesBeforeChannelCreationAndPreservesOneShotRepairAction() {
        var state = new BandLiveService.NoticeState();
        AtomicInteger channelCreates = new AtomicInteger();
        List<String> posted = new ArrayList<>();

        Runnable createChannel = channelCreates::incrementAndGet;
        // First notice creates the channel once and posts.
        state.update("正在连接手环", createChannel, offered -> posted.add("正在连接手环:" + offered));
        assertEquals(1, channelCreates.get());
        assertEquals(List.of("正在连接手环:false"), posted);

        // Duplicate notice returns early before channel creation or builder work.
        state.update("正在连接手环", createChannel, offered -> posted.add("正在连接手环:" + offered));
        assertEquals(1, channelCreates.get());
        assertEquals(1, posted.size());

        // Title change reuses the existing channel.
        state.update("手环已连接", createChannel, offered -> posted.add("手环已连接:" + offered));
        assertEquals(1, channelCreates.get());
        assertEquals(List.of("正在连接手环:false", "手环已连接:false"), posted);

        // Offering repair action posts with offered=true and consumes the one-shot flag.
        state.setBondRepairOffered(true);
        state.update("需要重新配对", createChannel, offered -> posted.add("需要重新配对:" + offered));
        assertEquals(1, channelCreates.get());
        assertEquals("需要重新配对:true", posted.get(posted.size() - 1));

        // Repeat with bondRepairOffered=true dedupes AND consumes the one-shot flag.
        state.setBondRepairOffered(true);
        state.update("需要重新配对", createChannel, offered -> posted.add("需要重新配对:" + offered));
        assertEquals(3, posted.size());

        // Next update with same title but without offering repair drops the action.
        state.update("需要重新配对", createChannel, offered -> posted.add("需要重新配对:" + offered));
        assertEquals(4, posted.size());
        assertEquals("需要重新配对:false", posted.get(posted.size() - 1));

        // Task removal invalidates title so foreground notice re-posts without recreating channel.
        String kept = state.invalidateTitleForTaskRemoved("正在连接手环");
        assertEquals("需要重新配对", kept);
        state.update(kept, createChannel, offered -> posted.add(kept + ":" + offered));
        assertEquals(1, channelCreates.get());
        assertEquals(5, posted.size());
    }

    @Test public void noticeStateTaskRemovedUsesFallbackWhenTitleBlank() {
        var state = new BandLiveService.NoticeState();
        assertEquals("正在连接手环", state.invalidateTitleForTaskRemoved("正在连接手环"));
    }

    /**
     * The battery line changes while the title stays the same. Deduping on the title alone would
     * freeze the notice at the level seen on connect, which is the bug this covers.
     */
    @Test public void noticeStateRepostsWhenOnlyTheBatteryLineChanges() {
        var state = new BandLiveService.NoticeState();
        List<String> posted = new ArrayList<>();
        String title = state.connectedTitle("小米手环9 NFC");
        assertEquals("小米手环9 NFC", title);

        java.util.function.BiConsumer<Boolean, String> record =
                (offered, line) -> posted.add(title + "|" + line);
        state.update(title, "电量 80%", () -> { }, record);
        state.update(title, "电量 80%", () -> { }, record);
        assertEquals("An unchanged line must not re-post", 1, posted.size());

        state.update(title, "电量 79%", () -> { }, record);
        assertEquals(List.of("小米手环9 NFC|电量 80%", "小米手环9 NFC|电量 79%"), posted);
    }

    @Test public void connectedTitleFallsBackWhileTheNameIsNotStored() {
        var state = new BandLiveService.NoticeState();
        assertEquals("手环已连接", state.connectedTitle(""));
        assertEquals("手环已连接", state.connectedTitle(null));
        assertEquals("小米手环9", state.connectedTitle("  小米手环9  "));
    }

    @Test public void noticeStateRepostsWhenTheCustomLayoutFlagChanges() {
        var state = new BandLiveService.NoticeState();
        List<String> posted = new ArrayList<>();
        java.util.function.BiConsumer<Boolean, String> record =
                (offered, line) -> posted.add(line);
        state.update("小米手环9 NFC", "", "12:05", false, () -> { }, record);
        state.update("小米手环9 NFC", "", "12:05", true, () -> { }, record);
        assertEquals(List.of("", ""), posted);
        assertEquals("The custom flag re-posts even with identical text", 2, posted.size());
    }

    @Test public void noticeStateRebasesWhenOnlyTheTimelineChanges() {
        var state = new BandLiveService.NoticeState();
        List<String> posted = new ArrayList<>();
        java.util.function.BiConsumer<Boolean, String> record =
                (offered, line) -> posted.add(line);
        state.update("小米手环9 NFC", "已连接", "1", true, 100L, () -> { }, record);
        state.update("小米手环9 NFC", "已连接", "1", true, 100L, () -> { }, record);
        assertEquals(1, posted.size());
        state.update("小米手环9 NFC", "已连接", "1", true, 200L, () -> { }, record);
        assertEquals(2, posted.size());
    }

    /** Steps lead, the level follows, and both share one line. */
    @Test public void statusLinePutsStepsBeforeTheLevel() {
        assertEquals("步数 12345 · 电量 80%", BandLiveService.statusLine(12345L, 80));
        assertEquals("Steps come first when the level matches", "步数 0 · 电量 100%",
                BandLiveService.statusLine(0L, 100));
    }

    @Test public void statusLineDropsTheHalfThatHasNoSample() {
        assertEquals("电量 80%", BandLiveService.statusLine(-1L, 80));
        assertEquals("步数 12345", BandLiveService.statusLine(12345L, -1));
        assertEquals("", BandLiveService.statusLine(-1L, -1));
        // 101 is the band's "unknown" level and must not be printed.
        assertEquals("步数 12345", BandLiveService.statusLine(12345L, 101));
    }

    /** A total left over from yesterday must not be labelled as today's step count. */
    @Test public void todayStepsIgnoresASampleFromAnotherDay() {
        ZoneId zone = ZoneId.systemDefault();
        long now = java.time.LocalDateTime.of(2026, 10, 1, 12, 0).atZone(zone).toInstant().toEpochMilli();
        long earlierToday = java.time.LocalDateTime.of(2026, 10, 1, 4, 30).atZone(zone).toInstant().toEpochMilli();
        long yesterday = java.time.LocalDateTime.of(2026, 9, 30, 20, 0).atZone(zone).toInstant().toEpochMilli();

        assertEquals(4321L, BandLiveService.todaySteps(4321L, earlierToday, now));
        assertEquals(-1L, BandLiveService.todaySteps(4321L, yesterday, now));
        assertEquals(-1L, BandLiveService.todaySteps(-1L, earlierToday, now));
        assertEquals(-1L, BandLiveService.todaySteps(4321L, 0L, now));
    }

    @Test public void todayHeartRateIgnoresAStaleOrInvalidSample() {
        ZoneId zone = ZoneId.systemDefault();
        long now = java.time.LocalDateTime.of(2026, 12, 9, 12, 0).atZone(zone)
                .toInstant().toEpochMilli();
        long earlierToday = java.time.LocalDateTime.of(2026, 12, 9, 8, 30).atZone(zone)
                .toInstant().toEpochMilli();
        long yesterday = java.time.LocalDateTime.of(2026, 12, 8, 22, 0).atZone(zone)
                .toInstant().toEpochMilli();

        assertEquals(72, BandLiveService.todayHeartRate(72, earlierToday, now));
        assertEquals(-1, BandLiveService.todayHeartRate(72, yesterday, now));
        assertEquals(-1, BandLiveService.todayHeartRate(0, earlierToday, now));
        assertEquals(-1, BandLiveService.todayHeartRate(251, earlierToday, now));
        assertEquals(-1, BandLiveService.todayHeartRate(72, 0L, now));
    }

    private static final class FakeScheduler extends AbstractExecutorService implements ScheduledExecutorService {
        final List<FakeScheduledFuture> tasks = new ArrayList<>();
        int scheduledCount;
        long lastDelayMs;

        void runNext() {
            for (FakeScheduledFuture task : tasks) {
                if (!task.done) {
                    task.run();
                    return;
                }
            }
            throw new AssertionError("No pending scheduled task");
        }

        @Override public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
            scheduledCount++;
            lastDelayMs = unit.toMillis(delay);
            FakeScheduledFuture future = new FakeScheduledFuture(command);
            tasks.add(future);
            return future;
        }

        @Override public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override public ScheduledFuture<?> scheduleAtFixedRate(
                Runnable command, long initialDelay, long period, TimeUnit unit) {
            throw new UnsupportedOperationException("Periodic scheduling is forbidden");
        }

        @Override public ScheduledFuture<?> scheduleWithFixedDelay(
                Runnable command, long initialDelay, long delay, TimeUnit unit) {
            throw new UnsupportedOperationException("Periodic scheduling is forbidden");
        }

        @Override public void shutdown() {}
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
        @Override public void execute(Runnable command) { command.run(); }
    }

    /**
     * The home sync used to finish on the history files alone, so the total stayed at the sample
     * the band sent when the session opened. A sync now also asks for one fresh real-time sample,
     * and that request is only safe while the session queue is open.
     */
    @Test public void aFreshStepSampleIsAskedForOnlyOnAnOpenSession() {
        assertTrue(BandLiveService.mayRefreshSteps(true, false));
        assertFalse(BandLiveService.mayRefreshSteps(true, true));
        assertFalse("the first connect asks for the stream itself", BandLiveService.mayRefreshSteps(false, false));
        assertFalse(BandLiveService.mayRefreshSteps(false, true));
    }

    @Test public void keepAliveNeedsRegistrationOwnershipAndAnUnlockedUser() {
        assertTrue(BandLiveService.mayWake(true, true, true, false, false));
        assertFalse("unregistered must never wake", BandLiveService.mayWake(false, true, true, false, false));
        assertFalse("official ownership must not wake", BandLiveService.mayWake(true, false, true, false, false));
        assertFalse("a locked user must not wake", BandLiveService.mayWake(true, true, false, false, false));
        assertFalse("diagnostics own the transport", BandLiveService.mayWake(true, true, true, true, false));
        assertFalse("an expired build must not wake", BandLiveService.mayWake(true, true, true, false, true));
    }

    @Test public void foregroundStartIsBlockedWithoutARegisteredSession() {
        assertTrue(BandLiveService.startBlocked(false, false, true, false));
        assertTrue(BandLiveService.startBlocked(false, true, true, true));
        assertTrue(BandLiveService.startBlocked(false, false, false, true));
        assertTrue(BandLiveService.startBlocked(true, false, true, true));
        assertFalse(BandLiveService.startBlocked(false, false, true, true));
    }

    /** 15 minutes daytime, 60 minutes at night, decided by the clock inside the saved window. */
    @Test public void theRefreshCadenceIsFifteenMinutesByDayAndOneHourAtNight() {
        var preset = new io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule
                .Window(22 * 60, 8 * 60);
        assertEquals(15, BandLiveService.refreshPeriodMinutes(preset, 9 * 60));
        assertEquals(15, BandLiveService.refreshPeriodMinutes(preset, 18 * 60));
        assertEquals(60, BandLiveService.refreshPeriodMinutes(preset, 23 * 60));
        assertEquals(60, BandLiveService.refreshPeriodMinutes(preset, 3 * 60));
    }

    /** The capsule counts seconds, so a partial second rounds up and a due round reads as zero. */
    @Test public void theCountdownRoundsUpAndReportsNothingWhenUnset() {
        long minute = TimeUnit.MINUTES.toNanos(1);
        long second = TimeUnit.SECONDS.toNanos(1);
        assertEquals(-1, BandLiveService.refreshCountdownSeconds(0, 0));
        assertEquals(900, BandLiveService.refreshCountdownSeconds(15 * minute, 0));
        assertEquals("a partial second still reads as one", 1,
                BandLiveService.refreshCountdownSeconds(second, second - 1));
        assertEquals("a due round reads as zero rather than blank", 0,
                BandLiveService.refreshCountdownSeconds(minute, minute + 1));
    }

    /** 「12:05」 is total minutes and seconds; a round never needs an hours field. */
    @Test public void theCountdownLabelIsMinutesAndSeconds() {
        assertEquals("12:05", BandLiveService.formatCountdown(725));
        assertEquals("0:00", BandLiveService.formatCountdown(0));
        assertEquals("0:09", BandLiveService.formatCountdown(9));
        assertEquals("15:00", BandLiveService.formatCountdown(900));
        assertEquals("59:59", BandLiveService.formatCountdown(3599));
        assertEquals("60:00", BandLiveService.formatCountdown(3600));
        assertEquals("62:05", BandLiveService.formatCountdown(3725));
        assertEquals("nothing scheduled, nothing to draw", "", BandLiveService.formatCountdown(-1));
    }

    @Test public void inlineRefreshWakesOnTheNextMinuteBoundary() {
        long second = TimeUnit.SECONDS.toNanos(1);
        long now = 10 * second;
        long minute = TimeUnit.MINUTES.toNanos(1);
        assertEquals("five seconds until the label changes", 5_050L,
                BandLiveService.nextInlineRefreshDelayMs(now + 12 * minute + 5 * second, now));
        assertEquals("a whole-minute remainder waits one full minute", 60_050L,
                BandLiveService.nextInlineRefreshDelayMs(now + 12 * minute, now));
        assertEquals("a due round needs no timer", -1L,
                BandLiveService.nextInlineRefreshDelayMs(now, now));
        assertEquals("no scheduled round needs no timer", -1L,
                BandLiveService.nextInlineRefreshDelayMs(0L, now));
    }

    /**
     * The cadence comes from the clock inside the saved sleep window only. 09:00 and 13:00 are
     * daytime even though the morning safety tail still holds history, and 23:00 is night even
     * when the band reports itself awake.
     */
    @Test public void theCadenceFollowsTheClockInsideTheSleepWindow() {
        var preset = new io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule
                .Window(22 * 60, 8 * 60);
        assertEquals(60, BandLiveService.refreshPeriodMinutes(preset, 23 * 60));
        assertEquals(60, BandLiveService.refreshPeriodMinutes(preset, 3 * 60));
        assertEquals(15, BandLiveService.refreshPeriodMinutes(preset, 8 * 60));
        assertEquals("the 08:00-14:00 safety tail is daytime", 15,
                BandLiveService.refreshPeriodMinutes(preset, 9 * 60));
        assertEquals(15, BandLiveService.refreshPeriodMinutes(preset, 13 * 60));
        assertEquals(15, BandLiveService.refreshPeriodMinutes(preset, 21 * 60 + 59));

        var late = new io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule
                .Window(1 * 60, 9 * 60);
        assertEquals(15, BandLiveService.refreshPeriodMinutes(late, 0));
        assertEquals(60, BandLiveService.refreshPeriodMinutes(late, 2 * 60));
    }

    /**
     * A round is one whole period from the moment it is scheduled, so the chip always starts at
     * 15:00 or 60:00 and counts down. Nothing shortens it into a ragged number.
     */
    @Test public void aRoundIsAlwaysOneWholePeriod() {
        var preset = new io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule
                .Window(22 * 60, 8 * 60);
        long at0750 = localMillis(2026, 11, 15, 7, 50, 0);
        assertEquals("still night at 07:50, so a full hour", 60 * 60_000L,
                BandLiveService.nextRefreshDueMs(at0750, preset) - at0750);

        long atMidday = localMillis(2026, 11, 15, 12, 0, 0);
        assertEquals("a daytime round is a full fifteen minutes", 15 * 60_000L,
                BandLiveService.nextRefreshDueMs(atMidday, preset) - atMidday);

        long at2350 = localMillis(2026, 11, 15, 23, 50, 0);
        assertEquals("a night round stays a full hour", 60 * 60_000L,
                BandLiveService.nextRefreshDueMs(at2350, preset) - at2350);

        long at2150 = localMillis(2026, 11, 15, 21, 50, 0);
        assertEquals("still daytime at 21:50, so a full fifteen", 15 * 60_000L,
                BandLiveService.nextRefreshDueMs(at2150, preset) - at2150);
    }

    /** A restart continues the wait the notice was counting instead of starting it over. */
    @Test public void aRestartKeepsTheCountdownItHad() {
        long now = 1_000_000L;
        long period = TimeUnit.MINUTES.toMillis(15);
        assertEquals("still ahead and inside one period, so it is kept", now + 7 * 60_000L,
                BandLiveService.resumedDueMs(now + 7 * 60_000L, now, now + period, period));
        assertEquals("already due, so a fresh one is taken", now + period,
                BandLiveService.resumedDueMs(now - 1L, now, now + period, period));
        assertEquals("further away than a period is stale", now + period,
                BandLiveService.resumedDueMs(now + period + 1L, now, now + period, period));
        assertEquals("nothing saved means a fresh round", now + period,
                BandLiveService.resumedDueMs(0L, now, now + period, period));
    }

    private static long localMillis(int year, int month, int day, int hour, int minute, int second) {
        return java.time.LocalDateTime.of(year, month, day, hour, minute, second)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static final class FakeScheduledFuture implements ScheduledFuture<Object> {
        final Runnable action;
        boolean cancelled;
        boolean done;

        FakeScheduledFuture(Runnable action) {
            this.action = action;
        }

        void run() {
            if (done) return;
            done = true;
            action.run();
        }

        @Override public long getDelay(TimeUnit unit) { return 0; }
        @Override public int compareTo(Delayed other) { return 0; }
        @Override public boolean cancel(boolean mayInterruptIfRunning) {
            if (done) return false;
            cancelled = true;
            done = true;
            return true;
        }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public boolean isDone() { return done; }
        @Override public Object get() { return null; }
        @Override public Object get(long timeout, TimeUnit unit) { return null; }
    }
}

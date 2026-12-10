// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class LiveNoticeTemplateTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long NOW = LocalDateTime.of(2026, 12, 9, 12, 0)
            .atZone(ZONE).toInstant().toEpochMilli();
    private static final long MORNING = LocalDateTime.of(2026, 12, 9, 8, 30)
            .atZone(ZONE).toInstant().toEpochMilli();
    private static final long YESTERDAY = LocalDateTime.of(2026, 12, 8, 22, 10)
            .atZone(ZONE).toInstant().toEpochMilli();

    @Test public void rendersAllNineVariables() {
        var snapshot = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 72, MORNING, "12:05", 7 * 60 + 26, 36);
        var rendered = LiveNoticeTemplate.render(
                "{设备名}",
                "{状态} · 步数 {步数} · 心率 {心率} · 睡眠 {睡眠时间} · 压力 {压力}"
                        + " · 电量 {电量} · 上次同步 {上次同步} · {倒计时}",
                LiveNoticeTemplate.CountdownMode.INLINE, snapshot, ZONE, NOW);
        assertEquals("小米手环9 NFC", rendered.title());
        assertEquals("已连接 · 步数 12345 · 心率 72 次/分 · 睡眠 7小时26分 · 压力 36"
                        + " · 电量 82% · 上次同步 今天 08:30 · 13分",
                rendered.body());
        assertEquals("", rendered.chip());
    }

    @Test public void countdownModesChooseExactlyOneSurface() {
        var snapshot = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 72, MORNING, "12:05");
        var chip = LiveNoticeTemplate.render("{设备名}", "{倒计时}",
                LiveNoticeTemplate.CountdownMode.CHIP, snapshot, ZONE, NOW);
        assertEquals("12:05", chip.chip());
        assertEquals("", chip.body());

        var inline = LiveNoticeTemplate.render("{设备名}", "{倒计时}",
                LiveNoticeTemplate.CountdownMode.INLINE, snapshot, ZONE, NOW);
        assertEquals("", inline.chip());
        assertEquals("13分", inline.body());

        var hidden = LiveNoticeTemplate.render("{设备名}", "{倒计时}",
                LiveNoticeTemplate.CountdownMode.HIDDEN, snapshot, ZONE, NOW);
        assertEquals("", hidden.chip());
        assertEquals("", hidden.body());
    }

    @Test public void inlineCountdownRoundsUpToWholeMinutes() {
        assertEquals("13分", LiveNoticeTemplate.inlineCountdown("12:05"));
        assertEquals("12分", LiveNoticeTemplate.inlineCountdown("12:00"));
        assertEquals("1分", LiveNoticeTemplate.inlineCountdown("0:09"));
        assertEquals("0分", LiveNoticeTemplate.inlineCountdown("0:00"));
        assertEquals("", LiveNoticeTemplate.inlineCountdown(""));
        assertEquals("", LiveNoticeTemplate.inlineCountdown("not-a-time"));
    }

    @Test public void emptyVariablesDropTheirSeparatorsAndMissingTitleFallsBack() {
        var empty = new LiveNoticeTemplate.Snapshot("已连接", "", -1, -1, -1, 0L, "");
        var body = LiveNoticeTemplate.render("{设备名}",
                "{状态} · 步数 {步数} · 电量 {电量}",
                LiveNoticeTemplate.CountdownMode.CHIP, empty, ZONE, NOW);
        assertEquals("手环连接", body.title());
        assertEquals("已连接", body.body());
        assertEquals("已连接 · 步数 12345",
                LiveNoticeTemplate.compact(" · 已连接 · 步数 12345 · "));
    }

    @Test public void emptyVariableWithoutSeparatorsKeepsSurroundingText() {
        assertEquals("状态：已连接", LiveNoticeTemplate.compact("状态：已连接"));
        assertEquals("设备 已连接", LiveNoticeTemplate.compact("设备 \u0000 已连接"));
        assertEquals("电量 82%", LiveNoticeTemplate.compact("电量 82%"));
    }

    @Test public void validationRejectsUnknownTokensAndTemplateOverflow() {
        assertEquals(LiveNoticeTemplate.Problem.UNKNOWN_TOKEN,
                LiveNoticeTemplate.validate("{设备名}", "{天气}").problem());
        assertEquals(LiveNoticeTemplate.Problem.TITLE_TOO_LONG,
                LiveNoticeTemplate.validate("字".repeat(LiveNoticeTemplate.TITLE_LIMIT + 1), "").problem());
        assertEquals(LiveNoticeTemplate.Problem.BODY_TOO_LONG,
                LiveNoticeTemplate.validate("", "字".repeat(LiveNoticeTemplate.BODY_LIMIT + 1)).problem());
        assertTrue(LiveNoticeTemplate.validate(
                "字".repeat(LiveNoticeTemplate.TITLE_LIMIT),
                "字".repeat(LiveNoticeTemplate.BODY_LIMIT)).ok());
        assertFalse(LiveNoticeTemplate.validate("{设备名}", "{天气}").ok());
    }

    @Test public void lastSyncUsesTodayAndDateOnlyWhenNeeded() {
        assertEquals("今天 08:30", LiveNoticeTemplate.formatLastSync(MORNING, ZONE, NOW));
        assertEquals("12月8日 22:10", LiveNoticeTemplate.formatLastSync(YESTERDAY, ZONE, NOW));
        assertEquals("", LiveNoticeTemplate.formatLastSync(0L, ZONE, NOW));
    }

    @Test public void missingTemplateKeepsOnlyTheFallbackTitle() {
        var rendered = LiveNoticeTemplate.render("", "", LiveNoticeTemplate.CountdownMode.HIDDEN,
                new LiveNoticeTemplate.Snapshot("正在连接手环", "", -1, -1, -1, 0L, ""), ZONE, NOW);
        assertEquals("手环连接", rendered.title());
        assertEquals("", rendered.body());
        assertEquals("", rendered.chip());
    }

    @Test public void missingOrInvalidHeartRateHidesItsOwnSegment() {
        var snapshot = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, -1, MORNING, "12:05");
        var rendered = LiveNoticeTemplate.render("{设备名}", LiveNoticeTemplate.DEFAULT_BODY,
                LiveNoticeTemplate.CountdownMode.CHIP, snapshot, ZONE, NOW);
        assertEquals("已连接 · 步数 12345 · 电量 82%", rendered.body());

        var outOfRange = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 251, MORNING, "12:05");
        assertEquals("已连接 · 步数 12345 · 电量 82%",
                LiveNoticeTemplate.render("{设备名}", LiveNoticeTemplate.DEFAULT_BODY,
                        LiveNoticeTemplate.CountdownMode.CHIP, outOfRange, ZONE, NOW).body());
    }

    @Test public void missingOrInvalidSleepAndStressHideTheirOwnSegments() {
        var empty = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 72, MORNING, "12:05", -1, -1);
        var rendered = LiveNoticeTemplate.render("{设备名}",
                "{状态} · 睡眠 {睡眠时间} · 压力 {压力} · 电量 {电量}",
                LiveNoticeTemplate.CountdownMode.CHIP, empty, ZONE, NOW);
        assertEquals("已连接 · 电量 82%", rendered.body());

        var zero = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 72, MORNING, "12:05", 0, 0);
        assertEquals("已连接 · 电量 82%",
                LiveNoticeTemplate.render("{设备名}",
                        "{状态} · 睡眠 {睡眠时间} · 压力 {压力} · 电量 {电量}",
                        LiveNoticeTemplate.CountdownMode.CHIP, zero, ZONE, NOW).body());
    }

    @Test public void sleepUsesShortHoursAndMinutes() {
        var shortSleep = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", -1, -1, -1, 0L, "", 46, 58);
        var rendered = LiveNoticeTemplate.render("", "{睡眠时间} · {压力}",
                LiveNoticeTemplate.CountdownMode.HIDDEN, shortSleep, ZONE, NOW);
        assertEquals("46分钟 · 58", rendered.body());

        var wholeHours = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", -1, -1, -1, 0L, "", 8 * 60, 100);
        assertEquals("8小时 · 100",
                LiveNoticeTemplate.render("", "{睡眠时间} · {压力}",
                        LiveNoticeTemplate.CountdownMode.HIDDEN, wholeHours, ZONE, NOW).body());
    }

    @Test public void simpleNoticeCarriesOnlyTheConnectionState() {
        var connected = LiveNoticeTemplate.simple("已连接");
        assertEquals("手环连接", connected.title());
        assertEquals("已连接", connected.body());
        assertEquals("", connected.chip());

        var starting = LiveNoticeTemplate.simple(" ");
        assertEquals("手环连接", starting.title());
        assertEquals("正在连接手环", starting.body());
        assertEquals("", starting.chip());
    }

    @Test public void defaultsEnableAdvancedModeAndIncludeHeartRate() {
        var defaults = LiveNotificationSettings.defaults();
        assertTrue(defaults.enabled());
        assertTrue(defaults.bodyTemplate().contains(LiveNoticeTemplate.HEART_RATE));
        assertTrue(defaults.bodyTemplate().contains(LiveNoticeTemplate.SLEEP));
        assertTrue(defaults.bodyTemplate().contains(LiveNoticeTemplate.STRESS));
        assertEquals(LiveNoticeTemplate.CountdownMode.CHIP, defaults.countdownMode());
    }
}

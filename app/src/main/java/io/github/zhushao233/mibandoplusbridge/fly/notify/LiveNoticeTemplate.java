// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders the bridge's own foreground notice from a small, validated variable template. */
public final class LiveNoticeTemplate {
    public static final int TITLE_LIMIT = 48;
    public static final int BODY_LIMIT = 160;
    public static final String DEVICE = "{设备名}";
    public static final String STATE = "{状态}";
    public static final String STEPS = "{步数}";
    public static final String BATTERY = "{电量}";
    public static final String HEART_RATE = "{心率}";
    public static final String SLEEP = "{睡眠时间}";
    public static final String STRESS = "{压力}";
    public static final String COUNTDOWN = "{倒计时}";
    public static final String LAST_SYNC = "{上次同步}";
    public static final String DEFAULT_TITLE = DEVICE;
    public static final String DEFAULT_BODY =
            STATE + " · 步数 " + STEPS + " · 心率 " + HEART_RATE + " · 睡眠 " + SLEEP
                    + " · 压力 " + STRESS + " · 电量 " + BATTERY;
    public static final String FALLBACK_TITLE = "手环连接";
    public static final String DEFAULT_STATUS = "正在连接手环";
    private static final Set<String> SUPPORTED = Set.of(
            "设备名", "状态", "步数", "电量", "心率", "睡眠时间", "压力", "倒计时", "上次同步");
    private static final Pattern VARIABLE = Pattern.compile("\\{([^{}]*)\\}");
    private static final Pattern SEPARATOR = Pattern.compile("(\\s*[·|｜,，;；、]\\s*)");
    /** Marks a variable with no value for this render; {@link #compact} drops its segment. */
    private static final char EMPTY = '\u0000';
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA);

    private LiveNoticeTemplate() {}

    public enum CountdownMode {
        CHIP("chip"),
        INLINE("inline"),
        HIDDEN("hidden");

        private final String stored;

        CountdownMode(String stored) {
            this.stored = stored;
        }

        public String stored() {
            return stored;
        }

        public static CountdownMode fromStored(String value) {
            for (CountdownMode mode : values()) {
                if (mode.stored.equals(value)) return mode;
            }
            return CHIP;
        }
    }

    public enum Problem {
        NONE,
        TITLE_TOO_LONG,
        BODY_TOO_LONG,
        UNKNOWN_TOKEN
    }

    public record Validation(Problem problem, String token) {
        public boolean ok() {
            return problem == Problem.NONE;
        }
    }

    public record Snapshot(String status, String deviceName, long steps, int battery, int heartRate,
                           long lastSyncAtMs, String countdown, int sleepMinutes, int stress) {
        public Snapshot(String status, String deviceName, long steps, int battery, int heartRate,
                        long lastSyncAtMs, String countdown) {
            this(status, deviceName, steps, battery, heartRate, lastSyncAtMs, countdown, -1, -1);
        }
    }

    public record Rendered(String title, String body, String chip) {}

    public static Validation validate(String titleTemplate, String bodyTemplate) {
        if (codePoints(titleTemplate) > TITLE_LIMIT) return new Validation(Problem.TITLE_TOO_LONG, "");
        if (codePoints(bodyTemplate) > BODY_LIMIT) return new Validation(Problem.BODY_TOO_LONG, "");
        String unknown = firstUnknown(titleTemplate);
        if (unknown == null) unknown = firstUnknown(bodyTemplate);
        return unknown == null
                ? new Validation(Problem.NONE, "")
                : new Validation(Problem.UNKNOWN_TOKEN, unknown);
    }

    public static Rendered render(String titleTemplate, String bodyTemplate, CountdownMode mode,
                                  Snapshot snapshot, ZoneId zone, long nowMs) {
        Snapshot value = snapshot == null
                ? new Snapshot("", "", -1, -1, -1, 0L, "", -1, -1) : snapshot;
        String title = compact(resolve(titleTemplate, mode, value, zone, nowMs));
        String body = compact(resolve(bodyTemplate, mode, value, zone, nowMs));
        String chip = mode == CountdownMode.CHIP ? clean(value.countdown()) : "";
        return new Rendered(title.isEmpty() ? FALLBACK_TITLE : title, body, chip);
    }

    /** The compact notice keeps the title fixed and carries only the current connection state. */
    public static Rendered simple(String status) {
        String value = clean(status);
        return new Rendered(FALLBACK_TITLE, value.isEmpty() ? DEFAULT_STATUS : value, "");
    }

    /**
     * The inline countdown is minute-granular so the notice only needs a repaint when the label
     * changes. A partial minute rounds up; a due round reads as {@code 0分}.
     */
    public static String inlineCountdown(String countdown) {
        long seconds = countdownSeconds(countdown);
        if (seconds < 0) return "";
        if (seconds == 0) return "0分";
        return ((seconds + 59) / 60) + "分";
    }

    public static String formatLastSync(long atMs, ZoneId zone, long nowMs) {
        if (atMs <= 0) return "";
        ZoneId actualZone = zone == null ? ZoneId.systemDefault() : zone;
        Instant instant = Instant.ofEpochMilli(atMs);
        LocalDate date = instant.atZone(actualZone).toLocalDate();
        LocalDate today = Instant.ofEpochMilli(nowMs).atZone(actualZone).toLocalDate();
        String time = TIME.format(instant.atZone(actualZone));
        return date.equals(today) ? "今天 " + time : DATE_TIME.format(instant.atZone(actualZone));
    }

    private static String resolve(String template, CountdownMode mode, Snapshot snapshot,
                                  ZoneId zone, long nowMs) {
        if (template == null || template.isEmpty()) return "";
        Matcher matcher = VARIABLE.matcher(template);
        StringBuffer output = new StringBuffer(template.length());
        while (matcher.find()) {
            String value = value(matcher.group(1), mode, snapshot, zone, nowMs);
            matcher.appendReplacement(output,
                    Matcher.quoteReplacement(value == null ? String.valueOf(EMPTY) : value));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private static String value(String name, CountdownMode mode, Snapshot snapshot,
                                ZoneId zone, long nowMs) {
        return switch (name) {
            case "设备名" -> emptyToNull(clean(snapshot.deviceName()));
            case "状态" -> emptyToNull(clean(snapshot.status()));
            case "步数" -> snapshot.steps() >= 0 ? String.valueOf(snapshot.steps()) : null;
            case "电量" -> snapshot.battery() >= 0 && snapshot.battery() <= 100
                    ? snapshot.battery() + "%" : null;
            case "心率" -> snapshot.heartRate() > 0 && snapshot.heartRate() <= 250
                    ? snapshot.heartRate() + " 次/分" : null;
            case "睡眠时间" -> snapshot.sleepMinutes() > 0 && snapshot.sleepMinutes() <= 24 * 60
                    ? formatSleep(snapshot.sleepMinutes()) : null;
            case "压力" -> snapshot.stress() > 0 && snapshot.stress() <= 100
                    ? String.valueOf(snapshot.stress()) : null;
            case "倒计时" -> mode == CountdownMode.INLINE
                    ? emptyToNull(inlineCountdown(snapshot.countdown())) : null;
            case "上次同步" -> emptyToNull(formatLastSync(snapshot.lastSyncAtMs(), zone, nowMs));
            default -> "";
        };
    }

    private static long countdownSeconds(String countdown) {
        String label = clean(countdown);
        int colon = label.indexOf(':');
        if (colon <= 0 || colon != label.lastIndexOf(':')) return -1;
        try {
            long minutes = Long.parseLong(label.substring(0, colon));
            long seconds = Long.parseLong(label.substring(colon + 1));
            if (minutes < 0 || seconds < 0 || seconds >= 60) return -1;
            return minutes * 60 + seconds;
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private static String firstUnknown(String template) {
        if (template == null) return null;
        Matcher matcher = VARIABLE.matcher(template);
        while (matcher.find()) {
            if (!SUPPORTED.contains(matcher.group(1))) return matcher.group();
        }
        return null;
    }

    private static int codePoints(String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }

    /** Removes formatting left behind by an empty variable and keeps ordinary text intact. */
    static String compact(String value) {
        String result = clean(value);
        if (result.indexOf(EMPTY) >= 0) {
            if (!SEPARATOR.matcher(result).find()) {
                return completeCompact(result.replace(EMPTY, ' '));
            }
            StringBuilder kept = new StringBuilder(result.length());
            Matcher separator = SEPARATOR.matcher(result);
            int start = 0;
            while (separator.find()) {
                appendUnempty(kept, result.substring(start, separator.start()));
                kept.append(separator.group(1));
                start = separator.end();
            }
            appendUnempty(kept, result.substring(start));
            result = kept.toString();
        }
        return completeCompact(result);
    }

    private static String completeCompact(String value) {
        String result = clean(value);
        result = result.replaceAll("(?:\\s*[·|｜]\\s*){2,}", " · ");
        result = result.replaceAll("(?:\\s*[·|｜,，;；、]\\s*){2,}", " · ");
        result = result.replaceAll("\\s*([,，;；:：])\\s*[,，;；:：]+\\s*", "$1 ");
        result = result.replaceAll("\\s+([,，;；:：])", "$1");
        result = result.replaceAll("([,，;；:：])\\s+", "$1 ");
        result = result.replaceAll("^[\\s·|｜,，;；、:：\\-–—]+", "");
        result = result.replaceAll("[\\s·|｜,，;；、:：\\-–—]+$", "");
        return result.trim();
    }

    private static void appendUnempty(StringBuilder output, String segment) {
        if (segment.indexOf(EMPTY) < 0) output.append(segment);
    }

    private static String emptyToNull(String value) {
        return value.isEmpty() ? null : value;
    }

    private static String formatSleep(int minutes) {
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) return rest + "分钟";
        return rest == 0 ? hours + "小时" : hours + "小时" + rest + "分";
    }

    private static String clean(String value) {
        if (value == null) return "";
        return value.replace('\u00a0', ' ').replaceAll("\\s+", " ").strip();
    }
}

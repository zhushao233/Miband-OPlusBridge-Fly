// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;

/** Persisted customization for the bridge's own foreground notice. */
public final class LiveNotificationSettings {
    private static final String PREFS = "live-notification";
    private static final String ENABLED = "enabled";
    private static final String TITLE = "titleTemplate";
    private static final String BODY = "bodyTemplate";
    private static final String COUNTDOWN = "countdownMode";

    private LiveNotificationSettings() {}

    public record Snapshot(boolean enabled, String titleTemplate, String bodyTemplate,
                           LiveNoticeTemplate.CountdownMode countdownMode) {}

    public static Snapshot defaults() {
        return new Snapshot(true, LiveNoticeTemplate.DEFAULT_TITLE,
                LiveNoticeTemplate.DEFAULT_BODY, LiveNoticeTemplate.CountdownMode.CHIP);
    }

    public static Snapshot load(Context context) {
        Snapshot defaults = defaults();
        LocalPrefs prefs = LocalPrefs.open(context, PREFS);
        String title = prefs.getString(TITLE, defaults.titleTemplate());
        String body = prefs.getString(BODY, defaults.bodyTemplate());
        return new Snapshot(
                prefs.getBoolean(ENABLED, defaults.enabled()),
                title == null ? defaults.titleTemplate() : title,
                body == null ? defaults.bodyTemplate() : body,
                LiveNoticeTemplate.CountdownMode.fromStored(
                        prefs.getString(COUNTDOWN, defaults.countdownMode().stored())));
    }

    public static boolean save(Context context, Snapshot snapshot) {
        if (snapshot == null) return false;
        return LocalPrefs.open(context, PREFS).edit()
                .putBoolean(ENABLED, snapshot.enabled())
                .putString(TITLE, snapshot.titleTemplate())
                .putString(BODY, snapshot.bodyTemplate())
                .putString(COUNTDOWN, snapshot.countdownMode().stored())
                .commit();
    }

    /** Switches mode without writing the templates that are still being edited. */
    public static boolean setEnabled(Context context, boolean enabled) {
        return LocalPrefs.open(context, PREFS).edit()
                .putBoolean(ENABLED, enabled)
                .commit();
    }
}

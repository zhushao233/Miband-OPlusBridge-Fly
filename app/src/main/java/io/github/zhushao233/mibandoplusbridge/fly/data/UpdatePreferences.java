// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import android.content.Context;

/** Preferences controlling release update checks. */
public final class UpdatePreferences {
    private static final String PREFS = "update-settings";
    private static final String AUTO_CHECK = "autoCheck";

    private UpdatePreferences() {}

    public static boolean autoCheckEnabled(Context context) {
        return LocalPrefs.open(context, PREFS).getBoolean(AUTO_CHECK, true);
    }

    public static boolean setAutoCheckEnabled(Context context, boolean enabled) {
        return LocalPrefs.open(context, PREFS).edit().putBoolean(AUTO_CHECK, enabled).commit();
    }
}

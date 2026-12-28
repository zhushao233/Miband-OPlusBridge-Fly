// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import android.content.Context;

/** Preferences controlling release update checks. */
public final class UpdatePreferences {
    private static final String PREFS = "update-settings";
    private static final String AUTO_CHECK = "autoCheck";
    private static final String GITHUB_TOKEN = "githubToken";

    private UpdatePreferences() {}

    public static boolean autoCheckEnabled(Context context) {
        return LocalPrefs.open(context, PREFS).getBoolean(AUTO_CHECK, true);
    }

    public static boolean setAutoCheckEnabled(Context context, boolean enabled) {
        return LocalPrefs.open(context, PREFS).edit().putBoolean(AUTO_CHECK, enabled).commit();
    }

    public static String githubToken(Context context) {
        return LocalPrefs.open(context, PREFS).getString(GITHUB_TOKEN, "").trim();
    }

    public static boolean setGithubToken(Context context, String token) {
        String value = token == null ? "" : token.trim();
        LocalPrefs.Editor editor = LocalPrefs.open(context, PREFS).edit();
        if (value.isEmpty()) return editor.remove(GITHUB_TOKEN).commit();
        return editor.putString(GITHUB_TOKEN, value).commit();
    }
}

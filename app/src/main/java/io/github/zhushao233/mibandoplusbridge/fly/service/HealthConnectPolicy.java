// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import io.github.zhushao233.mibandoplusbridge.fly.HostIdentity;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;

/**
 * OPPO Health 6.11.11 and newer ship their own Health Connect integration. Keep the bridge
 * mirror as a compatibility layer for older hosts, but do not mirror by default once the host
 * owns the same data.
 */
public final class HealthConnectPolicy {
    static final long OFFICIAL_HEALTH_CONNECT_VERSION_CODE = 6_111_100L;
    private static final String PREFS = "health-connect";
    private static final String KEY_ADVANCED = "advancedOptIn";
    private static final String KEY_MIGRATED = "officialTakeoverMigrated";
    private static final String HEALTH_RATIONALE_ACTION =
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE";

    private HealthConnectPolicy() {}

    public static boolean officialHealthConnectAvailable(long hostVersionCode,
            boolean componentPresent) {
        return hostVersionCode >= OFFICIAL_HEALTH_CONNECT_VERSION_CODE || componentPresent;
    }

    /**
     * Old hosts follow the user switch. A host with its own Health Connect integration only
     * mirrors after an explicit advanced opt-in.
     */
    public static boolean shouldMirror(boolean userEnabled, boolean officialAvailable,
            boolean advancedOptIn) {
        return userEnabled && (!officialAvailable || advancedOptIn);
    }

    public static long hostVersionCode(Context context) {
        if (context == null) return 0;
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(HostIdentity.HEALTH_PACKAGE, 0);
            return info.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException | RuntimeException missing) {
            return 0;
        }
    }

    public static boolean officialAvailable(Context context) {
        return officialHealthConnectAvailable(hostVersionCode(context),
                hasOfficialHealthConnectComponent(context));
    }

    public static boolean advancedOptIn(Context context) {
        return context != null
                && LocalPrefs.open(context, PREFS).getBoolean(KEY_ADVANCED, false);
    }

    public static boolean setAdvancedOptIn(Context context, boolean enabled) {
        if (context == null) return false;
        return LocalPrefs.open(context, PREFS).edit().putBoolean(KEY_ADVANCED, enabled).commit();
    }

    public static boolean shouldMirror(Context context, boolean userEnabled) {
        return shouldMirror(userEnabled, officialAvailable(context), advancedOptIn(context));
    }

    /**
     * Stops a previously enabled module mirror once, without deleting Health Connect records,
     * permissions, or the existing health-connect preferences.
     */
    public static boolean migrateIfNeeded(Context context) {
        if (context == null || !officialAvailable(context)) return false;
        LocalPrefs prefs = LocalPrefs.open(context, PREFS);
        boolean alreadyMigrated = prefs.getBoolean(KEY_MIGRATED, false);
        if (!shouldMigrate(true, alreadyMigrated)) return false;
        boolean enabled = HealthConnectSync.enabled(context);
        boolean marked = prefs.edit()
                .putBoolean("enabled", false)
                .putBoolean(KEY_MIGRATED, true)
                .putLong("officialTakeoverMigratedAtMs", System.currentTimeMillis())
                .commit();
        return enabled && marked;
    }

    static boolean shouldMigrate(boolean officialAvailable, boolean alreadyMigrated) {
        return officialAvailable && !alreadyMigrated;
    }

    /**
     * Detects the host's own Health Connect entry point. The system Health Connect service exists
     * on Android 16 regardless of the OPPO Health version, so the host package's rationale activity
     * is the distinguishing signal.
     */
    static boolean hasOfficialHealthConnectComponent(Context context) {
        if (context == null) return false;
        try {
            Intent rationale = new Intent(HEALTH_RATIONALE_ACTION)
                    .setPackage(HostIdentity.HEALTH_PACKAGE);
            return !context.getPackageManager()
                    .queryIntentActivities(rationale, PackageManager.MATCH_DEFAULT_ONLY)
                    .isEmpty();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}

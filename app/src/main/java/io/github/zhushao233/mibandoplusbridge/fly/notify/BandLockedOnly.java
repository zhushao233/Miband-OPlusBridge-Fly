// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import android.os.PowerManager;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;

/**
 * The band's own switch that keeps notifications on the phone while the phone is in use.
 *
 * <p>The band only stores it. It cannot see whether the phone is locked, so it shows every post
 * it receives and leaves the filtering to the phone. The value comes with the subtype 14 answer
 * at the start of a link, and in subtype 42 after the user moves the switch on the band. The
 * stored value belongs to one band: switching bands must not carry the old band's rule over.</p>
 */
public final class BandLockedOnly {
    private static final String PREFS = "features";
    private static final String KEY_PREFIX = "bandLockedOnly.";
    private static final int SETTINGS_ANSWER = 14;
    private static final int ON = 1;
    private static final int OFF = 2;

    private BandLockedOnly() {}

    /**
     * Null when this packet says nothing about the switch. An answer that carries the notification
     * settings but not this field means the band has no such switch, which reads as off. An answer
     * that only carries another setting (for example DndSync) is not a statement about the switch.
     */
    public static Boolean reported(XiaomiProto.Command command) {
        if (command == null || command.getType() != 2 || !command.hasSystem()) return null;
        var system = command.getSystem();
        if (!system.hasMiscSettingSet()) return null;
        var settings = system.getMiscSettingSet();
        if (!settings.hasMiscNotificationSettings()) return null;
        int value = settings.getMiscNotificationSettings().getOnlyWhenPhoneLocked();
        if (value == ON) return true;
        if (value == OFF || command.getSubtype() == SETTINGS_ANSWER) return false;
        return null;
    }

    public static boolean enabled(Context context) {
        return LocalPrefs.open(context, PREFS).getBoolean(key(context), false);
    }

    public static void store(Context context, boolean enabled) {
        LocalPrefs.open(context, PREFS).edit().putBoolean(key(context), enabled).commit();
    }

    private static String key(Context context) {
        var state = LocalPrefs.open(context, "band-state");
        return keyFor(state.getString("deviceId", ""), state.getString("mac", ""));
    }

    static String keyFor(String deviceId, String mac) {
        String identity = deviceId == null ? "" : deviceId.trim();
        if (identity.isBlank()) identity = mac == null ? "" : mac.trim();
        return KEY_PREFIX + (identity.isBlank() ? "none" : identity);
    }

    /** True when a post sent now has to stay on the phone. */
    public static boolean blocks(Context context) {
        PowerManager power = context.getSystemService(PowerManager.class);
        return shouldBlock(enabled(context), power != null && power.isInteractive(),
                BandNotificationListener.locked(context));
    }

    /** The shared admission rule; pure so the screen/lock combinations are unit-testable. */
    static boolean shouldBlock(boolean enabled, boolean interactive, boolean locked) {
        return enabled && NotifyAdmission.screenBlocks(false, interactive, locked);
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import java.util.List;
import io.github.zhushao233.mibandoplusbridge.fly.HostIdentity;

/** Single source of truth for every package the module can hook. */
public final class EnvironmentTargets {
    public record Target(String packageName, String label, boolean required) {}

    public static final Target MI = new Target(HostIdentity.MI_PACKAGE, "小米运动健康", true);
    public static final Target HEALTH = new Target(HostIdentity.HEALTH_PACKAGE, "OPPO 健康", true);
    public static final Target DEVICES = new Target(HostIdentity.DEVICES_PACKAGE, "设备空间", true);
    public static final Target CLOCK =
            new Target("com.coloros.alarmclock", "时钟", false);

    /** The onboarding page checks the three hosts required by the bridge; clock stays optional. */
    public static final List<Target> REQUIRED = List.of(MI, HEALTH, DEVICES);
    /** Every declared Xposed scope, including existing optional scopes. */
    public static final List<Target> ALL = List.of(MI, HEALTH, DEVICES, CLOCK);

    private EnvironmentTargets() {}

    public static Target find(String packageName) {
        if (packageName == null) return null;
        for (Target target : ALL) {
            if (target.packageName().equals(packageName)) return target;
        }
        return null;
    }

    public static boolean isKnown(String packageName) {
        return find(packageName) != null;
    }

    public static String label(String packageName) {
        Target target = find(packageName);
        return target == null ? packageName : target.label();
    }
}

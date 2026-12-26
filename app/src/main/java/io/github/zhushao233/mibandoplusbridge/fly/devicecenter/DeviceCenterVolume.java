// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

/** Converts MiLink percentages to Android stream volume indices. */
public final class DeviceCenterVolume {
    private DeviceCenterVolume() {}

    public static int indexForPercent(int percent, int max) {
        if (max <= 0) return 0;
        int clamped = Math.max(0, Math.min(100, percent));
        return Math.round(clamped * max / 100f);
    }
}

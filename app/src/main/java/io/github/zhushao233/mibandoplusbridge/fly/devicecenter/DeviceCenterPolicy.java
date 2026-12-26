// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

/** Debug-only gate for the unverified device-center transport. */
public final class DeviceCenterPolicy {
    private DeviceCenterPolicy() {}

    public static boolean canSend(boolean debugBuild, boolean switchEnabled,
                                  boolean sessionReady, boolean registered) {
        return debugBuild && switchEnabled && sessionReady && registered;
    }
}

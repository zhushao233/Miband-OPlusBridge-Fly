// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.ArrayList;
import java.util.List;

/** Gate and capability boundary for the opt-in MiLink device-center bridge. */
public final class DeviceCenterPolicy {
    private DeviceCenterPolicy() {}

    public static boolean canSend(boolean switchEnabled, boolean sessionReady, boolean registered) {
        return switchEnabled && sessionReady && registered;
    }

    /** Phone media plus headset route targets are the verified stable subset. */
    public static boolean stableKind(DeviceCenterDevice.Kind kind) {
        return kind == DeviceCenterDevice.Kind.PHONE
                || kind == DeviceCenterDevice.Kind.HEADSET;
    }

    public static List<DeviceCenterDevice> stableDevices(List<DeviceCenterDevice> devices) {
        ArrayList<DeviceCenterDevice> stable = new ArrayList<>();
        if (devices == null) return stable;
        for (DeviceCenterDevice device : devices) {
            if (device != null && stableKind(device.kind())) stable.add(device);
        }
        return stable;
    }
}

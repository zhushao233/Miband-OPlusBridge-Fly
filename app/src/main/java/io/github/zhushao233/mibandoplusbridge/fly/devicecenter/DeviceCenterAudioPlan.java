// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.List;

/** Maps a band MiLink audio control packet onto a local action. */
public final class DeviceCenterAudioPlan {
    public enum Action {
        PLAY,
        PAUSE,
        SEEK,
        VOLUME,
        PREVIOUS,
        NEXT,
        ROUTE,
        UNSUPPORTED
    }

    public record Plan(Action action, int value, DeviceCenterDevice target) {
        public static final Plan UNSUPPORTED = new Plan(Action.UNSUPPORTED, 0, null);
    }

    private DeviceCenterAudioPlan() {}

    public static Plan plan(List<DeviceCenterDevice> devices, String deviceId, int command,
                            int intValue, String stringValue) {
        switch (command) {
            case 0:
                return new Plan(Action.PLAY, 0, null);
            case 1:
                return new Plan(Action.PAUSE, 0, null);
            case 2:
                return new Plan(Action.SEEK, intValue, null);
            case 3:
                return new Plan(Action.VOLUME, intValue, null);
            case 4:
                return new Plan(Action.PREVIOUS, 0, null);
            case 5:
                return new Plan(Action.NEXT, 0, null);
            case 6: {
                String targetId = stringValue == null ? "" : stringValue.trim();
                if (targetId.isEmpty()) targetId = deviceId == null ? "" : deviceId.trim();
                DeviceCenterDevice target = find(devices, targetId);
                if (target == null) return Plan.UNSUPPORTED;
                return new Plan(Action.ROUTE, 0, target);
            }
            default:
                return Plan.UNSUPPORTED;
        }
    }

    private static DeviceCenterDevice find(List<DeviceCenterDevice> devices, String id) {
        if (devices == null || id.isEmpty()) return null;
        for (DeviceCenterDevice device : devices) {
            if (device != null && id.equals(device.id())) return device;
        }
        return null;
    }
}

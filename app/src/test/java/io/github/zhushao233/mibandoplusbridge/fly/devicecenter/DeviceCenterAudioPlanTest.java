// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class DeviceCenterAudioPlanTest {
    private static final DeviceCenterDevice PHONE = DeviceCenterDevice.simple(
            "local-phone", "android:phone", "我的手机", DeviceCenterDevice.Kind.PHONE);
    private static final DeviceCenterDevice HEADSET = DeviceCenterDevice.simple(
            "earbuds", "cos:buds", "OPPO Enco Air4i", DeviceCenterDevice.Kind.HEADSET);

    @Test public void switchUsesStringValueAsTargetOutput() {
        var plan = DeviceCenterAudioPlan.plan(List.of(PHONE, HEADSET),
                "android:phone", 6, 0, "cos:buds");
        assertEquals(DeviceCenterAudioPlan.Action.ROUTE, plan.action());
        assertEquals("cos:buds", plan.target().id());
    }

    @Test public void switchToPhoneResolvesLocalPhoneAndBlankFallsBackToDeviceId() {
        var toPhone = DeviceCenterAudioPlan.plan(List.of(PHONE, HEADSET),
                "android:phone", 6, 0, "android:phone");
        assertEquals(DeviceCenterAudioPlan.Action.ROUTE, toPhone.action());
        assertEquals(DeviceCenterDevice.Kind.PHONE, toPhone.target().kind());

        var fallback = DeviceCenterAudioPlan.plan(List.of(PHONE, HEADSET),
                "cos:buds", 6, 0, "");
        assertEquals(DeviceCenterAudioPlan.Action.ROUTE, fallback.action());
        assertEquals("cos:buds", fallback.target().id());

        var unknown = DeviceCenterAudioPlan.plan(List.of(PHONE, HEADSET),
                "android:phone", 6, 0, "cos:missing");
        assertEquals(DeviceCenterAudioPlan.Action.UNSUPPORTED, unknown.action());
    }

    @Test public void mediaCommandsUseOfficialMilinkCodes() {
        assertEquals(DeviceCenterAudioPlan.Action.PLAY,
                DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 0, 0, "").action());
        assertEquals(DeviceCenterAudioPlan.Action.PAUSE,
                DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 1, 0, "").action());
        var seek = DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 2, -5, "");
        assertEquals(DeviceCenterAudioPlan.Action.SEEK, seek.action());
        assertEquals(-5, seek.value());
        var volume = DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 3, 40, "");
        assertEquals(DeviceCenterAudioPlan.Action.VOLUME, volume.action());
        assertEquals(40, volume.value());
        assertEquals(DeviceCenterAudioPlan.Action.PREVIOUS,
                DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 4, 0, "").action());
        assertEquals(DeviceCenterAudioPlan.Action.NEXT,
                DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 5, 0, "").action());
        assertEquals(DeviceCenterAudioPlan.Action.UNSUPPORTED,
                DeviceCenterAudioPlan.plan(List.of(PHONE), "android:phone", 9, 0, "").action());
    }
}

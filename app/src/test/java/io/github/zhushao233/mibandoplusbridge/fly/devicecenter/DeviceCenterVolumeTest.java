// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class DeviceCenterVolumeTest {
    @Test public void mapsPercentToColorOsGranularIndex() {
        assertEquals(0, DeviceCenterVolume.indexForPercent(0, 160));
        assertEquals(61, DeviceCenterVolume.indexForPercent(38, 160));
        assertEquals(77, DeviceCenterVolume.indexForPercent(48, 160));
        assertEquals(96, DeviceCenterVolume.indexForPercent(60, 160));
        assertEquals(160, DeviceCenterVolume.indexForPercent(100, 160));
    }

    @Test public void mapsPercentToLegacyStreamRange() {
        assertEquals(0, DeviceCenterVolume.indexForPercent(-5, 15));
        assertEquals(6, DeviceCenterVolume.indexForPercent(40, 15));
        assertEquals(15, DeviceCenterVolume.indexForPercent(120, 15));
    }

    @Test public void missingStreamRangeStaysAtZero() {
        assertEquals(0, DeviceCenterVolume.indexForPercent(50, 0));
        assertEquals(0, DeviceCenterVolume.indexForPercent(50, -1));
    }
}

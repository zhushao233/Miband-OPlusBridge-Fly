// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class BandDetailsAccessTest {
    private static final String SELF = "io.github.zhushao233.mibandoplusbridge.fly";
    private static final String DEVICE_SPACE = "com.heytap.mydevices";

    @Test public void onlySelfAndDeviceSpaceMayOpenHistory() {
        assertTrue(BandDetailsActivity.callerAllowed(SELF, null, SELF));
        assertTrue(BandDetailsActivity.callerAllowed(null, DEVICE_SPACE, SELF));
        assertFalse(BandDetailsActivity.callerAllowed("com.example.reader", null, SELF));
        assertFalse(BandDetailsActivity.callerAllowed("android", null, SELF));
    }

    @Test public void blankCallerIsRejectedUnlessItIsTheInternalAlias() {
        assertFalse(BandDetailsActivity.launchAllowed(null, null, SELF, false));
        assertFalse(BandDetailsActivity.launchAllowed("", "  ", SELF, false));
        assertTrue(BandDetailsActivity.launchAllowed(null, null, SELF, true));
        assertTrue(BandDetailsActivity.launchAllowed(SELF, null, SELF, false));
        assertTrue(BandDetailsActivity.launchAllowed(null, DEVICE_SPACE, SELF, false));
    }

    @Test public void externalCallerMustNameTheBoundDevice() {
        assertFalse(BandDetailsActivity.deviceIdAllowed(null, "bound", false, false));
        assertFalse(BandDetailsActivity.deviceIdAllowed("", "bound", false, false));
        assertFalse(BandDetailsActivity.deviceIdAllowed("other", "bound", false, false));
        assertTrue(BandDetailsActivity.deviceIdAllowed("bound", "bound", false, false));
        assertTrue(BandDetailsActivity.deviceIdAllowed(null, "bound", true, false));
        assertFalse(BandDetailsActivity.deviceIdAllowed("other", "bound", true, false));
    }

    @Test public void verifiedHostMayOmitTheDeviceId() {
        assertTrue(BandDetailsActivity.deviceIdAllowed(null, "bound", false, true));
        assertTrue(BandDetailsActivity.deviceIdAllowed("", "bound", false, true));
        assertTrue(BandDetailsActivity.deviceIdAllowed("bound", "bound", false, true));
        assertFalse(BandDetailsActivity.deviceIdAllowed("other", "bound", false, true));
        assertFalse(BandDetailsActivity.deviceIdAllowed(null, null, false, true));
        assertFalse(BandDetailsActivity.deviceIdAllowed("", "", false, true));
        assertTrue(BandDetailsActivity.deviceIdAllowed(null, null, true, false));
    }
}

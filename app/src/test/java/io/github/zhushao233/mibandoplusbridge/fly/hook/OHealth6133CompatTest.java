// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Verifies the 6.13.3 sleep navigation mappings without changing older-version paths. */
public final class OHealth6133CompatTest {
    @Test public void sleepNavigationKeeps6132AndAdds6133() {
        assertEquals("z20.c0", OHealthSleepHook.navigationCardClass(2));
        assertEquals("s20.z", OHealthSleepHook.navigationCardClass(3));
        assertEquals("modern", OHealthSleepHook.navigationModeName(2));
        assertEquals("modern-6133", OHealthSleepHook.navigationModeName(3));
        assertEquals("j60.a0", OHealthSleepHook.navigationCardClass(1));
    }

    @Test public void musicManagerCandidatesKeep6117ThenAdd6133() {
        assertArrayEquals(new String[]{
                "com.heytap.health.watch.music.control.MusicControlManager"},
                OHealthMusicHook.managerCandidates(false));
        assertArrayEquals(new String[]{
                "com.heytap.health.watch.music.control.r",
                "com.heytap.health.watch.music.control.s"},
                OHealthMusicHook.managerCandidates(true));
    }

    @Test public void notificationInterceptWorkersInclude6133Class() {
        assertTrue(OHealthDeviceHook.renamedInterceptWorker("gg0.b"));
        assertTrue(OHealthDeviceHook.renamedInterceptWorker("zc0.b"));
        assertTrue(OHealthDeviceHook.renamedInterceptWorker("sc0.b"));
    }

    @Test public void devicePageAnchorsInclude6133Classes() {
        assertTrue(java.util.Arrays.asList(OHealthDeviceHook.rowCandidates()).contains("ln.c"));
        assertTrue(java.util.Arrays.asList(OHealthDeviceHook.deviceEventCandidates()).contains("tm.e"));
        assertTrue(java.util.Arrays.asList(OHealthDeviceHook.dmHeytapCandidates()).contains("np.k"));
        assertTrue(java.util.Arrays.asList(OHealthDeviceHook.rowBindBases()).contains("tn.b"));
        assertTrue(java.util.Arrays.asList(
                OHealthDeviceHook.deviceImageBeanCandidates()).contains("sv.z"));
    }

    @Test public void devicePanelWatchFaceFilterHandles6133Bean() {
        assertTrue(OHealthDeviceHook.watchFacePanelClass("sv.a0"));
        assertTrue(OHealthDeviceHook.watchFacePanelClass("jz.b0"));
        assertTrue(OHealthDeviceHook.watchFacePanelClass("zv.b0"));
        assertTrue(OHealthDeviceHook.watchFacePanelClass("com.example.DeviceWatchFaceItem"));
        assertFalse(OHealthDeviceHook.watchFacePanelClass("sv.y"));
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Verifies the 6.13.4 detail-image bean selection without dropping older versions. */
public final class OHealth6134CompatTest {
    @Test public void imageBeanCandidatesKeep6133AndAdd6134() {
        assertTrue(Arrays.asList(OHealthDeviceHook.deviceImageBeanCandidates()).contains("sv.z"));
        assertTrue(Arrays.asList(OHealthDeviceHook.deviceImageBeanCandidates()).contains("sv.y"));
    }

    @Test public void selectsImageBeanByShapeAndPageSetter() {
        assertEquals(ImageBean.class, OHealthDeviceHook.selectDeviceImageBean(
                PageViewModel.class, UnrelatedWatchFaceRow.class, ImageBean.class));
    }

    @Test public void skipsClassThatOnlySharesCandidateNameSlot() {
        assertNull(OHealthDeviceHook.selectDeviceImageBean(
                WatchFaceOnlyViewModel.class, ImageBean.class));
    }

    @Test public void rejectsBeanWithoutImageFields() {
        assertNull(OHealthDeviceHook.selectDeviceImageBean(
                BrokenBeanViewModel.class, UnrelatedWatchFaceRow.class));
    }

    public static final class ImageBean {
        public boolean a;
        public String b;
        public String c;
        public String d;
        public String e;

        public ImageBean(boolean threeD) {
            a = threeD;
        }
    }

    public static final class UnrelatedWatchFaceRow {
        public String i;
        public Object j;
        public Object k;
        public Object l;
    }

    static final class PageViewModel {
        void v(ImageBean bean) {}
        void x(ImageBean bean) {}
    }

    static final class WatchFaceOnlyViewModel {
        void e(java.util.List<UnrelatedWatchFaceRow> rows) {}
    }

    static final class BrokenBeanViewModel {
        void x(UnrelatedWatchFaceRow row) {}
    }
}

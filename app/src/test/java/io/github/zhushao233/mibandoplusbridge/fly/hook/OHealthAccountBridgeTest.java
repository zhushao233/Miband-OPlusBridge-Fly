// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import java.lang.reflect.Method;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public final class OHealthAccountBridgeTest {
    @Test public void renamedAccountStateMethodIsUsedWhenLegacyClassIsEmpty() {
        Method method = OHealthAccountBridge.acStateMethod(FakeAcUtils.class, "p");

        assertSame(FakeAcUtils.class, method.getDeclaringClass());
        assertSame(int.class, method.getReturnType());
    }

    @Test public void legacyAccountStateClassWithoutMethodIsIgnored() {
        assertNull(OHealthAccountBridge.acStateMethod(EmptyLegacy.class, "w"));
    }

    @Test public void touristStatusAndSetterAreResolvedByShape() {
        assertNotNull(OHealthAccountBridge.touristStatusMethod(FakeTouristStatus.class));
        assertNotNull(OHealthAccountBridge.touristSetterMethod(FakeTouristStatus.class));
        assertNull(OHealthAccountBridge.touristStatusMethod(EmptyLegacy.class));
        assertNull(OHealthAccountBridge.touristSetterMethod(EmptyLegacy.class));
    }

    @Test public void touristStatusCandidatesPrefer6133Class() {
        assertEquals("di.q", OHealthAccountBridge.touristStatusClassNames()[0]);
    }

    @Test public void directAccountMethodUsesRenamed6133Entry() {
        Method method = OHealthAccountBridge.accountEntryMethod(
                FakeDirectAccount.class, "h", FakeAccount.class);

        assertNotNull(method);
        assertEquals("h", method.getName());
        assertSame(FakeDirectAccount.class, method.getDeclaringClass());
        assertNull(OHealthAccountBridge.accountEntryMethod(
                EmptyLegacy.class, "p", FakeAccount.class));
        assertNull(OHealthAccountBridge.accountEntryMethod(
                FakeDirectAccount.class, "h", String.class));
    }

    public static final class EmptyLegacy {}

    public static final class FakeAccount {}

    public static final class FakeDirectAccount {
        public static FakeAccount h() {
            return null;
        }
    }

    public static final class FakeAcUtils {
        public static int p(Context context) {
            return 0;
        }
    }

    public static final class FakeTouristStatus {
        public static boolean b() {
            return false;
        }

        public static void m(boolean mode) {
        }
    }
}
